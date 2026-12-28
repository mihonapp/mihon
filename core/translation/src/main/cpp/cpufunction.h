#pragma once

#include "ggml-backend.h"

/** Finds a function of the processor's library, which is only known once the app runs, so it can't be linked to. */
template <typename Function>
Function cpuFunction(const char *name) {
    ggml_backend_dev_t cpu = ggml_backend_dev_by_type(GGML_BACKEND_DEVICE_TYPE_CPU);
    return reinterpret_cast<Function>(
        ggml_backend_reg_get_proc_address(ggml_backend_dev_backend_reg(cpu), name));
}
