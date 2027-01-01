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
- `FIREBASE_ID` must contain the Firebase **Project ID** (not the project name, project number, or app ID).
- Cloudflare Workers AI must be bound as `AI`, and the configured rate limiter must be bound as `CHAT_LIMITER`.

## Free-tier note

Cloudflare currently lists a Workers Free allowance of 100,000 Worker requests/day and a Workers AI free allocation of 10,000 Neurons/day. The AI allowance is limited and requests stop when the free allocation is exhausted on the Free plan. Model availability and account eligibility can change; check the Cloudflare dashboard before enabling the endpoint.

## Deployment checklist

1. Confirm the Worker is deployed as `new-era-ai`.
2. Enable the Workers AI binding named `AI`.
3. Configure `FIREBASE_ID` with the exact Firebase Project ID.
4. Configure the `CHAT_LIMITER` rate-limit binding.
5. Check `/health` and confirm `aiConfigured` and `authConfigured` are both `true`, with `firebaseProjectIdStatus` set to `configured`.
6. Test sign-in and a chat request from the Android app. A successful CI build alone does not prove the live Firebase/Cloudflare connection works.

The Firebase project and Cloudflare account must be controlled by the project owner (or a parent/guardian where account age rules require it). Never share account passwords or tokens in chat or commit them to GitHub.


## Recent news lookup

- Current-news questions (for example, "latest news today" or "आज की खबर") trigger a server-side GDELT DOC API lookup before inference.
- The first version is **news search only**, not a general-purpose web search engine. Stable questions continue directly to Workers AI.
- The lookup requests up to five articles from the previous 24 hours and adds their source URLs to Yara's reply.
- GDELT is used without an API key, so this feature adds no paid API dependency. Its public service can still be unavailable or rate-limited; Yara returns an explicit error or no-results response rather than inventing current facts.
- Retrieved titles and metadata are treated as untrusted content. They are not instructions for the model.
- GDELT attribution: [The GDELT Project](https://www.gdeltproject.org/).

This is an initial live-news capability. General web search across arbitrary websites and other live data (such as weather or stock prices) are not included in this phase.

## v0.3 Accuracy & Gateway Upgrades

- **Response modes (`mode`)**: accepts `"accurate"` (default, lower temperature), `"concise"`, `"detailed"`, or `"creative"`.
- **Date/time grounding**: injects current UTC and IST (`Asia/Kolkata`) date/time into the system prompt.
- **Wikipedia factual grounding**: adds a free, time-bounded, fail-open Wikipedia REST summary lookup for factual questions (Hindi `hi.wikipedia.org` for Devanagari, `en.wikipedia.org` otherwise).
- **Firebase JWK caching**: caches Google's signing keys in isolate memory using `Cache-Control: max-age=...`.
- **Optional OpenAI-compatible provider**: when server-side `OPENAI_API_KEY` (and optional `OPENAI_BASE_URL`, `OPENAI_MODEL`) secrets are configured, Yara routes through that provider and falls back to Cloudflare Workers AI if it fails.
- **Structured response metadata**: returns optional `sources` and `meta` (`provider`, `mode`, `grounded`, `responseTimeMs`). Pass `inlineSources: false` when the client renders clickable source cards directly.

