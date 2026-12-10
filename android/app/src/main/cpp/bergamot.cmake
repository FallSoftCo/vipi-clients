# Native Mozilla Bergamot (Marian + Ruy/IntGEMM + SentencePiece) build wiring for Android.
# Keeps android/vendor/bergamot/ completely unmodified upstream source while building
# libvipi_bergamot.so for all 4 Android ABIs (full engine on arm64-v8a and x86_64,
# lightweight unsupported stub on 32-bit armeabi-v7a and x86 so zero Play devices drop).

set(CMAKE_POLICY_VERSION_MINIMUM 3.5)

set(BERGAMOT_ROOT "${VIPI_VENDOR}/bergamot")
set(BERGAMOT_MARIAN "${BERGAMOT_ROOT}/marian-fork")
set(BERGAMOT_3P "${BERGAMOT_MARIAN}/src/3rd_party")

if(ANDROID_ABI STREQUAL "arm64-v8a" OR ANDROID_ABI STREQUAL "x86_64")
    set(VIPI_BERGAMOT_FULL ON)
else()
    set(VIPI_BERGAMOT_FULL OFF)
endif()

if(NOT VIPI_BERGAMOT_FULL)
    add_library(vipi_bergamot SHARED bergamot_jni.cpp)
    target_compile_options(vipi_bergamot PRIVATE -fvisibility=hidden)
    target_link_options(vipi_bergamot PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,--gc-sections" "-Wl,--exclude-libs,ALL")
    return()
endif()

set(BERGAMOT_GEN "${CMAKE_CURRENT_BINARY_DIR}/bergamot_gen")
file(MAKE_DIRECTORY "${BERGAMOT_GEN}/common" "${BERGAMOT_GEN}/translator")

# Generate version & build-info files in the build directory (never dirties vendor tree).
set(PROJECT_VERSION_STRING_FULL "v1.9.56+69c16b73")
set(PROJECT_VERSION_STRING "v1.9.56")
set(PROJECT_VERSION_MAJOR 1)
set(PROJECT_VERSION_MINOR 9)
set(PROJECT_VERSION_PATCH 56)
configure_file(
    "${BERGAMOT_MARIAN}/src/common/project_version.h.in"
    "${BERGAMOT_GEN}/common/project_version.h"
    @ONLY
)
file(WRITE "${BERGAMOT_GEN}/common/git_revision.h"
    "#define GIT_REVISION \"69c16b73 vendored\"\n"
)
set(PROJECT_CMAKE_CACHE "\"ANDROID_ABI=${ANDROID_ABI}\"")
set(PROJECT_CMAKE_CACHE_ADVANCED "\"\"")
configure_file(
    "${BERGAMOT_MARIAN}/src/common/build_info.cpp.in"
    "${BERGAMOT_GEN}/common/build_info.cpp"
    @ONLY
)

set(PROJECT_VERSION_STRING_FULL "v0.6.0+69c16b73")
configure_file(
    "${BERGAMOT_ROOT}/src/translator/project_version.h.in"
    "${BERGAMOT_GEN}/translator/project_version.h"
    @ONLY
)

find_package(Threads REQUIRED)

# ---------------------------------------------------------------------------
# 1. Google Ruy + pytorch/cpuinfo (ARM64 int8+SGEMM, x86_64 float32 SGEMM)
# ---------------------------------------------------------------------------
set(RUY_MINIMAL_BUILD ON CACHE BOOL "" FORCE)
set(RUY_PROFILER OFF CACHE BOOL "" FORCE)
set(CPUINFO_BUILD_MOCK_TESTS OFF CACHE BOOL "" FORCE)
set(CPUINFO_BUILD_BENCHMARKS OFF CACHE BOOL "" FORCE)
set(CPUINFO_BUILD_PKG_CONFIG OFF CACHE BOOL "" FORCE)
set(CPUINFO_BUILD_UNIT_TESTS OFF CACHE BOOL "" FORCE)
set(CPUINFO_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(CPUINFO_LIBRARY_TYPE "static" CACHE STRING "" FORCE)

add_subdirectory(
    "${BERGAMOT_3P}/ruy/third_party/cpuinfo"
    "${CMAKE_CURRENT_BINARY_DIR}/bergamot_cpuinfo"
    EXCLUDE_FROM_ALL
)
add_subdirectory(
    "${BERGAMOT_3P}/ruy"
    "${CMAKE_CURRENT_BINARY_DIR}/bergamot_ruy"
    EXCLUDE_FROM_ALL
)

# ---------------------------------------------------------------------------
# 2. intgemm (x86_64 int8shiftAlphaAll quantized GEMM)
# ---------------------------------------------------------------------------
if(ANDROID_ABI STREQUAL "x86_64")
    set(INTGEMM_DONT_BUILD_TESTS ON CACHE BOOL "" FORCE)
    set(USE_OPENMP OFF CACHE BOOL "" FORCE)
    set(INTGEMM_CPUID_ENVIRONMENT OFF CACHE BOOL "" FORCE)
    add_subdirectory(
        "${BERGAMOT_3P}/intgemm"
        "${CMAKE_CURRENT_BINARY_DIR}/bergamot_intgemm"
        EXCLUDE_FROM_ALL
    )
    target_compile_options(intgemm PRIVATE -Wno-error -fvisibility=hidden -ffunction-sections -fdata-sections)
endif()

# ---------------------------------------------------------------------------
# 3. SentencePiece (static, builtin protobuf-lite, library only)
# ---------------------------------------------------------------------------
set(SPM_ENABLE_SHARED OFF CACHE BOOL "" FORCE)
set(SPM_BUILD_LIBRARY_ONLY ON CACHE BOOL "" FORCE)
set(SPM_ENABLE_TCMALLOC OFF CACHE BOOL "" FORCE)
set(SPM_USE_BUILTIN_PROTOBUF ON CACHE BOOL "" FORCE)
set(SPM_BUILD_TEST OFF CACHE BOOL "" FORCE)
add_subdirectory(
    "${BERGAMOT_3P}/sentencepiece"
    "${CMAKE_CURRENT_BINARY_DIR}/bergamot_sentencepiece"
    EXCLUDE_FROM_ALL
)
target_compile_options(sentencepiece-static PRIVATE
    -Wno-tautological-compare
    -Wno-unused
    -Wno-range-loop-construct
    -Wno-deprecated-declarations
    -fvisibility=hidden
    -ffunction-sections
    -fdata-sections
)

# ---------------------------------------------------------------------------
# 4. yaml-cpp & pathie-cpp (static helpers bundled inside marian-fork)
# ---------------------------------------------------------------------------
file(GLOB VIPI_YAML_CPP_SOURCES
    "${BERGAMOT_3P}/yaml-cpp/*.cpp"
    "${BERGAMOT_3P}/yaml-cpp/contrib/*.cpp"
)
add_library(vipi_bergamot_yaml STATIC ${VIPI_YAML_CPP_SOURCES})
target_include_directories(vipi_bergamot_yaml PUBLIC
    "${BERGAMOT_3P}"
    "${BERGAMOT_3P}/yaml-cpp"
)
target_compile_options(vipi_bergamot_yaml PRIVATE
    -O3 -fPIC -fvisibility=hidden -ffunction-sections -fdata-sections
    -Wno-unused-value -Wno-deprecated-declarations
)

file(GLOB VIPI_PATHIE_SOURCES "${BERGAMOT_3P}/pathie-cpp/src/*.cpp")
add_library(vipi_bergamot_pathie STATIC ${VIPI_PATHIE_SOURCES})
target_include_directories(vipi_bergamot_pathie PUBLIC
    "${BERGAMOT_3P}"
    "${BERGAMOT_3P}/pathie-cpp"
    "${BERGAMOT_3P}/pathie-cpp/include"
)
target_compile_options(vipi_bergamot_pathie PRIVATE
    -O3 -fPIC -fvisibility=hidden -ffunction-sections -fdata-sections
    -Wno-unused-value -Wno-deprecated-declarations
)

# ---------------------------------------------------------------------------
# 5. Zero-PCRE2 sentence splitter implementing ug::ssplit interface
# ---------------------------------------------------------------------------
add_library(vipi_bergamot_ssplit STATIC bergamot_ssplit.cpp)
target_include_directories(vipi_bergamot_ssplit PUBLIC
    "${BERGAMOT_ROOT}/3rd_party/ssplit-cpp/src/ssplit"
)
target_compile_options(vipi_bergamot_ssplit PRIVATE
    -O3 -fPIC -fvisibility=hidden -ffunction-sections -fdata-sections
)

# ---------------------------------------------------------------------------
# 6. Marian CPU inference library (WASM_COMPATIBLE_SOURCE strips training/faiss/zlib)
# ---------------------------------------------------------------------------
set(VIPI_MARIAN_SOURCES
    common/aliases.cpp
    common/fastopt.cpp
    common/version.cpp
    common/utils.cpp
    common/logging.cpp
    common/cli_helper.cpp
    common/cli_wrapper.cpp
    common/config.cpp
    common/config_parser.cpp
    common/config_validator.cpp
    common/options.cpp
    common/binary.cpp
    common/io.cpp
    common/filesystem.cpp
    common/file_stream.cpp
    common/file_utils.cpp
    common/signal_handling.cpp
    common/types.cpp
    data/alignment.cpp
    data/vocab.cpp
    data/default_vocab.cpp
    data/sentencepiece_vocab.cpp
    data/factored_vocab.cpp
    data/corpus_base.cpp
    data/corpus.cpp
    data/corpus_nbest.cpp
    data/text_input.cpp
    data/shortlist.cpp
    3rd_party/cnpy/cnpy.cpp
    3rd_party/onnx/protobuf/onnx-ml.pb-wrapper.cpp
    3rd_party/phf/phf.cc
    tensors/backend.cpp
    tensors/rand.cpp
    tensors/tensor.cpp
    tensors/cpu/device.cpp
    tensors/cpu/prod.cpp
    tensors/cpu/topk.cpp
    tensors/cpu/tensor_operators.cpp
    tensors/cpu/integer_common.cpp
    tensors/cpu/wasm_intgemm_fallback.cpp
    graph/expression_graph.cpp
    graph/expression_operators.cpp
    graph/node.cpp
    graph/node_operators.cpp
    graph/node_initializers.cpp
    onnx/expression_graph_onnx_exporter.cpp
    onnx/expression_graph_onnx_serialization.cpp
    layers/convolution.cpp
    layers/generic.cpp
    layers/loss.cpp
    layers/weight.cpp
    rnn/cells.cpp
    rnn/attention.cpp
    optimizers/clippers.cpp
    optimizers/optimizers.cpp
    models/model_factory.cpp
    models/encoder_decoder.cpp
    models/transformer_stub.cpp
    rescorer/score_collector.cpp
    embedder/vector_collector.cpp
    translator/beam_search.cpp
    translator/history.cpp
    translator/output_collector.cpp
    translator/output_printer.cpp
    translator/nth_element.cpp
    translator/helpers.cpp
    translator/scorers.cpp
)
list(TRANSFORM VIPI_MARIAN_SOURCES PREPEND "${BERGAMOT_MARIAN}/src/")

add_library(vipi_bergamot_marian STATIC
    ${VIPI_MARIAN_SOURCES}
    "${BERGAMOT_GEN}/common/build_info.cpp"
)

target_include_directories(vipi_bergamot_marian PUBLIC
    "${BERGAMOT_GEN}"
    "${BERGAMOT_MARIAN}/src"
    "${BERGAMOT_3P}"
    "${BERGAMOT_3P}/CLI"
    "${BERGAMOT_3P}/pathie-cpp/include"
    "${BERGAMOT_3P}/sentencepiece"
    "${BERGAMOT_3P}/sentencepiece/third_party/protobuf-lite"
    "${BERGAMOT_3P}/ruy"
)

target_compile_definitions(vipi_bergamot_marian PUBLIC
    COMPILE_CPU=1
    WASM_COMPATIBLE_SOURCE=1
    USE_SENTENCEPIECE=1
    _USE_INTERNAL_STRING_VIEW=1
    USE_PTHREADS=1
    USE_RUY_SGEMM=1
)

target_compile_options(vipi_bergamot_marian PRIVATE
    -O3
    -funroll-loops
    -fPIC
    -fvisibility=hidden
    -ffunction-sections
    -fdata-sections
    -Wno-unused-result
    -Wno-deprecated
    -Wno-deprecated-declarations
    -Wno-pragmas
    -Wno-unused-parameter
    -Wno-unused-function
    -Wno-unused-value
    -Wno-unused-private-field
    -Wno-unknown-pragmas
    -Wno-sign-compare
    -Wno-missing-field-initializers
    -Wno-comment
)

if(ANDROID_ABI STREQUAL "arm64-v8a")
    target_compile_definitions(vipi_bergamot_marian PUBLIC ARM FMA SSE)
    target_compile_options(vipi_bergamot_marian PRIVATE
        -flax-vector-conversions
        -fno-strict-aliasing
    )
    target_link_libraries(vipi_bergamot_marian PUBLIC
        ruy
        vipi_bergamot_yaml
        vipi_bergamot_pathie
        sentencepiece-static
        Threads::Threads
        ${CMAKE_DL_LIBS}
    )
elseif(ANDROID_ABI STREQUAL "x86_64")
    target_compile_definitions(vipi_bergamot_marian PUBLIC USE_INTGEMM=1 USE_SSE2=1)
    target_include_directories(vipi_bergamot_marian PUBLIC
        "${BERGAMOT_3P}/intgemm"
        "${CMAKE_CURRENT_BINARY_DIR}/bergamot_intgemm"
    )
    target_compile_options(vipi_bergamot_marian PRIVATE -msse4.2)
    target_link_libraries(vipi_bergamot_marian PUBLIC
        intgemm
        ruy
        vipi_bergamot_yaml
        vipi_bergamot_pathie
        sentencepiece-static
        Threads::Threads
        ${CMAKE_DL_LIBS}
    )
endif()

# ---------------------------------------------------------------------------
# 7. Bergamot Translator C++ API (BlockingService + TranslationModel)
# ---------------------------------------------------------------------------
set(VIPI_BERGAMOT_TRANSLATOR_SOURCES
    byte_array_util.cpp
    text_processor.cpp
    translation_model.cpp
    request.cpp
    batching_pool.cpp
    aggregate_batching_pool.cpp
    response_builder.cpp
    quality_estimator.cpp
    batch.cpp
    annotation.cpp
    service.cpp
    parser.cpp
    response.cpp
    html.cpp
    xh_scanner.cpp
)
list(TRANSFORM VIPI_BERGAMOT_TRANSLATOR_SOURCES PREPEND "${BERGAMOT_ROOT}/src/translator/")

add_library(vipi_bergamot_translator STATIC ${VIPI_BERGAMOT_TRANSLATOR_SOURCES})
target_include_directories(vipi_bergamot_translator PUBLIC
    "${BERGAMOT_ROOT}"
    "${BERGAMOT_ROOT}/src"
    "${BERGAMOT_GEN}"
)
target_compile_options(vipi_bergamot_translator PRIVATE
    -O3
    -fPIC
    -fvisibility=hidden
    -ffunction-sections
    -fdata-sections
    -Wno-unused-parameter
    -Wno-unused-value
    -Wno-sign-compare
    -Wno-deprecated-declarations
    -Wno-comment
)
if(ANDROID_ABI STREQUAL "arm64-v8a")
    target_compile_options(vipi_bergamot_translator PRIVATE
        -flax-vector-conversions
        -fno-strict-aliasing
    )
elseif(ANDROID_ABI STREQUAL "x86_64")
    target_compile_options(vipi_bergamot_translator PRIVATE -msse4.2)
endif()
target_link_libraries(vipi_bergamot_translator PUBLIC
    vipi_bergamot_marian
    vipi_bergamot_ssplit
)

# ---------------------------------------------------------------------------
# 8. Final JNI shared library: libvipi_bergamot.so (16 KB page-size aligned)
# ---------------------------------------------------------------------------
add_library(vipi_bergamot SHARED bergamot_jni.cpp)
target_compile_definitions(vipi_bergamot PRIVATE VIPI_BERGAMOT_ENABLED=1)
target_compile_options(vipi_bergamot PRIVATE
    -O3
    -fvisibility=hidden
    -ffunction-sections
    -fdata-sections
    -Wno-unused-value
    -Wno-deprecated-declarations
)
if(ANDROID_ABI STREQUAL "arm64-v8a")
    target_compile_options(vipi_bergamot PRIVATE
        -flax-vector-conversions
        -fno-strict-aliasing
    )
endif()
target_link_libraries(vipi_bergamot PRIVATE vipi_bergamot_translator android log)
target_link_options(vipi_bergamot PRIVATE
    "-Wl,-z,max-page-size=16384"
    "-Wl,--gc-sections"
    "-Wl,--exclude-libs,ALL"
)
