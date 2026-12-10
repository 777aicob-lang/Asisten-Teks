add_library(ggml-cpu ggml-cpu/ggml-cpu.c ggml-cpu/ggml-cpu.cpp ggml-cpu/repack.cpp ggml-cpu/hbm.cpp ggml-cpu/quants.c ggml-cpu/traits.cpp ggml-cpu/amx/amx.cpp ggml-cpu/amx/mmq.cpp ggml-cpu/tiled/tiled.cpp ggml-cpu/tiled/tiled-kernel.cpp ggml-cpu/binary-ops.cpp ggml-cpu/unary-ops.cpp ggml-cpu/vec.cpp ggml-cpu/ops.cpp)
target_include_directories(ggml-cpu PUBLIC . ggml-cpu ../include)
target_compile_features(ggml-cpu PRIVATE c_std_11 cxx_std_17)
target_link_libraries(ggml-cpu PUBLIC ggml)
