#include <jni.h>

#include <cstddef>
#include <cstdint>
#include <cstring>
#include <exception>
#include <limits>
#include <memory>
#include <mutex>
#include <string>
#include <unordered_map>
#include <utility>
#include <vector>

#if defined(VIPI_BERGAMOT_ENABLED)
#if !defined(__ANDROID__)
#include <signal.h>
#endif

#include "common/logging.h"
#include "sentencepiece/src/sentencepiece_trainer.h"
#include "translator/parser.h"
#include "translator/response.h"
#include "translator/response_options.h"
#include "translator/service.h"
#include "translator/translation_model.h"

namespace sentencepiece {
// Marian's SentencePieceVocab::create() references SentencePieceTrainer::Train(),
// which is unused during inference. Provide a stub so sentencepiece_train is not linked.
util::Status SentencePieceTrainer::Train(absl::string_view, SentenceIterator*, std::string*) {
    return util::Status(util::StatusCode::kUnimplemented,
                        "SentencePiece training is disabled in inference builds");
}
} // namespace sentencepiece
#endif

namespace {

void throwJavaException(JNIEnv* env, const char* className, const char* message) {
    if (env->ExceptionCheck()) {
        return;
    }
    jclass cls = env->FindClass(className);
    if (!cls) {
        env->ExceptionClear();
        cls = env->FindClass("java/lang/RuntimeException");
    }
    if (cls) {
        env->ThrowNew(cls, message ? message : "Native Bergamot error");
        env->DeleteLocalRef(cls);
    }
}

constexpr jsize kMaxInputBytes = 1024 * 1024;

#if defined(VIPI_BERGAMOT_ENABLED)

struct ModelSlot {
    std::shared_ptr<marian::bergamot::TranslationModel> model;
};

std::mutex gRegistryMutex;
std::unordered_map<jlong, std::shared_ptr<ModelSlot>> gModels;
jlong gNextHandle = 1;

// BlockingService owns global spdlog loggers and a single-threaded batching pool,
// so keep one lazily constructed instance and serialize translateMultiple calls.
std::mutex gServiceMutex;
std::unique_ptr<marian::bergamot::BlockingService> gService;

marian::bergamot::BlockingService& ensureServiceLocked() {
    if (!gService) {
        marian::setThrowExceptionOnAbort(true);

        marian::bergamot::BlockingService::Config config;
        config.cacheSize = 0;
        config.logger.level = "off";
#if defined(__ANDROID__)
        // Vendored Marian's setErrorHandlers() is guarded with #ifndef __ANDROID__ so
        // BlockingService construction never clobbers ART's SIGSEGV/SIGFPE/terminate handlers.
        gService = std::make_unique<marian::bergamot::BlockingService>(config);
#else
        const std::terminate_handler savedTerminate = std::get_terminate();
        struct sigaction savedSegv{};
        struct sigaction savedFpe{};
        const bool hasSegv = (sigaction(SIGSEGV, nullptr, &savedSegv) == 0);
        const bool hasFpe = (sigaction(SIGFPE, nullptr, &savedFpe) == 0);

        try {
            gService = std::make_unique<marian::bergamot::BlockingService>(config);
        } catch (...) {
            std::set_terminate(savedTerminate);
            if (hasSegv)
                sigaction(SIGSEGV, &savedSegv, nullptr);
            if (hasFpe)
                sigaction(SIGFPE, &savedFpe, nullptr);
            throw;
        }

        std::set_terminate(savedTerminate);
        if (hasSegv)
            sigaction(SIGSEGV, &savedSegv, nullptr);
        if (hasFpe)
            sigaction(SIGFPE, &savedFpe, nullptr);
#endif
    }
    return *gService;
}

#endif // defined(VIPI_BERGAMOT_ENABLED)

} // namespace

extern "C" JNIEXPORT jboolean JNICALL
Java_co_fallsoft_vipi_immersion_BergamotNative_nativeIsSupported(JNIEnv*, jclass) {
#if defined(VIPI_BERGAMOT_ENABLED)
    return JNI_TRUE;
#else
    return JNI_FALSE;
#endif
}

extern "C" JNIEXPORT jlong JNICALL Java_co_fallsoft_vipi_immersion_BergamotNative_nativeCreateModel(
    JNIEnv* env, jclass, jstring configYaml) {
#if !defined(VIPI_BERGAMOT_ENABLED)
    (void)configYaml;
    throwJavaException(env, "java/lang/UnsupportedOperationException",
                       "Bergamot native inference is not supported on 32-bit ABIs");
    return 0;
#else
    if (!configYaml) {
        throwJavaException(env, "java/lang/IllegalArgumentException",
                           "Bergamot configYaml must not be null");
        return 0;
    }
    const char* rawConfig = env->GetStringUTFChars(configYaml, nullptr);
    if (!rawConfig) {
        return 0;
    }
    const std::string yaml(rawConfig);
    env->ReleaseStringUTFChars(configYaml, rawConfig);

    try {
        auto slot = std::make_shared<ModelSlot>();
        {
            // Serialize TranslationModel creation with gService lifecycle so global spdlog
            // loggers cannot be torn down concurrently by gService.reset().
            std::lock_guard<std::mutex> serviceLock(gServiceMutex);
            (void)ensureServiceLocked();
            auto options = marian::bergamot::parseOptionsFromString(yaml, /*validate=*/false);
            slot->model =
                std::make_shared<marian::bergamot::TranslationModel>(options, /*replicas=*/1);
        }

        std::lock_guard<std::mutex> lock(gRegistryMutex);
        const jlong handle = gNextHandle++;
        gModels.emplace(handle, std::move(slot));
        return handle;
    } catch (const std::exception& e) {
        throwJavaException(env, "java/lang/RuntimeException", e.what());
        return 0;
    } catch (...) {
        throwJavaException(env, "java/lang/RuntimeException",
                           "Unknown native error creating Bergamot model");
        return 0;
    }
#endif
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_co_fallsoft_vipi_immersion_BergamotNative_nativeTranslate(JNIEnv* env, jclass, jlong handle,
                                                               jbyteArray text) {
#if !defined(VIPI_BERGAMOT_ENABLED)
    (void)handle;
    (void)text;
    throwJavaException(env, "java/lang/UnsupportedOperationException",
                       "Bergamot native inference is not supported on 32-bit ABIs");
    return nullptr;
#else
    if (handle == 0) {
        throwJavaException(env, "java/lang/IllegalArgumentException",
                           "Bergamot model handle must not be 0");
        return nullptr;
    }
    if (!text) {
        throwJavaException(env, "java/lang/IllegalArgumentException",
                           "Bergamot input text must not be null");
        return nullptr;
    }

    const jsize inputSize = env->GetArrayLength(text);
    if (inputSize < 0 || inputSize > kMaxInputBytes) {
        throwJavaException(env, "java/lang/IllegalArgumentException",
                           "Bergamot input exceeds allowed byte length");
        return nullptr;
    }
    if (inputSize == 0) {
        return env->NewByteArray(0);
    }

    std::string input(static_cast<size_t>(inputSize), '\0');
    env->GetByteArrayRegion(text, 0, inputSize, reinterpret_cast<jbyte*>(input.data()));
    if (env->ExceptionCheck()) {
        return nullptr;
    }

    std::shared_ptr<ModelSlot> slot;
    {
        std::lock_guard<std::mutex> lock(gRegistryMutex);
        auto it = gModels.find(handle);
        if (it == gModels.end()) {
            throwJavaException(env, "java/lang/IllegalStateException",
                               "Invalid or already destroyed Bergamot model handle");
            return nullptr;
        }
        slot = it->second;
    }

    try {
        std::string translated;
        {
            std::lock_guard<std::mutex> serviceLock(gServiceMutex);
            // Move slot inside the gServiceMutex scope so if nativeDestroyModel erased it from
            // gModels concurrently, TranslationModel destruction still runs under gServiceMutex.
            std::shared_ptr<ModelSlot> localSlot = std::move(slot);
            auto& service = ensureServiceLocked();
            std::vector<std::string> sources;
            sources.push_back(std::move(input));

            marian::bergamot::ResponseOptions responseOptions;
            responseOptions.qualityScores = false;
            responseOptions.alignment = false;
            responseOptions.HTML = false;
            std::vector<marian::bergamot::ResponseOptions> optionsList{responseOptions};

            try {
                auto responses =
                    service.translateMultiple(localSlot->model, std::move(sources), optionsList);
                if (!responses.empty()) {
                    translated = responses[0].getTranslatedText();
                }
            } catch (...) {
                // Drain leftover queued batches and reset the singleton BlockingService so a
                // failed request cannot pin localSlot->model or leave dangling response callbacks
                // in aggregateQueue_.
                try {
                    marian::bergamot::Batch discard;
                    while (localSlot->model->generateBatch(discard) > 0) {
                    }
                } catch (...) {
                }
                gService.reset();
                throw;
            }
        }

        if (translated.size() > static_cast<size_t>(std::numeric_limits<jsize>::max())) {
            throwJavaException(env, "java/lang/RuntimeException",
                               "Bergamot translation output exceeds JNI array bounds");
            return nullptr;
        }
        const jsize outSize = static_cast<jsize>(translated.size());
        jbyteArray out = env->NewByteArray(outSize);
        if (!out) {
            return nullptr;
        }
        if (outSize > 0) {
            env->SetByteArrayRegion(out, 0, outSize,
                                    reinterpret_cast<const jbyte*>(translated.data()));
            if (env->ExceptionCheck()) {
                env->DeleteLocalRef(out);
                return nullptr;
            }
        }
        return out;
    } catch (const std::exception& e) {
        throwJavaException(env, "java/lang/RuntimeException", e.what());
        return nullptr;
    } catch (...) {
        throwJavaException(env, "java/lang/RuntimeException",
                           "Unknown native error translating with Bergamot");
        return nullptr;
    }
#endif
}

extern "C" JNIEXPORT void JNICALL Java_co_fallsoft_vipi_immersion_BergamotNative_nativeDestroyModel(
    JNIEnv* env, jclass, jlong handle) {
    if (handle == 0) {
        return;
    }
#if !defined(VIPI_BERGAMOT_ENABLED)
    throwJavaException(env, "java/lang/UnsupportedOperationException",
                       "Bergamot native inference is not supported on 32-bit ABIs");
#else
    try {
        std::shared_ptr<ModelSlot> doomed;
        {
            std::lock_guard<std::mutex> lock(gRegistryMutex);
            auto it = gModels.find(handle);
            if (it != gModels.end()) {
                doomed = std::move(it->second);
                gModels.erase(it);
            }
        }
        // Destroy model under gServiceMutex (outside registry lock) so TranslationModel
        // teardown cannot race with gService.reset() tearing down global spdlog loggers.
        if (doomed) {
            std::lock_guard<std::mutex> serviceLock(gServiceMutex);
            doomed.reset();
        }
    } catch (const std::exception& e) {
        throwJavaException(env, "java/lang/RuntimeException", e.what());
    } catch (...) {
        throwJavaException(env, "java/lang/RuntimeException",
                           "Unknown native error destroying Bergamot model");
    }
#endif
}
