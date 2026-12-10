# Upstream GGML source list from whisper.cpp; fetched by CMake in sibling integration.
cmake_minimum_required(VERSION 3.14)
add_library(ggml INTERFACE)
target_include_directories(ggml INTERFACE ${CMAKE_CURRENT_SOURCE_DIR}/../include)
