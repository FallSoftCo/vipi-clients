# Encryption export assessment

Reviewed December 17, 2026 for the v1.1.1 release candidate (updating the
December 15, 2026 and November 10, 2026 reviews). This records the technical
basis for the Vipi client release; it is not a government classification, a
filing receipt or a claim that the stores have accepted the application.

The fixed-function consumer clients use libsignal 0.105.0 (`org.signal:libsignal-android:0.105.0`
on Android and pinned `LibSignalClient` 0.105.0 on iOS) and its published
protocols:

- **Pairwise 1:1 messaging, group key distribution & Sealed Sender**: Signal
  X3DH / PQXDH (Curve25519 + Kyber-1024 KEM one-time and last-resort prekeys),
  Double Ratchet (AES-256-CBC, HMAC-SHA256, HKDF-SHA256), and Sealed Sender.
- **Universal Groups v2 (Sender Keys)**: libsignal `GroupSessionBuilder` /
  `GroupCipher` / `SenderKeyDistributionMessage` symmetric chain ratchet
  (AES-256-CBC + Curve25519/XEdDSA sender signature) for single-ciphertext
  encrypted group broadcasts, with pairwise Signal PQXDH/Double Ratchet
  distribution of Sender Key Distribution Messages (SKDMs) and SHA-256
  hash-chained membership control transitions.
- **WebRTC peer-to-peer voice calling (`DTLS-SRTP`)**: Android links
  `io.getstream:stream-webrtc-android:1.3.10`; iOS links `stasel/WebRTC 159.0.0`
  (upstream Chromium WebRTC using BoringSSL). Call signaling (SDP offers,
  answers, ICE candidates, and DTLS certificate fingerprints) is end-to-end
  encrypted inside pairwise Signal messages (woken via APNs / PushKit VoIP on
  iOS and FCM on Android with zero plaintext in push payloads). Real-time Opus
  voice media and auxiliary SCTP DataChannels (`vipi-health`, `vipi-clips`) use
  published standard DTLS 1.2/1.3 key agreement and SRTP (AES-GCM / AES-CM +
  HMAC-SHA1) peer-to-peer; ephemeral TURN relays (Cloudflare Realtime TURN, with
  optional self-hosted Coturn fallback) route only encrypted DTLS-SRTP packets
  and never access call plaintext.
- **Local storage, media attachments & history backups**: Neither client links
  SQLCipher. Instead, both clients use the platform SQLite engine in WAL mode
  with application-layer **AES-256-GCM** value encryption keyed from platform
  key storage:
  - **Android (`MessageVault.kt`)**: Standard Android `SQLiteDatabase` under
    `noBackupFilesDir` (excluded from OS backup) encrypting every value blob
    with a random 256-bit per-vault DEK envelope-wrapped by a hardware-backed
    `AndroidKeyStore` AES-256-GCM KEK.
  - **iOS (`MessageVault.swift`)**: System `SQLite3` in the backup-excluded App
    Group container, opened with
    `SQLITE_OPEN_FILEPROTECTION_COMPLETEUNTILFIRSTUSERAUTHENTICATION`
    (`NSFileProtectionCompleteUntilFirstUserAuthentication`), encrypting every
    value blob with CryptoKit AES-256-GCM under a 256-bit account key resident
    in the iOS Keychain.
  - **Media attachments & backups**: Photos, videos, and voice notes have
    EXIF/GPS/camera/container metadata stripped on device and are encrypted
    client-side with per-attachment 256-bit keys (AES-256-GCM) before upload.
    User-directed history backups use AES-256-GCM and PBKDF2-HMAC-SHA256 with
    600,000 iterations (`qa/backup/format-v1.json`). Local keyed vocabulary and
    media-drawer lookup keys are blinded with HMAC-SHA256 (`opaqueID` /
    per-account random key); static CDN and on-demand model downloads
    (pronunciation `.vpack` files on `voices.mambovipi.app`, Piper neural
    voices, on-device vision/translation models) use SHA-256 and Castagnoli
    CRC32C for integrity verification only (no confidentiality encryption).

There is no user-selectable cipher, cryptographic toolkit,
network-infrastructure product, forensic capability or government-specific
customization in these clients. Post-quantum key encapsulation is distinct from
quantum key distribution.

The pinned libsignal 0.105.0 source uses `libcrux_ml_kem::kyber1024`
from libcrux-ml-kem 0.0.10 for its Kyber-1024 KEM. The library describes
this as [Kyber 1024, NIST PQC Round 3](https://docs.rs/libcrux-ml-kem/0.0.10/libcrux_ml_kem/),
which is distinct from the final FIPS 203 ML-KEM-1024 variant. Do not describe
it as an implementation of, or certified to, FIPS 203 merely because the
crate name includes ML-KEM. The [Kyber specification](https://pq-crystals.org/kyber/),
[Signal PQXDH protocol](https://signal.org/docs/specifications/pqxdh/),
Signal Sender Keys protocol, and IETF WebRTC DTLS-SRTP standards (RFC 5764 /
RFC 8827) are all published. Publication matters: Apple and BIS describe
non-standard cryptography in terms of proprietary or unpublished functionality
that has not been adopted by a recognized standards body and has not otherwise
been published; lack of final FIPS standardization alone does not establish that
classification. See [Apple’s export overview](https://developer.apple.com/help/app-store-connect/manage-app-information/overview-of-export-compliance/)
and [BIS guidance](https://www.bis.gov/learn-support/encryption-controls/license-exception-enc-740.17-b-3).

These facts support the ordinary consumer-software self-classification route
under [740.17(b)(1)](https://www.ecfr.gov/current/title-15/subtitle-B/chapter-VII/subchapter-C/part-740/section-740.17).
For mass-market treatment, retain the final retail facts: public store
distribution, published features and prices, installation by the customer, and
fixed installed cryptographic functionality. The relevant criteria are in
[Note 3](https://www.bis.gov/media/documents/resources-note-3-c5p2.pdf).
Reconcile the final dependency inventory, store availability, and distribution
choices before completing each release's store declarations; no prior CCATS or
30-day wait has been identified for this client configuration.

The earlier blanket source-notification and annual-report assumptions are
superseded. Current [742.15(b)(2)](https://www.ecfr.gov/current/title-15/subtitle-B/chapter-VII/subchapter-C/part-742/section-742.15)
limits the public-source notification requirement to non-standard cryptography.
The ordinary mass-market application also does not automatically fall into the
remaining annual reporting categories in 740.17(e)(3). The
[BIS 2021 change table](https://www.bis.gov/media/documents/table-changes-enc-wa2019-rule-final-version.pdf)
explains both changes. Broad introductory guidance must not replace those
specific provisions.

Public source preparation and signed-binary correspondence are different steps.
Qualifying source publication need not wait for a signed release, but a private
archive is not publicly available source. Preserve the source, dependency and
format documentation and bind the published archive to the eventual binaries.
No government email, filing or notification has been sent for Vipi by this work.

Country-specific requirements remain separate. Apple's
[encryption documentation table](https://developer.apple.com/help/app-store-connect/reference/app-information/export-compliance-documentation-for-encryption/)
specifies a French declaration for applicable external standard cryptography
when distributing in France. Do not answer that Vipi uses only OS encryption:
both libsignal (Signal Protocol + Sender Keys) and WebRTC/BoringSSL (DTLS-SRTP)
are external dependencies, and `ios/Vipi/Info.plist` intentionally omits
`ITSAppUsesNonExemptEncryption=false`. Final storefront choices and declarations
must be verified for every store submission.

This export assessment does not establish software-license compatibility.
On iOS, Vipi has removed Google ML Kit and CocoaPods completely in favor of
vendored MPL-2.0 Bergamot, Apache-2.0 CLD3, BSD-3-Clause zstd, and on-demand
SHA-256-verified packs from `voices.mambovipi.app/models/bergamot/v1/` (56
Mozilla MPL-2.0 + 7 Helsinki-NLP OPUS-MT CC-BY-4.0 packs). On Android, Google
ML Kit's exact linked terms remain a separate dependency review; neither
Signal's App Store availability nor its Firebase usage grants Vipi a new
permission for Android ML Kit.
