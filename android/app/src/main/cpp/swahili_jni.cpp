#include <jni.h>
#include <espeak-ng/espeak_ng.h>
#include <cstdio>
#include <cstdint>
#include <cstring>
#include <string>
#include <vector>

namespace {
bool initialized = false; // Calls are serialized by SwahiliSpeech's coroutine mutex.
std::string initialized_root;
struct Output {
    JNIEnv* env;
    jobject job;
    jmethodID cancelled;
    jmethodID progress;
    FILE* file;
    uint32_t frames = 0;
    bool failed = false;
    std::vector<jint> words;
};
void fail(JNIEnv* env) {
    if (!env->ExceptionCheck()) {
        jclass cls = env->FindClass("java/io/IOException");
        if (!cls) {
            env->ExceptionClear();
            cls = env->FindClass("java/lang/RuntimeException");
        }
        if (cls) {
            env->ThrowNew(cls, "Local speech could not be rendered");
            env->DeleteLocalRef(cls);
        }
    }
}
int accept(short* samples, int count, espeak_EVENT* events) {
    if (!events || !events[0].user_data)
        return 0;
    auto* out = static_cast<Output*>(events[0].user_data);
    if (out->env->ExceptionCheck() || out->env->CallBooleanMethod(out->job, out->cancelled) ||
        out->env->ExceptionCheck())
        return 1;
    for (const auto* event = events; event->type != espeakEVENT_LIST_TERMINATED; ++event) {
        if (event->type == espeakEVENT_WORD && event->text_position > 0 && event->length > 0) {
            out->words.insert(out->words.end(),
                              {event->text_position - 1, event->length, event->sample});
        }
    }
    if (!samples || count <= 0)
        return 0;
    out->env->CallVoidMethod(out->job, out->progress, count);
    if (out->env->ExceptionCheck() || out->env->CallBooleanMethod(out->job, out->cancelled) ||
        out->env->ExceptionCheck())
        return 1;
    if (out->frames + static_cast<uint32_t>(count) > 22050u * 600u ||
        std::fwrite(samples, sizeof(short), count, out->file) != static_cast<size_t>(count)) {
        out->failed = true;
        return 1;
    }
    out->frames += count;
    return 0;
}
void le16(unsigned char* at, uint16_t value) {
    at[0] = value;
    at[1] = value >> 8;
}
void le32(unsigned char* at, uint32_t value) {
    for (int i = 0; i < 4; ++i)
        at[i] = value >> (8 * i);
}
}

extern "C" JNIEXPORT jint JNICALL
Java_co_fallsoft_vipi_speech_SwahiliSpeech_prepareNative(JNIEnv* env, jclass, jstring root) {
    if (!root) {
        fail(env);
        return 0;
    }
    const char* path = env->GetStringUTFChars(root, nullptr);
    if (!path)
        return 0;
    const std::string requested_root(path);
    env->ReleaseStringUTFChars(root, path);
    if (!initialized || initialized_root != requested_root) {
        if (initialized) {
            espeak_ng_Terminate();
            initialized = false;
            initialized_root.clear();
        }
        espeak_ng_InitializePath(requested_root.c_str());
        if (espeak_ng_Initialize(nullptr) != ENS_OK ||
            espeak_ng_InitializeOutput(ENOUTPUT_MODE_SYNCHRONOUS, 0, nullptr) != ENS_OK) {
            fail(env);
            return 0;
        }
        espeak_SetSynthCallback(accept);
        initialized = true;
        initialized_root = requested_root;
    }
    if (espeak_ng_SetVoiceByName("sw") != ENS_OK) {
        fail(env);
        return 0;
    }
    return espeak_ng_GetSampleRate();
}

extern "C" JNIEXPORT jintArray JNICALL Java_co_fallsoft_vipi_speech_SwahiliSpeech_renderNative(
    JNIEnv* env, jclass, jbyteArray text, jstring destination, jobject job, jstring language) {
    if (!text || !destination || !job || !language) {
        fail(env);
        return nullptr;
    }
    const char* voice = env->GetStringUTFChars(language, nullptr);
    if (!voice)
        return nullptr;
    // Kotlin resolves the identifier from the packaged, versioned voice manifest.
    const bool selected = initialized && std::strlen(voice) >= 2 && std::strlen(voice) <= 3 &&
                          std::strspn(voice, "abcdefghijklmnopqrstuvwxyz") == std::strlen(voice) &&
                          espeak_ng_SetVoiceByName(voice) == ENS_OK;
    env->ReleaseStringUTFChars(language, voice);
    if (!selected) {
        fail(env);
        return nullptr;
    }
    const jsize size = env->GetArrayLength(text);
    if (size < 1 || size > 65536) {
        fail(env);
        return nullptr;
    }
    std::vector<char> bytes(static_cast<size_t>(size) + 1, 0);
    env->GetByteArrayRegion(text, 0, size, reinterpret_cast<jbyte*>(bytes.data()));
    if (env->ExceptionCheck() || std::memchr(bytes.data(), 0, size)) {
        fail(env);
        return nullptr;
    }
    const char* path = env->GetStringUTFChars(destination, nullptr);
    if (!path)
        return nullptr;
    FILE* file = std::fopen(path, "wb");
    env->ReleaseStringUTFChars(destination, path);
    if (!file) {
        fail(env);
        return nullptr;
    }
    jclass jobClass = env->GetObjectClass(job);
    jmethodID cancelledMethod =
        jobClass ? env->GetMethodID(jobClass, "isCancelled", "()Z") : nullptr;
    jmethodID progressMethod = (jobClass && cancelledMethod && !env->ExceptionCheck())
                                   ? env->GetMethodID(jobClass, "onFrames", "(I)V")
                                   : nullptr;
    if (jobClass)
        env->DeleteLocalRef(jobClass);
    unsigned char header[44] = {0};
    Output out{env, job, cancelledMethod, progressMethod, file};
    if (!out.cancelled || !out.progress || env->ExceptionCheck() ||
        std::fwrite(header, 1, sizeof(header), file) != sizeof(header)) {
        std::fclose(file);
        fail(env);
        return nullptr;
    }
    espeak_ng_SetParameter(espeakRATE, 155, 0);
    // Literal UTF-8 only: neither SSML nor embedded phoneme commands are enabled.
    const auto status = espeak_ng_Synthesize(bytes.data(), bytes.size(), 0, POS_CHARACTER, 0,
                                             espeakCHARS_UTF8, nullptr, &out);
    espeak_ng_Synchronize();
    const bool hadException = env->ExceptionCheck();
    const bool cancelled = !hadException && env->CallBooleanMethod(job, out.cancelled);
    const int rate = espeak_ng_GetSampleRate();
    bool ok = status == ENS_OK && !hadException && !cancelled && !out.failed && out.frames > 0 &&
              rate > 0 && !env->ExceptionCheck();
    if (ok) {
        std::memcpy(header, "RIFF", 4);
        le32(header + 4, 36 + out.frames * 2);
        std::memcpy(header + 8, "WAVEfmt ", 8);
        le32(header + 16, 16);
        le16(header + 20, 1);
        le16(header + 22, 1);
        le32(header + 24, rate);
        le32(header + 28, rate * 2);
        le16(header + 32, 2);
        le16(header + 34, 16);
        std::memcpy(header + 36, "data", 4);
        le32(header + 40, out.frames * 2);
        ok = std::fseek(file, 0, SEEK_SET) == 0 &&
             std::fwrite(header, 1, sizeof(header), file) == sizeof(header);
    }
    if (std::fclose(file) != 0)
        ok = false;
    if (!ok) {
        fail(env);
        return nullptr;
    }
    std::vector<jint> values{rate, static_cast<jint>(out.frames)};
    values.insert(values.end(), out.words.begin(), out.words.end());
    jintArray result = env->NewIntArray(values.size());
    if (result)
        env->SetIntArrayRegion(result, 0, values.size(), values.data());
    return result;
}

extern "C" JNIEXPORT jstring JNICALL Java_co_fallsoft_vipi_speech_SwahiliSpeech_phonemizeNative(
    JNIEnv* env, jclass, jbyteArray text, jstring voiceName) {
    if (!initialized || !text || !voiceName) {
        fail(env);
        return nullptr;
    }
    const char* voice = env->GetStringUTFChars(voiceName, nullptr);
    if (!voice)
        return nullptr;
    const size_t vlen = std::strlen(voice);
    const bool validVoice =
        vlen >= 2 && vlen <= 24 &&
        std::strspn(voice, "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-") ==
            vlen &&
        espeak_ng_SetVoiceByName(voice) == ENS_OK;
    env->ReleaseStringUTFChars(voiceName, voice);
    if (!validVoice) {
        fail(env);
        return nullptr;
    }
    const jsize size = env->GetArrayLength(text);
    if (size < 1 || size > 65536) {
        fail(env);
        return nullptr;
    }
    std::vector<char> bytes(static_cast<size_t>(size) + 1, 0);
    env->GetByteArrayRegion(text, 0, size, reinterpret_cast<jbyte*>(bytes.data()));
    if (env->ExceptionCheck() || std::memchr(bytes.data(), 0, size)) {
        fail(env);
        return nullptr;
    }
    // Clause terminator masks matching espeak-ng translate.h and Piper VITS training format.
    constexpr int kIntonationMask = 0x00007000;
    constexpr int kIntonationFullStop = 0x00000000;
    constexpr int kIntonationComma = 0x00001000;
    constexpr int kIntonationQuestion = 0x00002000;
    constexpr int kIntonationExclamation = 0x00003000;
    constexpr int kTypeSentence = 0x00080000;
    constexpr int kTypeEof = 0x00010000;

    std::string out;
    out.reserve(static_cast<size_t>(size) * 2);
    const void* cursor = bytes.data();
    int safety = 0;
    while (cursor != nullptr && *static_cast<const char*>(cursor) != '\0' && safety++ < 4096) {
        int terminator = 0;
        const void* before = cursor;
        const char* clause = espeak_TextToPhonemesWithTerminator(&cursor, espeakCHARS_UTF8,
                                                                 /*phonememode=*/0x02, &terminator);
        if (clause && *clause) {
            out.append(clause);
        }
        const int intonation = terminator & kIntonationMask;
        const int pause = terminator & 0xFF;
        if (intonation == kIntonationExclamation) {
            out.push_back('!');
        } else if (intonation == kIntonationQuestion) {
            out.push_back('?');
        } else if (intonation == kIntonationComma) {
            out.push_back(pause >= 30 ? ';' : ',');
        } else if (intonation == kIntonationFullStop) {
            if ((terminator & kTypeSentence) && !(terminator & kTypeEof)) {
                out.push_back('.');
            } else if (!(terminator & kTypeSentence) && pause >= 30) {
                out.push_back(':');
            }
        }
        if ((terminator & kTypeSentence) != 0 || cursor == nullptr ||
            *static_cast<const char*>(cursor) == '\0') {
            out.push_back('\n');
        } else {
            out.push_back(' ');
        }
        if (cursor == before)
            break;
    }
    return env->NewStringUTF(out.c_str());
}
