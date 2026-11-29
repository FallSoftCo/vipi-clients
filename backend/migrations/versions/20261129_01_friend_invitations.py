"""Add expiring, single-account friend invitations."""

from alembic import op
import sqlalchemy as sa

revision = "20261129_01"
down_revision = "20261126_01"
branch_labels = None
depends_on = None


def upgrade():
    op.create_table(
        "friend_invitations",
        sa.Column("token_hash", sa.String(64), primary_key=True),
        sa.Column("inviter_id", sa.String(36), sa.ForeignKey("users.id", ondelete="CASCADE")),
        sa.Column("owner_hash", sa.String(64)),
        sa.Column("claimed_by", sa.String(36), sa.ForeignKey("users.id", ondelete="CASCADE")),
        sa.Column("expires_at", sa.DateTime(timezone=True), nullable=False),
    )
    for column in ("inviter_id", "claimed_by", "expires_at"):
        op.create_index("ix_friend_invitations_" + column, "friend_invitations", [column])
    # Production migrations SET ROLE vipi_owner; its default privileges are empty.
    if op.get_bind().dialect.name == "postgresql":
        op.execute("""DO $$ BEGIN
            IF current_user = 'vipi_owner' THEN
                GRANT SELECT, INSERT, UPDATE, DELETE ON friend_invitations TO vipi;
            END IF;
        END $$""")


def downgrade():
    if op.get_bind().execute(sa.text("SELECT 1 FROM friend_invitations LIMIT 1")).first():
        raise RuntimeError("Retained friend invitations require the compatible schema")
    op.drop_table("friend_invitations")
