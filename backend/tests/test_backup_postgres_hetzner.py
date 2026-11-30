"""Unit tests for ops/backup-postgres-hetzner.py."""

from datetime import UTC, datetime
import importlib.util
from pathlib import Path
import sys
import pytest

MODULE_PATH = Path(__file__).resolve().parents[2] / "ops/backup-postgres-hetzner.py"
SPEC = importlib.util.spec_from_file_location("backup_postgres_hetzner", MODULE_PATH)
assert SPEC is not None and SPEC.loader is not None
BACKUP = importlib.util.module_from_spec(SPEC)
sys.modules[SPEC.name] = BACKUP
SPEC.loader.exec_module(BACKUP)


def test_manifest_roundtrip_and_tamper_detection(tmp_path):
    archive = tmp_path / "vipi-pg-20261130T034500Z.dump.age"
    archive.write_bytes(b"encrypted-postgres-dump-payload")
    ts = datetime(2026, 11, 30, 3, 45, 0, tzinfo=UTC)

    manifest = BACKUP.build_manifest(archive.name, archive, ts)
    assert manifest["archive"] == archive.name
    assert manifest["bytes"] == len(b"encrypted-postgres-dump-payload")
    assert manifest["createdAt"] == "2026-11-30T03:45:00Z"

    BACKUP.verify_manifest(manifest, archive)

    archive.write_bytes(b"tampered-postgres-dump-payload!")
    with pytest.raises(ValueError, match="checksum mismatch"):
        BACKUP.verify_manifest(manifest, archive)


def test_retention_pruning_always_keeps_newest_snapshot():
    now = datetime(2026, 11, 30, 4, 0, 0, tzinfo=UTC)
    files = [
        "vipi-pg-20261001T034500Z.dump.age",
        "vipi-pg-20261015T034500Z.dump.age",
        "vipi-pg-20261125T034500Z.dump.age",
        "vipi-pg-20261130T034500Z.dump.age",
        "vipi-pg-20261001T034500Z.manifest.json",
        "unrelated.txt",
    ]
    expired = BACKUP.select_expired_snapshots(files, now=now, retention_days=30)
    assert expired == [
        "vipi-pg-20261001T034500Z.dump.age",
        "vipi-pg-20261015T034500Z.dump.age",
    ]

    # Even if the only snapshot is older than retention, never prune the sole copy.
    only_old = ["vipi-pg-20260901T034500Z.dump.age"]
    assert BACKUP.select_expired_snapshots(only_old, now=now, retention_days=30) == []


def test_sftp_command_enforces_strict_host_keys_and_batch_mode(tmp_path):
    cfg = BACKUP.StorageBoxConfig(
        database_url="postgresql:///vipi",
        sftp_host="u123456.your-storagebox.de",
        sftp_user="u123456",
        sftp_port=23,
        ssh_identity=tmp_path / "id_ed25519",
        remote_dir="vipi-postgres",
        known_hosts=tmp_path / "known_hosts",
    )
    cmd = BACKUP._sftp_cmd(cfg)
    assert cmd[:4] == ["sftp", "-b", "-", "-P"]
    assert "23" in cmd
    assert "BatchMode=yes" in cmd
    assert "StrictHostKeyChecking=yes" in cmd
    assert f"UserKnownHostsFile={tmp_path / 'known_hosts'}" in cmd
    assert cmd[-1] == "u123456@u123456.your-storagebox.de"
