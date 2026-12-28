# Changes llama.cpp's code for the language model
function(replace_once FILE OLD NEW)
    file(READ ${FILE} CODE)
    string(FIND "${CODE}" "${NEW}" POSITION)
    if(NOT POSITION EQUAL -1)
        return()
    endif()
    string(FIND "${CODE}" "${OLD}" POSITION)
    if(POSITION EQUAL -1)
        message(FATAL_ERROR "Unable to find the code to change in ${FILE}")
    endif()
    string(REPLACE "${OLD}" "${NEW}" CODE "${CODE}")
    file(WRITE ${FILE} "${CODE}")
endfunction()

# The model returns the state it scores tokens from instead of the scores, as OutputLayer scores fewer tokens
replace_once(
    src/models/plamo3.cpp
    "{n_embd, n_vocab}, TENSOR_NOT_REQUIRED);
    if (output == NULL) {
        output = create_tensor(tn(LLM_TENSOR_TOKEN_EMBD, \"weight\"), {n_embd, n_vocab}, TENSOR_DUPLICATED);
    }
"
    "{n_embd, n_vocab}, TENSOR_SKIP);
"
)
# Padded as there has to be a value for each token
replace_once(
    src/models/plamo3.cpp
    "cur = build_lora_mm(model.output, cur);
"
    "cur = ggml_pad(ctx0, cur, model.vocab.n_tokens() - cur->ne[0], 0, 0, 0);
"
)

# Loading takes less time and memory without a separate allocation for each of about a million rows
replace_once(
    src/llama-vocab.cpp
    "std::vector<std::vector<int32_t>> table_;"
    "std::vector<std::array<int32_t, 4>> table_;"
)
replace_once(
    src/llama-vocab.cpp
    "table_.resize(num_pieces, std::vector<int32_t>(4, 0));"
    "table_.resize(num_pieces);"
)

# Texts written at the same time only share the work of fetching the model from memory if each part of it still is in the
# core's own cache when it's multiplied with the next text
replace_once(
    ggml/src/ggml-cpu/repack.cpp
    "        int64_t chunk_size0 = (nr0 + nth_scaled - 1) / nth_scaled;
        int64_t nchunk0     = (nr0 + chunk_size0 - 1) / chunk_size0;
"
    "        int64_t chunk_size0 = MIN((nr0 + nth_scaled - 1) / nth_scaled, MAX(64 * 1024 / (int64_t) nb01, NB_COLS));
        int64_t nchunk0     = (nr0 + chunk_size0 - 1) / chunk_size0;
"
)
