#include "outputlayer.h"

#include <algorithm>
#include <cstring>
#include <thread>

#include <fcntl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

#include "cpufunction.h"
#include "gguf.h"

namespace {

// Half the size of what's in the model, for about the same translations
constexpr ggml_type WEIGHTS_TYPE = GGML_TYPE_Q4_0;

// The fastest ways to multiply take this many tokens at once
constexpr size_t TOKENS_AT_ONCE = 8;

/** A file that's read as if it's in memory. */
class MappedFile {
public:
    explicit MappedFile(const std::string &path) {
        int file = open(path.c_str(), O_RDONLY | O_CLOEXEC);
        if (file < 0) return;
        struct stat info{};
        if (fstat(file, &info) == 0) {
            size = static_cast<size_t>(info.st_size);
            void *address = mmap(nullptr, size, PROT_READ, MAP_PRIVATE, file, 0);
            if (address != MAP_FAILED) data = static_cast<const uint8_t *>(address);
        }
        close(file);
    }

    ~MappedFile() {
        if (data != nullptr) munmap(const_cast<uint8_t *>(data), size);
    }

    MappedFile(const MappedFile &) = delete;
    MappedFile &operator=(const MappedFile &) = delete;

    const uint8_t *data = nullptr;
    size_t size = 0;
};

/** Reads the weights of [tokens] as [WEIGHTS_TYPE], or nothing if that fails. */
std::vector<uint8_t> readWeights(
        const std::string &path, const std::vector<llama_token> &tokens, int threadCount, int64_t &stateSize) {
    std::unique_ptr<gguf_context, decltype(&gguf_free)> layout(
        gguf_init_from_file(path.c_str(), {/*no_alloc*/ true, /*ctx*/ nullptr}), gguf_free);
    if (!layout) return {};
    int64_t tensor = gguf_find_tensor(layout.get(), "output.weight");
    if (tensor < 0) return {};
    MappedFile file(path);
    if (file.data == nullptr) return {};

    const int64_t *size = gguf_get_tensor_ne(layout.get(), tensor);
    ggml_type type = gguf_get_tensor_type(layout.get(), tensor);
    ggml_to_float_t toFloat = ggml_get_type_traits(type)->to_float;
    ggml_from_float_t fromFloat = ggml_get_type_traits(WEIGHTS_TYPE)->from_float_ref;
    stateSize = size[0];
    size_t offset = gguf_get_data_offset(layout.get()) + gguf_get_tensor_offset(layout.get(), tensor);
    size_t sourceRowSize = ggml_row_size(type, stateSize);
    size_t rowSize = ggml_row_size(WEIGHTS_TYPE, stateSize);
    if (toFloat == nullptr || offset + sourceRowSize * size[1] > file.size) return {};

    std::vector<uint8_t> weights(rowSize * tokens.size());
    auto readPart = [&](size_t start, size_t end) {
        std::vector<float> row(stateSize);
        for (size_t i = start; i < end; i++) {
            toFloat(file.data + offset + sourceRowSize * tokens[i], row.data(), stateSize);
            fromFloat(row.data(), weights.data() + rowSize * i, stateSize);
        }
    };
    std::vector<std::thread> threads;
    for (int i = 0; i < threadCount; i++) {
        threads.emplace_back(readPart, tokens.size() * i / threadCount, tokens.size() * (i + 1) / threadCount);
    }
    for (std::thread &thread : threads) thread.join();
    return weights;
}

/** Returns the kind of memory that the processor multiplies [weights] from the fastest. */
ggml_backend_buffer_type_t findBestMemory(ggml_tensor *weights) {
    ggml_backend_dev_t cpu = ggml_backend_dev_by_type(GGML_BACKEND_DEVICE_TYPE_CPU);
    auto getSpecialMemory = cpuFunction<ggml_backend_dev_get_extra_bufts_t>("ggml_backend_dev_get_extra_bufts");
    if (getSpecialMemory == nullptr) return ggml_backend_cpu_buffer_type();

    ggml_context *context = ggml_init({2 * ggml_tensor_overhead(), nullptr, /*no_alloc*/ true});
    ggml_tensor *state = ggml_new_tensor_1d(context, GGML_TYPE_F32, weights->ne[0]);
    ggml_tensor *scores = ggml_mul_mat(context, weights, state);
    ggml_backend_buffer_type_t best = ggml_backend_cpu_buffer_type();
    for (ggml_backend_buffer_type_t *memory = getSpecialMemory(cpu); *memory != nullptr; memory++) {
        // Whether it's supported depends on where the weights are
        weights->buffer = ggml_backend_buft_alloc_buffer(*memory, 0);
        bool isSupported = ggml_backend_dev_supports_op(cpu, scores);
        ggml_backend_buffer_free(weights->buffer);
        weights->buffer = nullptr;
        if (isSupported) {
            best = *memory;
            break;
        }
    }
    ggml_free(context);
    return best;
}

}

std::unique_ptr<OutputLayer> OutputLayer::load(
        const std::string &path, std::vector<llama_token> tokens, int threadCount, ggml_threadpool *threads) {
    if (tokens.empty()) return nullptr;
    // Scoring a token twice changes nothing
    while (tokens.size() % TOKENS_AT_ONCE != 0) tokens.push_back(tokens.back());

    int64_t stateSize = 0;
    std::vector<uint8_t> data = readWeights(path, tokens, threadCount, stateSize);
    if (data.empty()) return nullptr;

    auto result = std::make_unique<OutputLayer>();
    result->weightsContext.reset(ggml_init({ggml_tensor_overhead(), nullptr, /*no_alloc*/ true}));
    ggml_context *context = result->weightsContext.get();
    result->weights = ggml_new_tensor_2d(context, WEIGHTS_TYPE, stateSize, static_cast<int64_t>(tokens.size()));
    result->weightsBuffer.reset(
        ggml_backend_alloc_ctx_tensors_from_buft(context, findBestMemory(result->weights)));
    if (!result->weightsBuffer) return nullptr;
    ggml_backend_tensor_set(result->weights, data.data(), 0, data.size());

    result->backend.reset(ggml_backend_init_by_type(GGML_BACKEND_DEVICE_TYPE_CPU, nullptr));
    if (!result->backend) return nullptr;
    cpuFunction<ggml_backend_set_n_threads_t>("ggml_backend_set_n_threads")(result->backend.get(), threadCount);
    cpuFunction<decltype(&ggml_backend_cpu_set_threadpool)>("ggml_backend_cpu_set_threadpool")(
        result->backend.get(), threads);
    result->tokens = std::move(tokens);
    return result;
}

const float *OutputLayer::score(const std::vector<const float *> &states) {
    auto count = static_cast<int64_t>(states.size());
    int64_t stateSize = weights->ne[0];
    size_t valuesSize = (stateSize + weights->ne[1]) * count * sizeof(float);
    scoringMemory.resize(std::max(
        scoringMemory.size(), valuesSize + 4 * ggml_tensor_overhead() + ggml_graph_overhead()));

    std::unique_ptr<ggml_context, ContextDeleter> context(
        ggml_init({scoringMemory.size(), scoringMemory.data(), /*no_alloc*/ false}));
    ggml_tensor *input = ggml_new_tensor_2d(context.get(), GGML_TYPE_F32, stateSize, count);
    for (int64_t i = 0; i < count; i++) {
        std::memcpy(static_cast<float *>(input->data) + i * stateSize, states[i], stateSize * sizeof(float));
    }
    ggml_tensor *scores = ggml_mul_mat(context.get(), weights, input);
    ggml_cgraph *graph = ggml_new_graph(context.get());
    ggml_build_forward_expand(graph, scores);
    if (ggml_backend_graph_compute(backend.get(), graph) != GGML_STATUS_SUCCESS) return nullptr;
    return static_cast<const float *>(scores->data);
}
