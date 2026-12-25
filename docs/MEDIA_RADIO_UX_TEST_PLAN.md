# Phase 6 Media Sequencing, Live Radio Playlist & Watch Together — UX, Protocol & Hardware Verification Plan

> **Scope:** Public-safe cross-platform pure-core verification (`qa/protocol/media-radio-vectors-v1.json`), privacy & external-network silence audits, Spotify Non-Streaming SDA compliance gates, YouTube WebView policy compliance, and physical-hardware end-to-end qualification (`Android` ↔ `vipi-backend` PostgreSQL 16 ↔ `iOS` / `iPadOS`).

---

## 1. Core Architectural & Policy Invariants Under Test

| Invariant | Golden Vector / Pure-Core Seam | Pass Criterion |
| :--- | :--- | :--- |
| **Zero Network Calls on Message Receipt** | `CrossProviderTrackMatcher.planLazyResolution` (`on_message_receipt`) | Incoming messages containing Spotify, Apple Music, or YouTube links trigger **0** outbound provider/lookup requests on delivery, background sync, or chat open. Resolution fires **strictly on explicit user tap**. |
| **Strict Queue Partition (`music_queue` vs. `youtube_queue`)** | `MediaLinkExtractor`, `ThreadMediaQueueEngine` | Spotify and Apple Music tracks populate `music_queue`; YouTube (`youtube.com`, `youtu.be`, `/shorts/`, `m.youtube.com`, and `music.youtube.com`) populates `youtube_queue` exclusively (`message_id:track_index` IDs). YouTube is **never** mixed into `music_queue` or ISRC catalog lookups. |
| **Spotify Non-Streaming SDA Boundary** | `SpotifyNonStreamingPlanner` | PKCE OAuth (`client_id` only) requests strictly `playlist-read-private`, `playlist-modify-private`, and `user-read-currently-playing`. Outbound calls to `/v1/me/player/play`, `/v1/me/player/queue`, `/v1/me/player` transfer, or App Remote SDK are **hard-blocked** so Vipi never wakes remote Spotify Connect speakers. |
| **Transient-Only Spotify Metadata & `.vipihistory` Hygiene** | `MediaQueueItem.scrubbedForHistoryBackup`, `MediaVaultPersistencePolicy` | Spotify API metadata and cover artwork exist only in short-lived transient memory (`<= 1h` TTL) and are stripped from `.vipihistory` backups alongside all queue, cursor, token, presence, and Watch Together vault kinds. |
| **Qualifier-Guarded Cross-Provider Matching** | `CrossProviderTrackMatcher.matchBestCandidate` | Exact 12-char uppercase ISRC wins first; fuzzy fallback (Unicode NFKC + diacritic fold + `feat.`/`ft.` normalization + `±3,000 ms` duration tolerance) rejects `live`, `karaoke`, `remix`, `sped_up`, `slowed`, `cover`, and `instrumental` mismatches unless **both** source and candidate carry the exact same qualifier set. |
| **Zero Clock Sync in Live Radio Presence** | `LiveRadioPresenceEngine` | Ambient E2EE beacons (`90s` default TTL, `[15s, 180s]` clamped) exclude blocked peers, untrusted Message Requests, and self-duplication. Tapping `"Tune in here"` resolves the target bubble at `position_ms == 0` with **zero** lock-step audio clock sync. |
| **Foreground-Only Compliant Watch Together** | `WatchTogetherSyncEngine` | Docked `16:9` IFrame WebView (`>= 200×200 px`, zero occluding overlays, owned `https://` `baseURL`, `playsinline=1`), `> 1,750 ms` drift threshold (`[1500, 2000] ms` deadband), deterministic LWW conflict resolution, Error `101`/`150`/`153` handling, and mandatory pause on Android `onPause()`. |

---

## 2. Protocol & Privacy Gate Protocols

### 2.1 Gate P1 — Lazy On-Tap Network-Silence Verification (`0` Calls on Receipt)
1. **Setup:** Attach physical **Pixel 6** and **iPhone SE** through an inspecting proxy / packet capture (`tcpdump` / Xcode Network Instrument) filtering all external traffic outside the Vipi E2EE relay.
2. **Case A (`music_provider = spotify` or `apple_music`):**
   - Receive 10 E2EE messages containing mixed Spotify (`/intl-es/track/...`, `spotify:track:...`), Apple Music (`?i=...`, `/song/...`), and YouTube (`youtu.be/...`, `music.youtube.com/...`) links while:
     - App is force-quit / backgrounded (NSE / WorkManager wake), and
     - Thread is opened and scrolled in foreground.
   - **Required Assertion:** **0** DNS or HTTPS connections to `*.spotify.com`, `*.scdn.co`, `*.apple.com`, `*.youtube.com`, or `youtu.be` until the user explicitly taps `"Play"`, `"Play from here"`, or `"Tune in here"`.
3. **Case B (`music_provider = none`):**
   - Verify tapping any link hands off the tracking-stripped canonical URL directly to the OS URL opener with **0** Vipi catalog lookup requests.

### 2.2 Gate P2 — URL Sanitization & SSRF / Lookalike Rejection
- Verify all 34 `url_extraction_cases` in `qa/protocol/media-radio-vectors-v1.json` across both Kotlin (`:core:test`) and Swift (`VipiCoreTests`):
  - Tracking query keys (`si`, `utm_*`, `nd`, `ls`, `app`, `at`, `ct`, `itsct`, `itscg`, `feature`, `pp`) and fragments are stripped from canonical URLs.
  - Unsafe schemes (`javascript:`, `file:`, `data:`, `blob:`, `intent:`, `http:`), embedded credentials (`user:pass@...`), non-`443` ports, loopback/private IPs (`127.0.0.1`, `[::1]`), path traversal (`..`), and lookalike hosts (`evil-youtube.com`, `spotify.com.evil.tld`, `open.spotify.com.evil.tld`, `notmusic.apple.com`) are rejected fail-closed.

---

## 3. Native Sequencing & Cross-Provider Hardware Qualification

### 3.1 Gate H1 — iOS Cross-Storefront Apple Music `.findEquivalents` & Conditional `.tail` Append (`iPhone SE` & `iPad`)
1. **Cross-Storefront Normalization:**
   - Sign into an Apple Account configured for the **US (`us`)** Apple Music storefront on physical **iPhone SE**.
   - Receive a thread containing Japanese (`music.apple.com/jp/song/...`) and UK (`geo.music.apple.com/gb/album/...?i=...`) Apple Music links.
   - Tap `"Play from here"` on the first bubble:
     - `AppleMusicQueuePlanner` flags `needsFindEquivalents == true`.
     - `MusicCatalogResourceRequest<Song>` executes with `.findEquivalents`, resolving playable US-storefront equivalents and queuing them into `SystemMusicPlayer.shared` in a single tap without leaving a broken regional catalog stub.
2. **Non-Intrusive Live `.tail` Append:**
   - While `SystemMusicPlayer.shared` is actively playing `msg-1:0` from Thread A, receive a new song `msg-4:0` in Thread A -> verify `shouldAppendTailLive == true` appends `msg-4:0` to `.tail` seamlessly.
   - Switch to the native Apple Music app and play an unrelated personal album, then receive `msg-5:0` in Thread A -> verify `shouldAppendTailLive == false` (user's personal listening session is **never** hijacked).
3. **Android Guard:**
   - Verify Android skips the unmaintained Android MusicKit SDK (`supportedOnPlatform == false`) and routes Apple Music links cleanly through Layer 4 ISRC/fuzzy resolution for Spotify users or direct HTTPS open for `none`.

### 3.2 Gate H2 — YouTube `watch_videos` → `TLGG` Native App Handoff (`Pixel 6` & `iPhone SE`)
1. Populate a thread with **65 YouTube links** (`youtube.com/watch?v=...`, `youtu.be/...?t=90`, `youtube.com/shorts/...`, `music.youtube.com/watch?v=...`).
2. Tap `"Play from here"` at item `#6` (`index 5`):
   - Client issues a redirect-refusing (`followRedirects = false`) request to `https://www.youtube.com/watch_videos?video_ids=<50_comma_separated_ids>` (`indices 5..54`, tracking and `t=` stripped from batch IDs).
   - Captures `303 Location` `https://www.youtube.com/watch?v=<id6>&list=TLGG...`, validates the allowlisted YouTube HTTPS host and `TLGG` prefix (`YouTubeWatchVideosPlanner.resolveRedirectOrFallback`), and hands the URL to the native YouTube app, queuing all 50 videos seamlessly.
3. **Zero-Cache & Fallback Proof:**
   - Verify `cacheable == false` (no `TLGG` URL written to SQLite, `MessageVault`, or HTTP disk cache).
   - Simulate Airplane Mode / `429` / non-`TLGG` `Location` header -> verify immediate, crash-free fallback to single-video URL `https://www.youtube.com/watch?v=<id6>&t=90s`.

### 3.3 Gate H3 — Spotify Non-Streaming SDA & Remote Connect Speaker Non-Wake Test (`Pixel 6` & `iPhone SE`)
1. **Remote Speaker Hazard Setup:**
   - Start Spotify playback on a **second device** (desktop app or smart speaker) logged into the **same Spotify account** so Spotify Connect registers an active remote speaker.
   - Pause or leave the remote speaker idle in a quiet room.
2. **100-Track Reusable `"Vipi Radio"` Handoff:**
   - On **Pixel 6** (and repeat on **iPhone SE**), connect Spotify via PKCE (`client_id` only) and tap `"Play from here"` on a thread with **130 shared tracks** (mixed Spotify + Apple Music links resolved via Layer 4).
   - Verify Vipi updates the single reusable private `"Vipi Radio"` playlist (`PUT /v1/playlists/{id}/items` with the `100`-track slice starting at cursor) and opens `https://open.spotify.com/track/{cursorId}?context=spotify:playlist:{playlistId}` locally.
   - **Critical Pass Criterion:** Zero requests hit `/v1/me/player/play` or `/v1/me/player/queue`; playback opens locally in the mobile Spotify app and **never** unexpectedly blasts audio out of the remote living-room/desktop Connect speaker.
3. **6-Month Refresh-Token Ceiling & `invalid_grant` Recovery:**
   - Inject an expired refresh-token timestamp (`age >= 180 days`) or mocked `400 invalid_grant` token response -> verify calm inline `"Reconnect Spotify"` banner appears with 1-tap PKCE re-auth and zero crash loops.

---

## 4. Ambient Live Radio Presence & Foreground Watch Together Qualification

### 4.1 Gate H4 — Ambient "Live Radio Playlist" Presence, Trust Filtering & Battery Audit
1. **Cross-Platform Live Presence (`Pixel 6` ↔ `vipi-backend` PG16 ↔ `iPhone SE` & `iPad`):**
   - Start thread radio on **Pixel 6** (Spotify read-only `GET /v1/me/player/currently-playing`) and **iPhone SE** (local `SystemMusicPlayer.shared.queue.currentEntry`, Apple Music).
   - Open the group thread on **iPad**:
     - Calm top pill displays `"2 listening · Alex is on …"`.
     - Friend avatars attach next to the matching song bubbles (even when Pixel 6 plays the Spotify equivalent and iPhone SE plays the Apple Music equivalent matched via normalized 12-char ISRC!).
     - Tap `"Tune in here"` on iPad -> starts playback from the beginning of that song (`position_ms == 0`, zero clock sync).
2. **Trust & Self-Echo Guard:**
   - Verify beacons from blocked users, unaccepted Message Requests, and multi-device self-echoes never appear in listener counts or bubble avatars.
3. **Foreground-Scoped Battery & `90s` TTL Test:**
   - Background Vipi or lock the screen on Pixel 6 and iPhone SE -> verify Spotify `currently-playing` polling and E2EE beacon emission stop immediately (`0` background wakeups over a 30-minute lock soak), and remote peers clear the listener avatar cleanly once the `90s` TTL elapses (or immediately upon stop tombstone).

### 4.2 Gate H5 — YouTube Watch Together Error `153` Prevention, Deadband Sync & Android `onPause()` Mute
1. **WebView Policy & Error `153` Prevention (`Pixel 6`, `iPhone SE`, `iPad`):**
   - Launch docked `16:9` Watch Together player (`>= 200×200 px` verified on `375×667` iPhone SE and `360dp` Android split layouts, zero occluding UI overlays over video chrome, `playsinline=1`).
   - Verify HTML wrapper loads with an owned `https://` `baseURL` and `Referrer-Policy: strict-origin-when-cross-origin` -> **0** YouTube Error `153` failures across 10 consecutive videos.
2. **NTP-Offset Anchor Sync & `[1500, 2000] ms` Deadband:**
   - Across **Pixel 6** and **iPhone SE** on live PG16 relay, verify play, pause, seek, and `1.5×` rate changes converge via `WatchTogetherAnchorState` LWW revisions.
   - Inject synthetic `1,500 ms` and `1,750 ms` drift -> verify **0** seeks (`no_op`, smooth playback). Inject `1,800 ms` drift -> verify single clean seek to projected NTP-synced position.
3. **Unembeddable Error `101` / `150` Auto-Advance & Timestamped Comments:**
   - Queue an embedding-disabled music video (`101`/`150`) followed by a standard video -> verify automatic advance to the next queued video (and clean halt + `"Open in YouTube"` fallback if `> 3` consecutive errors occur or queue ends).
   - Post timestamped comments `{ video_id, at_ms, text }` from both devices -> verify deterministic `(at_ms, created_at_ms, comment_id)` ordering and clamped seek-to-comment within `[0, duration_ms]`.
4. **Mandatory Android Background Audio Stop (`Pixel 6`):**
   - While Watch Together video is playing with audible sound on **Pixel 6**, press the Home button and repeat by locking the screen (`Activity.onPause()`):
   - **Critical Pass Criterion:** `WebView` immediately executes `pauseVideo()` and audio output drops to **silence within `< 150 ms`** (strict YouTube background-playback policy compliance).

---

## 5. Atomic `AccountDeletion` & `.vipihistory` Backup Verification

1. **`.vipihistory` Export Audit:**
   - Export an encrypted `.vipihistory` archive from a populated account with active `music_queue`, `youtube_queue`, playback cursors, Spotify PKCE connection, transient Spotify track cache, Live Radio beacons, and Watch Together comments/anchors.
   - Decrypt and inspect the archive in a test harness: verify **0** `media-music-queue`, `media-youtube-queue`, `media-playback-cursor`, `spotify-transient-meta`, `spotify-pkce-token`, `live-radio-presence`, or `watch-together-anchor` records exist, and **0** Spotify API metadata strings or `i.scdn.co` artwork URLs are present.
2. **Atomic `AccountDeletion` Wipe (`Pixel 6` & `iPhone SE`):**
   - Trigger full `AccountDeletion` on device -> verify SQLCipher / `MessageVault` tables, Android KeyStore / iOS Keychain Spotify PKCE tokens, `"Vipi Radio"` playlist ID binding, in-memory transient caches, and active Watch Together WebView storage/cookies are 100% erased (`AccountMediaRadioState.isCompletelyErased == true`).
