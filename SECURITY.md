# Security Policy

Vipi is an end-to-end encrypted (E2EE) messenger built on official `libsignal`
bindings (`0.105.0`), Signal Sealed Sender, and per-account AES-256-GCM local
vaults backed by iOS Keychain and Android Keystore. We take security and
cryptographic bugs seriously.

## Supported Versions

Security fixes are applied to the latest commit on `main` and shipped in the
next App Store and Google Play release.

## Reporting a Vulnerability

**Please do NOT open a public GitHub issue for security vulnerabilities.**

Instead, report vulnerabilities privately through one of these channels:

1. **GitHub Private Vulnerability Reporting** (preferred): Use the
   **Security -> Advisories -> Report a vulnerability** workflow on
   `https://github.com/FallSoftCo/vipi-clients/security/advisories/new`.
2. **Email:** `security@fallsoft.co`

Please include:
- A clear description of the issue and affected platform(s) (`ios/`, `android/`,
  or protocol wire format).
- Exact commit hash or app version and build number.
- Minimal reproduction steps, proof-of-concept inputs, or packet/fixture traces.
- Impact assessment (e.g., plaintext exposure, identity-key bypass, ratchet
  desynchronization, authentication bypass, local vault compromise).

## Disclosure Process

- We aim to acknowledge private reports within **3 business days**.
- We will coordinate a fix, regression test, and store release timeline before
  public disclosure.
- Please give us reasonable time to patch and distribute client updates before
  publishing exploit details.

## Cryptographic Scope & Non-Goals

- **In scope:** Signal session/ratchet/PQXDH/Sealed Sender protocol handling
  (`Crypto/`, `Groups/`), `MessageVault` AEAD integrity/atomicity, `MessageJournal`
  deduplication & rollback resistance, `HistoryBackupCodec`, OAuth PKCE/session
  isolation, notification preview redaction (`VipiNotificationService`,
  `notifications/`), and memory safety in bundled native JNI (`android/app/src/main/cpp/`).
- **Out of scope:** Physical compromise of an unlocked device with root/jailbreak
  access, OS-level rollback of an entire device storage snapshot, or third-party
  translation SDKs governed by Apple/Google platform security policies.
