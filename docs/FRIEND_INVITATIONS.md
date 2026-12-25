# Friend invitations

A personal invitation opens a one-to-one chat with the inviter after the recipient signs in, creates a profile and readies their messaging device. Invite recipients can reach the conversation while language assets download. The app saves the contact and the empty chat in the recipient’s local account data. The first message uses the usual encrypted send flow.

## Link and API contract

- `POST /v1/invitations` authenticates the inviter and returns `url` and `expires_at`.
- The public HTTPS URL is `https://api.mambovipi.app/invite/join/<token>`. Opening the page or generating a preview leaves the invitation available. Existing `/invite/<username>` links still open the username lookup flow.
- `POST /v1/invitations/claim` accepts `{"token":"…"}` for the authenticated recipient and returns `{"inviter":{"id":"…","username":"…","display_name":"…"}}`. A repeated claim by the same eligible account can restore local progress. A terminal unavailable response clears the saved invitation. A network error, 429 or server failure can be retried from the same invitation.
- Issuance creates a separate opaque token for each share. The token expires after 30 days. The database stores its fingerprint and the account IDs needed to reserve and resume the claim. It removes expired records during scheduled maintenance. A claim creates zero messages and leaves the inviter’s inbox alone.
- Onboarding can call `POST /v1/invitations/draft` before either person has an account. It returns the share URL and a separate private activation key. The app saves the key in its protected, device-local store before opening the share sheet.
- After signup and profile setup, the inviter’s app binds the saved invitation to its account with `POST /v1/invitations/activate`, which also extends its expiry to 30 days. Claims made before activation return HTTP 202 and reserve the link for that recipient. The recipient’s app keeps the link and checks briefly while open. Opening the app again or tapping Try again resumes the claim.
- An unused onboarding draft expires after seven days. Draft issuance is limited to four per IP network per minute and thirty total per minute. The application stores only a keyed digest of the network in the existing rate-window table. The private activation key never enters the shared message, App Clip, Play referrer, or URL.

## Deployment boundary & configuration

Schema migration `20261129_01_friend_invitations` is reconciled into the main migration chain (current Alembic head: `20261223_01_guest_attestation`). Code default `invitations_enabled` in `core/config.py` remains `False`; `deploy/env/features.env.example` enables `VIPI_INVITATIONS_ENABLED=true`.

1. Ensure the API and expiry service hold their intended privileges on invitation tables and that the backup policy excludes invitation rows. In `vipi-backend`, follow `docs/HUMAN_RELEASE.md` for release/rollback verification.
2. The production edge serves the Apple association file from a static release directory. Publish the updated association there, preserving the existing full-app routes. Add `3TNL2455JT.co.fallsoft.vipi.Clip` to `appclips.apps`. Verify the HTTPS file and Apple’s cached copy. Preserve the existing Android signing fingerprint in `assetlinks.json` and verify against Play’s signing certificate. [Apple App Clip invocations](https://developer.apple.com/documentation/appclip/supporting-invocations-from-your-website-and-the-messages-app) · [Android App Links](https://developer.android.com/training/app-links/verify-applinks)
3. In Apple Developer, provision the full app and embedded Clip with the association and invitation-only app group (`group.co.fallsoft.vipi.invitation`). In App Store Connect, configure reviewed App Clip experiences for **both** `https://api.mambovipi.app/invite/join` (1:1 invitations) and `https://api.mambovipi.app/invite/group` (group invitations) on the compatible full-app release — do **not** register bare `/invite` so legacy `/invite/<username>` links stay on the full-app/web route. Use App Store ID `6832624092`. Verify the fallback from an ordinary App Store install by reopening the original invitation. [App Clip experience setup](https://developer.apple.com/help/app-store-connect/offer-app-clip-experiences/configure-an-advanced-app-clip-experience) · [App Clip data handoff](https://developer.apple.com/documentation/appclip/sharing-data-between-your-app-clip-and-your-full-app)
4. Confirm a Play-signed compatible build for `co.fallsoft.vipi` and install it using a Play link from the actual invite page. The encoded referrer carries `vipi_invite=<token>`. Check recovery by reopening the invite after an install started outside that link. [Play Install Referrer](https://developer.android.com/google/play/installreferrer/library)
5. Publish the matching privacy text at the public apex. Verify the public page sends `Cache-Control: no-store` and `Referrer-Policy: no-referrer`, and check that invite paths and claim bodies are excluded from request logs and analytics. Run the device checks below before making issuance generally available. Keep expiry enabled so old invitation records continue to age out during a pause. Restore service using a runtime compatible with the live schema.

## Device acceptance

Use dedicated test accounts on a physical iPhone and a physical Play-equipped Android phone. Save device, build, storefront and redacted test receipts. Test the following transitions with real signed builds.

| Path                                          | Expected result                                                                                                                     |
| --------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------- |
| Installed app receives a new link             | The app retains the invite through sign-in and opens the inviter’s chat once.                                                       |
| Android fresh Google Play install             | The first-launch referrer resumes the invite after account and device setup.                                                        |
| iPhone fresh App Clip visit                   | Save the invite in the Clip, install the full app on the same device, then finish sign-up and open the chat.                        |
| Direct storefront install                     | Opening the original invitation afterward resumes the flow on both platforms.                                                       |
| Restart before claim or after server success  | The same recipient finishes once. Duplicate contact and conversation rows are absent.                                               |
| Expiry, account switch, self-invite, or block | The app protects the active account and gives the recipient a way back to Chats.                                                    |
| Already has a conversation with the inviter   | The existing history opens at its normal position.                                                                                  |
| Newly created empty chat                      | The contact and empty row survive a relaunch. The inviter receives one encrypted message when the recipient actually taps Send.     |
| Inviter is signed out when sharing            | The saved draft binds after profile setup. Verify both signup orders, including a recipient who is already waiting for the inviter. |
