"""Support sealed-sender messages, E2EE group titles, and at-rest column sealing."""

from alembic import op
import sqlalchemy as sa

revision = "20261201_01"
down_revision = "20261129_01"
branch_labels = None
depends_on = None


def upgrade():
    with op.batch_alter_table("users") as batch:
        batch.alter_column(
            "display_name",
            existing_type=sa.String(80),
            type_=sa.String(512),
            existing_nullable=False,
        )

    with op.batch_alter_table("pending_messages") as batch:
        batch.alter_column(
            "sender_id",
            existing_type=sa.String(36),
            nullable=True,
        )
        batch.alter_column(
            "sender_device_id",
            existing_type=sa.String(36),
            nullable=True,
        )

    bind = op.get_bind()
    inspector = sa.inspect(bind)
    if bind.dialect.name == "sqlite":
        op.execute(
            sa.text(
                "CREATE TABLE _media_grants_new ("
                "blob_id VARCHAR(36) NOT NULL, "
                "message_id VARCHAR(36) NOT NULL, "
                "recipient_id VARCHAR(36) NOT NULL, "
                "recipient_device_id VARCHAR(36) NOT NULL, "
                "expires_at DATETIME NOT NULL, "
                "PRIMARY KEY (blob_id, message_id), "
                "FOREIGN KEY(blob_id) REFERENCES media_blobs (id) ON DELETE CASCADE, "
                "FOREIGN KEY(recipient_id) REFERENCES users (id)"
                ")"
            )
        )
        op.execute(
            sa.text(
                "INSERT INTO _media_grants_new "
                "(blob_id, message_id, recipient_id, recipient_device_id, expires_at) "
                "SELECT blob_id, message_id, recipient_id, recipient_device_id, expires_at FROM media_grants"
            )
        )
        op.drop_table("media_grants")
        op.execute(sa.text("ALTER TABLE _media_grants_new RENAME TO media_grants"))
        op.create_index(
            "ix_media_grants_recipient_device_id",
            "media_grants",
            ["recipient_device_id"],
        )
        op.create_index("ix_media_grants_expires_at", "media_grants", ["expires_at"])
    else:
        for fk in inspector.get_foreign_keys("media_grants"):
            if fk.get("constrained_columns") == ["message_id"] and fk.get("name"):
                op.drop_constraint(fk["name"], "media_grants", type_="foreignkey")
    op.create_index("ix_media_grants_message_id", "media_grants", ["message_id"])

    op.add_column(
        "chat_groups", sa.Column("encrypted_title", sa.LargeBinary(), nullable=True)
    )
    op.add_column(
        "group_invitations",
        sa.Column("encrypted_title", sa.LargeBinary(), nullable=True),
    )

    op.create_table(
        "conversation_pairs",
        sa.Column("pair_hash", sa.String(64), primary_key=True),
        sa.Column("expires_at", sa.DateTime(timezone=True), nullable=False),
    )
    op.create_index(
        "ix_conversation_pairs_expires_at", "conversation_pairs", ["expires_at"]
    )
    if bind.dialect.name == "postgresql":
        op.execute(
            """DO $$ BEGIN
            IF current_user = 'vipi_owner' THEN
                GRANT SELECT, INSERT, UPDATE, DELETE ON conversation_pairs TO vipi;
            END IF;
        END $$"""
        )


def downgrade():
    bind = op.get_bind()
    if bind.execute(sa.text("SELECT 1 FROM pending_messages WHERE sender_id IS NULL LIMIT 1")).first():
        raise RuntimeError("Sealed-sender messages require the compatible schema")
    if bind.execute(sa.text("SELECT 1 FROM chat_groups WHERE encrypted_title IS NOT NULL LIMIT 1")).first():
        raise RuntimeError("Encrypted group titles require the compatible schema")

    op.drop_index("ix_conversation_pairs_expires_at", table_name="conversation_pairs")
    op.drop_table("conversation_pairs")

    op.drop_column("group_invitations", "encrypted_title")
    op.drop_column("chat_groups", "encrypted_title")
    op.drop_index("ix_media_grants_message_id", table_name="media_grants")
    if bind.dialect.name != "sqlite":
        op.create_foreign_key(
            "media_grants_message_id_fkey",
            "media_grants",
            "pending_messages",
            ["message_id"],
            ["id"],
            ondelete="CASCADE",
        )

    with op.batch_alter_table("pending_messages") as batch:
        batch.alter_column(
            "sender_device_id",
            existing_type=sa.String(36),
            nullable=False,
        )
        batch.alter_column(
            "sender_id",
            existing_type=sa.String(36),
            nullable=False,
        )

    with op.batch_alter_table("users") as batch:
        batch.alter_column(
            "display_name",
            existing_type=sa.String(512),
            type_=sa.String(80),
            existing_nullable=False,
        )
