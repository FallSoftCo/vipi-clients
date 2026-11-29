"""Record the original running private stage after verifying its route contracts."""

import fcntl
import os
from pathlib import Path
import socket

from transition_forward import (
    HOST,
    NEW,
    OLD_UNIT,
    PORTS,
    UNIT_DIR,
    command,
    digest,
    event,
    healthy,
    identity,
    old_configuration,
    original_unit,
    rendered_unit,
    require,
    unit_name,
)

STAGE = Path("/srv/fallsoft/staging/vipi-split-delivery-20261129-r01")
INVOCATIONS = {
    "http": "6da7ba685b3b4ae38a470793a33c064f",
    "foreground": "9ba20721e9014f4d85d9384901313a4e",
}


def main():
    os.umask(0o077)
    require(os.getuid() == 0 and socket.gethostname() == HOST, "Unexpected operator")
    require(Path(__file__).resolve().parent == STAGE, "Unexpected staging directory")
    with (STAGE / "operator.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        require(
            (STAGE / "stage-intent.json").is_file()
            and (STAGE / "stage-recovery-intent.json").is_file()
            and not (STAGE / "stage-complete.json").exists()
            and not (STAGE / "cutover-intent.json").exists(),
            "Prepared stage receipts changed",
        )
        require(identity(OLD_UNIT)["ActiveState"] == "active", "Old role changed")
        before = old_configuration()
        unit = original_unit()
        for role in PORTS:
            require(
                (UNIT_DIR / unit_name(role)).read_text() == rendered_unit(unit, role),
                "Unit changed",
            )
        services = {role: identity(unit_name(role)) for role in PORTS}
        require(
            all(
                state["ActiveState"] == "active"
                and state["InvocationID"] == INVOCATIONS[role]
                for role, state in services.items()
            ),
            "Prepared service cohort changed",
        )
        require(
            NEW.stat().st_mode & 0o777 == 0o750, "Unexpected release directory mode"
        )
        require(
            command("sha256sum", "--quiet", "-c", str(STAGE / "SHA256SUMS")) == "",
            "Stage input drift",
        )
        for source in (STAGE / "source/vipi").rglob("*"):
            if source.is_file():
                installed = (
                    NEW
                    / "runtime/deps/vipi"
                    / source.relative_to(STAGE / "source/vipi")
                )
                require(
                    not installed.is_symlink()
                    and installed.read_bytes() == source.read_bytes(),
                    "Installed package differs",
                )
        healthy()
        event(
            STAGE,
            "stage-complete",
            {
                "original_cohorts_preserved": True,
                "vhost": digest(before),
                "services": services,
            },
        )


if __name__ == "__main__":
    main()
