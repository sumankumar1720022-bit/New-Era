# New Era AI backend

This Cloudflare Worker is the server-side chat gateway for the Android app.

## Current implementation

- `GET /health`: returns non-sensitive service and binding status.
- `POST /v1/chat`: validates a Firebase Authentication ID token, applies a per-user rate limit, and calls Cloudflare Workers AI.
- The model response is returned as `{ "reply": "..." }`.
- The Android app includes Firebase Email/Password sign-in and sends the ID token to the Worker.
- The Android app currently accepts the Firebase Web API Key at runtime; it is not committed to this repository.
- No permanent backend password or model-provider API key is embedded in the APK.

## Android test setup

1. In the Firebase project used by the Worker, enable **Authentication → Sign-in method → Email/Password**.
2. Create a test account in Firebase Authentication.
3. Find the project's **Web API Key** under Project settings → General.
4. Install the Android debug APK and enter that Web API Key plus the test account credentials in the sign-in screen.
5. After sign-in, send a short test message to Yara.

The app keeps the Firebase ID token in memory only. It does not persist the password or token. The current prototype does not yet refresh expired ID tokens automatically; if a session expires, sign out and sign in again.

Never send passwords, API keys, ID tokens, or other credentials in chat, screenshots, or GitHub issues. If reporting an error, hide the email and API key.

## Security and limits

- The Worker verifies the token signature and Firebase project claims server-side.
- The rate limiter allows at most 10 requests per user per 60 seconds.
- Request bodies, conversation length, and message length are bounded.
- User message content is sent to the configured AI inference provider. Do not send passwords, API keys, or private personal information.
- The chat route fails closed until the Firebase project and Cloudflare bindings are configured.
- Optional `FIREBASE_SERVICE_ACCOUNT_JSON` health validation checks that a Cloudflare secret contains service-account JSON with the required fields and a matching `project_id`. The health endpoint returns only a status (`missing`, `invalid_json`, `invalid_format`, `project_mismatch`, or `configured`); it never returns or logs the credential.
- This optional JSON check is diagnostic only. Firebase ID-token verification continues to use Google's public JWKs, so the service-account private key is not used by the chat authentication flow.
- `FIREBASE_ID` must contain the Firebase **Project ID** (not the project name, project number, or app ID).
- Cloudflare Workers AI must be bound as `AI`, and the configured rate limiter must be bound as `CHAT_LIMITER`.

## Free-tier note

Cloudflare currently lists a Workers Free allowance of 100,000 Worker requests/day and a Workers AI free allocation of 10,000 Neurons/day. The AI allowance is limited and requests stop when the free allocation is exhausted on the Free plan. Model availability and account eligibility can change; check the Cloudflare dashboard before enabling the endpoint.

## Deployment checklist

1. Confirm the Worker is deployed as `new-era-ai`.
2. Enable the Workers AI binding named `AI`.
3. Configure `FIREBASE_ID` with the exact Firebase Project ID.
4. Optionally add a Cloudflare **Secret** named `FIREBASE_SERVICE_ACCOUNT_JSON` and paste the complete Firebase service-account JSON. Do not commit this JSON to GitHub, add it to `wrangler.toml`, or share it in chat. Confirm `/health` reports `firebaseServiceAccountJsonStatus: "configured"`.
5. Configure the `CHAT_LIMITER` rate-limit binding.
6. Check `/health` and confirm `aiConfigured` and `authConfigured` are both `true`, with `firebaseProjectIdStatus` set to `configured`.
7. Test sign-in and a chat request from the Android app. A successful CI build alone does not prove the live Firebase/Cloudflare connection works.

The Firebase project and Cloudflare account must be controlled by the project owner (or a parent/guardian where account age rules require it). Never share account passwords or tokens in chat or commit them to GitHub.
