# Upstream whisper.cpp library source target: ggml-org/whisper.cpp (MIT).
add_library(whisper whisper.cpp)
target_include_directories(whisper PUBLIC . ../include)
target_compile_features(whisper PUBLIC cxx_std_11)
target_link_libraries(whisper PUBLIC ggml)
