# Whisper target sources are fetched at configure time by ../CMakeLists.txt.
add_library(whisper INTERFACE)
target_include_directories(whisper INTERFACE ${CMAKE_CURRENT_SOURCE_DIR}/../include)
