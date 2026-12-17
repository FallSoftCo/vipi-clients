#ifndef VIPI_BERGAMOT_C_API_H
#define VIPI_BERGAMOT_C_API_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef uint64_t vipi_bergamot_handle_t;

typedef enum vipi_bergamot_status {
    VIPI_BERGAMOT_OK = 0,
    VIPI_BERGAMOT_ERR_INVALID_ARG = -1,
    VIPI_BERGAMOT_ERR_IO = -2,
    VIPI_BERGAMOT_ERR_CORRUPT = -3,
    VIPI_BERGAMOT_ERR_LIMIT_EXCEEDED = -4,
    VIPI_BERGAMOT_ERR_NOT_FOUND = -5,
    VIPI_BERGAMOT_ERR_INTERNAL = -6,
} vipi_bergamot_status_t;

typedef struct vipi_cld3_result {
    char language[24];   /* Null-terminated BCP-47 tag (e.g. "sw", "hi-Latn", "ru-Latn") */
    float probability;   /* Softmax probability in [0.0, 1.0] */
    float proportion;    /* Share of classified input bytes in [0.0, 1.0] */
    bool is_reliable;    /* CLD3 reliability threshold (>= 0.7, or >= 0.5 for hr/bs) */
} vipi_cld3_result_t;

/* Returns true if Bergamot native CPU inference is supported on this platform/ABI. */
bool vipi_bergamot_is_supported(void);

/* Returns true if runtime CPU feature detection enabled ARMv8.2 SDOT (NEON dotprod). */
bool vipi_bergamot_has_dotprod(void);

/*
 * Creates a Bergamot translation model handle from local decompressed file paths.
 *
 * Parameters:
 *   model_path       - Path to quantized intgemm `.bin` model file (required).
 *   vocab_paths      - Array of `vocab_count` SentencePiece `.spm` paths (1 shared or 2 [src, trg]).
 *   vocab_count      - Number of entries in `vocab_paths` (must be 1 or 2).
 *   shortlist_path   - Optional path to `.s2t.bin` lexical shortlist (may be NULL or empty).
 *   workspace_mb     - Marian workspace budget in MB (<= 0 defaults to 96 MB matching Android).
 *   out_handle       - Receives non-zero opaque handle on success.
 *   error_buf        - Optional UTF-8 error buffer on failure (may be NULL).
 *   error_buf_size   - Capacity of `error_buf` in bytes.
 */
vipi_bergamot_status_t vipi_bergamot_create_model(
    const char* model_path,
    const char* const* vocab_paths,
    size_t vocab_count,
    const char* shortlist_path,
    int32_t workspace_mb,
    vipi_bergamot_handle_t* out_handle,
    char* error_buf,
    size_t error_buf_size);

/*
 * Translates `utf8_len` bytes of UTF-8 text using `handle`.
 * On success, `*out_utf8` receives a heap-allocated NUL-terminated UTF-8 string of length
 * `*out_len`. Caller MUST release `*out_utf8` with `vipi_bergamot_free_string`.
 */
vipi_bergamot_status_t vipi_bergamot_translate(
    vipi_bergamot_handle_t handle,
    const char* utf8_text,
    size_t utf8_len,
    char** out_utf8,
    size_t* out_len,
    char* error_buf,
    size_t error_buf_size);

/* Frees a string allocated by `vipi_bergamot_translate`. Safe with NULL. */
void vipi_bergamot_free_string(char* str);

/* Destroys a model handle created by `vipi_bergamot_create_model`. Safe with 0. */
void vipi_bergamot_destroy_model(vipi_bergamot_handle_t handle);

/*
 * Streaming Zstandard decompression of `src_path` -> `dst_path`, strictly bounded by
 * `max_output_bytes` to prevent zip bombs. Writes atomically via a temporary sibling file
 * and removes temporary output on any error.
 */
vipi_bergamot_status_t vipi_zstd_decompress_file(
    const char* src_path,
    const char* dst_path,
    uint64_t max_output_bytes,
    uint64_t* out_written_bytes,
    char* error_buf,
    size_t error_buf_size);

/*
 * Identifies the top `max_results` probable BCP-47 languages (including `-Latn` tags such
 * as `hi-Latn`, `ru-Latn`, `el-Latn`, `bg-Latn`, `zh-Latn`, `ja-Latn`) for `utf8_text`.
 *
 * Returns the number of entries written (0..max_results), or a negative
 * `vipi_bergamot_status_t` on invalid arguments / internal error.
 */
int32_t vipi_cld3_identify(
    const char* utf8_text,
    size_t utf8_len,
    int32_t max_results,
    vipi_cld3_result_t* out_results);

#ifdef __cplusplus
}
#endif

#endif /* VIPI_BERGAMOT_C_API_H */
