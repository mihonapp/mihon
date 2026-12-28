#include <algorithm>
#include <fstream>
#include <functional>
#include <memory>
#include <string>
#include <vector>

#include <android/log.h>
#include <dlfcn.h>
#include <jni.h>
#include <sched.h>

#include "ggml-backend.h"
#include "ggml-cpu.h"
#include "llama.h"

#include "cpufunction.h"
#include "outputlayer.h"

namespace {

struct ModelDeleter {
    void operator()(llama_model *model) const { llama_model_free(model); }
};

struct ContextDeleter {
    void operator()(llama_context *context) const { llama_free(context); }
};

struct BatchDeleter {
    void operator()(llama_batch_ext *batch) const { llama_batch_ext_free(batch); }
};

struct ThreadPoolDeleter {
    void operator()(ggml_threadpool *threads) const {
        cpuFunction<decltype(&ggml_threadpool_free)>("ggml_threadpool_free")(threads);
    }
};

/** What a token does to a line. */
enum class TokenUse : char { Unwanted, Continues, Ends };

enum class Writing { NotStarted, Started, Ended };

/** Continues a text of its own, which is one of the context's sequences. */
struct Writer {
    llama_seq_id sequence = 0;
    llama_pos position = 0;
    std::vector<llama_token> unreadTokens;
    int lastReadIndex = -1;
    Writing writing = Writing::Ended;
    std::string lastWritten;
};

struct LanguageModel {
    std::unique_ptr<llama_model, ModelDeleter> model;
    std::unique_ptr<ggml_threadpool, ThreadPoolDeleter> threads;
    std::unique_ptr<llama_context, ContextDeleter> context;
    std::unique_ptr<llama_batch_ext, BatchDeleter> batch;
    std::unique_ptr<OutputLayer> outputLayer;
    cpu_set_t fastCores{};
    std::vector<TokenUse> tokenUses;

    std::vector<Writer> writers;
    // Only read, for writers to continue from
    Writer opening;
    std::string openingText;
};

/** Returns the fastest cores, or none if that's all of them or they can't be told apart. */
cpu_set_t findFastCores(int count) {
    std::vector<int> speeds;
    while (true) {
        std::ifstream file("/sys/devices/system/cpu/cpu" + std::to_string(speeds.size()) + "/cpu_capacity");
        int speed;
        if (!(file >> speed)) break;
        speeds.push_back(speed);
    }
    cpu_set_t fastest;
    CPU_ZERO(&fastest);
    if (static_cast<int>(speeds.size()) <= count) return fastest;

    std::vector<int> fastestFirst = speeds;
    std::sort(fastestFirst.begin(), fastestFirst.end(), std::greater<>());
    for (size_t core = 0; core < speeds.size(); core++) {
        if (speeds[core] >= fastestFirst[count - 1]) CPU_SET(core, &fastest);
    }
    return fastest;
}

/** Keeps the current thread and the ones it starts on the fast cores, as all of them wait for the slowest one. */
class FastCores {
public:
    explicit FastCores(const cpu_set_t &cores) {
        isChanged = CPU_COUNT(&cores) > 0 &&
            sched_getaffinity(0, sizeof(previous), &previous) == 0 &&
            sched_setaffinity(0, sizeof(cores), &cores) == 0;
    }

    ~FastCores() {
        if (isChanged) sched_setaffinity(0, sizeof(previous), &previous);
    }

    FastCores(const FastCores &) = delete;
    FastCores &operator=(const FastCores &) = delete;

private:
    cpu_set_t previous{};
    bool isChanged = false;
};

void logMessage(ggml_log_level level, const char *text, void *) {
    if (level == GGML_LOG_LEVEL_ERROR) __android_log_write(ANDROID_LOG_ERROR, "LanguageModel", text);
}

/** ggml looks for these in a directory, but they stay in the APK, where they can only be opened by name. */
void loadBestCpuVariant() {
    const char *variants[] = {
        "libggml-cpu-android_armv8.0_1.so",
        "libggml-cpu-android_armv8.2_1.so",
        "libggml-cpu-android_armv8.2_2.so",
        "libggml-cpu-android_armv8.6_1.so",
        "libggml-cpu-android_armv9.0_1.so",
        "libggml-cpu-android_armv9.2_1.so",
        "libggml-cpu-android_armv9.2_2.so",
    };
    const char *best = nullptr;
    int bestScore = 0;
    for (const char *variant : variants) {
        void *library = dlopen(variant, RTLD_NOW | RTLD_LOCAL);
        if (library == nullptr) continue;
        // 0 when the processor lacks something the variant uses
        auto getScore = reinterpret_cast<int (*)()>(dlsym(library, "ggml_backend_score"));
        int score = getScore == nullptr ? 0 : getScore();
        if (score > bestScore) {
            best = variant;
            bestScore = score;
        }
        dlclose(library);
    }
    if (best != nullptr) ggml_backend_load(best);
}

std::string textOf(const llama_vocab *vocab, llama_token token) {
    char text[256];
    int length = llama_token_to_piece(vocab, token, text, sizeof(text), 0, false);
    return {text, static_cast<size_t>(std::max(length, 0))};
}

TokenUse useOf(const llama_vocab *vocab, llama_token token) {
    if (llama_vocab_is_eog(vocab, token)) return TokenUse::Ends;
    if (llama_vocab_is_control(vocab, token)) return TokenUse::Unwanted;
    std::string text = textOf(vocab, token);
    size_t end = text.find('\n');
    if (end == 0) return TokenUse::Ends;

    std::string written = text.substr(0, end);
    if (written.empty()) return TokenUse::Unwanted;
    for (char character : written) {
        auto byte = static_cast<unsigned char>(character);
        // From U+3000 on, which is where Chinese, Japanese and Korean are
        bool isForeign = byte >= 0xE3;
        if (byte < ' ' || isForeign) return TokenUse::Unwanted;
    }
    return TokenUse::Continues;
}

std::vector<llama_token> tokensOf(const LanguageModel &self, const std::string &text) {
    // There are never more tokens than bytes
    auto maxCount = static_cast<int>(text.size());
    std::vector<llama_token> tokens(maxCount);
    const llama_vocab *vocab = llama_model_get_vocab(self.model.get());
    int count = llama_tokenize(vocab, text.data(), maxCount, tokens.data(), maxCount, false, true);
    tokens.resize(std::max(count, 0));
    return tokens;
}

/** Has the model read what [writers] haven't yet, all at once. Fails when the context is full. */
bool readUnread(LanguageModel &self, const std::vector<Writer *> &writers) {
    llama_batch_ext *batch = self.batch.get();
    llama_batch_ext_clear(batch);
    for (Writer *writer : writers) {
        for (llama_token token : writer->unreadTokens) {
            int index = llama_batch_ext_add_token(batch, writer->sequence, token);
            if (index < 0) return false;
            llama_batch_ext_set_pos(batch, index, &writer->position);
            llama_batch_ext_set_output_logits(batch, index, false);
            writer->position++;
            writer->lastReadIndex = index;
        }
        // Nothing is written right after the opening, so the last layer doesn't have to run for it
        bool isOpening = writer == &self.opening;
        if (!isOpening) llama_batch_ext_set_output_logits(batch, writer->lastReadIndex, true);
        writer->unreadTokens.clear();
    }
    FastCores onFastCores(self.fastCores);
    return llama_process(self.context.get(), LLAMA_PROCESS_TYPE_DECODE, batch) == 0;
}

/** Returns the likeliest token for the line that [writer] is at, given the [scores] of the output layer's tokens. */
llama_token pickToken(const LanguageModel &self, const Writer &writer, const float *scores) {
    const std::vector<llama_token> &tokens = self.outputLayer->scoredTokens();
    bool canEnd = writer.writing == Writing::Started;
    int likeliest = -1;
    for (int i = 0; i < static_cast<int>(tokens.size()); i++) {
        if (self.tokenUses[tokens[i]] == TokenUse::Ends && !canEnd) continue;
        if (likeliest < 0 || scores[i] > scores[likeliest]) likeliest = i;
    }
    return tokens[likeliest];
}

void write(const LanguageModel &self, Writer &writer, const float *scores) {
    llama_token token = pickToken(self, writer, scores);
    writer.writing = Writing::Started;
    writer.lastWritten = textOf(llama_model_get_vocab(self.model.get()), token);
    size_t end = writer.lastWritten.find('\n');
    if (self.tokenUses[token] == TokenUse::Continues && end == std::string::npos) {
        writer.unreadTokens.push_back(token);
    } else {
        writer.lastWritten.resize(std::min(end, writer.lastWritten.size()));
        writer.writing = Writing::Ended;
    }
}

std::string toString(JNIEnv *env, jbyteArray bytes) {
    std::string text(env->GetArrayLength(bytes), '\0');
    env->GetByteArrayRegion(bytes, 0, static_cast<jsize>(text.size()), reinterpret_cast<jbyte *>(text.data()));
    return text;
}

}

extern "C" JNIEXPORT jlong JNICALL
Java_mihon_core_translation_LanguageModel_load(
        JNIEnv *env, jobject, jbyteArray path, jint contextSize, jint threadCount, jint writerCount) {
    static const bool isReady = [] {
        llama_log_set(logMessage, nullptr);
        if (ggml_backend_dev_count() == 0) loadBestCpuVariant();
        llama_backend_init();
        return ggml_backend_dev_count() > 0;
    }();
    if (!isReady) return 0;

    auto result = std::make_unique<LanguageModel>();
    std::string modelPath = toString(env, path);
    result->model.reset(llama_model_load_from_file(modelPath.c_str(), llama_model_default_params()));
    if (!result->model) return 0;

    const llama_vocab *vocab = llama_model_get_vocab(result->model.get());
    result->tokenUses.resize(llama_vocab_n_tokens(vocab));
    std::vector<llama_token> usedTokens;
    for (llama_token token = 0; token < static_cast<llama_token>(result->tokenUses.size()); token++) {
        result->tokenUses[token] = useOf(vocab, token);
        if (result->tokenUses[token] != TokenUse::Unwanted) usedTokens.push_back(token);
    }

    llama_context_params params = llama_context_default_params();
    params.n_ctx = contextSize;
    params.n_batch = contextSize;
    params.n_seq_max = writerCount + 1;
    params.kv_unified = true;
    params.n_threads = threadCount;
    params.n_threads_batch = threadCount;
    result->context.reset(llama_init_from_model(result->model.get(), params));
    if (!result->context) return 0;
    result->batch.reset(llama_batch_ext_init(result->context.get()));

    result->writers.resize(writerCount);
    for (int i = 0; i < writerCount; i++) result->writers[i].sequence = i;
    result->opening.sequence = writerCount;

    // Without this, threads are started and stopped again for every token
    result->fastCores = findFastCores(threadCount);
    FastCores onFastCores(result->fastCores);
    ggml_threadpool_params threadParams = ggml_threadpool_params_default(threadCount);
    // Threads that are out of work keep their core busy for this long, which only has to last until the next token
    threadParams.poll = 5;
    result->threads.reset(cpuFunction<decltype(&ggml_threadpool_new)>("ggml_threadpool_new")(&threadParams));
    if (!result->threads) return 0;
    llama_attach_threadpool(result->context.get(), result->threads.get(), result->threads.get());

    result->outputLayer = OutputLayer::load(modelPath, std::move(usedTokens), threadCount, result->threads.get());
    if (!result->outputLayer) return 0;

    return reinterpret_cast<jlong>(result.release());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_mihon_core_translation_LanguageModel_readOpening(JNIEnv *env, jobject, jlong handle, jbyteArray text) {
    auto *self = reinterpret_cast<LanguageModel *>(handle);
    for (Writer &writer : self->writers) writer.writing = Writing::Ended;
    std::string openingText = toString(env, text);
    if (openingText == self->openingText) return JNI_TRUE;

    llama_memory_clear(llama_get_memory(self->context.get()), true);
    self->openingText.clear();
    self->opening.position = 0;
    self->opening.unreadTokens = tokensOf(*self, openingText);
    if (!readUnread(*self, {&self->opening})) return JNI_FALSE;
    self->openingText = openingText;
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_mihon_core_translation_LanguageModel_start(
        JNIEnv *env, jobject, jlong handle, jint writerIndex, jbyteArray text) {
    auto *self = reinterpret_cast<LanguageModel *>(handle);
    Writer &writer = self->writers[writerIndex];
    llama_memory_t memory = llama_get_memory(self->context.get());
    llama_memory_seq_rm(memory, writer.sequence, -1, -1);
    llama_memory_seq_cp(memory, self->opening.sequence, writer.sequence, -1, -1);
    writer.position = self->opening.position;
    writer.unreadTokens = tokensOf(*self, toString(env, text));
    writer.writing = Writing::NotStarted;
}

extern "C" JNIEXPORT void JNICALL
Java_mihon_core_translation_LanguageModel_stop(JNIEnv *, jobject, jlong handle, jint writerIndex) {
    reinterpret_cast<LanguageModel *>(handle)->writers[writerIndex].writing = Writing::Ended;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_mihon_core_translation_LanguageModel_write(JNIEnv *, jobject, jlong handle) {
    auto *self = reinterpret_cast<LanguageModel *>(handle);
    std::vector<Writer *> writers;
    for (Writer &writer : self->writers) {
        if (writer.writing != Writing::Ended) writers.push_back(&writer);
    }
    if (writers.empty()) return JNI_TRUE;
    if (!readUnread(*self, writers)) return JNI_FALSE;

    std::vector<const float *> states;
    for (Writer *writer : writers) {
        states.push_back(llama_get_logits_ith(self->context.get(), writer->lastReadIndex));
    }
    FastCores onFastCores(self->fastCores);
    const float *scores = self->outputLayer->score(states);
    if (scores == nullptr) return JNI_FALSE;
    size_t scoreCount = self->outputLayer->scoredTokens().size();
    for (size_t i = 0; i < writers.size(); i++) write(*self, *writers[i], scores + i * scoreCount);
    return JNI_TRUE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_mihon_core_translation_LanguageModel_isWriting(JNIEnv *, jobject, jlong handle, jint writerIndex) {
    return reinterpret_cast<LanguageModel *>(handle)->writers[writerIndex].writing != Writing::Ended;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_mihon_core_translation_LanguageModel_lastWritten(JNIEnv *env, jobject, jlong handle, jint writerIndex) {
    const std::string &text = reinterpret_cast<LanguageModel *>(handle)->writers[writerIndex].lastWritten;
    auto length = static_cast<jsize>(text.size());
    jbyteArray result = env->NewByteArray(length);
    env->SetByteArrayRegion(result, 0, length, reinterpret_cast<const jbyte *>(text.data()));
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_mihon_core_translation_LanguageModel_free(JNIEnv *, jobject, jlong handle) {
    delete reinterpret_cast<LanguageModel *>(handle);
}
