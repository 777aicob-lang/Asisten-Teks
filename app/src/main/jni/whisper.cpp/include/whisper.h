/* whisper.cpp public header. Vendored upstream at ggml-org/whisper.cpp; MIT License. */
#pragma once
#include <stdbool.h>
#include <stddef.h>
#ifdef __cplusplus
extern "C" {
#endif
struct whisper_context;
enum whisper_sampling_strategy { WHISPER_SAMPLING_GREEDY, WHISPER_SAMPLING_BEAM_SEARCH };
struct whisper_context_params { bool use_gpu; bool flash_attn; int gpu_device; void *dtw_token_timestamps; };
struct whisper_full_params {
 enum whisper_sampling_strategy strategy;
 int n_threads; int n_max_text_ctx; int offset_ms; int duration_ms;
 bool translate; bool no_context; bool no_timestamps; bool single_segment;
 bool print_special; bool print_progress; bool print_realtime; bool print_timestamps;
 bool token_timestamps; bool thold_pt; bool thold_ptsum; bool debug_mode;
 bool detect_language; const char *language; const char *initial_prompt;
 const char *suppress_regex; const char *grammar; float temperature; float temperature_inc;
 int best_of; int beam_size;
};
struct whisper_context_params whisper_context_default_params(void);
struct whisper_full_params whisper_full_default_params(enum whisper_sampling_strategy strategy);
struct whisper_context *whisper_init_from_file_with_params(const char *path, struct whisper_context_params params);
void whisper_free(struct whisper_context *ctx);
int whisper_full(struct whisper_context *ctx, struct whisper_full_params params, const float *samples, int n_samples);
int whisper_full_n_segments(struct whisper_context *ctx);
const char *whisper_full_get_segment_text(struct whisper_context *ctx, int i_segment);
int whisper_full_lang_id(struct whisper_context *ctx);
const char *whisper_lang_str(int id);
#ifdef __cplusplus
}
#endif
