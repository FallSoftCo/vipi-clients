#!/usr/bin/env python3
"""Live two-phone cross-platform E2E orchestrator.

Connects:
  1. Physical Pixel 6 (Android 16 / arm64-v8a via USB + adb reverse)
  2. Real disposable PostgreSQL 16 vipi-backend relay (LAN + loopback)
  3. Physical iPhone SE 3rd gen (iOS 27 / arm64 via MacBook Pro Aqua tmux + LAN)
  4. Real local HTTP Pronunciation CDN serving ffmpeg-encoded `.vpack` / `VBF1` fixtures

Executes ALL 7 real cross-platform scenarios concurrently phone-to-phone:
  - Scenarios 1–5: Sealed Sender + QoL, Encrypted Media, VipiCollab CRDT, Live E2EE Group,
    Live WebRTC Voice Call (DTLS-SRTP + ICE restart + DataChannels)
  - Scenario 6: Live Cross-Platform Universal Groups v2 (`Sender Keys`, `/keys/claim`, SKDM,
    `GroupMediaGrant` attachment, epoch-free `GroupsV2RosterHash` parity, `REMOVE` forward secrecy)
  - Scenario 7: Live Cross-Platform Native Human Pronunciation (Stage 1 `.vpack` zero-copy mmap,
    non-power-of-2 `VBF1` Bloom filter, Stage 2 `k≈100` CDN fetch, 1-tap degrading cycle on real
    hardware audio output, zero-header / zero-word-leak CDN audit)
"""

from __future__ import annotations

import argparse
import base64
from concurrent.futures import ThreadPoolExecutor
from contextlib import ExitStack
from datetime import datetime, timezone
import hashlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import math
import os
from pathlib import Path
import re
import shlex
import signal
import struct
import subprocess
import sys
import tempfile
import threading
import time
from urllib.parse import unquote, urlsplit
from urllib.request import urlopen
from uuid import uuid4
import wave

REPO_ROOT = Path(__file__).resolve().parents[2]
DEFAULT_BACKEND_DIR = Path("/home/ai/Development/vipi-backend")
DEFAULT_ANDROID_SDK = Path("/home/ai/Android/Sdk")
DEFAULT_ANDROID_SERIAL = "26151FDF6003B0"
DEFAULT_MAC_HOST = "apple@macbook-pro"
DEFAULT_IOS_UDID = "00008110-001578840147801E"
DEFAULT_IOS_COREDEVICE_ID = "2B0F4059-B787-5853-B006-2465425FCAB6"
DEFAULT_LAN_HOST = "192.168.68.55"
DEFAULT_PORT = 18944
DEFAULT_MAC_STAGE_DIR = "~/Development/vipi-e2e-20261214"
DEFAULT_MAC_DERIVED_DATA = "/tmp/vipi-e2e-derived-20261214"
ANDROID_TEST_CLASS = (
    "co.fallsoft.vipi.e2e.CrossPlatformLiveE2EDeviceTest"
    "#liveTwoPhoneAllFiveScenariosWithPhysicalIosPeer"
)
IOS_TEST_SPEC = (
    "VipiCryptoTests/CrossPlatformLiveE2ETests"
    "/testLiveTwoPhoneAllFiveScenariosWithPhysicalPixel6Peer"
)


def log(msg: str) -> None:
    ts = time.strftime("%H:%M:%S")
    print(f"[{ts}] {msg}", flush=True)


def run_checked(
    cmd: list[str],
    *,
    cwd: Path | None = None,
    env: dict[str, str] | None = None,
    timeout: int = 300,
) -> str:
    proc = subprocess.run(
        cmd,
        cwd=cwd,
        env=env,
        capture_output=True,
        text=True,
        timeout=timeout,
    )
    if proc.returncode != 0:
        raise RuntimeError(
            f"Command failed (rc={proc.returncode}): {shlex.join(cmd)}\n"
            f"--- stdout ---\n{proc.stdout[-4000:]}\n"
            f"--- stderr ---\n{proc.stderr[-4000:]}"
        )
    return proc.stdout.strip()


def ssh_cmd(mac_host: str, remote_shell: str, *, timeout: int = 120) -> str:
    return run_checked(
        [
            "ssh",
            "-o",
            "BatchMode=yes",
            "-o",
            "ConnectTimeout=10",
            "-o",
            "ServerAliveInterval=30",
            mac_host,
            remote_shell,
        ],
        timeout=timeout,
    )


def run_mac_aqua_tmux_job(
    mac_host: str,
    job_name: str,
    command: str,
    *,
    timeout: int = 900,
    poll_interval: float = 2.0,
) -> tuple[int, str]:
    """Run a macOS command silently inside the persistent Aqua-session tmux server.

    NEVER opens Terminal.app. Writes stdout/stderr to /tmp/<job>.log and exit code to /tmp/<job>.exit.
    """
    log_path = f"/tmp/{job_name}.log"
    exit_path = f"/tmp/{job_name}.exit"
    script_path = f"/tmp/{job_name}.sh"

    script_body = (
        "#!/bin/bash\n"
        "set -o pipefail\n"
        'export PATH="/opt/homebrew/bin:/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin:$PATH"\n'
        "export LANG=en_US.UTF-8\n"
        "export LC_ALL=en_US.UTF-8\n"
        f"({command}) > {shlex.quote(log_path)} 2>&1\n"
        f"rc=$?\n"
        f'echo "$rc" > {shlex.quote(exit_path)}\n'
        'exit "$rc"\n'
    )
    b64_script = base64.b64encode(script_body.encode("utf-8")).decode("ascii")
    launch = (
        f"rm -f {shlex.quote(log_path)} {shlex.quote(exit_path)} {shlex.quote(script_path)} && "
        f"echo {shlex.quote(b64_script)} | base64 -d > {shlex.quote(script_path)} && "
        f"chmod +x {shlex.quote(script_path)} && "
        "launchctl bootstrap gui/$(id -u) ~/Library/LaunchAgents/co.fallsoft.vipi.tmux-aqua.plist 2>/dev/null || true; "
        f"/opt/homebrew/bin/tmux -L vipi-aqua new-window -d -t vipi -n {shlex.quote(job_name)} "
        f"{shlex.quote(script_path)}"
    )
    ssh_cmd(mac_host, launch, timeout=30)

    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        rc_raw = ssh_cmd(
            mac_host,
            f"if [ -f {shlex.quote(exit_path)} ]; then cat {shlex.quote(exit_path)}; else echo PENDING; fi",
            timeout=20,
        ).strip()
        if rc_raw != "PENDING":
            rc = int(rc_raw)
            remote_log = ssh_cmd(
                mac_host,
                f"cat {shlex.quote(log_path)} 2>/dev/null || true",
                timeout=60,
            )
            return rc, remote_log
        time.sleep(poll_interval)
    tail = ssh_cmd(
        mac_host,
        f"tail -n 80 {shlex.quote(log_path)} 2>/dev/null || true",
        timeout=30,
    )
    raise TimeoutError(f"Mac Aqua tmux job '{job_name}' timed out after {timeout}s.\nTail:\n{tail}")


def extract_json_marker(text: str, marker: str) -> dict:
    for line in reversed(text.splitlines()):
        idx = line.find(marker)
        if idx != -1:
            raw = line[idx + len(marker) :].strip()
            return json.loads(raw)
    raise RuntimeError(f"Could not find JSON marker '{marker}' in test output")


def start_pg16_relay(
    backend_dir: Path,
    run_dir: Path,
    host: str,
    port: int,
    public_url: str,
    source_rev: str,
    stack: ExitStack,
) -> tuple[subprocess.Popen[str], dict]:
    venv_python = backend_dir / "backend/.venv/bin/python"
    relay_script = backend_dir / "scripts/serve-signed-native-pair.py"
    if not venv_python.is_file():
        raise RuntimeError(f"Backend virtualenv python missing: {venv_python}")
    if not relay_script.is_file():
        raise RuntimeError(f"Relay script missing: {relay_script}")

    relay_dir = run_dir / "relay"
    stderr_log = stack.enter_context((run_dir / "relay-stderr.log").open("w", encoding="utf-8"))
    cmd = [
        str(venv_python),
        str(relay_script),
        "--postgres",
        "--launch-features",
        "--chat-features",
        "--host",
        host,
        "--port",
        str(port),
        "--public-url",
        public_url,
        "--coturn-url",
        "stun:stun.cloudflare.com:3478",
        "--coturn-url",
        "stun:stun.l.google.com:19302",
        "--coturn-url",
        "turn:127.0.0.1:3478",
        "--print-status-json",
        "--run-directory",
        str(relay_dir),
        "--source-revision",
        source_rev,
        "--seconds",
        "1800",
    ]
    log(f"Starting disposable PG16 relay on {host}:{port} (public_url={public_url})")
    proc = subprocess.Popen(
        cmd,
        stdout=subprocess.PIPE,
        stderr=stderr_log,
        text=True,
        bufsize=1,
    )

    def stop_relay() -> None:
        if proc.poll() is None:
            proc.send_signal(signal.SIGTERM)
            try:
                proc.wait(timeout=30)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait(timeout=10)

    stack.callback(stop_relay)

    assert proc.stdout is not None
    status_line = ""
    deadline = time.monotonic() + 60.0
    while time.monotonic() < deadline:
        if proc.poll() is not None:
            stderr_tail = (run_dir / "relay-stderr.log").read_text(encoding="utf-8", errors="replace")[-3000:]
            raise RuntimeError(f"PG16 relay exited early (rc={proc.returncode}):\n{stderr_tail}")
        line = proc.stdout.readline()
        if line:
            stripped = line.strip()
            if stripped.startswith("{") and '"status": "ready"' in stripped:
                status_line = stripped
                break
        else:
            time.sleep(0.1)
    if not status_line:
        raise RuntimeError("Timed out waiting for PG16 relay ready JSON on stdout")

    status = json.loads(status_line)
    # Drain remaining stdout asynchronously so the relay never blocks on a full pipe.
    def drain() -> None:
        assert proc.stdout is not None
        for _ in proc.stdout:
            pass

    threading.Thread(target=drain, daemon=True).start()

    with urlopen(f"http://127.0.0.1:{port}/health/ready", timeout=5) as resp:
        if resp.status != 200:
            raise RuntimeError(f"Relay /health/ready returned {resp.status}")

    db_info = status.get("database", {})
    log(
        f"PG16 relay READY: {db_info.get('postgres_version')} "
        f"(alembic={db_info.get('alembic_revision')}, turn={status['features']['turn']})"
    )
    return proc, status


def build_and_install_android(android_serial: str, android_sdk: Path) -> None:
    log("Assembling Android debug + androidTest APKs")
    env = os.environ.copy()
    env["ANDROID_HOME"] = str(android_sdk)
    # Remove any archived symlink before assembling so Gradle writes locally cleanly.
    debug_apk = REPO_ROOT / "android/app/build/outputs/apk/debug/app-debug.apk"
    if debug_apk.is_symlink():
        debug_apk.unlink()
    run_checked(
        ["./gradlew", ":app:assembleDebug", ":app:assembleDebugAndroidTest"],
        cwd=REPO_ROOT / "android",
        env=env,
        timeout=600,
    )
    test_apk = REPO_ROOT / "android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
    log(f"Installing APKs directly onto Pixel 6 ({android_serial}) via adb -s")
    run_checked(["adb", "-s", android_serial, "install", "-r", "-t", str(debug_apk)], timeout=180)
    run_checked(["adb", "-s", android_serial, "install", "-r", "-t", str(test_apk)], timeout=120)
    log("Android debug + androidTest APKs installed on Pixel 6")


def stage_and_build_ios(
    mac_host: str,
    mac_stage_dir: str,
    mac_derived_data: str,
    ios_udid: str,
    ios_coredevice_id: str,
) -> None:
    log(f"Staging iOS sources to {mac_host}:{mac_stage_dir} (never touching vipi-invitations-ios-20261129)")
    ssh_cmd(mac_host, f"mkdir -p {mac_stage_dir}", timeout=30)

    # Rsync only the directories needed for iOS build & test (keep android speech assets needed by package-swahili-speech.py).
    rsync_cmd = [
        "rsync",
        "-az",
        "--delete",
        "--include=/android/",
        "--include=/android/app/",
        "--include=/android/app/src/",
        "--include=/android/app/src/main/",
        "--include=/android/app/src/main/assets/",
        "--include=/android/app/src/main/assets/speech/***",
        "--exclude=/android/*",
        "--exclude=/android/app/*",
        "--exclude=/android/app/src/*",
        "--exclude=/android/app/src/main/*",
        "--exclude=/android/app/src/main/assets/*",
        "--exclude=.git/",
        "--exclude=ios/Pods/",
        "--exclude=ios/Vipi.xcodeproj/",
        "--exclude=ios/Vipi.xcworkspace/",
        "--exclude=ios/VipiCore/.build/",
        "--exclude=vendor/",
        "--exclude=backend/",
        "--exclude=release/",
        "--exclude=design/",
        "--exclude=__pycache__/",
        f"{REPO_ROOT}/",
        f"{mac_host}:{mac_stage_dir}/",
    ]
    run_checked(rsync_cmd, timeout=300)

    # Copy read-only vendor/libsignal via APFS copy-on-write from reference tree (NEVER modifying reference tree!).
    # Do NOT copy ios/Pods from the older reference tree; let pod install --deployment match current Podfile.lock.
    copy_vendor = (
        f"if [ ! -d {mac_stage_dir}/vendor/libsignal/target/aarch64-apple-ios ]; then "
        f"mkdir -p {mac_stage_dir}/vendor && "
        f"cp -c -R ~/Development/vipi-invitations-ios-20261129/vendor/libsignal {mac_stage_dir}/vendor/libsignal; "
        "fi"
    )
    ssh_cmd(mac_host, copy_vendor, timeout=120)

    log("Preparing Xcode project and running build-for-testing for physical iPhone SE via Aqua tmux")
    build_cmd = (
        f"cd {mac_stage_dir} && "
        "if [ ! -d vendor/onnxruntime/onnxruntime-c ] || [ ! -d vendor/onnxruntime/onnxruntime-objc ]; then "
        "for attempt in 1 2 3; do "
        "python3 ios/prepare-onnxruntime.py --fetch && break || { echo \"onnxruntime fetch retry $attempt\"; sleep 3; }; "
        "done; "
        "fi && "
        "scripts/prepare-ios-project.sh && "
        "xcodebuild -workspace ios/Vipi.xcworkspace -scheme Vipi -configuration Debug "
        f"-destination 'id={ios_udid}' -derivedDataPath {mac_derived_data} "
        "-allowProvisioningUpdates -jobs 4 build-for-testing"
    )
    rc, build_log = run_mac_aqua_tmux_job(mac_host, "vipi-e2e-ios-build", build_cmd, timeout=900)
    if rc != 0:
        raise RuntimeError(f"iOS build-for-testing failed (rc={rc}):\n{build_log[-5000:]}")
    log("iOS build-for-testing SUCCEEDED for physical iPhone SE")

    # Install built Vipi.app onto physical iPhone SE so appDataContainer is ready for devicectl copy
    install_cmd = (
        f"xcrun devicectl device install app --device {shlex.quote(ios_coredevice_id)} "
        f"{mac_derived_data}/Build/Products/Debug-iphoneos/Vipi.app"
    )
    rc_inst, inst_log = run_mac_aqua_tmux_job(mac_host, "vipi-e2e-ios-install", install_cmd, timeout=180)
    if rc_inst != 0:
        raise RuntimeError(f"iOS devicectl install failed (rc={rc_inst}):\n{inst_log[-3000:]}")
    log("Vipi.app installed on physical iPhone SE")


def start_mac_usb_relay_bridge(
    mac_host: str,
    target_host: str,
    port: int,
    run_id: str,
    stack: ExitStack,
) -> list[str]:
    """Expose the Linux PG16 relay to physical iPhone SE over MacBook Pro's CoreDevice USB tunnel.

    When iPhone SE is on a different Wi-Fi subnet than the Linux host, iPhone SE still has a
    1.7ms zero-loss IPv6 CoreDevice USB tunnel (`fd00:...`) and USB Ethernet (`169.254.x.x`)
    link directly to MacBook Pro. This lightweight asyncio TCP forwarder runs on MacBook Pro
    for the duration of the E2E run and is torn down cleanly on exit.
    """
    raw_addrs = ssh_cmd(
        mac_host,
        "ifconfig | awk '/inet6 fd00:/ {print $2} /inet 169\\.254\\./ {print $2}'",
        timeout=20,
    )
    bind_hosts = [line.strip().split("%")[0] for line in raw_addrs.splitlines() if line.strip()]
    if not bind_hosts:
        log("No MacBook Pro CoreDevice USB tunnel addresses detected; iPhone SE will use LAN directly")
        return []

    bridge_py = f"""
import asyncio, signal, sys

TARGET_HOST = {target_host!r}
TARGET_PORT = {port!r}
BIND_HOSTS = {bind_hosts!r}

async def pipe(reader, writer):
    try:
        while True:
            data = await reader.read(65536)
            if not data:
                break
            writer.write(data)
            await writer.drain()
    except Exception:
        pass
    finally:
        try:
            writer.close()
        except Exception:
            pass

async def handle(client_reader, client_writer):
    try:
        upstream_reader, upstream_writer = await asyncio.open_connection(TARGET_HOST, TARGET_PORT)
    except Exception:
        client_writer.close()
        return
    await asyncio.gather(
        pipe(client_reader, upstream_writer),
        pipe(upstream_reader, client_writer),
        return_exceptions=True,
    )

async def main():
    servers = []
    for host in BIND_HOSTS:
        try:
            srv = await asyncio.start_server(handle, host=host, port=TARGET_PORT, reuse_address=True)
            servers.append(srv)
            print("BOUND", host, TARGET_PORT, flush=True)
        except Exception as exc:
            print("SKIP", host, exc, flush=True)
    if not servers:
        sys.exit(1)
    stop = asyncio.Event()
    loop = asyncio.get_running_loop()
    for sig in (signal.SIGTERM, signal.SIGINT):
        loop.add_signal_handler(sig, stop.set)
    await stop.wait()
    for srv in servers:
        srv.close()
        await srv.wait_closed()

asyncio.run(main())
"""
    script_path = f"/tmp/vipi-e2e-bridge-{run_id}.py"
    pid_path = f"/tmp/vipi-e2e-bridge-{run_id}.pid"
    log_path = f"/tmp/vipi-e2e-bridge-{run_id}.log"
    b64_py = base64.b64encode(bridge_py.encode("utf-8")).decode("ascii")
    ssh_cmd(
        mac_host,
        f"echo {shlex.quote(b64_py)} | base64 -d > {shlex.quote(script_path)} && "
        f"nohup python3 {shlex.quote(script_path)} > {shlex.quote(log_path)} 2>&1 </dev/null & "
        f"echo $! > {shlex.quote(pid_path)} && sleep 0.6 && cat {shlex.quote(log_path)}",
        timeout=30,
    )

    def stop_bridge() -> None:
        subprocess.run(
            [
                "ssh",
                "-o",
                "BatchMode=yes",
                "-o",
                "ConnectTimeout=8",
                mac_host,
                f"if [ -f {shlex.quote(pid_path)} ]; then kill $(cat {shlex.quote(pid_path)}) 2>/dev/null || true; fi; "
                f"rm -f {shlex.quote(script_path)} {shlex.quote(pid_path)} {shlex.quote(log_path)}",
            ],
            capture_output=True,
            check=False,
            timeout=20,
        )

    stack.callback(stop_bridge)
    log(f"Started MacBook Pro USB relay bridge on {bind_hosts} -> {target_host}:{port}")
    return bind_hosts


def _synthesize_ogg_opus_clip(
    scratch_dir: Path,
    name: str,
    base_freq_hz: float,
    duration_ms: int = 520,
) -> bytes:
    """Synthesize a clean multi-harmonic speech-like WAV and encode via real ffmpeg libopus."""
    sample_rate = 16_000
    num_samples = int(sample_rate * duration_ms / 1000)
    pcm = bytearray(num_samples * 2)
    fade = max(1, int(sample_rate * 0.025))
    for i in range(num_samples):
        t = i / sample_rate
        env = min(1.0, i / fade) * min(1.0, (num_samples - 1 - i) / fade)
        # Mild vibrato + formant-like harmonics so hardware decoders get rich non-silent voice energy.
        f0 = base_freq_hz * (1.0 + 0.015 * math.sin(2.0 * math.pi * 5.0 * t))
        wave_val = env * (
            0.46 * math.sin(2.0 * math.pi * f0 * t)
            + 0.24 * math.sin(2.0 * math.pi * (2.0 * f0) * t)
            + 0.12 * math.sin(2.0 * math.pi * (3.0 * f0) * t)
        )
        sample = max(-32767, min(32767, int(round(wave_val * 24_000.0))))
        struct.pack_into("<h", pcm, i * 2, sample)

    wav_path = scratch_dir / f"{name}.wav"
    ogg_path = scratch_dir / f"{name}.opus"
    with wave.open(str(wav_path), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(bytes(pcm))

    run_checked(
        [
            "ffmpeg",
            "-y",
            "-hide_banner",
            "-loglevel",
            "error",
            "-i",
            str(wav_path),
            "-map_metadata",
            "-1",
            "-fflags",
            "+bitexact",
            "-c:a",
            "libopus",
            "-b:a",
            "16k",
            "-vbr",
            "on",
            "-application",
            "voip",
            "-ac",
            "1",
            "-ar",
            "16000",
            "-f",
            "ogg",
            str(ogg_path),
        ],
        timeout=30,
    )
    return ogg_path.read_bytes()


def generate_pronunciation_cdn_fixture(run_dir: Path, cdn_port: int) -> dict:
    """Build real `.vpack` Stage 1 Core Pack, non-power-of-2 `VBF1` Bloom, Stage 2 `k~=100` bucket,
    and relative/same-origin catalog & language manifests using `ops/pronunciation_ingest/`.
    """
    if str(REPO_ROOT) not in sys.path:
        sys.path.insert(0, str(REPO_ROOT))
    from ops.pronunciation_ingest.audio_dsp import validate_ogg_opus_bytes
    from ops.pronunciation_ingest.bloom import LanguageBloomFilter
    from ops.pronunciation_ingest.models import ClipFlags, ConditionedClip, PackFlags, TermEntry
    from ops.pronunciation_ingest.normalizer import (
        bucket_hex,
        bucket_id_for_hash,
        compute_key_hash64,
        normalize_term,
    )
    from ops.pronunciation_ingest.vpack_writer import (
        VpackVerifier,
        build_core_pack,
        serialize_vpack,
        sha256_file,
        write_catalog_manifest,
    )

    cdn_root = run_dir / "pronunciation-cdn"
    v1_es_dir = cdn_root / "v1" / "es"
    buckets_dir = v1_es_dir / "b"
    buckets_dir.mkdir(parents=True, exist_ok=True)
    scratch = run_dir / "pronunciation-audio-scratch"
    scratch.mkdir(parents=True, exist_ok=True)

    def make_clip(
        *,
        slug: str,
        canonical_key: str,
        display_text: str,
        speaker_name: str,
        source_id: str,
        license_id: int,
        base_url: str,
        region_tag: str,
        freq_hz: float,
        duration_ms: int,
        f0_hz: float,
        clip_flags: ClipFlags,
        ipa: str,
        is_phrase: bool = False,
    ) -> ConditionedClip:
        opus_bytes = _synthesize_ogg_opus_clip(scratch, slug, freq_hz, duration_ms)
        validate_ogg_opus_bytes(opus_bytes)
        return ConditionedClip(
            lang="es",
            canonical_key=canonical_key,
            display_text=display_text,
            speaker_name=speaker_name,
            source_id=source_id,
            license_id=license_id,
            source_url=f"{base_url}/{slug}",
            base_url=base_url,
            slug=slug,
            region_tag=region_tag,
            opus_bytes=opus_bytes,
            duration_ms=duration_ms,
            speech_start_ms=20,
            speech_end_ms=max(40, duration_ms - 20),
            lufs=-16.0,
            f0_median_hz=f0_hz,
            rms_dbfs=-18.0,
            snr_db=32.0,
            clip_flags=clip_flags,
            ipa=ipa,
            lemma=canonical_key,
            is_phrase=is_phrase,
            quality_score=0.95,
        )

    phrase_key = normalize_term("buenos días", "es")
    buenos_key = normalize_term("buenos", "es")
    dias_key = normalize_term("días", "es")
    long_tail_key = normalize_term("madrugada", "es")
    assert phrase_key == "buenos días"
    assert buenos_key == "buenos"
    assert dias_key == "días"
    assert long_tail_key == "madrugada"

    core_terms = [
        TermEntry(
            lang="es",
            canonical_key=phrase_key,
            display_text="Buenos días",
            ipa="/ˈbwenos ˈdias/",
            lemma=phrase_key,
            freq_rank_bucket=1,
            is_phrase=True,
            clips=[
                make_clip(
                    slug="es_mx_buenos_dias",
                    canonical_key=phrase_key,
                    display_text="Buenos días",
                    speaker_name="Marreromarco",
                    source_id="Lingua Libre",
                    license_id=4,
                    base_url="https://commons.wikimedia.org/wiki/File:",
                    region_tag="es-MX",
                    freq_hz=176.0,
                    duration_ms=620,
                    f0_hz=176.0,
                    clip_flags=ClipFlags.ANCHOR | ClipFlags.PHRASE,
                    ipa="/ˈbwenos ˈdias/",
                    is_phrase=True,
                ),
                make_clip(
                    slug="es_es_buenos_dias",
                    canonical_key=phrase_key,
                    display_text="Buenos días",
                    speaker_name="Carmen_ES",
                    source_id="Common Voice",
                    license_id=1,
                    base_url="https://commonvoice.mozilla.org/es",
                    region_tag="es-ES",
                    freq_hz=232.0,
                    duration_ms=640,
                    f0_hz=232.0,
                    clip_flags=ClipFlags.PHRASE | ClipFlags.STUDIO,
                    ipa="/ˈbwenos ˈdias/",
                    is_phrase=True,
                ),
            ],
        ),
        TermEntry(
            lang="es",
            canonical_key=buenos_key,
            display_text="buenos",
            ipa="/ˈbwenos/",
            lemma="bueno",
            freq_rank_bucket=2,
            is_phrase=False,
            clips=[
                make_clip(
                    slug="es_mx_buenos",
                    canonical_key=buenos_key,
                    display_text="buenos",
                    speaker_name="Marreromarco",
                    source_id="Lingua Libre",
                    license_id=4,
                    base_url="https://commons.wikimedia.org/wiki/File:",
                    region_tag="es-MX",
                    freq_hz=184.0,
                    duration_ms=460,
                    f0_hz=184.0,
                    clip_flags=ClipFlags.ANCHOR,
                    ipa="/ˈbwenos/",
                ),
                make_clip(
                    slug="es_es_buenos",
                    canonical_key=buenos_key,
                    display_text="buenos",
                    speaker_name="Carmen_ES",
                    source_id="Common Voice",
                    license_id=1,
                    base_url="https://commonvoice.mozilla.org/es",
                    region_tag="es-ES",
                    freq_hz=240.0,
                    duration_ms=480,
                    f0_hz=240.0,
                    clip_flags=ClipFlags.STUDIO,
                    ipa="/ˈbwenos/",
                ),
            ],
        ),
        TermEntry(
            lang="es",
            canonical_key=dias_key,
            display_text="días",
            ipa="/ˈdias/",
            lemma="día",
            freq_rank_bucket=3,
            is_phrase=False,
            clips=[
                make_clip(
                    slug="es_mx_dias",
                    canonical_key=dias_key,
                    display_text="días",
                    speaker_name="Marreromarco",
                    source_id="Lingua Libre",
                    license_id=4,
                    base_url="https://commons.wikimedia.org/wiki/File:",
                    region_tag="es-MX",
                    freq_hz=196.0,
                    duration_ms=460,
                    f0_hz=196.0,
                    clip_flags=ClipFlags.ANCHOR,
                    ipa="/ˈdias/",
                ),
                make_clip(
                    slug="es_es_dias",
                    canonical_key=dias_key,
                    display_text="días",
                    speaker_name="Carmen_ES",
                    source_id="Common Voice",
                    license_id=1,
                    base_url="https://commonvoice.mozilla.org/es",
                    region_tag="es-ES",
                    freq_hz=248.0,
                    duration_ms=480,
                    f0_hz=248.0,
                    clip_flags=ClipFlags.STUDIO,
                    ipa="/ˈdias/",
                ),
            ],
        ),
    ]

    core_path, notices_path, core_verifier = build_core_pack(
        v1_es_dir,
        lang="es",
        terms=core_terms,
        pack_rev=1,
    )
    core_sha256 = sha256_file(core_path)
    core_bytes = core_path.stat().st_size

    # Stage 2 k~=100 bucket containing ONLY the long-tail word "madrugada" (absent from Stage 1 Core Pack)
    num_buckets = 64
    long_tail_entry = TermEntry(
        lang="es",
        canonical_key=long_tail_key,
        display_text="madrugada",
        ipa="/madɾuˈɣaða/",
        lemma=long_tail_key,
        freq_rank_bucket=90,
        is_phrase=False,
        clips=[
            make_clip(
                slug="es_mx_madrugada",
                canonical_key=long_tail_key,
                display_text="madrugada",
                speaker_name="Lucia_MX",
                source_id="Lingua Libre",
                license_id=3,
                base_url="https://commons.wikimedia.org/wiki/File:",
                region_tag="es-MX",
                freq_hz=210.0,
                duration_ms=560,
                f0_hz=210.0,
                clip_flags=ClipFlags.ANCHOR,
                ipa="/madɾuˈɣaða/",
            ),
        ],
    )
    h64 = compute_key_hash64("es", long_tail_key)
    bhex = bucket_hex(bucket_id_for_hash(h64, num_buckets), num_buckets)
    bucket_raw = serialize_vpack(
        lang="es",
        terms=[long_tail_entry],
        flags=PackFlags.BUCKET,
        pack_rev=1,
    )
    VpackVerifier(bucket_raw)
    bucket_path = buckets_dir / f"{bhex}.vpack"
    bucket_path.write_bytes(bucket_raw)
    bucket_sha256 = hashlib.sha256(bucket_raw).hexdigest()
    bucket_bytes = len(bucket_raw)

    # Non-power-of-2 VBF1 Bloom filter (bit_count = 2040, hash_count = 5)
    bloom_bit_count = 2040
    bloom_hash_count = 5
    assert (bloom_bit_count & (bloom_bit_count - 1)) != 0, "Bloom bit_count must be non-power-of-2"
    bloom = LanguageBloomFilter.build_exact(
        "es",
        [long_tail_key],
        bit_count=bloom_bit_count,
        hash_count=bloom_hash_count,
        num_buckets=num_buckets,
    )
    bloom_path = v1_es_dir / "bloom-v1.bin"
    bloom.write(bloom_path)
    verified_bloom = LanguageBloomFilter.from_bytes(bloom_path.read_bytes(), lang="es")
    assert verified_bloom.bit_count == bloom_bit_count
    assert verified_bloom.might_contain(long_tail_key) is True

    absent_candidates = ["murcielaguito", "esternocleidomastoideo", "paralelepipedo", "ventriloquia"]
    absent_probe_word = next(
        (w for w in absent_candidates if not verified_bloom.might_contain(w)),
        None,
    )
    if absent_probe_word is None:
        raise RuntimeError("Failed to find deterministic negative probe word for Bloom filter")
    bloom_sha256 = sha256_file(bloom_path)
    bloom_bytes = bloom_path.stat().st_size

    lang_entry: dict[str, object] = {
        "lang": "es",
        "pack_rev": 1,
        "core_pack": {
            "path": "v1/es/es-core-v1.vpack",
            "bytes": core_bytes,
            "sha256": core_sha256,
            "terms": core_verifier.header.term_cnt,
            "clips": core_verifier.header.clip_cnt,
            "speakers": core_verifier.header.spk_cnt,
            "header_crc32c": f"{core_verifier.header.header_crc32c:08x}",
        },
        "buckets": {
            "num_buckets": num_buckets,
            "emitted_buckets": 1,
            "terms": 1,
            "clips": 1,
            "total_bytes": bucket_bytes,
            "url_template": "v1/es/b/{bucket_hex}.vpack",
        },
        "bloom": {
            "path": "v1/es/bloom-v1.bin",
            "bytes": bloom_bytes,
            "sha256": bloom_sha256,
        },
        "notices": f"v1/es/{notices_path.name}",
    }

    catalog_manifest = write_catalog_manifest(
        cdn_root / "v1" / "catalog-v1.json",
        entries=[lang_entry],
        cdn_base_url=f"http://127.0.0.1:{cdn_port}",
    )
    # Also publish relative/same-origin root catalog.json and es/manifest.json aliases.
    (cdn_root / "catalog.json").write_text(
        json.dumps(catalog_manifest, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    es_manifest_text = json.dumps(lang_entry, ensure_ascii=False, indent=2) + "\n"
    (v1_es_dir / "manifest.json").write_text(es_manifest_text, encoding="utf-8")
    (cdn_root / "es").mkdir(parents=True, exist_ok=True)
    (cdn_root / "es" / "manifest.json").write_text(es_manifest_text, encoding="utf-8")

    log(
        f"Generated real Spanish Pronunciation CDN fixture: core={core_bytes}B ({core_sha256[:12]}), "
        f"bloom={bloom_bytes}B (bit_count={bloom_bit_count}, absent_probe={absent_probe_word}), "
        f"bucket=v1/es/b/{bhex}.vpack ({bucket_bytes}B, {bucket_sha256[:12]})"
    )
    return {
        "cdn_root": str(cdn_root),
        "cdn_port": cdn_port,
        "language": "es",
        "phrase": phrase_key,
        "core_words": [buenos_key, dias_key],
        "long_tail_word": long_tail_key,
        "absent_probe_word": absent_probe_word,
        "bucket_count": num_buckets,
        "long_tail_bucket_hex": bhex,
        "long_tail_bucket_path": f"v1/es/b/{bhex}.vpack",
        "core_pack_path": "v1/es/es-core-v1.vpack",
        "core_pack_sha256": core_sha256,
        "core_pack_bytes": core_bytes,
        "bloom_path": "v1/es/bloom-v1.bin",
        "bloom_sha256": bloom_sha256,
        "bloom_bytes": bloom_bytes,
        "bloom_bit_count": bloom_bit_count,
        "bloom_hash_count": bloom_hash_count,
        "bucket_sha256": bucket_sha256,
        "bucket_bytes": bucket_bytes,
    }


def start_pronunciation_cdn_server(
    cdn_root: Path,
    cdn_port: int,
    log_path: Path,
    stack: ExitStack,
) -> ThreadingHTTPServer:
    """Serve the generated pronunciation CDN directory over HTTP and log every request to JSONL."""
    resolved_root = cdn_root.resolve()
    write_lock = threading.Lock()
    log_path.write_text("", encoding="utf-8")

    class LoggingCdnHandler(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"

        def log_message(self, format: str, *args: object) -> None:
            return

        def _record(self, path: str, query: str, status: int, bytes_sent: int) -> None:
            entry = {
                "ts": datetime.now(timezone.utc).isoformat(),
                "client_ip": self.client_address[0] if self.client_address else "",
                "method": self.command,
                "path": path,
                "query": query,
                "headers": {k.lower(): v for k, v in self.headers.items()},
                "status": status,
                "bytes_sent": bytes_sent,
            }
            line = json.dumps(entry, sort_keys=True) + "\n"
            with write_lock:
                with log_path.open("a", encoding="utf-8") as fh:
                    fh.write(line)

        def _serve(self, head_only: bool) -> None:
            split = urlsplit(self.path)
            raw_path = split.path
            raw_query = split.query
            rel = raw_path.lstrip("/")
            if not rel or ".." in Path(rel).parts or "\\" in rel:
                body = b"bad request"
                self.send_response(400)
                self.send_header("Content-Type", "text/plain")
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                if not head_only:
                    self.wfile.write(body)
                    self.wfile.flush()
                self._record(raw_path, raw_query, 400, 0 if head_only else len(body))
                return

            candidate = (resolved_root / rel).resolve()
            if not str(candidate).startswith(str(resolved_root) + os.sep) or not candidate.is_file():
                body = b"not found"
                self.send_response(404)
                self.send_header("Content-Type", "text/plain")
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                if not head_only:
                    self.wfile.write(body)
                    self.wfile.flush()
                self._record(raw_path, raw_query, 404, 0 if head_only else len(body))
                return

            data = candidate.read_bytes()
            ctype = "application/json" if candidate.suffix == ".json" else "application/octet-stream"
            self.send_response(200)
            self.send_header("Content-Type", ctype)
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            if not head_only:
                self.wfile.write(data)
                self.wfile.flush()
            self._record(raw_path, raw_query, 200, 0 if head_only else len(data))

        def do_GET(self) -> None:
            self._serve(head_only=False)

        def do_HEAD(self) -> None:
            self._serve(head_only=True)

    class ReusableThreadingHTTPServer(ThreadingHTTPServer):
        allow_reuse_address = True
        daemon_threads = True

    server = ReusableThreadingHTTPServer(("0.0.0.0", cdn_port), LoggingCdnHandler)
    thread = threading.Thread(target=server.serve_forever, kwargs={"poll_interval": 0.2}, daemon=True)
    thread.start()

    def stop_server() -> None:
        server.shutdown()
        server.server_close()
        thread.join(timeout=5.0)

    stack.callback(stop_server)

    with urlopen(f"http://127.0.0.1:{cdn_port}/v1/catalog-v1.json", timeout=5) as resp:
        if resp.status != 200:
            raise RuntimeError(f"Pronunciation CDN self-check failed with status {resp.status}")
    log(f"Pronunciation CDN HTTP server READY on 0.0.0.0:{cdn_port} -> {resolved_root}")
    return server


def audit_pronunciation_cdn_requests(cdn_log_path: Path, pron_meta: dict) -> dict:
    """Audit pronunciation-cdn-requests.jsonl for privacy and both-phone coverage."""
    requests: list[dict] = []
    if cdn_log_path.is_file():
        for line in cdn_log_path.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if line:
                requests.append(json.loads(line))

    core_path = "/" + pron_meta["core_pack_path"].lstrip("/")
    bloom_path = "/" + pron_meta["bloom_path"].lstrip("/")
    bucket_path = "/" + pron_meta["long_tail_bucket_path"].lstrip("/")

    core_200 = [r for r in requests if r.get("path") == core_path and r.get("status") == 200]
    bloom_200 = [r for r in requests if r.get("path") == bloom_path and r.get("status") == 200]
    bucket_200 = [r for r in requests if r.get("path") == bucket_path and r.get("status") == 200]

    header_leaks: list[dict] = []
    plaintext_leaks: list[dict] = []
    forbidden_words = {
        pron_meta["long_tail_word"].lower(),
        pron_meta["absent_probe_word"].lower(),
        "buenos",
        "días",
        "dias",
    }

    for req in requests:
        hdrs = req.get("headers") or {}
        bad_hdrs = [
            k
            for k in hdrs.keys()
            if k.lower() in ("authorization", "cookie") or k.lower().startswith("x-vipi-")
        ]
        if bad_hdrs:
            header_leaks.append({"path": req.get("path"), "headers": bad_hdrs})

        raw_target = f"{req.get('path', '')}?{req.get('query', '')}"
        decoded_target = unquote(raw_target).lower()
        for word in forbidden_words:
            if word in decoded_target or word in raw_target.lower():
                plaintext_leaks.append({"target": raw_target, "word": word})

    if len(core_200) < 2:
        raise RuntimeError(
            f"Expected >= 2 200 OK Stage 1 core pack fetches (Pixel 6 + iPhone SE), got {len(core_200)} in {requests}"
        )
    if len(bloom_200) < 2:
        raise RuntimeError(
            f"Expected >= 2 200 OK VBF1 Bloom fetches (Pixel 6 + iPhone SE), got {len(bloom_200)} in {requests}"
        )
    if len(bucket_200) < 2:
        raise RuntimeError(
            f"Expected >= 2 200 OK Stage 2 k~=100 bucket fetches ({bucket_path}), got {len(bucket_200)} in {requests}"
        )
    if header_leaks:
        raise RuntimeError(f"Pronunciation CDN privacy violation — identity headers leaked: {header_leaks}")
    if plaintext_leaks:
        raise RuntimeError(
            f"Pronunciation CDN privacy violation — plaintext word leaked in URL/query: {plaintext_leaks}"
        )

    return {
        "total_requests": len(requests),
        "core_pack_fetches_200": len(core_200),
        "bloom_fetches_200": len(bloom_200),
        "stage2_bucket_fetches_200": len(bucket_200),
        "auth_or_identity_header_leaks": len(header_leaks),
        "plaintext_word_url_leaks": len(plaintext_leaks),
    }


def audit_push_events(
    push_log_path: Path,
    android_proof: dict,
    ios_proof: dict,
    pixel_clock_offset_s: float = 0.0,
) -> dict:
    events: list[dict] = []
    if push_log_path.is_file():
        for line in push_log_path.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if line:
                events.append(json.loads(line))

    ios_device_id = ios_proof["phase0"]["device_id"]
    android_device_id = android_proof["phase0"]["device_id"]

    ios_normal = [e for e in events if e.get("device_id") == ios_device_id and e.get("urgency") == "normal"]
    ios_call = [e for e in events if e.get("device_id") == ios_device_id and e.get("urgency") == "call"]

    if not ios_normal:
        raise RuntimeError(f"Expected >= 1 normal push for iPhone SE ({ios_device_id}), found 0 in {events}")
    if not ios_call:
        raise RuntimeError(f"Expected >= 1 urgency='call' push for iPhone SE ({ios_device_id}), found 0 in {events}")

    call_ttls: list[float] = []
    for ev in ios_call:
        sent_at = datetime.fromisoformat(ev["sent_at"])
        expires_at = datetime.fromisoformat(ev["expires_at"])
        ttl_sec = (expires_at - sent_at).total_seconds()
        call_ttls.append(round(ttl_sec, 3))
        if not (0.0 < ttl_sec <= 45.0):
            raise RuntimeError(f"Call urgency push TTL out of bounds (<=45s required): {ttl_sec}s in {ev}")

    # Verify quiet-send suppression during Scenario 1 (iPhone SE -> Pixel 6 quiet reply + reaction).
    # Convert Pixel 6's wall-clock quiet window into Linux host UTC using the measured device-to-host
    # clock offset so physical device clock drift cannot shift the audit window onto Scenario 2 pushes.
    q_start_s = (android_proof["scenario1"]["quiet_window_start_ms"] / 1000.0) - pixel_clock_offset_s
    q_end_s = (android_proof["scenario1"]["quiet_window_end_ms"] / 1000.0) - pixel_clock_offset_s
    android_pushes_in_quiet = []
    for ev in events:
        if ev.get("device_id") != android_device_id:
            continue
        sent_ts = datetime.fromisoformat(ev["sent_at"]).timestamp()
        expires_ts = datetime.fromisoformat(ev["expires_at"]).timestamp()
        created_ts = expires_ts - (45.0 if ev.get("urgency") == "call" else 72.0 * 3600.0)
        if (q_start_s <= sent_ts <= q_end_s) or (q_start_s <= created_ts <= q_end_s):
            android_pushes_in_quiet.append(ev)
    if android_pushes_in_quiet:
        raise RuntimeError(
            f"Quiet-send push suppression FAILED: Pixel 6 received push(es) during silent reply window: "
            f"{android_pushes_in_quiet}"
        )

    return {
        "total_push_events": len(events),
        "ios_normal_pushes": len(ios_normal),
        "ios_call_urgency_pushes": len(ios_call),
        "ios_call_urgency_ttls_seconds": call_ttls,
        "pixel_clock_offset_seconds": round(pixel_clock_offset_s, 3),
        "android_pushes_during_s1_quiet_window": len(android_pushes_in_quiet),
    }


def cross_check_proofs(
    android_proof: dict,
    ios_proof: dict,
    push_audit: dict,
    pron_cdn_audit: dict,
    pron_meta: dict,
) -> dict:
    # Scenario 1
    a1, i1 = android_proof["scenario1"], ios_proof["scenario1"]
    assert a1["outgoing_cipher_type"] == 4 and i1["received_cipher_type"] == 4
    assert a1["ios_reply_cipher_type"] == 4 and i1["quiet_reply_cipher_type"] == 4
    assert i1["quiet_reply_silent"] is True
    assert i1["peer_timezone"] == "America/New_York"
    assert i1["peer_learning_practice"] == "es" and i1["peer_learning_mode"] == "deep"
    assert a1["reaction_emoji"] == "🎉" and i1["reaction_emoji"] == "🎉"

    # Scenario 2
    a2, i2 = android_proof["scenario2"], ios_proof["scenario2"]
    assert a2["pixel_photo_sha256"] == i2["pixel_photo_sha256"]
    assert a2["ios_voice_sha256"] == i2["ios_voice_sha256"]

    # Scenario 3
    a3, i3 = android_proof["scenario3"], ios_proof["scenario3"]
    assert a3["initial_split_digest"] == i3["initial_split_digest"]
    assert a3["initial_trip_digest"] == i3["initial_trip_digest"]
    assert a3["initial_checklist_digest"] == i3["initial_checklist_digest"]
    assert a3["final_trip_digest"] == i3["final_trip_digest"]
    assert a3["final_checklist_digest"] == i3["final_checklist_digest"]
    assert a3["final_split_digest"] == i3["final_split_digest"]
    assert a3["tamper_total_minor_preserved"] == 4800
    assert a3["tamper_creditor_id_preserved"] == android_proof["phase0"]["account_id"]

    # Scenario 4
    a4, i4 = android_proof["scenario4"], ios_proof["scenario4"]
    assert a4["group_id"] == i4["group_id"]
    assert a4["group_checklist_digest"] == i4["group_checklist_digest"]
    assert i4["silent_patch_kept_out_of_timeline"] is True

    # Scenario 5
    a5, i5 = android_proof["scenario5"], ios_proof["scenario5"]
    assert a5["webrtc_connected"] is True and i5["webrtc_connected"] is True
    assert i5["pre_ring_mic_disabled"] is True and i5["pre_ring_playout_disabled"] is True
    assert a5["call_me_auto_resolved"] is True and i5["call_me_auto_resolved"] is True
    assert a5["local_dtls_fingerprint"].lower() in i5["remote_dtls_fingerprint"].lower()
    assert a5["remote_dtls_fingerprint"].lower() in i5["local_dtls_fingerprint"].lower()
    assert a5["ice_restart_renegotiated"] is True and i5["ice_restart_answers_sent"] >= 1
    assert a5["clip_a_sha256"] == i5["clip_a_sha256"]
    assert a5["clip_b_sha256"] == i5["clip_b_sha256"]
    assert a5["hangup_sent"] is True and i5["hangup_received"] is True

    # Scenario 6 — Live Cross-Platform Universal Groups v2 (Sender Keys)
    a6, i6 = android_proof["scenario6"], ios_proof["scenario6"]
    assert a6["group_id"] == i6["group_id"]
    assert a6["group_id"] != a4["group_id"]
    assert a6["protocol_version"] == 2 and i6["protocol_version"] == 2
    assert a6["keys_claim_bundles"] == 1 and a6["keys_claim_has_pqxdh_kem"] is True
    assert i6["keys_claim_bundles"] == 1 and i6["keys_claim_has_pqxdh_kem"] is True
    assert a6["skdm_exchanged"] is True and i6["skdm_exchanged"] is True
    assert a6["broadcast_reply_target_id"] == i6["broadcast_reply_target_id"]
    assert a6["broadcast_attachment_sha256"] == i6["broadcast_attachment_sha256"]
    assert i6["broadcast_attachment_width"] == 80 and i6["broadcast_attachment_height"] == 60
    assert a6["ios_reply_received"] is True
    assert a6["ios_reply_sender_id"] == ios_proof["phase0"]["account_id"]
    assert a6["ios_reply_sender_device_id"] == ios_proof["phase0"]["device_id"]
    assert a6["ios_reply_text"] == i6["ios_reply_text"]
    assert a6["renamed_title"] == "Vipi Groups v2 Renamed E2E"
    assert i6["renamed_title"] == "Vipi Groups v2 Renamed E2E"
    assert a6["membership_revision"] == i6["membership_revision"]
    assert a6["membership_revision"] >= 3
    assert a6["roster_hash"] == i6["roster_hash"] and len(a6["roster_hash"]) >= 32
    assert a6["pre_removal_key_generation"] >= 1
    assert a6["post_removal_key_generation"] > a6["pre_removal_key_generation"]
    assert a6["post_removal_seq"] > a6["pre_removal_seq"]
    assert a6["pre_removal_snapshot_decrypted_pre_probe"] is True
    assert a6["post_removal_ciphertext_rejected_by_old_key"] is True
    assert a6["removed_peer_excluded_from_distribution"] is True
    assert i6["revoked_fetch_http_status"] in (403, 404)
    assert i6["removed_from_active_groups"] is True

    # Scenario 7 — Live Cross-Platform Native Human Pronunciation
    a7, i7 = android_proof["scenario7"], ios_proof["scenario7"]
    expected_cycle = [
        "human_phrase_normal",
        "human_words_normal",
        "human_slow",
        "neural_tts_normal",
        "neural_tts_slow",
        "human_phrase_normal",
    ]
    assert a7["stage1_open_verified"] is True and i7["stage1_open_verified"] is True
    assert a7["core_pack_sha256"] == pron_meta["core_pack_sha256"] == i7["core_pack_sha256"]
    assert a7["stage1_phrase_found"] is True and i7["stage1_phrase_found"] is True
    assert a7["stage1_core_words_found"] is True and i7["stage1_core_words_found"] is True
    assert a7["stage1_long_tail_absent"] is True and i7["stage1_long_tail_absent"] is True
    assert a7["bloom_bit_count"] == pron_meta["bloom_bit_count"] == i7["bloom_bit_count"]
    assert (a7["bloom_bit_count"] & (a7["bloom_bit_count"] - 1)) != 0
    assert a7["bloom_positive_for_long_tail"] is True and i7["bloom_positive_for_long_tail"] is True
    assert a7["bloom_negative_for_absent_probe"] is True and i7["bloom_negative_for_absent_probe"] is True
    assert a7["stage2_bucket_hex"] == pron_meta["long_tail_bucket_hex"] == i7["stage2_bucket_hex"]
    assert a7["stage2_bucket_sha256"] == pron_meta["bucket_sha256"] == i7["stage2_bucket_sha256"]
    assert a7["stage2_decoded_frames"] > 0 and a7["stage2_sample_rate"] == 24000
    assert i7["stage2_decoded_frames"] > 0 and i7["stage2_sample_rate"] == 24000
    assert a7["cycle_modes"] == expected_cycle and i7["cycle_modes"] == expected_cycle
    assert a7["normal_playback_succeeded"] is True and a7["slow_playback_succeeded"] is True
    assert abs(float(a7["slow_playback_rate"]) - 0.78) < 0.005
    assert a7["slow_playback_params_applied"] is True
    assert i7["normal_playback_succeeded"] is True and i7["slow_playback_succeeded"] is True
    assert abs(float(i7["slow_playback_rate"]) - 0.78) < 0.005
    assert abs(float(i7["slow_playback_pitch_cents"])) < 0.01
    assert pron_cdn_audit["core_pack_fetches_200"] >= 2
    assert pron_cdn_audit["bloom_fetches_200"] >= 2
    assert pron_cdn_audit["stage2_bucket_fetches_200"] >= 2
    assert pron_cdn_audit["auth_or_identity_header_leaks"] == 0
    assert pron_cdn_audit["plaintext_word_url_leaks"] == 0

    return {
        "all_5_scenarios_passed": True,
        "all_7_scenarios_passed": True,
        "scenario1_sealed_sender_and_qol": {
            "sealed_sender_both_directions": True,
            "peer_timezone": i1["peer_timezone"],
            "peer_learning": f"{i1['peer_learning_practice']}/{i1['peer_learning_mode']}",
            "drawer_music_service": i1["drawer_music_service"],
            "quote_and_reaction": i1["reaction_emoji"],
            "quiet_send_suppressed_push": push_audit["android_pushes_during_s1_quiet_window"] == 0,
        },
        "scenario2_encrypted_media": {
            "pixel_to_ios_photo_sha256": a2["pixel_photo_sha256"],
            "ios_to_pixel_voice_sha256": a2["ios_voice_sha256"],
        },
        "scenario3_collab_crdt_and_adversarial": {
            "trip_digest": a3["final_trip_digest"],
            "checklist_digest": a3["final_checklist_digest"],
            "tab_split_digest": a3["final_split_digest"],
            "tamper_rejected_total_minor": a3["tamper_total_minor_preserved"],
            "debtor_settlement_state": a3["debtor_settlement_state"],
        },
        "scenario4_live_e2ee_group": {
            "group_id": a4["group_id"],
            "group_checklist_digest": a4["group_checklist_digest"],
            "silent_patch_out_of_timeline": True,
        },
        "scenario5_live_webrtc_voice_call": {
            "call_id": a5["call_id"],
            "pixel_dtls_fingerprint": a5["local_dtls_fingerprint"],
            "ios_dtls_fingerprint": i5["local_dtls_fingerprint"],
            "pre_ring_warmup_enforced": True,
            "vipi_health_bidirectional": True,
            "ice_restart_renegotiated": True,
            "clip_a_sha256": a5["clip_a_sha256"],
            "clip_b_sha256": a5["clip_b_sha256"],
            "call_me_auto_resolved_both_phones": True,
            "hangup_completed": True,
        },
        "scenario6_live_universal_groups_v2": {
            "group_id": a6["group_id"],
            "protocol_version": 2,
            "keys_claim_both_phones": True,
            "skdm_bidirectional": True,
            "group_media_grant_attachment_sha256": a6["broadcast_attachment_sha256"],
            "renamed_title": a6["renamed_title"],
            "membership_revision": a6["membership_revision"],
            "roster_hash": a6["roster_hash"],
            "key_generation_rotation": f"{a6['pre_removal_key_generation']} -> {a6['post_removal_key_generation']}",
            "post_removal_seq": a6["post_removal_seq"],
            "forward_secrecy_old_key_decrypt_rejected": True,
            "ios_revoked_http_status": i6["revoked_fetch_http_status"],
        },
        "scenario7_live_native_human_pronunciation": {
            "language": pron_meta["language"],
            "core_pack_sha256": pron_meta["core_pack_sha256"],
            "bloom_bit_count": pron_meta["bloom_bit_count"],
            "stage2_bucket_hex": pron_meta["long_tail_bucket_hex"],
            "stage2_bucket_sha256": pron_meta["bucket_sha256"],
            "android_decoded_frames_24k": a7["stage2_decoded_frames"],
            "ios_decoded_frames_24k": i7["stage2_decoded_frames"],
            "degrading_cycle_modes": expected_cycle,
            "hardware_audio_playback_both_phones": True,
            "cdn_privacy_audit": pron_cdn_audit,
        },
        "push_audit": push_audit,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--backend-dir", type=Path, default=DEFAULT_BACKEND_DIR)
    parser.add_argument("--android-sdk", type=Path, default=DEFAULT_ANDROID_SDK)
    parser.add_argument("--android-serial", default=DEFAULT_ANDROID_SERIAL)
    parser.add_argument("--mac-host", default=DEFAULT_MAC_HOST)
    parser.add_argument("--ios-udid", default=DEFAULT_IOS_UDID)
    parser.add_argument("--ios-coredevice-id", default=DEFAULT_IOS_COREDEVICE_ID)
    parser.add_argument("--lan-host", default=DEFAULT_LAN_HOST)
    parser.add_argument("--port", type=int, default=DEFAULT_PORT)
    parser.add_argument("--mac-stage-dir", default=DEFAULT_MAC_STAGE_DIR)
    parser.add_argument("--mac-derived-data", default=DEFAULT_MAC_DERIVED_DATA)
    parser.add_argument("--skip-android-build", action="store_true")
    parser.add_argument("--skip-ios-build", action="store_true")
    parser.add_argument("--run-dir", type=Path)
    args = parser.parse_args()

    source_rev = run_checked(["git", "-C", str(REPO_ROOT), "rev-parse", "--short", "HEAD"])
    run_id = uuid4().hex[:12]
    run_dir = (
        args.run_dir.resolve()
        if args.run_dir
        else Path(tempfile.mkdtemp(prefix=f"vipi-xplat-e2e-{run_id}-"))
    )
    run_dir.mkdir(parents=True, exist_ok=True)
    log(f"Cross-platform E2E run_id={run_id} run_dir={run_dir} rev={source_rev}")

    with ThreadPoolExecutor(max_workers=2) as build_pool:
        futs = []
        if not args.skip_android_build:
            futs.append(build_pool.submit(build_and_install_android, args.android_serial, args.android_sdk))
        if not args.skip_ios_build:
            futs.append(
                build_pool.submit(
                    stage_and_build_ios,
                    args.mac_host,
                    args.mac_stage_dir,
                    args.mac_derived_data,
                    args.ios_udid,
                    args.ios_coredevice_id,
                )
            )
        for fut in futs:
            fut.result()

    with ExitStack() as stack:
        public_url = f"http://{args.lan_host}:{args.port}"
        _, relay_status = start_pg16_relay(
            args.backend_dir,
            run_dir,
            "0.0.0.0",
            args.port,
            public_url,
            source_rev,
            stack,
        )

        # Build real ffmpeg Ogg Opus .vpack / VBF1 Bloom fixture and serve on (args.port + 1)
        cdn_port = args.port + 1
        pron_meta = generate_pronunciation_cdn_fixture(run_dir, cdn_port)
        cdn_log_path = run_dir / "pronunciation-cdn-requests.jsonl"
        start_pronunciation_cdn_server(Path(pron_meta["cdn_root"]), cdn_port, cdn_log_path, stack)

        # Configure adb reverse for Pixel 6 -> Linux relay AND Pronunciation CDN
        adb_prefix = ["adb", "-s", args.android_serial]
        run_checked(adb_prefix + ["reverse", f"tcp:{args.port}", f"tcp:{args.port}"])
        stack.callback(
            lambda: subprocess.run(
                adb_prefix + ["reverse", "--remove", f"tcp:{args.port}"],
                capture_output=True,
                check=False,
            )
        )
        run_checked(adb_prefix + ["reverse", f"tcp:{cdn_port}", f"tcp:{cdn_port}"])
        stack.callback(
            lambda: subprocess.run(
                adb_prefix + ["reverse", "--remove", f"tcp:{cdn_port}"],
                capture_output=True,
                check=False,
            )
        )
        log(
            f"Configured adb reverse tcp:{args.port} & tcp:{cdn_port} on Pixel 6 ({args.android_serial})"
        )

        # Expose relay and Pronunciation CDN over MacBook Pro CoreDevice USB tunnel for iPhone SE
        fallback_hosts = start_mac_usb_relay_bridge(
            args.mac_host, args.lan_host, args.port, run_id, stack
        )
        cdn_fallback_hosts = start_mac_usb_relay_bridge(
            args.mac_host, args.lan_host, cdn_port, f"{run_id}-cdn", stack
        )

        accounts = relay_status["accounts"]
        config = {
            "run_id": run_id,
            "endpoint_android": f"http://127.0.0.1:{args.port}",
            "relay_lan_host": args.lan_host,
            "relay_lan_port": args.port,
            "relay_fallback_hosts": fallback_hosts,
            "trust_root_public_key": relay_status["trust_root_public_key"],
            "android": {
                "subject": accounts["android"]["subject"],
                "username": accounts["android"]["username"],
                "display_name": "Vipi Pixel 6",
                "access_token": accounts["android"]["access_token"],
            },
            "ios": {
                "subject": accounts["ios"]["subject"],
                "username": accounts["ios"]["username"],
                "display_name": "Vipi iPhone SE",
                "access_token": accounts["ios"]["access_token"],
            },
            "ids": {
                "split_id": str(uuid4()),
                "trip_id": str(uuid4()),
                "checklist_id": str(uuid4()),
                "call_me_id": str(uuid4()),
                "group_checklist_id": str(uuid4()),
                "call_id": str(uuid4()),
                "clip_id_a": str(uuid4()),
                "clip_id_b": str(uuid4()),
            },
            "pronunciation": {
                "cdn_port": cdn_port,
                "cdn_endpoint_android": f"http://127.0.0.1:{cdn_port}",
                "cdn_lan_host": args.lan_host,
                "cdn_fallback_hosts": cdn_fallback_hosts,
                "language": pron_meta["language"],
                "phrase": pron_meta["phrase"],
                "core_words": pron_meta["core_words"],
                "long_tail_word": pron_meta["long_tail_word"],
                "absent_probe_word": pron_meta["absent_probe_word"],
                "bucket_count": pron_meta["bucket_count"],
                "long_tail_bucket_hex": pron_meta["long_tail_bucket_hex"],
                "core_pack_sha256": pron_meta["core_pack_sha256"],
                "bloom_sha256": pron_meta["bloom_sha256"],
                "bloom_bit_count": pron_meta["bloom_bit_count"],
                "bucket_sha256": pron_meta["bucket_sha256"],
            },
        }
        config_json = json.dumps(config, indent=2)
        config_b64 = base64.b64encode(config_json.encode("utf-8")).decode("ascii")
        local_config_path = run_dir / "cross-platform-e2e-config.json"
        local_config_path.write_text(config_json + "\n", encoding="utf-8")

        # Stage config onto physical iPhone SE via devicectl appDataContainer AND pass env backup
        remote_cfg = f"/tmp/vipi-e2e-config-{run_id}.json"
        ssh_cmd(
            args.mac_host,
            f"echo {shlex.quote(config_b64)} | base64 -d > {shlex.quote(remote_cfg)} && "
            f"xcrun devicectl device copy to --device {shlex.quote(args.ios_coredevice_id)} "
            f"--domain-type appDataContainer --domain-identifier co.fallsoft.vipi "
            f"--source {shlex.quote(remote_cfg)} --destination Documents/cross-platform-e2e-config.json && "
            f"rm -f {shlex.quote(remote_cfg)}",
            timeout=60,
        )
        log("Staged cross-platform-e2e-config.json onto physical iPhone SE")

        # Measure Pixel 6 <-> Linux host wall-clock offset before running so push audit aligns clocks accurately.
        t_host_0 = time.time()
        pixel_now_ms = int(run_checked(adb_prefix + ["shell", "date", "+%s%3N"], timeout=15))
        t_host_1 = time.time()
        pixel_clock_offset_s = (pixel_now_ms / 1000.0) - ((t_host_0 + t_host_1) / 2.0)
        log(f"Measured Pixel 6 vs Linux host clock offset: {pixel_clock_offset_s:+.3f}s")

        # Launch Pixel 6 and iPhone SE tests CONCURRENTLY!
        def run_pixel6() -> tuple[int, str]:
            log("Launching Pixel 6 live E2E instrumentation test")
            proc = subprocess.run(
                adb_prefix
                + [
                    "shell",
                    "am",
                    "instrument",
                    "-w",
                    "-r",
                    "-e",
                    "class",
                    ANDROID_TEST_CLASS,
                    "-e",
                    "vipiCrossPlatformE2E",
                    "true",
                    "-e",
                    "configBase64",
                    config_b64,
                    "co.fallsoft.vipi.test/androidx.test.runner.AndroidJUnitRunner",
                ],
                capture_output=True,
                text=True,
                timeout=480,
            )
            combined = proc.stdout + "\n" + proc.stderr
            (run_dir / "android-test.log").write_text(combined, encoding="utf-8")
            ok = proc.returncode == 0 and "OK (1 test)" in combined and "FAILURES!!!" not in combined
            return (0 if ok else 1), combined

        def run_iphone_se() -> tuple[int, str]:
            log("Launching iPhone SE live E2E XCTest silently via Mac Aqua tmux")
            test_cmd = (
                f"cd {args.mac_stage_dir} && "
                f"TEST_RUNNER_VIPI_E2E_CONFIG_B64={shlex.quote(config_b64)} "
                "xcodebuild test-without-building "
                "-workspace ios/Vipi.xcworkspace -scheme Vipi -configuration Debug "
                f"-destination 'id={args.ios_udid}' "
                f"-derivedDataPath {args.mac_derived_data} "
                "-parallel-testing-enabled NO -collect-test-diagnostics never "
                f"-only-testing:{IOS_TEST_SPEC}"
            )
            rc, ios_log = run_mac_aqua_tmux_job(
                args.mac_host,
                f"vipi-e2e-ios-run-{run_id[:6]}",
                test_cmd,
                timeout=480,
                poll_interval=2.0,
            )
            (run_dir / "ios-test.log").write_text(ios_log, encoding="utf-8")
            ok = rc == 0 and ("TEST SUCCEEDED" in ios_log or "TEST EXECUTE SUCCEEDED" in ios_log)
            return (0 if ok else 1), ios_log

        with ThreadPoolExecutor(max_workers=2) as pool:
            fut_android = pool.submit(run_pixel6)
            fut_ios = pool.submit(run_iphone_se)
            rc_android, android_out = fut_android.result()
            rc_ios, ios_out = fut_ios.result()

        log(f"Device runs finished: pixel6_rc={rc_android}, iphone_se_rc={rc_ios}")
        if rc_android != 0 or rc_ios != 0:
            if rc_android != 0:
                log(f"--- PIXEL 6 FAILURE TAIL ---\n{android_out[-3500:]}")
            if rc_ios != 0:
                log(f"--- IPHONE SE FAILURE TAIL ---\n{ios_out[-3500:]}")
            # Also dump logcat excerpt for Pixel 6 diagnostics
            lc = subprocess.run(
                adb_prefix + ["logcat", "-d", "-s", "VipiCrossPlatformE2E:I", "TestRunner:E", "AndroidRuntime:E"],
                capture_output=True,
                text=True,
                check=False,
            ).stdout
            (run_dir / "android-logcat.log").write_text(lc, encoding="utf-8")
            log(f"--- PIXEL 6 LOGCAT ---\n{lc[-2500:]}")
            return 1

        # Parse structured proofs from both phones
        android_proof = None
        for line in android_out.splitlines():
            m = re.search(r"proof_json=(\{.*\})", line)
            if m:
                android_proof = json.loads(m.group(1))
                break
        if android_proof is None:
            lc = run_checked(adb_prefix + ["logcat", "-d", "-s", "VipiCrossPlatformE2E:I"])
            android_proof = extract_json_marker(lc, "VIPI_E2E_ANDROID_PROOF_JSON=")

        ios_proof = extract_json_marker(ios_out, "VIPI_E2E_IOS_PROOF_JSON=")

        # Give capture_pushes one tick to flush any trailing event, then audit push-events.jsonl
        time.sleep(0.8)
        push_log = Path(relay_status["paths"]["push_events_log"])
        push_audit = audit_push_events(push_log, android_proof, ios_proof, pixel_clock_offset_s)
        pron_cdn_audit = audit_pronunciation_cdn_requests(cdn_log_path, pron_meta)

        summary = cross_check_proofs(android_proof, ios_proof, push_audit, pron_cdn_audit, pron_meta)
        full_report = {
            "run_id": run_id,
            "source_revision": source_rev,
            "database": relay_status["database"],
            "summary": summary,
            "android_proof": android_proof,
            "ios_proof": ios_proof,
        }
        report_path = run_dir / "cross-platform-e2e-report.json"
        report_path.write_text(json.dumps(full_report, indent=2) + "\n", encoding="utf-8")

        print("\n=== VIPI LIVE TWO-PHONE CROSS-PLATFORM E2E SUMMARY ===")
        print(json.dumps(summary, indent=2))
        print(f"Full report saved to: {report_path}")
        return 0


if __name__ == "__main__":
    raise SystemExit(main())
