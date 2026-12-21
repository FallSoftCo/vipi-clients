#include "vipi_bergamot_c_api.h"

#include <algorithm>
#include <atomic>
#include <cerrno>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <exception>
#include <limits>
#include <memory>
#include <mutex>
#include <string>
#include <unistd.h>
#include <unordered_map>
#include <utility>
#include <vector>

#include <cpuinfo.h>

#include "common/logging.h"
#include "nnet_language_identifier.h"
#include "sentencepiece/src/sentencepiece_trainer.h"
#include "translator/parser.h"
#include "translator/response.h"
#include "translator/response_options.h"
#include "translator/service.h"
#include "translator/translation_model.h"
#include "zstd.h"

#define VIPI_EXPORT __attribute__((visibility("default")))

namespace sentencepiece {
// Marian's SentencePieceVocab::create() references SentencePieceTrainer::Train(),
// which is unused during inference. Provide a stub so sentencepiece_train is not linked.
util::Status SentencePieceTrainer::Train(absl::string_view, SentenceIterator*, std::string*) {
    return util::Status(util::StatusCode::kUnimplemented,
                        "SentencePiece training is disabled in inference builds");
}
} // namespace sentencepiece

namespace {

constexpr size_t kMaxInputBytes = 1024 * 1024;
constexpr int32_t kDefaultWorkspaceMb = 96;
constexpr int32_t kMinWorkspaceMb = 16;
constexpr int32_t kMaxWorkspaceMb = 512;

void setError(char* buf, size_t bufSize, const char* msg) {
    if (!buf || bufSize == 0) {
        return;
    }
    if (!msg) {
        buf[0] = '\0';
        return;
    }
    const size_t len = std::strlen(msg);
    const size_t copyLen = std::min(len, bufSize - 1);
    std::memcpy(buf, msg, copyLen);
    buf[copyLen] = '\0';
}

bool validateAndQuoteYamlPath(const char* rawPath, std::string& outQuoted) {
    if (!rawPath || rawPath[0] == '\0') {
        return false;
    }
    std::string quoted;
    quoted.reserve(std::strlen(rawPath) + 4);
    quoted.push_back('\'');
    for (const char* p = rawPath; *p != '\0'; ++p) {
        const unsigned char c = static_cast<unsigned char>(*p);
        if (c == '\n' || c == '\r' || c < 0x20) {
            return false;
        }
        if (*p == '\'') {
            quoted.append("''");
        } else {
            quoted.push_back(*p);
        }
    }
    quoted.push_back('\'');
    outQuoted = std::move(quoted);
    return true;
}

bool buildMarianConfigYaml(const char* modelPath,
                           const char* srcVocabPath,
                           const char* trgVocabPath,
                           const char* shortlistPath,
                           int32_t workspaceMb,
                           std::string& outYaml,
                           char* errorBuf,
                           size_t errorBufSize) {
    std::string qModel;
    std::string qSrcVocab;
    std::string qTrgVocab;
    if (!validateAndQuoteYamlPath(modelPath, qModel)) {
        setError(errorBuf, errorBufSize, "Invalid or empty model_path");
        return false;
    }
    if (!validateAndQuoteYamlPath(srcVocabPath, qSrcVocab)) {
        setError(errorBuf, errorBufSize, "Invalid or empty source vocab_path");
        return false;
    }
    if (!validateAndQuoteYamlPath(trgVocabPath, qTrgVocab)) {
        setError(errorBuf, errorBufSize, "Invalid or empty target vocab_path");
        return false;
    }

    std::string shortlistBlock;
    if (shortlistPath && shortlistPath[0] != '\0') {
        std::string qLex;
        if (!validateAndQuoteYamlPath(shortlistPath, qLex)) {
            setError(errorBuf, errorBufSize, "Invalid shortlist_path");
            return false;
        }
        shortlistBlock = "shortlist:\n  - " + qLex + "\n  - false\n";
    }

    const int32_t effectiveWorkspace =
        (workspaceMb <= 0) ? kDefaultWorkspaceMb
                           : std::max(kMinWorkspaceMb, std::min(kMaxWorkspaceMb, workspaceMb));

    std::string yaml;
    yaml.reserve(512);
    yaml += "models:\n  - " + qModel + "\n";
    yaml += "vocabs:\n  - " + qSrcVocab + "\n  - " + qTrgVocab + "\n";
    yaml += shortlistBlock;
    yaml += "beam-size: 1\n";
    yaml += "normalize: 1.0\n";
    yaml += "word-penalty: 0\n";
    yaml += "max-length-break: 128\n";
    yaml += "mini-batch-words: 1024\n";
    yaml += "workspace: " + std::to_string(effectiveWorkspace) + "\n";
    yaml += "max-length-factor: 2.0\n";
    yaml += "skip-cost: true\n";
    yaml += "cpu-threads: 0\n";
    yaml += "quiet: true\n";
    yaml += "quiet-translation: true\n";
    yaml += "gemm-precision: int8shiftAlphaAll\n";
    yaml += "alignment: soft\n";

    outYaml = std::move(yaml);
    return true;
}

struct ModelSlot {
    std::shared_ptr<marian::bergamot::TranslationModel> model;
};

struct GlobalState {
    std::mutex registryMutex;
    std::unordered_map<vipi_bergamot_handle_t, std::shared_ptr<ModelSlot>> models;
    vipi_bergamot_handle_t nextHandle = 1;

    std::mutex serviceMutex;
    std::unique_ptr<marian::bergamot::BlockingService> service;

    std::mutex cld3Mutex;
    std::unique_ptr<chrome_lang_id::NNetLanguageIdentifier> cld3;
};

// Intentionally leaked process-lifetime state avoids C++ static-destruction-order
// crashes against spdlog's global registry mutex during iOS/macOS process teardown.
GlobalState& state() {
    static GlobalState* const gState = new GlobalState();
    return *gState;
}

marian::bergamot::BlockingService& ensureServiceLocked(GlobalState& st) {
    if (!st.service) {
        marian::setThrowExceptionOnAbort(true);

        marian::bergamot::BlockingService::Config config;
        config.cacheSize = 0;
        config.logger.level = "off";
        // Marian's setErrorHandlers() is patched with !defined(__APPLE__), so
        // BlockingService construction never clobbers iOS crash reporting / std::set_terminate.
        st.service = std::make_unique<marian::bergamot::BlockingService>(config);
    }
    return *st.service;
}

chrome_lang_id::NNetLanguageIdentifier& ensureCld3Locked(GlobalState& st) {
    if (!st.cld3) {
        // min_num_bytes=0 allows classifying short chat messages (CLD3 default is 140 bytes).
        st.cld3 = std::make_unique<chrome_lang_id::NNetLanguageIdentifier>(0, 1000);
    }
    return *st.cld3;
}

} // namespace

extern "C" VIPI_EXPORT bool vipi_bergamot_is_supported(void) {
    return true;
}

extern "C" VIPI_EXPORT bool vipi_bergamot_has_dotprod(void) {
    return cpuinfo_initialize() && cpuinfo_has_arm_neon_dot();
}

extern "C" VIPI_EXPORT vipi_bergamot_status_t vipi_bergamot_create_model(
    const char* model_path,
    const char* const* vocab_paths,
    size_t vocab_count,
    const char* shortlist_path,
    int32_t workspace_mb,
    vipi_bergamot_handle_t* out_handle,
    char* error_buf,
    size_t error_buf_size) {
    setError(error_buf, error_buf_size, "");
    if (!out_handle) {
        setError(error_buf, error_buf_size, "out_handle must not be NULL");
        return VIPI_BERGAMOT_ERR_INVALID_ARG;
    }
    *out_handle = 0;

    if (!model_path || !vocab_paths || (vocab_count != 1 && vocab_count != 2)) {
        setError(error_buf, error_buf_size,
                 "model_path and 1 or 2 vocab_paths are required");
        return VIPI_BERGAMOT_ERR_INVALID_ARG;
    }

    const char* srcVocab = vocab_paths[0];
    const char* trgVocab = (vocab_count == 2) ? vocab_paths[1] : vocab_paths[0];

    std::string yaml;
    if (!buildMarianConfigYaml(model_path, srcVocab, trgVocab, shortlist_path, workspace_mb,
                               yaml, error_buf, error_buf_size)) {
        return VIPI_BERGAMOT_ERR_INVALID_ARG;
    }

    try {
        GlobalState& st = state();
        auto slot = std::make_shared<ModelSlot>();
        {
            std::lock_guard<std::mutex> serviceLock(st.serviceMutex);
            (void)ensureServiceLocked(st);
            auto options = marian::bergamot::parseOptionsFromString(yaml, /*validate=*/false);
            slot->model =
                std::make_shared<marian::bergamot::TranslationModel>(options, /*replicas=*/1);
        }

        std::lock_guard<std::mutex> lock(st.registryMutex);
        const vipi_bergamot_handle_t handle = st.nextHandle++;
        st.models.emplace(handle, std::move(slot));
        *out_handle = handle;
        return VIPI_BERGAMOT_OK;
    } catch (const std::exception& e) {
        setError(error_buf, error_buf_size, e.what());
        return VIPI_BERGAMOT_ERR_INTERNAL;
    } catch (...) {
        setError(error_buf, error_buf_size, "Unknown native error creating Bergamot model");
        return VIPI_BERGAMOT_ERR_INTERNAL;
    }
}

extern "C" VIPI_EXPORT vipi_bergamot_status_t vipi_bergamot_translate(
    vipi_bergamot_handle_t handle,
    const char* utf8_text,
    size_t utf8_len,
    char** out_utf8,
    size_t* out_len,
    char* error_buf,
    size_t error_buf_size) {
    setError(error_buf, error_buf_size, "");
    if (!out_utf8 || !out_len) {
        setError(error_buf, error_buf_size, "out_utf8 and out_len must not be NULL");
        return VIPI_BERGAMOT_ERR_INVALID_ARG;
    }
    *out_utf8 = nullptr;
    *out_len = 0;

    if (handle == 0) {
        setError(error_buf, error_buf_size, "Bergamot model handle must not be 0");
        return VIPI_BERGAMOT_ERR_INVALID_ARG;
    }
    if (utf8_len > kMaxInputBytes) {
        setError(error_buf, error_buf_size, "Bergamot input exceeds maximum 1 MB byte length");
        return VIPI_BERGAMOT_ERR_LIMIT_EXCEEDED;
    }
    if (utf8_len > 0 && !utf8_text) {
        setError(error_buf, error_buf_size, "utf8_text must not be NULL when utf8_len > 0");
        return VIPI_BERGAMOT_ERR_INVALID_ARG;
    }
    if (utf8_len == 0) {
        char* empty = static_cast<char*>(std::malloc(1));
        if (!empty) {
            setError(error_buf, error_buf_size, "Out of memory");
            return VIPI_BERGAMOT_ERR_INTERNAL;
        }
        empty[0] = '\0';
        *out_utf8 = empty;
        *out_len = 0;
        return VIPI_BERGAMOT_OK;
    }

    GlobalState& st = state();
    std::shared_ptr<ModelSlot> slot;
    {
        std::lock_guard<std::mutex> lock(st.registryMutex);
        auto it = st.models.find(handle);
        if (it == st.models.end()) {
            setError(error_buf, error_buf_size, "Invalid or destroyed Bergamot model handle");
            return VIPI_BERGAMOT_ERR_NOT_FOUND;
        }
        slot = it->second;
    }

    try {
        std::string input(utf8_text, utf8_len);
        std::string translated;
        {
            std::lock_guard<std::mutex> serviceLock(st.serviceMutex);
            std::shared_ptr<ModelSlot> localSlot = std::move(slot);
            auto& service = ensureServiceLocked(st);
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
                try {
                    marian::bergamot::Batch discard;
                    while (localSlot->model->generateBatch(discard) > 0) {
                    }
                } catch (...) {
                }
                st.service.reset();
                throw;
            }
        }

        char* result = static_cast<char*>(std::malloc(translated.size() + 1));
        if (!result) {
            setError(error_buf, error_buf_size, "Out of memory allocating translation output");
            return VIPI_BERGAMOT_ERR_INTERNAL;
        }
        if (!translated.empty()) {
            std::memcpy(result, translated.data(), translated.size());
        }
        result[translated.size()] = '\0';
        *out_utf8 = result;
        *out_len = translated.size();
        return VIPI_BERGAMOT_OK;
    } catch (const std::exception& e) {
        setError(error_buf, error_buf_size, e.what());
        return VIPI_BERGAMOT_ERR_INTERNAL;
    } catch (...) {
        setError(error_buf, error_buf_size, "Unknown native error translating with Bergamot");
        return VIPI_BERGAMOT_ERR_INTERNAL;
    }
}

extern "C" VIPI_EXPORT void vipi_bergamot_free_string(char* str) {
    std::free(str);
}

extern "C" VIPI_EXPORT void vipi_bergamot_destroy_model(vipi_bergamot_handle_t handle) {
    if (handle == 0) {
        return;
    }
    try {
        GlobalState& st = state();
        std::shared_ptr<ModelSlot> doomed;
        {
            std::lock_guard<std::mutex> lock(st.registryMutex);
            auto it = st.models.find(handle);
            if (it != st.models.end()) {
                doomed = std::move(it->second);
                st.models.erase(it);
            }
        }
        if (doomed) {
            std::lock_guard<std::mutex> serviceLock(st.serviceMutex);
            doomed.reset();
        }
    } catch (...) {
    }
}

extern "C" VIPI_EXPORT vipi_bergamot_status_t vipi_zstd_decompress_file(
    const char* src_path,
    const char* dst_path,
    uint64_t max_output_bytes,
    uint64_t* out_written_bytes,
    char* error_buf,
    size_t error_buf_size) {
    setError(error_buf, error_buf_size, "");
    if (out_written_bytes) {
        *out_written_bytes = 0;
    }
    if (!src_path || src_path[0] == '\0' || !dst_path || dst_path[0] == '\0' ||
        max_output_bytes == 0 || std::strcmp(src_path, dst_path) == 0) {
        setError(error_buf, error_buf_size, "Invalid arguments to vipi_zstd_decompress_file");
        return VIPI_BERGAMOT_ERR_INVALID_ARG;
    }

    FILE* inFp = std::fopen(src_path, "rb");
    if (!inFp) {
        setError(error_buf, error_buf_size, std::strerror(errno));
        return VIPI_BERGAMOT_ERR_IO;
    }

    const size_t inBufSize = std::max<size_t>(ZSTD_DStreamInSize(), 65536);
    const size_t outBufSize = std::max<size_t>(ZSTD_DStreamOutSize(), 131072);
    std::vector<uint8_t> inBuf(inBufSize);
    std::vector<uint8_t> outBuf(outBufSize);

    const size_t firstRead = std::fread(inBuf.data(), 1, inBuf.size(), inFp);
    if (firstRead == 0) {
        const bool ioErr = std::ferror(inFp) != 0;
        std::fclose(inFp);
        setError(error_buf, error_buf_size,
                 ioErr ? "Failed reading zstd input file" : "Empty zstd input file");
        return ioErr ? VIPI_BERGAMOT_ERR_IO : VIPI_BERGAMOT_ERR_CORRUPT;
    }

    // Fast-fail on declared frame size exceeding max_output_bytes before creating output file.
    const unsigned long long declaredSize = ZSTD_getFrameContentSize(inBuf.data(), firstRead);
    if (declaredSize == ZSTD_CONTENTSIZE_ERROR) {
        std::fclose(inFp);
        setError(error_buf, error_buf_size, "Input is not a valid Zstandard frame");
        return VIPI_BERGAMOT_ERR_CORRUPT;
    }
    if (declaredSize != ZSTD_CONTENTSIZE_UNKNOWN &&
        static_cast<uint64_t>(declaredSize) > max_output_bytes) {
        std::fclose(inFp);
        setError(error_buf, error_buf_size,
                 "Declared Zstandard frame size exceeds max_output_bytes");
        return VIPI_BERGAMOT_ERR_LIMIT_EXCEEDED;
    }

    ZSTD_DStream* dstream = ZSTD_createDStream();
    if (!dstream) {
        std::fclose(inFp);
        setError(error_buf, error_buf_size, "Failed to allocate ZSTD_DStream");
        return VIPI_BERGAMOT_ERR_INTERNAL;
    }

    static std::atomic<uint64_t> gTmpCounter{0};
    const uint64_t tmpSeq = gTmpCounter.fetch_add(1, std::memory_order_relaxed);
    const std::string tmpPath = std::string(dst_path) + ".zst." +
                                std::to_string(static_cast<unsigned long>(getpid())) + "." +
                                std::to_string(tmpSeq) + ".tmp";
    FILE* outFp = std::fopen(tmpPath.c_str(), "wb");
    if (!outFp) {
        ZSTD_freeDStream(dstream);
        std::fclose(inFp);
        setError(error_buf, error_buf_size, std::strerror(errno));
        return VIPI_BERGAMOT_ERR_IO;
    }

    vipi_bergamot_status_t status = VIPI_BERGAMOT_OK;
    uint64_t totalWritten = 0;
    bool sawAnyFrame = false;
    bool frameComplete = false;
    size_t bytesInBuf = firstRead;

    while (bytesInBuf > 0) {
        ZSTD_inBuffer input = {inBuf.data(), bytesInBuf, 0};
        while (input.pos < input.size) {
            ZSTD_outBuffer output = {outBuf.data(), outBuf.size(), 0};
            const size_t ret = ZSTD_decompressStream(dstream, &output, &input);
            if (ZSTD_isError(ret)) {
                setError(error_buf, error_buf_size, ZSTD_getErrorName(ret));
                status = VIPI_BERGAMOT_ERR_CORRUPT;
                goto cleanup;
            }
            if (output.pos > 0) {
                if (output.pos > max_output_bytes - totalWritten) {
                    setError(error_buf, error_buf_size,
                             "Decompressed output exceeds max_output_bytes limit");
                    status = VIPI_BERGAMOT_ERR_LIMIT_EXCEEDED;
                    goto cleanup;
                }
                if (std::fwrite(outBuf.data(), 1, output.pos, outFp) != output.pos) {
                    setError(error_buf, error_buf_size, "Failed writing decompressed output");
                    status = VIPI_BERGAMOT_ERR_IO;
                    goto cleanup;
                }
                totalWritten += output.pos;
            }
            if (ret == 0) {
                sawAnyFrame = true;
                frameComplete = true;
            } else {
                frameComplete = false;
            }
        }
        bytesInBuf = std::fread(inBuf.data(), 1, inBuf.size(), inFp);
        if (bytesInBuf == 0 && std::ferror(inFp)) {
            setError(error_buf, error_buf_size, "Failed reading zstd input file");
            status = VIPI_BERGAMOT_ERR_IO;
            goto cleanup;
        }
    }

    if (!sawAnyFrame || !frameComplete) {
        setError(error_buf, error_buf_size, "Truncated or incomplete Zstandard stream");
        status = VIPI_BERGAMOT_ERR_CORRUPT;
        goto cleanup;
    }

    if (std::fflush(outFp) != 0) {
        setError(error_buf, error_buf_size, std::strerror(errno));
        status = VIPI_BERGAMOT_ERR_IO;
        goto cleanup;
    }
    if (std::fclose(outFp) != 0) {
        outFp = nullptr;
        setError(error_buf, error_buf_size, std::strerror(errno));
        status = VIPI_BERGAMOT_ERR_IO;
        goto cleanup;
    }
    outFp = nullptr;

    if (std::rename(tmpPath.c_str(), dst_path) != 0) {
        setError(error_buf, error_buf_size, std::strerror(errno));
        status = VIPI_BERGAMOT_ERR_IO;
        goto cleanup;
    }

    if (out_written_bytes) {
        *out_written_bytes = totalWritten;
    }

cleanup:
    if (outFp) {
        std::fclose(outFp);
    }
    if (status != VIPI_BERGAMOT_OK) {
        std::remove(tmpPath.c_str());
    }
    ZSTD_freeDStream(dstream);
    std::fclose(inFp);
    return status;
}

extern "C" VIPI_EXPORT int32_t vipi_cld3_identify(
    const char* utf8_text,
    size_t utf8_len,
    int32_t max_results,
    vipi_cld3_result_t* out_results) {
    if (max_results <= 0 || !out_results) {
        return VIPI_BERGAMOT_ERR_INVALID_ARG;
    }
    if (utf8_len > 0 && !utf8_text) {
        return VIPI_BERGAMOT_ERR_INVALID_ARG;
    }
    if (utf8_len == 0) {
        return 0;
    }

    try {
        size_t clampedLen = std::min(
            utf8_len,
            static_cast<size_t>(chrome_lang_id::NNetLanguageIdentifier::kMaxNumInputBytesToConsider));
        if (clampedLen < utf8_len) {
            while (clampedLen > 0 && (static_cast<unsigned char>(utf8_text[clampedLen]) & 0xC0) == 0x80) {
                --clampedLen;
            }
        }
        const std::string input(utf8_text, clampedLen);

        std::vector<chrome_lang_id::NNetLanguageIdentifier::Result> preds;
        {
            GlobalState& st = state();
            std::lock_guard<std::mutex> lock(st.cld3Mutex);
            auto& identifier = ensureCld3Locked(st);
            preds = identifier.FindTopNProbableLanguages(input, max_results);
        }

        int32_t count = 0;
        for (const auto& pred : preds) {
            if (count >= max_results) {
                break;
            }
            if (pred.language.empty() || pred.language == "und") {
                continue;
            }
            vipi_cld3_result_t& dst = out_results[count];
            std::memset(&dst, 0, sizeof(dst));
            const size_t tagLen = std::min(pred.language.size(), sizeof(dst.language) - 1);
            std::memcpy(dst.language, pred.language.data(), tagLen);
            dst.language[tagLen] = '\0';
            dst.probability = pred.probability;
            dst.proportion = pred.proportion;
            dst.is_reliable = pred.is_reliable;
            ++count;
        }
        return count;
    } catch (...) {
        return VIPI_BERGAMOT_ERR_INTERNAL;
    }
}
