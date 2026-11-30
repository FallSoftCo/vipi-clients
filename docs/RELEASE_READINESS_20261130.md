# Store candidate and capacity notes — November 30, 2026

The current store submissions are Android `1.0.37` (`versionCode 38`) and
iOS `1.0` (`build 16`), which include the two-sided friend invitation work,
client-side Bunny CDN direct-transfer hardening, and the updated Guava & Ink
identity (`vipi` wordmark icon and editorial App Clip header card) on top of
the November 29 client release source. Both stores are submitted and awaiting
review (`Changes in review` on Google Play; `Waiting for Review` on App Store
Connect). The earlier `RELEASE_READINESS` snapshot below preserves the
bounded synthetic capacity and cost baselines recorded before the Bunny media
offload.

## Backend load evidence

Two separate same-host, disposable PostgreSQL 16 tests exercised 3,072
authenticated simulated devices, 192 groups of 16, recipient-specific opaque
envelopes, durable acknowledgements and exact final database state. The mixed
legacy-hint and stream profile completed 7,200 envelope deliveries at 120 per
second. The stream-only profile completed 10,800 at 180 per second. Last
recipient acknowledgement p95 was 189 ms and 197 ms, respectively. This tests
group fan-out on the deployed split-process layout. It is a bounded synthetic
profile, not a live-user, multi-host, hot-group, media or long-duration test.

The separate 100,000-connection test used an earlier combined stream-service
profile. At 200 direct sends per second it verified 24,000 messages plus read
receipts and typing events; send p95 was 473 ms, sender-confirmation p95 was
947 ms, host CPU averaged 75.5%, and memory peaked at 17.77 GiB. At 300 sends
per second it held the same socket count but missed the 500 ms send target and
had auxiliary generator errors. This does not qualify the current split
production configuration for 100,000 active accounts or devices.

The expected 100,000-account budget scenario is materially lighter: 20,000
DAU, 1,000 peak foreground devices and about 15 delivery legs per second. The
surge case is 50,000 DAU, 7,500 peak devices and about 163 delivery legs per
second. The expected workload looks plausible against the synthetic evidence,
but it is not yet proven as a production envelope. Before making one-node a
capacity promise, run the current split release at the expected and surge
profiles, include groups, media, reconnections and a multi-hour soak, and set a
second-node trigger from sustained latency, pool wait, CPU and free-memory
observations. Registered accounts, daily users, concurrent devices and send
rate are separate measures.

## Media, replies and remaining optimization

Messages, reply quotes, previews and reactions remain end-to-end encrypted
client payloads. The backend has no reply-specific lookup or plaintext
processing path. Ordinary group messages now validate the complete fan-out,
check recipient queue capacity in a grouped query, insert envelopes together,
and batch notification/outbox work while preserving per-recipient messages,
roster locking and idempotence. The measured group results above exercise that
path.

Media is ciphertext at rest and in transit, with recipient grants and bounded
streaming. Per-blob and per-owner caps remain approximately 32 MiB per blob
and 134 MiB (32 live blobs) per owner. Thumbnails are client-generated, and
clients verify exact `ciphertext_bytes` and `ciphertext_sha256` locally on every
download. In production (`/opt/vipi-release-20261130-r02` on
`fallsoft-production`), encrypted media now offloads to Bunny Storage +
Token-Auth Pull Zone + Upload Edge Script (`media_backend="bunny"`), with
out-of-transaction remote verification/cleanup and per-owner row locking instead
of global database advisory locks or single-host local media storage. Useful
next work remains client-side size/quality choices, resumable authenticated
ciphertext chunks, and per-host transfer/egress metrics.

## Cost and price scenarios

The November 29 Hetzner planning model estimates €593/month for its expected
100,000-account fleet and €742 with 25% contingency. Its 100,000-account surge
is €1,662/month or €2,078 with contingency. The currently deployed shared host
quote is $153.59/month including IPv4, shared with other products; Vipi's exact
allocated share and latest invoice are not established here.

At a hypothetical US$24.99 annual price, 15% store fees leave US$21.24 before
taxes, refunds and support. At the standard Apple 70% first-year subscription
rate, proceeds are US$17.49; an eligible Small Business rate or a 15% rate
leaves US$21.24. Google Play rates vary by region, install cohort and billing
program; budget 15% as a conservative baseline until actual statements confirm
the applicable rate. A 2% billed-value reversal assumption and US$1 per payer
for incremental billing/distribution costs leave roughly US$17.98 per paid
year in the earlier mixed-store workbook.

Under that older workbook, the expected 100,000-account scenario needs 1,811
annual payers to cover modeled infrastructure, support and operating time; the
surge case needs 3,349. At 2,000 payers, modeled expected-case surplus is about
US$3,408/year, while the surge case is about US$24,242/year short. These are
scenario outputs, not an approved price or forecast. The product has not
selected a recurring paid benefit, so this candidate adds no subscription,
paywall or paid entitlement. Existing free-chat promises and purchased terms
remain unchanged.

Apple currently reports 70% proceeds during a subscriber's first paid year and
85% after one year, or 85% from the start for eligible App Store Small Business
Program members. Google Play's current service-fee schedule is regional and
program-dependent. See [Apple subscription proceeds](https://developer.apple.com/app-store/subscriptions/)
and [Google Play service fees](https://support.google.com/googleplay/android-developer/answer/112622).

## Invitation deployment dependency

The iOS and Android client candidate calls the new invitation-draft and
claim/activation routes. Production currently runs the split delivery release
but not invitation migration `20261129_01` or its matching backup-policy
revision. Keep invitation entry disabled in public store builds until that
separate reviewed backend and backup-policy release is complete and verified.
An App Clip additionally requires its App ID, signing profile, associated
domain metadata, and App Store Connect configuration to be verified on the
native Mac. A locally archived IPA alone does not establish that App Clip
distribution is ready.
