# SONARA's on-device speech-to-text for auto lyrics: whisper.cpp (MIT) plus a small JNI bridge.
# The whisper.cpp source is fetched by scripts/get-whisper.sh into third_party/ (not committed).
cmake_minimum_required(VERSION 3.22)
project(sonara_whisper C CXX)

set(WHISPER_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/whisper.cpp")
if (NOT EXISTS "${WHISPER_DIR}/CMakeLists.txt")
    message(FATAL_ERROR "whisper.cpp source missing. Run scripts/get-whisper.sh first.")
endif()

set(CMAKE_CXX_STANDARD 17)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)

# x86 phones and emulators: stay on instructions every x86-64 CPU has, so it never crashes on an
# older processor. (Real phones are almost all ARM, which always has NEON.)
if (ANDROID_ABI STREQUAL "x86_64" OR ANDROID_ABI STREQUAL "x86")
    foreach(opt GGML_AVX GGML_AVX2 GGML_AVX_VNNI GGML_FMA GGML_F16C GGML_BMI2 GGML_AVX512 GGML_AMX_TILE GGML_AMX_INT8 GGML_AMX_BF16)
        set(${opt} OFF CACHE BOOL "" FORCE)
    endforeach()
endif()

add_subdirectory("${WHISPER_DIR}" whisper EXCLUDE_FROM_ALL)

add_library(sonara_whisper SHARED sonara_whisper.cpp)
target_link_libraries(sonara_whisper PRIVATE whisper log)
target_compile_options(sonara_whisper PRIVATE -O3)
