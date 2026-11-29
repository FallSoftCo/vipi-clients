"""Keep the incumbent method allowlist and durable feature-admission boundary."""

import os
from pathlib import Path

from admission import Policy, STORE, construct
from business import DeliveryListener
from vipi.config import Settings


def create():
    role = os.environ["VIPI_SPLIT_ROLE"]
    if role not in ("http", "foreground"):
        raise ValueError("Unexpected delivery service role")
    app = construct(
        Settings(),
        Path("/run/vipi-delivery-" + role),
        Policy(STORE),
        serving_role=role,
        store_providers={},
    )
    return DeliveryListener(app)
