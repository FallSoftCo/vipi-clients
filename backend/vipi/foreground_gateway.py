"""A foreground-only service role with its own worker and connection budget."""

from contextlib import asynccontextmanager

from fastapi import FastAPI
from sqlalchemy import text
from starlette.responses import JSONResponse

from .config import Settings
from .db import Database
from .events import InboxEvents, install
from .invitations import ready_for_schema


def gateway_app(settings, db, verifier, now, owned_verifiers, *, owns_database):
    broker = InboxEvents(db, limit=settings.foreground_connections_per_worker)

    @asynccontextmanager
    async def lifespan(_app):
        try:
            if isinstance(db, Database):
                await db.check_admission()
            await broker.start()
            yield
        finally:
            await broker.close()
            for owned in owned_verifiers:
                await owned.close()
            if owns_database:
                await db.close()

    app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None, lifespan=lifespan)
    app.state.events = broker
    install(app, settings, db, verifier, now, broker)

    @app.get("/health/live")
    async def live():
        return {"status": "ok"}

    @app.get("/health/ready")
    async def ready():
        if not broker.ready.is_set():
            return JSONResponse({"status": "events_unavailable"}, status_code=503)
        async with db.sessions() as session:
            if settings.environment in {"staging", "production"}:
                revisions = (
                    await session.scalars(
                        text("SELECT version_num FROM alembic_version")
                    )
                ).all()
                if not ready_for_schema(
                    revisions, invitations_enabled=settings.invitations_enabled
                ):
                    return JSONResponse(
                        {"status": "schema_unavailable"}, status_code=503
                    )
            else:
                await session.execute(text("SELECT 1"))
        return {"status": "ok"}

    return app


def create():
    from .api import create_app

    return create_app(Settings(), serving_role="foreground")
