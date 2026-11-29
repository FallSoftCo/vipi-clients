"""Finish the original private stage after its release-directory mode failure."""

import grp
import os
from pathlib import Path
import socket

from transition import (
    HOST,
    NEW,
    OLD_UNIT,
    PORTS,
    UNIT_DIR,
    command,
    event,
    healthy,
    identity,
    old_configuration,
    original_unit,
    prerequisites,
    rendered_unit,
    require,
    unit_name,
)

STAGE = Path("/srv/fallsoft/staging/vipi-split-delivery-20261129-r01")


def main():
    os.umask(0o077)
    require(os.getuid() == 0 and socket.gethostname() == HOST, "Unexpected operator")
    require(Path(__file__).resolve().parent == STAGE, "Unexpected staging directory")
    require(
        (STAGE / "stage-intent.json").is_file()
        and not (STAGE / "stage-complete.json").exists()
        and not (STAGE / "cutover-intent.json").exists(),
        "Original private stage is not in the expected held state",
    )
    old_configuration()
    unit = original_unit()
    reserve = prerequisites()
    require(
        identity(OLD_UNIT)["ActiveState"] == "active", "Old production service changed"
    )
    st = NEW.lstat()
    require(
        NEW.is_dir()
        and not NEW.is_symlink()
        and st.st_uid == 0
        and st.st_gid == grp.getgrnam("vipi").gr_gid
        and st.st_mode & 0o777 == 0o700,
        "Expected the original root:vipi directory with missing group access",
    )
    for role, port in PORTS.items():
        service = unit_name(role)
        require(
            (UNIT_DIR / service).read_text() == rendered_unit(unit, role),
            "Prepared unit changed",
        )
        require(
            not command("ss", "-ltnH", f"( sport = :{port} )"),
            "Private listener already exists",
        )
        require(identity(service)["MainPID"] == "0", "Unexpected existing process")
    status = command(
        "systemctl", "show", unit_name("http"), "-p", "ExecMainStatus,ActiveState"
    )
    require(
        {"ExecMainStatus=200", "ActiveState=failed"} <= set(status.splitlines())
        and identity(unit_name("foreground"))["ActiveState"] == "inactive",
        "Unexpected original job result",
    )
    for path in (STAGE / "source/vipi").rglob("*"):
        candidate = NEW / "runtime/deps/vipi" / path.relative_to(STAGE / "source/vipi")
        require(not candidate.is_symlink(), "Unexpected installed link")
        if path.is_file():
            require(
                candidate.read_bytes() == path.read_bytes(),
                "Installed application differs",
            )
    event(
        STAGE, "stage-recovery-intent", {"original_release_inode": st.st_ino, **reserve}
    )
    NEW.chmod(0o750)
    command("runuser", "-u", "vipi", "--", "test", "-x", str(NEW / "runtime"))
    command("runuser", "-u", "vipi", "--", "test", "-r", str(NEW / "launcher/split.py"))
    # The failed start never executed the application. The foreground job was
    # never launched. Neither service has had public traffic.
    command("systemctl", "reset-failed", unit_name("http"))
    for role in PORTS:
        command("systemctl", "start", unit_name(role))
    healthy()
    event(
        STAGE,
        "stage-complete",
        {
            "recovered_directory_mode": True,
            "services": {role: identity(unit_name(role)) for role in PORTS},
        },
    )


if __name__ == "__main__":
    main()
