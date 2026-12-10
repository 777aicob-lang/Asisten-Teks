cmake_minimum_required(VERSION 3.22)
project(asisten_whisper LANGUAGES C CXX)
include(FetchContent)

set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_IS_DEV OFF CACHE BOOL "" FORCE)
set(WHISPER_ALL_WARNINGS OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_ALL_WARNINGS OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_CPU_REPACK OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_CUDA OFF CACHE BOOL "" FORCE)
set(GGML_METAL OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)

# CMake's URL hash form pins the exact upstream source archive.
FetchContent_Declare(whispercpp
    URL https://github.com/ggml-org/whisper.cpp/archive/refs/tags/v1.7.6.zip
    URL_HASH SHA256=8ccf735f0447b8bd76482155a1da52d4a0d583b9e8fca8e9e48f83bcd3b6634c
)
FetchContent_MakeAvailable(whispercpp)

add_library(asisten_whisper SHARED jni.cpp)
find_library(log-lib log)
find_library(android-lib android)
target_include_directories(asisten_whisper PRIVATE ${whispercpp_SOURCE_DIR}/include ${whispercpp_SOURCE_DIR}/ggml/include)
target_link_libraries(asisten_whisper PRIVATE whisper ${log-lib} ${android-lib})
