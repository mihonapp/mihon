cmake_minimum_required(VERSION 3.31.6)
project(languagemodel LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(BUILD_SHARED_LIBS ON)
set(GGML_NATIVE OFF)
set(GGML_OPENMP OFF)
set(GGML_LLAMAFILE OFF)
if(ANDROID_ABI STREQUAL "arm64-v8a")
    # Instructions that make this several times faster differ by phone, so there's a library for each set of them
    set(GGML_BACKEND_DL ON)
    set(GGML_CPU_ALL_VARIANTS ON)
else()
    # What every 64-bit x86 device with Android has
    set(GGML_SSE42 ON)
    foreach(EXTENSION AVX AVX2 BMI2 FMA F16C)
        set(GGML_${EXTENSION} OFF)
    endforeach()
endif()

include(FetchContent)
FetchContent_Declare(
    llama
    URL https://github.com/ggml-org/llama.cpp/archive/3c13a6e30951f860e91391cc898ed1407daa3c73.tar.gz
    URL_HASH SHA256=616dc6ae233538176c9d4c04040eaf11eb471a2ab2d1b9679763422527bff5f1
    PATCH_COMMAND ${CMAKE_COMMAND} -P ${CMAKE_CURRENT_SOURCE_DIR}/patch-llama.cmake
)
FetchContent_MakeAvailable(llama)

add_library(languagemodel SHARED languagemodel.cpp outputlayer.cpp)
target_link_libraries(languagemodel PRIVATE llama ggml log)
