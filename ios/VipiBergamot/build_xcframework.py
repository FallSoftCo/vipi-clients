#!/usr/bin/env python3
"""Reproducible macOS build script for VipiBergamot.xcframework (ios-arm64 + ios-arm64-simulator).

Builds Mozilla Bergamot (Marian + Ruy + cpuinfo + SentencePiece/protobuf-lite + yaml-cpp +
pathie-cpp + zero-PCRE2 ssplit) + BSD-3-Clause zstddeclib + Apache-2.0 Google CLD3 into a
symbol-isolated static XCFramework where ONLY `_vipi_*` C ABI symbols are externally visible.

Requires only Xcode Command Line Tools (`xcrun`, `clang`, `clang++`, `ld`, `libtool`, `nm`,
`xcodebuild`) and Python 3.9+.
"""

from __future__ import annotations

import argparse
from concurrent.futures import ThreadPoolExecutor, as_completed
import os
from pathlib import Path
import plistlib
import shutil
import subprocess
import time
from typing import Iterable


REPO_DIR = Path(__file__).resolve().parent

CPUINFO_SOURCES = [
    "src/init.c",
    "src/api.c",
    "src/cache.c",
    "src/arm/uarch.c",
    "src/arm/cache.c",
    "src/arm/mach/init.c",
    "src/mach/topology.c",
]

RUY_SOURCES = [
    "ruy/allocator.cc",
    "ruy/apply_multiplier.cc",
    "ruy/block_map.cc",
    "ruy/blocking_counter.cc",
    "ruy/context.cc",
    "ruy/context_get_ctx.cc",
    "ruy/cpuinfo.cc",
    "ruy/ctx.cc",
    "ruy/denormal.cc",
    "ruy/frontend.cc",
    "ruy/have_built_path_for_avx.cc",
    "ruy/have_built_path_for_avx2_fma.cc",
    "ruy/have_built_path_for_avx512.cc",
    "ruy/kernel_arm32.cc",
    "ruy/kernel_arm64.cc",
    "ruy/kernel_avx.cc",
    "ruy/kernel_avx2_fma.cc",
    "ruy/kernel_avx512.cc",
    "ruy/pack_arm.cc",
    "ruy/pack_avx.cc",
    "ruy/pack_avx2_fma.cc",
    "ruy/pack_avx512.cc",
    "ruy/prepacked_cache.cc",
    "ruy/prepare_packed_matrices.cc",
    "ruy/system_aligned_alloc.cc",
    "ruy/thread_pool.cc",
    "ruy/trmul.cc",
    "ruy/tune.cc",
    "ruy/wait.cc",
    "ruy/profiler/instrumentation.cc",
]

PROTOBUF_LITE_SOURCES = [
    "third_party/protobuf-lite/arena.cc",
    "third_party/protobuf-lite/arenastring.cc",
    "third_party/protobuf-lite/bytestream.cc",
    "third_party/protobuf-lite/coded_stream.cc",
    "third_party/protobuf-lite/common.cc",
    "third_party/protobuf-lite/extension_set.cc",
    "third_party/protobuf-lite/generated_message_table_driven_lite.cc",
    "third_party/protobuf-lite/generated_message_util.cc",
    "third_party/protobuf-lite/implicit_weak_message.cc",
    "third_party/protobuf-lite/int128.cc",
    "third_party/protobuf-lite/io_win32.cc",
    "third_party/protobuf-lite/message_lite.cc",
    "third_party/protobuf-lite/repeated_field.cc",
    "third_party/protobuf-lite/status.cc",
    "third_party/protobuf-lite/statusor.cc",
    "third_party/protobuf-lite/stringpiece.cc",
    "third_party/protobuf-lite/stringprintf.cc",
    "third_party/protobuf-lite/structurally_valid.cc",
    "third_party/protobuf-lite/strutil.cc",
    "third_party/protobuf-lite/time.cc",
    "third_party/protobuf-lite/wire_format_lite.cc",
    "third_party/protobuf-lite/zero_copy_stream.cc",
    "third_party/protobuf-lite/zero_copy_stream_impl_lite.cc",
]

SENTENCEPIECE_SOURCES = [
    "src/builtin_pb/sentencepiece.pb.cc",
    "src/builtin_pb/sentencepiece_model.pb.cc",
    "src/bpe_model.cc",
    "src/char_model.cc",
    "src/error.cc",
    "src/filesystem.cc",
    "src/init.cc",
    "src/model_factory.cc",
    "src/model_interface.cc",
    "src/normalizer.cc",
    "src/case_encoder.cc",
    "src/sentencepiece_processor.cc",
    "src/unigram_model.cc",
    "src/util.cc",
    "src/word_model.cc",
    "third_party/absl/strings/string_view.cc",
    "third_party/absl/flags/flag.cc",
]

MARIAN_SOURCES = [
    "common/aliases.cpp",
    "common/fastopt.cpp",
    "common/version.cpp",
    "common/utils.cpp",
    "common/logging.cpp",
    "common/cli_helper.cpp",
    "common/cli_wrapper.cpp",
    "common/config.cpp",
    "common/config_parser.cpp",
    "common/config_validator.cpp",
    "common/options.cpp",
    "common/binary.cpp",
    "common/io.cpp",
    "common/filesystem.cpp",
    "common/file_stream.cpp",
    "common/file_utils.cpp",
    "common/signal_handling.cpp",
    "common/types.cpp",
    "data/alignment.cpp",
    "data/vocab.cpp",
    "data/default_vocab.cpp",
    "data/sentencepiece_vocab.cpp",
    "data/factored_vocab.cpp",
    "data/corpus_base.cpp",
    "data/corpus.cpp",
    "data/corpus_nbest.cpp",
    "data/text_input.cpp",
    "data/shortlist.cpp",
    "3rd_party/cnpy/cnpy.cpp",
    "3rd_party/onnx/protobuf/onnx-ml.pb-wrapper.cpp",
    "3rd_party/phf/phf.cc",
    "tensors/backend.cpp",
    "tensors/rand.cpp",
    "tensors/tensor.cpp",
    "tensors/cpu/device.cpp",
    "tensors/cpu/prod.cpp",
    "tensors/cpu/topk.cpp",
    "tensors/cpu/tensor_operators.cpp",
    "tensors/cpu/integer_common.cpp",
    "tensors/cpu/wasm_intgemm_fallback.cpp",
    "graph/expression_graph.cpp",
    "graph/expression_operators.cpp",
    "graph/node.cpp",
    "graph/node_operators.cpp",
    "graph/node_initializers.cpp",
    "onnx/expression_graph_onnx_exporter.cpp",
    "onnx/expression_graph_onnx_serialization.cpp",
    "layers/convolution.cpp",
    "layers/generic.cpp",
    "layers/loss.cpp",
    "layers/weight.cpp",
    "rnn/cells.cpp",
    "rnn/attention.cpp",
    "optimizers/clippers.cpp",
    "optimizers/optimizers.cpp",
    "models/model_factory.cpp",
    "models/encoder_decoder.cpp",
    "models/transformer_stub.cpp",
    "rescorer/score_collector.cpp",
    "embedder/vector_collector.cpp",
    "translator/beam_search.cpp",
    "translator/history.cpp",
    "translator/output_collector.cpp",
    "translator/output_printer.cpp",
    "translator/nth_element.cpp",
    "translator/helpers.cpp",
    "translator/scorers.cpp",
]

BERGAMOT_TRANSLATOR_SOURCES = [
    "byte_array_util.cpp",
    "text_processor.cpp",
    "translation_model.cpp",
    "request.cpp",
    "batching_pool.cpp",
    "aggregate_batching_pool.cpp",
    "response_builder.cpp",
    "quality_estimator.cpp",
    "batch.cpp",
    "annotation.cpp",
    "service.cpp",
    "parser.cpp",
    "response.cpp",
    "html.cpp",
    "xh_scanner.cpp",
]

CLD3_SOURCES = [
    "src/base.cc",
    "src/embedding_feature_extractor.cc",
    "src/embedding_network.cc",
    "src/feature_extractor.cc",
    "src/feature_types.cc",
    "src/fml_parser.cc",
    "src/language_identifier_features.cc",
    "src/lang_id_nn_params.cc",
    "src/nnet_language_identifier.cc",
    "src/registry.cc",
    "src/relevant_script_feature.cc",
    "src/sentence_features.cc",
    "src/script_span/fixunicodevalue.cc",
    "src/script_span/generated_entities.cc",
    "src/script_span/generated_ulscript.cc",
    "src/script_span/getonescriptspan.cc",
    "src/script_span/offsetmap.cc",
    "src/script_span/text_processing.cc",
    "src/script_span/utf8statetable.cc",
    "src/task_context.cc",
    "src/task_context_params.cc",
    "src/unicodetext.cc",
    "src/utils.cc",
    "src/workspace.cc",
    "generated/cld_3/protos/feature_extractor.pb.cc",
    "generated/cld_3/protos/sentence.pb.cc",
    "generated/cld_3/protos/task_spec.pb.cc",
]


def run(cmd: list[str], cwd: Path | None = None) -> str:
    res = subprocess.run(
        cmd,
        cwd=str(cwd) if cwd else None,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
    )
    if res.returncode != 0:
        raise RuntimeError(
            f"Command failed ({res.returncode}): {' '.join(cmd)}\n"
            f"STDOUT:\n{res.stdout}\nSTDERR:\n{res.stderr}"
        )
    return res.stdout.strip()


def configure_template(src: Path, dst: Path, subs: dict[str, str]) -> None:
    text = src.read_text(encoding="utf-8")
    for k, v in subs.items():
        text = text.replace(f"@{k}@", v)
    dst.parent.mkdir(parents=True, exist_ok=True)
    dst.write_text(text, encoding="utf-8")


def generate_headers(
    bergamot_root: Path, gen_dir: Path, slice_label: str
) -> tuple[Path, Path]:
    bergamot_gen = gen_dir / "bergamot_gen"
    sp_gen = gen_dir / "sp_gen"
    (bergamot_gen / "common").mkdir(parents=True, exist_ok=True)
    (bergamot_gen / "translator").mkdir(parents=True, exist_ok=True)
    sp_gen.mkdir(parents=True, exist_ok=True)

    marian = bergamot_root / "marian-fork"
    configure_template(
        marian / "src/common/project_version.h.in",
        bergamot_gen / "common/project_version.h",
        {
            "PROJECT_VERSION_STRING_FULL": "v1.9.56+69c16b73",
            "PROJECT_VERSION_STRING": "v1.9.56",
            "PROJECT_VERSION_MAJOR": "1",
            "PROJECT_VERSION_MINOR": "9",
            "PROJECT_VERSION_PATCH": "56",
        },
    )
    (bergamot_gen / "common/git_revision.h").write_text(
        '#define GIT_REVISION "69c16b73 vendored"\n', encoding="utf-8"
    )
    configure_template(
        marian / "src/common/build_info.cpp.in",
        bergamot_gen / "common/build_info.cpp",
        {
            "PROJECT_CMAKE_CACHE": f'"VIPI_IOS_SLICE={slice_label}"',
            "PROJECT_CMAKE_CACHE_ADVANCED": '""',
        },
    )
    configure_template(
        bergamot_root / "src/translator/project_version.h.in",
        bergamot_gen / "translator/project_version.h",
        {
            "PROJECT_VERSION_STRING_FULL": "v0.6.0+69c16b73",
        },
    )
    configure_template(
        marian / "src/3rd_party/sentencepiece/config.h.in",
        sp_gen / "config.h",
        {
            "PROJECT_VERSION": "0.1.94",
            "PROJECT_NAME": "sentencepiece",
        },
    )
    return bergamot_gen, sp_gen


def compile_unit(cmd: list[str], obj_path: Path) -> Path:
    obj_path.parent.mkdir(parents=True, exist_ok=True)
    run(cmd)
    return obj_path


def write_framework_plist(plist_path: Path, platform_name: str, min_os: str) -> None:
    plist_data = {
        "CFBundleDevelopmentRegion": "en",
        "CFBundleExecutable": "VipiBergamot",
        "CFBundleIdentifier": "co.fallsoft.vipi.VipiBergamot",
        "CFBundleInfoDictionaryVersion": "6.0",
        "CFBundleName": "VipiBergamot",
        "CFBundlePackageType": "FMWK",
        "CFBundleShortVersionString": "1.0.0",
        "CFBundleSupportedPlatforms": [platform_name],
        "CFBundleVersion": "1",
        "MinimumOSVersion": min_os,
    }
    with plist_path.open("wb") as fh:
        plistlib.dump(plist_data, fh)


def build_slice(
    *,
    slice_name: str,
    sdk_name: str,
    target_triple: str,
    platform_name: str,
    min_os: str,
    root: Path,
    bergamot_root: Path,
    ssplit_cpp: Path,
    build_root: Path,
    jobs: int,
) -> Path:
    t0 = time.monotonic()
    sdk_path = run(["xcrun", "--sdk", sdk_name, "--show-sdk-path"])
    cc = run(["xcrun", "--sdk", sdk_name, "--find", "clang"])
    cxx = run(["xcrun", "--sdk", sdk_name, "--find", "clang++"])
    ld_bin = run(["xcrun", "--sdk", sdk_name, "--find", "ld"])
    libtool_bin = run(["xcrun", "--sdk", sdk_name, "--find", "libtool"])
    nm_bin = run(["xcrun", "--sdk", sdk_name, "--find", "nm"])

    slice_dir = build_root / slice_name
    obj_dir = slice_dir / "obj"
    if slice_dir.exists():
        shutil.rmtree(slice_dir)
    obj_dir.mkdir(parents=True)

    bergamot_gen, sp_gen = generate_headers(
        bergamot_root, slice_dir / "gen", slice_name
    )

    marian_src = bergamot_root / "marian-fork/src"
    tp = marian_src / "3rd_party"
    ruy_root = tp / "ruy"
    cpuinfo_root = ruy_root / "third_party/cpuinfo"
    clog_root = cpuinfo_root / "deps/clog"
    sp_root = tp / "sentencepiece"
    yaml_root = tp / "yaml-cpp"
    pathie_root = tp / "pathie-cpp"
    zstd_root = root / "third_party/zstd"
    cld3_root = root / "third_party/cld3"
    include_dir = root / "include"

    common_base = [
        "-arch",
        "arm64",
        "-target",
        target_triple,
        "-isysroot",
        sdk_path,
        "-O3",
        "-fPIC",
        "-fvisibility=hidden",
        "-ffunction-sections",
        "-fdata-sections",
        "-DNDEBUG",
    ]
    c_base = [cc, *common_base, "-std=c99"]
    cxx_base = [cxx, *common_base, "-std=c++17", "-fvisibility-inlines-hidden"]

    tasks: list[tuple[list[str], Path]] = []

    def add_job(
        compiler_cmd: list[str], src: Path, rel_id: str, extra: Iterable[str]
    ) -> None:
        obj = obj_dir / (rel_id + ".o")
        cmd = [*compiler_cmd, *extra, "-c", str(src), "-o", str(obj)]
        tasks.append((cmd, obj))

    # 1. clog
    add_job(
        c_base,
        clog_root / "src/clog.c",
        "clog/clog",
        [f"-I{clog_root / 'include'}", "-Wno-unused-parameter"],
    )

    # 2. cpuinfo
    cpuinfo_flags = [
        f"-I{cpuinfo_root / 'include'}",
        f"-I{cpuinfo_root / 'src'}",
        f"-I{clog_root / 'include'}",
        "-DCPUINFO_LOG_LEVEL=0",
        "-DCPUINFO_SUPPORTED_PLATFORM=1",
        "-Wno-unused-function",
        "-Wno-unused-parameter",
    ]
    for rel in CPUINFO_SOURCES:
        add_job(c_base, cpuinfo_root / rel, f"cpuinfo/{rel}", cpuinfo_flags)

    # 3. ruy
    ruy_flags = [
        f"-I{ruy_root}",
        f"-I{cpuinfo_root / 'include'}",
        "-DRUY_HAVE_CPUINFO=1",
        "-Wno-undef",
        "-Wno-unused-parameter",
        "-Wno-deprecated-declarations",
    ]
    for rel in RUY_SOURCES:
        add_job(cxx_base, ruy_root / rel, f"ruy/{rel}", ruy_flags)

    # 4. sentencepiece + builtin protobuf-lite
    sp_flags = [
        f"-I{sp_gen}",
        f"-I{sp_root}",
        f"-I{sp_root / 'src'}",
        f"-I{sp_root / 'src/builtin_pb'}",
        f"-I{sp_root / 'third_party/protobuf-lite'}",
        f"-I{sp_root / 'third_party'}",
        "-DHAVE_PTHREAD=1",
        "-D_USE_INTERNAL_STRING_VIEW=1",
        "-Wno-tautological-compare",
        "-Wno-unused",
        "-Wno-range-loop-construct",
        "-Wno-deprecated-declarations",
        "-Wno-sign-compare",
        "-Wno-inconsistent-missing-override",
    ]
    for rel in PROTOBUF_LITE_SOURCES + SENTENCEPIECE_SOURCES:
        add_job(cxx_base, sp_root / rel, f"sp/{rel}", sp_flags)

    # 5. yaml-cpp
    yaml_flags = [
        f"-I{tp}",
        f"-I{yaml_root}",
        "-Wno-unused-value",
        "-Wno-deprecated-declarations",
    ]
    for src in sorted(
        [*yaml_root.glob("*.cpp"), *(yaml_root / "contrib").glob("*.cpp")]
    ):
        rel = src.relative_to(yaml_root).as_posix()
        add_job(cxx_base, src, f"yaml/{rel}", yaml_flags)

    # 6. pathie-cpp
    pathie_flags = [
        f"-I{tp}",
        f"-I{pathie_root}",
        f"-I{pathie_root / 'include'}",
        "-Wno-unused-value",
        "-Wno-deprecated-declarations",
    ]
    for src in sorted((pathie_root / "src").glob("*.cpp")):
        rel = src.relative_to(pathie_root).as_posix()
        add_job(cxx_base, src, f"pathie/{rel}", pathie_flags)

    # 7. zero-PCRE2 ssplit
    ssplit_flags = [
        f"-I{bergamot_root / '3rd_party/ssplit-cpp/src/ssplit'}",
    ]
    add_job(cxx_base, ssplit_cpp, "ssplit/bergamot_ssplit", ssplit_flags)

    # 8. Marian CPU inference
    marian_includes = [
        f"-I{bergamot_gen}",
        f"-I{marian_src}",
        f"-I{tp}",
        f"-I{tp / 'CLI'}",
        f"-I{pathie_root / 'include'}",
        f"-I{sp_root}",
        f"-I{sp_root / 'third_party/protobuf-lite'}",
        f"-I{ruy_root}",
    ]
    marian_defs = [
        "-DCOMPILE_CPU=1",
        "-DWASM_COMPATIBLE_SOURCE=1",
        "-DUSE_SENTENCEPIECE=1",
        "-D_USE_INTERNAL_STRING_VIEW=1",
        "-DUSE_PTHREADS=1",
        "-DUSE_RUY_SGEMM=1",
        "-DARM=1",
        "-DFMA=1",
        "-DSSE=1",
    ]
    marian_flags = [
        *marian_includes,
        *marian_defs,
        "-funroll-loops",
        "-flax-vector-conversions",
        "-fno-strict-aliasing",
        "-Wno-unused-result",
        "-Wno-deprecated",
        "-Wno-deprecated-declarations",
        "-Wno-pragmas",
        "-Wno-unused-parameter",
        "-Wno-unused-function",
        "-Wno-unused-value",
        "-Wno-unused-private-field",
        "-Wno-unknown-pragmas",
        "-Wno-sign-compare",
        "-Wno-missing-field-initializers",
        "-Wno-comment",
        "-Wno-inconsistent-missing-override",
    ]
    for rel in MARIAN_SOURCES:
        add_job(cxx_base, marian_src / rel, f"marian/{rel}", marian_flags)
    add_job(
        cxx_base,
        bergamot_gen / "common/build_info.cpp",
        "marian/build_info",
        marian_flags,
    )

    # 9. Bergamot translator
    translator_flags = [
        f"-I{bergamot_root}",
        f"-I{bergamot_root / 'src'}",
        f"-I{bergamot_root / '3rd_party/ssplit-cpp/src/ssplit'}",
        *marian_includes,
        *marian_defs,
        "-flax-vector-conversions",
        "-fno-strict-aliasing",
        "-Wno-unused-parameter",
        "-Wno-unused-value",
        "-Wno-sign-compare",
        "-Wno-deprecated-declarations",
        "-Wno-comment",
        "-Wno-inconsistent-missing-override",
    ]
    for rel in BERGAMOT_TRANSLATOR_SOURCES:
        add_job(
            cxx_base,
            bergamot_root / "src/translator" / rel,
            f"translator/{rel}",
            translator_flags,
        )

    # 10. BSD-3-Clause single-file zstddeclib.c
    zstd_flags = [
        f"-I{zstd_root}",
        '-DZSTDLIB_VISIBILITY=__attribute__((visibility("hidden")))',
        '-DZSTDERRORLIB_VISIBILITY=__attribute__((visibility("hidden")))',
        "-Wno-unused-function",
        "-Wno-unused-parameter",
    ]
    add_job(c_base, zstd_root / "zstddeclib.c", "zstd/zstddeclib", zstd_flags)

    # 11. Apache-2.0 CLD3 (compiled against Bergamot's vendored protobuf-lite 3.6.1)
    cld3_flags = [
        f"-I{cld3_root / 'src'}",
        f"-I{cld3_root / 'generated'}",
        f"-I{cld3_root / 'generated/cld_3/protos'}",
        f"-I{sp_root / 'third_party/protobuf-lite'}",
        "-DHAVE_PTHREAD=1",
        "-DLANG_CXX11=1",
        "-Wno-sign-compare",
        "-Wno-unused-parameter",
        "-Wno-unused-variable",
        "-Wno-deprecated-declarations",
        "-Wno-narrowing",
        "-Wno-register",
        "-Wno-inconsistent-missing-override",
    ]
    for rel in CLD3_SOURCES:
        add_job(cxx_base, cld3_root / rel, f"cld3/{rel}", cld3_flags)

    # 12. Vipi C ABI entrypoints
    api_flags = [
        f"-I{include_dir}",
        f"-I{zstd_root}",
        f"-I{cld3_root / 'src'}",
        f"-I{cld3_root / 'generated'}",
        f"-I{cld3_root / 'generated/cld_3/protos'}",
        f"-I{cpuinfo_root / 'include'}",
        f"-I{bergamot_root}",
        f"-I{bergamot_root / 'src'}",
        f"-I{bergamot_root / '3rd_party/ssplit-cpp/src/ssplit'}",
        *marian_includes,
        *marian_defs,
        '-DZSTDLIB_VISIBILITY=__attribute__((visibility("hidden")))',
        '-DZSTDERRORLIB_VISIBILITY=__attribute__((visibility("hidden")))',
        "-flax-vector-conversions",
        "-fno-strict-aliasing",
        "-Wno-unused-value",
        "-Wno-deprecated-declarations",
    ]
    add_job(
        cxx_base,
        root / "src/vipi_bergamot_c_api.cpp",
        "api/vipi_bergamot_c_api",
        api_flags,
    )

    print(
        f"[{slice_name}] Compiling {len(tasks)} translation units with {jobs} workers...",
        flush=True,
    )
    objs: list[Path] = []
    with ThreadPoolExecutor(max_workers=jobs) as pool:
        futs = {pool.submit(compile_unit, cmd, obj): obj for cmd, obj in tasks}
        done_count = 0
        for fut in as_completed(futs):
            objs.append(fut.result())
            done_count += 1
            if done_count % 50 == 0 or done_count == len(tasks):
                print(
                    f"[{slice_name}]   compiled {done_count}/{len(tasks)}", flush=True
                )

    objs.sort()
    filelist = slice_dir / "objects.filelist"
    filelist.write_text("\n".join(str(p) for p in objs) + "\n", encoding="utf-8")

    # Relocatable link + symbol localization: ONLY `_vipi_*` remain external defined symbols!
    merged_obj = slice_dir / "VipiBergamot_merged.o"
    exports_file = root / "src/vipi_bergamot.exports"
    print(
        f"[{slice_name}] Relocatable-linking & localizing non-ABI symbols...",
        flush=True,
    )
    run(
        [
            ld_bin,
            "-r",
            "-arch",
            "arm64",
            "-exported_symbols_list",
            str(exports_file),
            "-filelist",
            str(filelist),
            "-o",
            str(merged_obj),
        ]
    )

    # Verify exported symbols strictly match exports_file
    nm_out = run([nm_bin, "-gU", "-j", str(merged_obj)])
    exported = sorted(line.strip() for line in nm_out.splitlines() if line.strip())
    expected = sorted(
        line.strip()
        for line in exports_file.read_text(encoding="utf-8").splitlines()
        if line.strip()
    )
    if exported != expected:
        raise RuntimeError(
            f"[{slice_name}] Exported symbol mismatch!\n"
            f"Expected ({len(expected)}): {expected}\n"
            f"Actual   ({len(exported)}): {exported}"
        )
    print(
        f"[{slice_name}] Verified nm -gU ({len(exported)} symbols): {', '.join(exported)}",
        flush=True,
    )

    # Package as static framework
    fw_dir = slice_dir / "VipiBergamot.framework"
    (fw_dir / "Headers").mkdir(parents=True)
    (fw_dir / "Modules").mkdir(parents=True)
    shutil.copy2(
        include_dir / "vipi_bergamot_c_api.h", fw_dir / "Headers/vipi_bergamot_c_api.h"
    )
    shutil.copy2(include_dir / "module.modulemap", fw_dir / "Modules/module.modulemap")
    write_framework_plist(fw_dir / "Info.plist", platform_name, min_os)

    fw_bin = fw_dir / "VipiBergamot"
    run([libtool_bin, "-static", "-o", str(fw_bin), str(merged_obj)])

    # Re-verify nm -gU on the final static framework archive
    nm_fw_out = run([nm_bin, "-gU", "-j", str(fw_bin)])
    fw_exported = sorted(
        line.strip()
        for line in nm_fw_out.splitlines()
        if line.strip() and not line.endswith(":")
    )
    if fw_exported != expected:
        raise RuntimeError(
            f"[{slice_name}] Final archive nm -gU mismatch!\n"
            f"Expected: {expected}\nActual: {fw_exported}"
        )

    elapsed = time.monotonic() - t0
    size_mb = fw_bin.stat().st_size / (1024 * 1024)
    print(
        f"[{slice_name}] Built {fw_dir} ({size_mb:.2f} MiB) in {elapsed:.1f}s",
        flush=True,
    )
    return fw_dir


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=REPO_DIR)
    parser.add_argument("--bergamot-root", type=Path, default=None)
    parser.add_argument("--ssplit-cpp", type=Path, default=None)
    parser.add_argument("--build-dir", type=Path, default=None)
    parser.add_argument("--output", type=Path, default=None)
    parser.add_argument("--jobs", type=int, default=os.cpu_count() or 8)
    parser.add_argument(
        "--include-macos-host",
        action="store_true",
        help="Also build a macOS arm64 static framework in build-dir for host verification",
    )
    args = parser.parse_args()

    root = args.root.resolve()
    bergamot_root = (args.bergamot_root or (root / "stage/bergamot")).resolve()
    ssplit_cpp = (args.ssplit_cpp or (root / "stage/bergamot_ssplit.cpp")).resolve()
    build_dir = (args.build_dir or (root / "build")).resolve()
    output_xcf = (args.output or (root / "VipiBergamot.xcframework")).resolve()

    build_dir.mkdir(parents=True, exist_ok=True)

    ios_fw = build_slice(
        slice_name="ios-arm64",
        sdk_name="iphoneos",
        target_triple="arm64-apple-ios18.0",
        platform_name="iPhoneOS",
        min_os="18.0",
        root=root,
        bergamot_root=bergamot_root,
        ssplit_cpp=ssplit_cpp,
        build_root=build_dir,
        jobs=args.jobs,
    )

    sim_fw = build_slice(
        slice_name="ios-arm64-simulator",
        sdk_name="iphonesimulator",
        target_triple="arm64-apple-ios18.0-simulator",
        platform_name="iPhoneSimulator",
        min_os="18.0",
        root=root,
        bergamot_root=bergamot_root,
        ssplit_cpp=ssplit_cpp,
        build_root=build_dir,
        jobs=args.jobs,
    )

    if args.include_macos_host:
        build_slice(
            slice_name="macos-arm64",
            sdk_name="macosx",
            target_triple="arm64-apple-macos15.0",
            platform_name="MacOSX",
            min_os="15.0",
            root=root,
            bergamot_root=bergamot_root,
            ssplit_cpp=ssplit_cpp,
            build_root=build_dir,
            jobs=args.jobs,
        )

    if output_xcf.exists():
        shutil.rmtree(output_xcf)

    print(f"Packaging {output_xcf} via xcodebuild -create-xcframework...", flush=True)
    run(
        [
            "xcodebuild",
            "-create-xcframework",
            "-framework",
            str(ios_fw),
            "-framework",
            str(sim_fw),
            "-output",
            str(output_xcf),
        ]
    )
    print(f"SUCCESS: {output_xcf}", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
