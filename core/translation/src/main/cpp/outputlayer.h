#pragma once

#include <cstdint>
#include <memory>
#include <string>
#include <vector>

#include "ggml-backend.h"
#include "ggml-cpu.h"
#include "llama.h"

/**
 * Scores how likely tokens are to come next. This is a third of the work of writing a token when it's done for all of
 * them, as the model does, while only half are ever used in English.
 */
class OutputLayer {
public:
    /** Reads the scoring of [tokens] from the model at [path]. Returns null if that fails. */
    static std::unique_ptr<OutputLayer> load(
        const std::string &path, std::vector<llama_token> tokens, int threadCount, ggml_threadpool *threads);

    /** Returns the scores for each of [states], one after the other in the order of [scoredTokens]. */
    const float *score(const std::vector<const float *> &states);

    const std::vector<llama_token> &scoredTokens() const { return tokens; }

private:
    struct ContextDeleter {
        void operator()(ggml_context *context) const { ggml_free(context); }
    };

    struct BufferDeleter {
        void operator()(ggml_backend_buffer *buffer) const { ggml_backend_buffer_free(buffer); }
    };

    struct BackendDeleter {
        void operator()(ggml_backend *backend) const { ggml_backend_free(backend); }
    };

    std::vector<llama_token> tokens;
    std::unique_ptr<ggml_context, ContextDeleter> weightsContext;
    std::unique_ptr<ggml_backend_buffer, BufferDeleter> weightsBuffer;
    ggml_tensor *weights = nullptr;
    std::unique_ptr<ggml_backend, BackendDeleter> backend;
    std::vector<uint8_t> scoringMemory;
};
