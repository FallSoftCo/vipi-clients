from datetime import datetime
from sqlalchemy import (
    Boolean,
    CheckConstraint,
    DateTime,
    ForeignKey,
    Index,
    Integer,
    LargeBinary,
    String,
    BigInteger,
    SmallInteger,
    UniqueConstraint,
    and_,
    or_,
    select,
)
from sqlalchemy.ext.hybrid import hybrid_property
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from sqlalchemy.orm import DeclarativeBase, Mapped, mapped_column


class Base(DeclarativeBase):
    pass


class User(Base):
    __tablename__ = "users"
    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    subject: Mapped[str] = mapped_column(String(256), unique=True)
    minimum_auth_time: Mapped[int] = mapped_column(
        BigInteger, default=0, server_default="0"
    )
    username: Mapped[str] = mapped_column(String(24), unique=True)
    display_name: Mapped[str] = mapped_column(String(512))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    cardless_trial_started_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        default=lambda ctx: ctx.get_current_parameters()["created_at"],
    )
    # Existing non-null columns remain readable during the free-product rollout.
    # Equal timestamps mean no trial was created; messaging ignores both fields.
    cardless_trial_ends_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        default=lambda ctx: ctx.get_current_parameters()["created_at"],
    )
    deleted: Mapped[bool] = mapped_column(Boolean, default=False)
    suspended: Mapped[bool] = mapped_column(
        Boolean, default=False, server_default="false"
    )


class FriendInvitation(Base):
    __tablename__ = "friend_invitations"
    token_hash: Mapped[str] = mapped_column(String(64), primary_key=True)
    inviter_id: Mapped[str | None] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), index=True
    )
    owner_hash: Mapped[str | None] = mapped_column(String(64))
    claimed_by: Mapped[str | None] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), index=True
    )
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)


class SurveyDecision(Base):
    __tablename__ = "survey_decisions"
    user_id: Mapped[str] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), primary_key=True
    )
    campaign: Mapped[str] = mapped_column(String(48), primary_key=True)
    choice: Mapped[str] = mapped_column(String(8))
    __table_args__ = (
        CheckConstraint(
            "choice IN ('yes','maybe','no','skip')", name="ck_survey_choice"
        ),
    )


class Device(Base):
    __tablename__ = "devices"
    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id"), index=True)
    credential_hash: Mapped[str] = mapped_column(String(64))
    chat_features_v1_until: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True)
    )
    media_version: Mapped[int] = mapped_column(Integer, server_default="0")
    active: Mapped[bool] = mapped_column(Boolean, default=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))


class PendingMessage(Base):
    __tablename__ = "pending_messages"
    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    sender_id: Mapped[str | None] = mapped_column(
        ForeignKey("users.id"), index=True, nullable=True
    )
    recipient_id: Mapped[str] = mapped_column(ForeignKey("users.id"))
    sender_device_id: Mapped[str | None] = mapped_column(String(36), nullable=True)
    recipient_device_id: Mapped[str] = mapped_column(String(36))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)
    accepted_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    ciphertext: Mapped[bytes | None] = mapped_column(LargeBinary, nullable=True)
    cipher_type: Mapped[int] = mapped_column(Integer)
    fingerprint: Mapped[str] = mapped_column(String(64))
    state: Mapped[str] = mapped_column(String(16), default="accepted")
    group_id: Mapped[str | None] = mapped_column(String(36), nullable=True, index=True)
    group_epoch: Mapped[int | None] = mapped_column(Integer, nullable=True)
    group_message_id: Mapped[str | None] = mapped_column(String(36), nullable=True)
    required_chat_features_version: Mapped[int] = mapped_column(
        SmallInteger, server_default="0"
    )
    group_kind: Mapped[str | None] = mapped_column(String(16), nullable=True)

    @hybrid_property
    def is_direct(self) -> bool:
        return all(
            value is None
            for value in (
                self.group_id,
                self.group_epoch,
                self.group_message_id,
                self.group_kind,
            )
        )

    @is_direct.inplace.expression
    @classmethod
    def _is_direct_expression(cls):
        return (
            cls.group_id.is_(None)
            & cls.group_epoch.is_(None)
            & cls.group_message_id.is_(None)
            & cls.group_kind.is_(None)
        )

    __table_args__ = (
        Index("inbox_pending", "recipient_device_id", "state", "accepted_at"),
    )


class Block(Base):
    __tablename__ = "blocks"
    blocker_id: Mapped[str] = mapped_column(ForeignKey("users.id"), primary_key=True)
    blocked_id: Mapped[str] = mapped_column(ForeignKey("users.id"), primary_key=True)

    @classmethod
    async def exists_between(
        cls, session: AsyncSession, first_id: str, second_id: str
    ) -> bool:
        """Whether either account blocks the other. Directional settings use the primary key."""
        either_direction = or_(
            and_(cls.blocker_id == first_id, cls.blocked_id == second_id),
            and_(cls.blocker_id == second_id, cls.blocked_id == first_id),
        )
        query = select(cls.blocker_id).where(either_direction).exists()
        return await session.scalar(select(query))


class MediaBlob(Base):
    __tablename__ = "media_blobs"
    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    owner_id: Mapped[str] = mapped_column(ForeignKey("users.id"), index=True)
    owner_device_id: Mapped[str] = mapped_column(String(36))
    ciphertext_bytes: Mapped[int] = mapped_column(BigInteger)
    ciphertext_sha256: Mapped[str] = mapped_column(String(64))
    state: Mapped[str] = mapped_column(String(16), default="uploading")
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)
    upload_token: Mapped[str | None] = mapped_column(String(36), nullable=True)
    lease_until: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True
    )


class MediaGrant(Base):
    __tablename__ = "media_grants"
    blob_id: Mapped[str] = mapped_column(
        ForeignKey("media_blobs.id", ondelete="CASCADE"), primary_key=True
    )
    message_id: Mapped[str] = mapped_column(String(36), primary_key=True, index=True)
    recipient_id: Mapped[str] = mapped_column(ForeignKey("users.id"))
    recipient_device_id: Mapped[str] = mapped_column(String(36), index=True)
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)


class MediaCleanup(Base):
    """Committed opaque file removals, independent of deleted account rows."""

    __tablename__ = "media_cleanup"
    blob_id: Mapped[str] = mapped_column(String(36), primary_key=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)


class PublicBundle(Base):
    __tablename__ = "public_bundles"
    device_id: Mapped[str] = mapped_column(ForeignKey("devices.id"), primary_key=True)
    registration_id: Mapped[int] = mapped_column(Integer)
    identity_key: Mapped[bytes] = mapped_column(LargeBinary)
    signed_key_id: Mapped[int] = mapped_column(Integer)
    signed_key: Mapped[bytes] = mapped_column(LargeBinary)
    signed_signature: Mapped[bytes] = mapped_column(LargeBinary)
    revision: Mapped[int] = mapped_column(Integer)
    fingerprint: Mapped[str] = mapped_column(String(64))
    high_key_id: Mapped[int] = mapped_column(Integer)


class PublicPreKey(Base):
    __tablename__ = "public_prekeys"
    device_id: Mapped[str] = mapped_column(ForeignKey("devices.id"), primary_key=True)
    key_id: Mapped[int] = mapped_column(Integer, primary_key=True)
    ec_key: Mapped[bytes] = mapped_column(LargeBinary)
    kem_key: Mapped[bytes] = mapped_column(LargeBinary)
    kem_signature: Mapped[bytes] = mapped_column(LargeBinary)


class KeyClaim(Base):
    __tablename__ = "key_claims"
    requester_device_id: Mapped[str] = mapped_column(
        ForeignKey("devices.id"), primary_key=True
    )
    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    recipient_id: Mapped[str] = mapped_column(ForeignKey("users.id"))
    recipient_device_id: Mapped[str] = mapped_column(
        ForeignKey("devices.id"), index=True
    )
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)
    response: Mapped[bytes] = mapped_column(LargeBinary)


class Entitlement(Base):
    __tablename__ = "entitlements"
    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id"), index=True)
    product: Mapped[str] = mapped_column(String(32))
    store: Mapped[str] = mapped_column(String(16))
    transaction_id: Mapped[str] = mapped_column(String(256))
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    revoked: Mapped[bool] = mapped_column(Boolean, default=False)
    superseded: Mapped[bool] = mapped_column(Boolean, default=False)
    provider_reference: Mapped[bytes | None] = mapped_column(LargeBinary, nullable=True)
    verified_at: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True
    )
    trial_ends_at: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True
    )
    environment: Mapped[str] = mapped_column(String(16), nullable=False)
    refresh_generation: Mapped[int] = mapped_column(
        BigInteger, default=0, server_default="0"
    )
    completed_generation: Mapped[int] = mapped_column(
        BigInteger, default=0, server_default="0"
    )
    next_attempt_at: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, index=True
    )
    attempts: Mapped[int] = mapped_column(Integer, default=0, server_default="0")
    lease_token: Mapped[str | None] = mapped_column(String(36), nullable=True)
    lease_until: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True
    )
    __table_args__ = (
        UniqueConstraint(
            "store",
            "environment",
            "transaction_id",
            name="uq_entitlements_store_environment_transaction",
        ),
    )


class BillingNotification(Base):
    __tablename__ = "billing_notifications"
    store: Mapped[str] = mapped_column(String(8), primary_key=True)
    id: Mapped[str] = mapped_column(String(128), primary_key=True)
    fingerprint: Mapped[str] = mapped_column(String(64))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)


class UsageBucket(Base):
    __tablename__ = "usage_buckets"
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id"), primary_key=True)
    period: Mapped[str] = mapped_column(String(7), primary_key=True)
    budget_nano_usd: Mapped[int] = mapped_column(BigInteger)
    reserved_nano_usd: Mapped[int] = mapped_column(BigInteger, default=0)
    spent_nano_usd: Mapped[int] = mapped_column(BigInteger, default=0)


class Reservation(Base):
    __tablename__ = "bot_reservations"
    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id"), index=True)
    period: Mapped[str] = mapped_column(String(7))
    reserved_nano_usd: Mapped[int] = mapped_column(BigInteger)
    actual_nano_usd: Mapped[int | None] = mapped_column(BigInteger, nullable=True)
    state: Mapped[str] = mapped_column(String(20), default="reserved")
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))


class BotPool(Base):
    __tablename__ = "bot_pools"
    period: Mapped[str] = mapped_column(String(7), primary_key=True)
    budget_nano_usd: Mapped[int] = mapped_column(BigInteger)
    reserved_nano_usd: Mapped[int] = mapped_column(BigInteger, default=0)
    spent_nano_usd: Mapped[int] = mapped_column(BigInteger, default=0)


class BotReport(Base):
    __tablename__ = "bot_reports"
    request_id: Mapped[str] = mapped_column(
        ForeignKey("bot_reservations.id"), primary_key=True
    )
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id"), index=True)
    reason: Mapped[str] = mapped_column(String(16))
    selected_reply: Mapped[bytes] = mapped_column(LargeBinary)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)


class LocalBotReport(Base):
    __tablename__ = "local_bot_reports"
    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id"), index=True)
    payload: Mapped[bytes] = mapped_column(LargeBinary)
    fingerprint: Mapped[str] = mapped_column(String(64))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)


class UserReport(Base):
    __tablename__ = "user_reports"
    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id"), index=True)
    reported_user_id: Mapped[str] = mapped_column(ForeignKey("users.id"), index=True)
    payload: Mapped[bytes] = mapped_column(LargeBinary)
    fingerprint: Mapped[str] = mapped_column(String(64))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)
    reviewed_at: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True
    )
    decision: Mapped[str | None] = mapped_column(String(16), nullable=True)
    reviewer: Mapped[str | None] = mapped_column(String(128), nullable=True)


class ModerationAction(Base):
    __tablename__ = "moderation_actions"
    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id"), index=True)
    operator: Mapped[str] = mapped_column(String(128))
    action: Mapped[str] = mapped_column(String(16))
    reason: Mapped[str] = mapped_column(String(32))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))


class PushToken(Base):
    __tablename__ = "push_tokens"
    device_id: Mapped[str] = mapped_column(ForeignKey("devices.id"), primary_key=True)
    provider: Mapped[str] = mapped_column(String(8))
    environment: Mapped[str] = mapped_column(String(16))
    fingerprint: Mapped[str] = mapped_column(String(64))
    token: Mapped[bytes] = mapped_column(LargeBinary)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    __table_args__ = (UniqueConstraint("provider", "environment", "fingerprint"),)


class PushOutbox(Base):
    __tablename__ = "push_outbox"
    device_id: Mapped[str] = mapped_column(ForeignKey("devices.id"), primary_key=True)
    generation: Mapped[int] = mapped_column(BigInteger)
    group_event: Mapped[bool] = mapped_column(
        Boolean, default=False, server_default="false"
    )
    next_attempt_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), index=True
    )
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    attempts: Mapped[int] = mapped_column(Integer, default=0)
    lease_token: Mapped[str | None] = mapped_column(String(36), nullable=True)
    lease_until: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True
    )


class RateWindow(Base):
    __tablename__ = "rate_windows"
    subject: Mapped[str] = mapped_column(String(256), primary_key=True)
    scope: Mapped[str] = mapped_column(String(32), primary_key=True)
    window: Mapped[int] = mapped_column(BigInteger, primary_key=True)
    count: Mapped[int] = mapped_column(Integer)


class VipiTrialEligibility(Base):
    """Original trial dates only, retained across app-only delete/rejoin."""

    __tablename__ = "vipi_trial_eligibility"
    subject_hash: Mapped[str] = mapped_column(String(64), primary_key=True)
    started_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    ends_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))


class VipiTrialEligibilityLink(Base):
    """Only HMAC ledger keys; lets global deletion erase migrated eligibility."""

    __tablename__ = "vipi_trial_eligibility_links"
    source_hash: Mapped[str] = mapped_column(String(64), primary_key=True)
    target_hash: Mapped[str] = mapped_column(String(64), primary_key=True)


class IdentityAuthorityAlias(Base):
    """Keyed source/target identities only; no trial or retained account data."""

    __tablename__ = "identity_authority_aliases"
    source_hash: Mapped[str] = mapped_column(String(64), primary_key=True)
    target_hash: Mapped[str] = mapped_column(String(64), index=True)


class BillingAccountBinding(Base):
    """Only keyed ownership identifiers survive app-only deletion, never grants."""

    __tablename__ = "billing_account_bindings"
    store: Mapped[str] = mapped_column(String(16), primary_key=True)
    binding_hash: Mapped[str] = mapped_column(String(64), primary_key=True)
    owner_hash: Mapped[str] = mapped_column(String(64), index=True)


class IdentityLinkReceipt(Base):
    """Token-free exact link retry proof, retained only with the Vipi account."""

    __tablename__ = "identity_link_receipts"
    request_id: Mapped[str] = mapped_column(String(36), primary_key=True)
    account_id: Mapped[str] = mapped_column(String(36), unique=True)
    source_hash: Mapped[str] = mapped_column(String(64), unique=True)
    target_hash: Mapped[str] = mapped_column(String(64), unique=True)
    device_hash: Mapped[str] = mapped_column(String(64))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))


class GlobalDeletionHold(Base):
    __tablename__ = "global_deletion_holds"
    subject_hash: Mapped[str] = mapped_column(String(64), primary_key=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))


class GlobalDeletionReceipt(Base):
    __tablename__ = "global_deletion_receipts"
    request_id: Mapped[str] = mapped_column(String(36), primary_key=True)
    subject_hash: Mapped[str] = mapped_column(String(64))
    central_subject_hash: Mapped[str] = mapped_column(String(64))
    receipt_id: Mapped[str] = mapped_column(String(32))
    finished_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)


class AccountDeletion(Base):
    """Bounded durable cleanup receipt, independent of the removed user row."""

    __tablename__ = "account_deletions"
    account_id: Mapped[str] = mapped_column(String(36), primary_key=True)
    subject_hash: Mapped[str] = mapped_column(String(64), index=True)
    receipt_hash: Mapped[str] = mapped_column(String(64))
    subject: Mapped[str | None] = mapped_column(String(128), nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    finished_at: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True
    )
    next_attempt_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), index=True
    )
    attempts: Mapped[int] = mapped_column(Integer, default=0)
    lease_until: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True
    )
    lease_token: Mapped[str | None] = mapped_column(String(36), nullable=True)
    error_code: Mapped[str | None] = mapped_column(String(32), nullable=True)


class Database:
    def __init__(self, url: str, *, connect_args=None, offline_recovery=False):
        self.engine = create_async_engine(
            url, pool_pre_ping=True, connect_args=connect_args or {}
        )
        self.offline_recovery = offline_recovery
        if not offline_recovery:
            from .recovery_admission import install_admission

            install_admission(self.engine)
        self.sessions = async_sessionmaker(self.engine, expire_on_commit=False)

    async def check_admission(self):
        async with self.engine.connect():
            pass

    async def create_for_test(self):
        async with self.engine.begin() as connection:
            await connection.run_sync(Base.metadata.create_all)

    async def close(self):
        await self.engine.dispose()


class ChatGroup(Base):
    __tablename__ = "chat_groups"
    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    creator_id: Mapped[str | None] = mapped_column(String(36), nullable=True)
    creation_fingerprint: Mapped[str] = mapped_column(String(64))
    title: Mapped[str] = mapped_column(String(80), default="")
    encrypted_title: Mapped[bytes | None] = mapped_column(LargeBinary, nullable=True)
    epoch: Mapped[int] = mapped_column(Integer)
    state: Mapped[str] = mapped_column(String(16))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))


class GroupMember(Base):
    __tablename__ = "group_members"
    group_id: Mapped[str] = mapped_column(
        ForeignKey("chat_groups.id"), primary_key=True
    )
    user_id: Mapped[str] = mapped_column(
        ForeignKey("users.id"), primary_key=True, index=True
    )
    role: Mapped[str] = mapped_column(String(16))
    joined_epoch: Mapped[int] = mapped_column(Integer)
    joined_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))


class GroupInvitation(Base):
    __tablename__ = "group_invitations"
    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    group_id: Mapped[str] = mapped_column(ForeignKey("chat_groups.id"), index=True)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id"), index=True)
    invited_by: Mapped[str] = mapped_column(ForeignKey("users.id"))
    state: Mapped[str] = mapped_column(String(16))
    encrypted_title: Mapped[bytes | None] = mapped_column(LargeBinary, nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)


class ConversationPair(Base):
    """Keyed HMAC digests for ephemeral anti-spam typing checks without plaintext sender metadata."""

    __tablename__ = "conversation_pairs"
    pair_hash: Mapped[str] = mapped_column(String(64), primary_key=True)
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)


class GroupOperation(Base):
    __tablename__ = "group_operations"
    group_id: Mapped[str] = mapped_column(
        ForeignKey("chat_groups.id"), primary_key=True
    )
    request_id: Mapped[str] = mapped_column(String(36), primary_key=True)
    actor_id: Mapped[str] = mapped_column(ForeignKey("users.id"), index=True)
    fingerprint: Mapped[str] = mapped_column(String(64))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    expected_epoch: Mapped[int | None] = mapped_column(Integer, nullable=True)
    original_device_id: Mapped[str | None] = mapped_column(String(36), nullable=True)
    admitted_result: Mapped[bytes | None] = mapped_column(LargeBinary, nullable=True)


class GroupCancellation(Base):
    __tablename__ = "group_cancellations"
    group_id: Mapped[str] = mapped_column(
        ForeignKey("chat_groups.id"), primary_key=True
    )
    actor_id: Mapped[str] = mapped_column(
        ForeignKey("users.id"), primary_key=True, index=True
    )
    request_id: Mapped[str] = mapped_column(String(36), primary_key=True)
    fingerprint: Mapped[str] = mapped_column(String(64))
    expected_epoch: Mapped[int] = mapped_column(Integer)
    original_device_id: Mapped[str] = mapped_column(String(36))
    control_expires_at: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True
    )
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))


class GroupMessage(Base):
    __tablename__ = "group_messages"
    group_id: Mapped[str] = mapped_column(
        ForeignKey("chat_groups.id"), primary_key=True
    )
    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    sender_id: Mapped[str] = mapped_column(ForeignKey("users.id"), index=True)
    sender_device_id: Mapped[str] = mapped_column(String(36))
    kind: Mapped[str] = mapped_column(String(16))
    epoch: Mapped[int] = mapped_column(Integer)
    fingerprint: Mapped[str] = mapped_column(String(64))
    envelope_ids: Mapped[bytes] = mapped_column(LargeBinary)
    admitted_result: Mapped[bytes | None] = mapped_column(LargeBinary, nullable=True)
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)
