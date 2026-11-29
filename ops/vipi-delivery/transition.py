"""Human-operated transition from the canonical API to separate delivery roles."""

import argparse
import fcntl
import grp
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import socket
import subprocess
import sys
import tempfile
import time
from urllib.request import urlopen

HOST = "fallsoft-production-20261106"
OLD = Path("/opt/vipi-canonical-business-20261128-r01")
NEW = Path("/opt/vipi-split-delivery-20261129-r01")
OLD_UNIT = "vipi-canonical-business.service"
UNIT_DIR = Path("/etc/systemd/system")
VHOST = Path("/etc/nginx/conf.d/vipi-private-production.conf")
PORTS = {"http": 26451, "foreground": 26452}
ORIGINAL = {
    "vhost": "21a0793c8845f3358a546fc00e571dffbb83ceab53f21a96c9b02273b8fb4989",
    "unit": "153e11ac40cf2842db7772ba2947b9d639167eec46d1e4b34cf571bcce85c714",
    "open": "d84c764cdb845f3a9232a1abf15403c496c203ab7875ac1fe847c474a97e4f7a",
}


def require(condition, explanation):
    if not condition:
        raise RuntimeError(explanation)


def digest(content):
    return hashlib.sha256(content).hexdigest()


def command(*args):
    return subprocess.run(
        args, text=True, capture_output=True, check=True
    ).stdout.strip()


def event(root, name, data):
    path = root / (name + ".json")
    with path.open("x") as file:
        json.dump({"at": time.time(), **data}, file, indent=2)
        file.flush()
        os.fsync(file.fileno())


def write_new(path, data, *, mode=0o644, gid=0):
    with path.open("xb") as file:
        os.fchown(file.fileno(), 0, gid)
        os.fchmod(file.fileno(), mode)
        file.write(data)
        file.flush()
        os.fsync(file.fileno())


def unit_name(role):
    return f"vipi-delivery-{role}.service"


def identity(unit):
    lines = command("systemctl", "show", unit, "-p", "MainPID,InvocationID,ActiveState")
    return dict(line.split("=", 1) for line in lines.splitlines())


def current_nginx():
    return command("systemctl", "show", "nginx", "-p", "MainPID", "--value")


def change_once(source, old, new):
    require(source.count(old) == 1, "Unexpected predecessor format: " + old)
    return source.replace(old, new)


def edge_after(before):
    event_line = '"~^GET:/v1/events$"'
    result = before.replace("127.0.0.1:26448;", f"127.0.0.1:{PORTS['http']};")
    return change_once(
        result,
        f"{event_line} 127.0.0.1:{PORTS['http']};",
        f"{event_line} 127.0.0.1:{PORTS['foreground']};",
    )


def rendered_unit(source, role):
    runtime = f"vipi-delivery-{role}"
    result = source.replace(str(OLD) + "/runtime", str(NEW) + "/runtime")
    result = result.replace(str(OLD) + "/launcher", str(NEW) + "/launcher")
    result = change_once(
        result,
        f"EnvironmentFile={OLD}/features.env",
        f"EnvironmentFile={NEW}/features.env",
    )
    result = change_once(
        result,
        "RuntimeDirectory=vipi-canonical-business",
        f"RuntimeDirectory={runtime}",
    )
    result = change_once(
        result,
        "ReadWritePaths=/run/vipi-canonical-business /var/lib/vipi-media",
        f"ReadWritePaths=/run/{runtime}"
        + (" /var/lib/vipi-media" if role == "http" else ""),
    )
    result = change_once(
        result,
        "business:create --host 127.0.0.1 --port 26448 --workers 2 --limit-concurrency 32",
        f"split:create --host 127.0.0.1 --port {PORTS[role]}"
        + (
            " --workers 2 --limit-concurrency 384" if role == "http" else " --workers 4"
        ),
    )
    result = change_once(result, "--ws-max-size 512", "--ws-max-size 98304")
    if role == "foreground":
        result = change_once(result, "MemoryMax=768M", "MemoryMax=1280M")
        result = change_once(result, "CPUQuota=200%", "CPUQuota=300%")
    result = change_once(
        result, "UMask=0077", f"UMask=0077\nEnvironment=VIPI_SPLIT_ROLE={role}"
    )
    return change_once(
        result,
        "Description=Vipi canonical message delivery",
        f"Description=Vipi delivery {role}",
    )


def old_configuration():
    before = VHOST.read_bytes()
    require(digest(before) == ORIGINAL["vhost"], "Public route preimage changed")
    return before


def original_unit():
    unit = (UNIT_DIR / OLD_UNIT).read_bytes()
    require(
        digest(unit) == ORIGINAL["unit"], "Original unit differs from reviewed image"
    )
    require(
        digest((OLD / "admission/opened").read_bytes()) == ORIGINAL["open"],
        "Feature authority changed",
    )
    require(not (OLD / "admission/drain").exists(), "Existing writer is draining")
    return unit.decode()


def prerequisites():
    check = command(
        "runuser",
        "-u",
        "postgres",
        "--",
        "psql",
        "-XAtq",
        "-d",
        "vipi_delivery_20261107_r05",
        "-c",
        "SELECT version_num FROM alembic_version;"
        "SELECT current_setting('max_connections')::int-"
        "current_setting('superuser_reserved_connections')::int-count(*) "
        "FROM pg_stat_activity WHERE backend_type='client backend';",
    ).splitlines()
    require(
        len(check) == 2 and check[0] == "20261126_01" and int(check[1]) >= 52,
        "Unexpected schema or insufficient PostgreSQL overlap budget",
    )
    for unit in ("apt-daily.service", "apt-daily-upgrade.service"):
        require(
            identity(unit)["ActiveState"] not in ("active", "activating"),
            "APT is active",
        )
    for pathname in (
        "/var/lib/dpkg/lock",
        "/var/lib/dpkg/lock-frontend",
        "/var/lib/apt/lists/lock",
        "/var/cache/apt/archives/lock",
    ):
        with open(pathname, "r+") as file:
            fcntl.lockf(file, fcntl.LOCK_EX | fcntl.LOCK_NB)
    memory_kib = int(
        next(
            line.split()[1]
            for line in Path("/proc/meminfo").read_text().splitlines()
            if line.startswith("MemAvailable:")
        )
    )
    require(
        memory_kib > 6 * 1024**2 and shutil.disk_usage("/").free > 24 * 1024**3,
        "Insufficient overlap resources",
    )
    return {
        "database_head": check[0],
        "regular_slots": int(check[1]),
        "memory_kib": memory_kib,
    }


def status_code(port, path):
    from urllib.error import HTTPError

    try:
        with urlopen(f"http://127.0.0.1:{port}{path}", timeout=3) as response:
            return response.status
    except HTTPError as error:
        return error.code


def healthy():
    for _ in range(20):
        try:
            if all(
                status_code(port, "/health/ready") == 200 for port in PORTS.values()
            ):
                break
        except OSError:
            pass
        time.sleep(0.5)
    else:
        raise RuntimeError("Delivery roles did not become healthy")
    require(
        status_code(PORTS["http"], "/v1/messages/pending") == 401,
        "HTTP role contract changed",
    )
    require(
        status_code(PORTS["foreground"], "/v1/messages/pending") == 404,
        "Gateway exposed HTTP routes",
    )
    # The incumbent private allowlist includes GET /v1/me. Public profile
    # routing is independent of this private signed-out compatibility check.
    require(
        status_code(PORTS["http"], "/v1/me") == 401, "Private profile contract changed"
    )
    require(
        status_code(PORTS["http"], "/v1/not-a-route") == 404, "HTTP allowlist changed"
    )


def stage(root):
    before = old_configuration()
    unit = original_unit()
    reserve = prerequisites()
    require(not NEW.exists() and not NEW.is_symlink(), "Release already exists")
    require(identity(OLD_UNIT)["ActiveState"] == "active", "Original role is unhealthy")
    for role, port in PORTS.items():
        require(not (UNIT_DIR / unit_name(role)).exists(), "Unit already exists")
        require(
            not command("ss", "-ltnH", f"( sport = :{port} )"), "Private port is in use"
        )
    require(
        (root / "source/vipi").is_dir() and (root / "split.py").is_file(),
        "Missing reviewed input",
    )
    event(root, "stage-intent", reserve)
    gid = grp.getgrnam("vipi").gr_gid
    NEW.mkdir(mode=0o750)
    os.chown(NEW, 0, gid)
    NEW.chmod(0o750)
    command("cp", "-a", "--reflink=auto", str(OLD / "runtime"), str(NEW / "runtime"))
    old_module = NEW / "runtime/deps/vipi"
    require(
        old_module.is_dir() and not old_module.is_symlink(), "Unexpected package layout"
    )
    shutil.rmtree(old_module)  # This is a new release copy only.
    shutil.copytree(root / "source/vipi", old_module)
    for path in [old_module, *old_module.rglob("*")]:
        require(not path.is_symlink(), "Unexpected link in source package")
        os.chown(path, 0, gid)
        path.chmod(0o750 if path.is_dir() else 0o640)
    command("cp", "-a", "--reflink=auto", str(OLD / "launcher"), str(NEW / "launcher"))
    launcher = NEW / "launcher/bounded_app.py"
    smaller_pool = change_once(
        launcher.read_text(),
        "pool_size=3, max_overflow=2",
        "pool_size=1, max_overflow=1 if os.environ['VIPI_SPLIT_ROLE']=='foreground' else 3",
    )
    launcher.write_text(
        change_once(
            smaller_pool,
            "'vipi-'+generation+'-api'",
            "'vipi-split-'+os.environ['VIPI_SPLIT_ROLE']",
        )
    )
    write_new(
        NEW / "launcher/split.py", (root / "split.py").read_bytes(), mode=0o640, gid=gid
    )
    settings = (OLD / "features.env").read_bytes()
    require(
        b"VIPI_DELIVERY_STREAM_ENABLED=" not in settings,
        "Unexpected existing stream setting",
    )
    write_new(
        NEW / "features.env",
        settings.rstrip()
        + b"\nVIPI_DELIVERY_STREAM_ENABLED=true\nVIPI_FOREGROUND_CONNECTIONS_PER_WORKER=2000\n",
        mode=0o640,
        gid=gid,
    )
    for role in PORTS:
        write_new(UNIT_DIR / unit_name(role), rendered_unit(unit, role).encode())
    write_new(root / "before.conf", before, mode=0o600)
    write_new(root / "after.conf", edge_after(before.decode()).encode(), mode=0o600)
    command("systemctl", "daemon-reload")
    for role in PORTS:
        command("systemctl", "start", unit_name(role))
    healthy()
    event(
        root,
        "stage-complete",
        {"services": {role: identity(unit_name(role)) for role in PORTS}},
    )


def deploy(root):
    require((root / "stage-complete.json").is_file(), "No original successful stage")
    before = old_configuration()
    after = (root / "after.conf").read_bytes()
    require(
        edge_after(before.decode()).encode() == after, "Unexpected public route change"
    )
    healthy()
    nginx_before = current_nginx()
    event(
        root,
        "cutover-intent",
        {
            "before": digest(before),
            "after": digest(after),
            "nginx": nginx_before,
            "old": identity(OLD_UNIT),
        },
    )
    replace_config(after)
    try:
        command("nginx", "-t")
    except subprocess.CalledProcessError:
        replace_config(before)
        raise
    event(root, "reload-intent", {"nginx": nginx_before})
    command("systemctl", "reload", "nginx")
    require(current_nginx() == nginx_before, "Unexpected Nginx master change")
    for role in PORTS:
        command("systemctl", "enable", "--no-reload", unit_name(role))
    healthy()
    event(root, "cutover-complete", {"nginx": nginx_before, "after": digest(after)})


def replace_config(content):
    original = VHOST.stat()
    with tempfile.NamedTemporaryFile(
        dir=VHOST.parent, prefix=".vipi-split-", delete=False
    ) as file:
        os.fchmod(file.fileno(), original.st_mode & 0o777)
        os.fchown(file.fileno(), original.st_uid, original.st_gid)
        file.write(content)
        file.flush()
        os.fsync(file.fileno())
    os.replace(file.name, VHOST)


def drained_workers(root, *, allow_legacy_hints):
    peers = command("ss", "-Hnt", "state", "established", "( sport = :26448 )")
    open_sockets = len(peers.splitlines())
    if open_sockets:
        if not allow_legacy_hints:
            return False
        events = OLD / "runtime/deps/vipi/events.py"
        require(
            digest(events.read_bytes())
            == "16c8c6ff6148e82832d102d9a2285056259a0b5d7e8412b17736cd1b20bff834",
            "Original sockets lack the reviewed hint-only protocol",
        )
        original_workers = {
            line.split()[0]
            for line in (root / "nginx-workers-before.txt").read_text().splitlines()
            if "worker process" in line
        }
        listeners = command("ss", "-Hlnpt", "( sport = :80 or sport = :443 )")
        require(
            not original_workers.intersection(re.findall(r"pid=(\d+)", listeners)),
            "An original Nginx worker can still accept new connections",
        )
        clients = command(
            "ss", "-Hntp", "state", "established", "( dport = :26448 )"
        ).splitlines()
        require(len(clients) == open_sockets, "Old connection counts disagree")
        for line in clients:
            match = re.search(r'\("nginx",pid=(\d+),fd=\d+\)', line)
            require(
                match and match[1] in original_workers,
                "Found an unqualified old direct caller",
            )
    workers = list(Path("/run/vipi-canonical-business").glob("worker-*.sock"))
    if len(workers) != 2:
        return False
    hint_sockets = 0
    for worker in workers:
        with socket.socket(socket.AF_UNIX) as connection:
            connection.settimeout(1)
            connection.connect(str(worker))
            with connection.makefile("rb") as report:
                counts = json.loads(report.readline(4096))
        if counts["http"]:
            return False
        hint_sockets += counts["websocket"]
    return hint_sockets == open_sockets


def retire(root, *, allow_legacy_hints=False):
    completed = json.loads((root / "cutover-complete.json").read_text())
    original = json.loads((root / "cutover-intent.json").read_text())
    require(
        digest(VHOST.read_bytes()) == completed["after"],
        "Public route changed after cutover",
    )
    require(current_nginx() == completed["nginx"], "Nginx master changed after cutover")
    require(identity(OLD_UNIT) == original["old"], "Original service process changed")
    require(
        "127.0.0.1:26448" not in command("nginx", "-T"),
        "An Nginx caller still targets the old listener",
    )
    healthy()
    require(
        drained_workers(root, allow_legacy_hints=allow_legacy_hints),
        "The original service still has accepted work or unqualified sockets",
    )
    event(
        root,
        "retire-intent",
        {"old": original["old"], "allow_legacy_hints": allow_legacy_hints},
    )
    require(
        drained_workers(root, allow_legacy_hints=allow_legacy_hints),
        "Accepted traffic appeared before retirement",
    )
    command("systemctl", "disable", "--no-reload", OLD_UNIT)
    command("systemctl", "stop", OLD_UNIT)
    require(
        identity(OLD_UNIT)["ActiveState"] == "inactive",
        "Original service has not stopped",
    )
    require(
        not command("ss", "-Hln", "( sport = :26448 )"), "Original listener is still on"
    )
    healthy()
    event(root, "retire-complete", {"old": identity(OLD_UNIT)})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    operations = {
        "stage": stage,
        "deploy": deploy,
        "retire": retire,
        "retire-hint-only": lambda root: retire(root, allow_legacy_hints=True),
    }
    parser.add_argument("mode", choices=operations)
    args = parser.parse_args()
    os.umask(0o077)
    root = Path(__file__).resolve().parent
    require(
        os.getuid() == 0 and socket.gethostname() == HOST, "Wrong operator host or UID"
    )
    require(
        root.is_relative_to("/srv/fallsoft/staging")
        and root.stat().st_uid == 0
        and root.stat().st_mode & 0o077 == 0,
        "Expected private root-owned staging",
    )
    with (root / "operator.lock").open("a") as guard:
        fcntl.flock(guard, fcntl.LOCK_EX | fcntl.LOCK_NB)
        try:
            operations[args.mode](root)
        except subprocess.CalledProcessError as error:
            print(error.stderr, file=sys.stderr)
            raise


if __name__ == "__main__":
    main()
