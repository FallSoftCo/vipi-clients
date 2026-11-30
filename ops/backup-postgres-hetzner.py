#!/usr/bin/env python3
"""Encrypted off-host PostgreSQL backup and restore drill for Hetzner Storage Box.

Uses `pg_dump --format=custom`, client-side encryption via `age` (pubkey recipient
for backup; identity file only during restore drills), SHA-256 manifests, and
key-authenticated SFTP (port 23) to a Hetzner Storage Box.
"""

from __future__ import annotations

import argparse
from dataclasses import dataclass
from datetime import UTC, datetime, timedelta
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

SNAPSHOT_RE = re.compile(r"^vipi-pg-(\d{8}T\d{6}Z)\.dump\.age$")


@dataclass(frozen=True)
class StorageBoxConfig:
    database_url: str
    sftp_host: str
    sftp_user: str
    sftp_port: int
    ssh_identity: Path
    remote_dir: str
    age_recipient_file: Path | None = None
    age_identity_file: Path | None = None
    retention_days: int = 30
    known_hosts: Path | None = None


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def parse_snapshot_timestamp(filename: str) -> datetime | None:
    match = SNAPSHOT_RE.fullmatch(filename)
    if not match:
        return None
    return datetime.strptime(match.group(1), "%Y%m%dT%H%M%SZ").replace(tzinfo=UTC)


def select_expired_snapshots(
    filenames: list[str], *, now: datetime, retention_days: int
) -> list[str]:
    cutoff = now.astimezone(UTC) - timedelta(days=retention_days)
    parsed = []
    for name in filenames:
        ts = parse_snapshot_timestamp(name)
        if ts is not None:
            parsed.append((ts, name))
    parsed.sort(key=lambda item: item[0])
    # Always retain at least the newest valid snapshot even if the clock jumps.
    if len(parsed) <= 1:
        return []
    return [name for ts, name in parsed[:-1] if ts < cutoff]


def build_manifest(archive_name: str, archive_path: Path, created_at: datetime) -> dict:
    return {
        "schemaVersion": 1,
        "archive": archive_name,
        "bytes": archive_path.stat().st_size,
        "sha256": sha256_file(archive_path),
        "createdAt": created_at.astimezone(UTC)
        .isoformat(timespec="seconds")
        .replace("+00:00", "Z"),
    }


def verify_manifest(manifest: dict, archive_path: Path) -> None:
    actual_bytes = archive_path.stat().st_size
    actual_sha = sha256_file(archive_path)
    if actual_bytes != manifest.get("bytes") or actual_sha != manifest.get("sha256"):
        raise ValueError(
            f"Backup checksum mismatch for {archive_path.name}: "
            f"expected ({manifest.get('bytes')}, {manifest.get('sha256')}), "
            f"got ({actual_bytes}, {actual_sha})"
        )


def _sftp_cmd(cfg: StorageBoxConfig) -> list[str]:
    cmd = [
        "sftp",
        "-b",
        "-",
        "-P",
        str(cfg.sftp_port),
        "-i",
        str(cfg.ssh_identity),
        "-o",
        "BatchMode=yes",
        "-o",
        "StrictHostKeyChecking=yes",
    ]
    if cfg.known_hosts is not None:
        cmd.extend(["-o", f"UserKnownHostsFile={cfg.known_hosts}"])
    cmd.append(f"{cfg.sftp_user}@{cfg.sftp_host}")
    return cmd


def _run_sftp(cfg: StorageBoxConfig, batch: str) -> str:
    proc = subprocess.run(
        _sftp_cmd(cfg),
        input=batch,
        text=True,
        capture_output=True,
        check=True,
    )
    return proc.stdout


def _list_remote_files(cfg: StorageBoxConfig) -> list[str]:
    out = _run_sftp(cfg, f"cd {cfg.remote_dir}\nls -1\n")
    names = []
    for line in out.splitlines():
        token = line.strip()
        if not token or token.startswith("sftp>"):
            continue
        names.append(Path(token).name)
    return names


def run_backup(cfg: StorageBoxConfig, *, now: datetime | None = None) -> dict:
    if cfg.age_recipient_file is None:
        raise ValueError("age_recipient_file is required for backup encryption")
    ts = (now or datetime.now(UTC)).astimezone(UTC)
    stamp = ts.strftime("%Y%m%dT%H%M%SZ")
    archive_name = f"vipi-pg-{stamp}.dump.age"
    manifest_name = f"vipi-pg-{stamp}.manifest.json"

    with tempfile.TemporaryDirectory(prefix="vipi-pg-backup-") as tmp:
        os.chmod(tmp, 0o700)
        raw_dump = Path(tmp) / "plain.dump"
        encrypted = Path(tmp) / archive_name
        manifest_path = Path(tmp) / manifest_name

        subprocess.run(
            [
                "pg_dump",
                "--format=custom",
                "--no-owner",
                "--no-privileges",
                f"--file={raw_dump}",
                cfg.database_url,
            ],
            check=True,
        )
        subprocess.run(
            [
                "age",
                "--encrypt",
                "-R",
                str(cfg.age_recipient_file),
                "-o",
                str(encrypted),
                str(raw_dump),
            ],
            check=True,
        )
        raw_dump.unlink()

        manifest = build_manifest(archive_name, encrypted, ts)
        manifest_path.write_text(
            json.dumps(manifest, indent=2) + "\n", encoding="utf-8"
        )

        batch = (
            f"-mkdir {cfg.remote_dir}\n"
            f"cd {cfg.remote_dir}\n"
            f"put {encrypted} {archive_name}.tmp\n"
            f"rename {archive_name}.tmp {archive_name}\n"
            f"put {manifest_path} {manifest_name}.tmp\n"
            f"rename {manifest_name}.tmp {manifest_name}\n"
        )
        _run_sftp(cfg, batch)

        remote_files = _list_remote_files(cfg)
        expired = select_expired_snapshots(
            remote_files, now=ts, retention_days=cfg.retention_days
        )
        if expired:
            rm_lines = [f"cd {cfg.remote_dir}"]
            for old_archive in expired:
                rm_lines.append(f"-rm {old_archive}")
                old_manifest = old_archive.replace(".dump.age", ".manifest.json")
                rm_lines.append(f"-rm {old_manifest}")
            _run_sftp(cfg, "\n".join(rm_lines) + "\n")

        return {"uploaded": manifest, "pruned": expired}


def run_restore_drill(cfg: StorageBoxConfig, *, admin_db_url: str) -> dict:
    if cfg.age_identity_file is None:
        raise ValueError("age_identity_file is required for restore verification")
    remote_files = _list_remote_files(cfg)
    snapshots = sorted(
        (
            (ts, name)
            for name in remote_files
            if (ts := parse_snapshot_timestamp(name)) is not None
        ),
        key=lambda item: item[0],
    )
    if not snapshots:
        raise RuntimeError(f"No snapshots found in {cfg.remote_dir}")
    _, latest_archive = snapshots[-1]
    latest_manifest = latest_archive.replace(".dump.age", ".manifest.json")
    drill_db = f"vipi_restore_drill_{datetime.now(UTC).strftime('%Y%m%d%H%M%S')}"

    with tempfile.TemporaryDirectory(prefix="vipi-pg-restore-") as tmp:
        os.chmod(tmp, 0o700)
        enc_path = Path(tmp) / latest_archive
        man_path = Path(tmp) / latest_manifest
        dec_path = Path(tmp) / "restored.dump"

        _run_sftp(
            cfg,
            f"cd {cfg.remote_dir}\n"
            f"get {latest_archive} {enc_path}\n"
            f"get {latest_manifest} {man_path}\n",
        )
        manifest = json.loads(man_path.read_text(encoding="utf-8"))
        verify_manifest(manifest, enc_path)

        subprocess.run(
            [
                "age",
                "--decrypt",
                "-i",
                str(cfg.age_identity_file),
                "-o",
                str(dec_path),
                str(enc_path),
            ],
            check=True,
        )

        subprocess.run(
            [
                "psql",
                admin_db_url,
                "-v",
                "ON_ERROR_STOP=1",
                "-c",
                f"CREATE DATABASE {drill_db};",
            ],
            check=True,
        )
        try:
            target_url = re.sub(r"/[^/?]+(\?.*)?$", f"/{drill_db}\\1", admin_db_url)
            subprocess.run(
                [
                    "pg_restore",
                    "--no-owner",
                    "--no-privileges",
                    "-d",
                    target_url,
                    str(dec_path),
                ],
                check=True,
            )
            alembic_rev = subprocess.check_output(
                [
                    "psql",
                    target_url,
                    "-t",
                    "-A",
                    "-c",
                    "SELECT version_num FROM alembic_version;",
                ],
                text=True,
            ).strip()
            user_count = int(
                subprocess.check_output(
                    [
                        "psql",
                        target_url,
                        "-t",
                        "-A",
                        "-c",
                        "SELECT count(*) FROM users;",
                    ],
                    text=True,
                ).strip()
            )
            return {
                "verified": True,
                "archive": latest_archive,
                "alembic_version": alembic_rev,
                "users_table_rows": user_count,
            }
        finally:
            subprocess.run(
                [
                    "psql",
                    admin_db_url,
                    "-v",
                    "ON_ERROR_STOP=1",
                    "-c",
                    f"DROP DATABASE IF EXISTS {drill_db} WITH (FORCE);",
                ],
                check=False,
            )


def load_config(path: Path) -> StorageBoxConfig:
    raw = json.loads(path.read_text(encoding="utf-8"))
    return StorageBoxConfig(
        database_url=raw["database_url"],
        sftp_host=raw["sftp_host"],
        sftp_user=raw["sftp_user"],
        sftp_port=int(raw.get("sftp_port", 23)),
        ssh_identity=Path(raw["ssh_identity"]),
        remote_dir=raw.get("remote_dir", "vipi-postgres"),
        age_recipient_file=(
            Path(raw["age_recipient_file"]) if raw.get("age_recipient_file") else None
        ),
        age_identity_file=(
            Path(raw["age_identity_file"]) if raw.get("age_identity_file") else None
        ),
        retention_days=int(raw.get("retention_days", 30)),
        known_hosts=Path(raw["known_hosts"]) if raw.get("known_hosts") else None,
    )


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Vipi encrypted PostgreSQL backup & restore drill for Hetzner Storage Box."
    )
    parser.add_argument("--config", type=Path, required=True, help="JSON config path")
    sub = parser.add_subparsers(dest="command", required=True)
    sub.add_parser(
        "backup", help="Create, encrypt, upload, and prune PostgreSQL backup"
    )
    drill = sub.add_parser(
        "verify-restore",
        help="Download latest backup, verify SHA-256, decrypt, and test-restore into a disposable DB",
    )
    drill.add_argument(
        "--admin-db-url",
        required=True,
        help="Local PostgreSQL admin URL (e.g. postgresql:///postgres) for creating/dropping the drill DB",
    )
    args = parser.parse_args(argv)
    cfg = load_config(args.config)
    if args.command == "backup":
        result = run_backup(cfg)
    else:
        result = run_restore_drill(cfg, admin_db_url=args.admin_db_url)
    print(json.dumps(result, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
