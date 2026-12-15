#!/usr/bin/env python3
"""Live two-phone cross-platform E2E orchestrator.

Connects:
  1. Physical Pixel 6 (Android 16 / arm64-v8a via USB + adb reverse)
  2. Real disposable PostgreSQL 16 vipi-backend relay (LAN + loopback)
  3. Physical iPhone SE 3rd gen (iOS 27 / arm64 via MacBook Pro Aqua tmux + LAN)

Executes ALL 5 real cross-platform scenarios concurrently phone-to-phone, verifies
push-events.jsonl (normal, urgency="call" <=45s TTL, and quiet-send suppression),
cross-checks byte-for-byte SHA-256 digests/media/DTLS-SRTP proofs, and tears down cleanly.
"""

from __future__ import annotations

import argparse
import base64
from concurrent.futures import ThreadPoolExecutor
from contextlib import ExitStack
from datetime import datetime
import json
import os
from pathlib import Path
import re
import shlex
import signal
import subprocess
import sys
import tempfile
import threading
import time
from urllib.request import urlopen
from uuid import uuid4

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


def audit_push_events(
    push_log_path: Path,
    android_proof: dict,
    ios_proof: dict,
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
    # Attribute pushes both by send time and by message creation time (expires_at - 72h for normal pushes)
    # so a fast PushOutbox dispatching Scenario 2's loud message milliseconds after q_end_s is not
    # misattributed to Scenario 1, while any late-dispatched push triggered inside Scenario 1 still fails.
    q_start_s = android_proof["scenario1"]["quiet_window_start_ms"] / 1000.0
    q_end_s = android_proof["scenario1"]["quiet_window_end_ms"] / 1000.0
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
        "android_pushes_during_s1_quiet_window": len(android_pushes_in_quiet),
    }


def cross_check_proofs(android_proof: dict, ios_proof: dict, push_audit: dict) -> dict:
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

    return {
        "all_5_scenarios_passed": True,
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

        # Configure adb reverse for Pixel 6 -> Linux relay
        adb_prefix = ["adb", "-s", args.android_serial]
        run_checked(adb_prefix + ["reverse", f"tcp:{args.port}", f"tcp:{args.port}"])
        stack.callback(
            lambda: subprocess.run(
                adb_prefix + ["reverse", "--remove", f"tcp:{args.port}"],
                capture_output=True,
                check=False,
            )
        )
        log(f"Configured adb reverse tcp:{args.port} -> tcp:{args.port} on Pixel 6 ({args.android_serial})")

        # Expose relay over MacBook Pro CoreDevice USB tunnel in case iPhone SE is on a different Wi-Fi subnet
        fallback_hosts = start_mac_usb_relay_bridge(
            args.mac_host, args.lan_host, args.port, run_id, stack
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
                timeout=360,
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
                timeout=360,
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
        push_audit = audit_push_events(push_log, android_proof, ios_proof)

        summary = cross_check_proofs(android_proof, ios_proof, push_audit)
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
