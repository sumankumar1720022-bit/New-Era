# New Era AI backend

This Cloudflare Worker is the server-side chat gateway for the Android app.

## Current state

- `GET /health`: non-sensitive service status.
- `POST /v1/chat`: validates a Firebase Authentication ID token, applies a per-user rate limit, and calls Cloudflare Workers AI.
- The model response is returned as `{ "reply": "..." }`.
- The API key for an external model provider is not needed; inference uses the Cloudflare AI binding.
- The chat route fails closed until the Firebase project and Cloudflare bindings are configured.

## Security

- The Android app must send a short-lived Firebase ID token in the Authorization bearer header. Never embed a permanent backend password or provider secret in the APK.
- The Worker verifies the token signature and Firebase project claims server-side.
- The rate limiter allows at most 10 requests per user per 60 seconds.
- Request bodies, conversation length, and message length are bounded.
- User message content is sent to the configured AI inference provider. Do not send passwords, API keys, or private personal information.
- Do not deploy this endpoint until Firebase Authentication and the Cloudflare AI binding are configured.

## Free-tier note

Cloudflare currently lists a Workers Free allowance of 100,000 Worker requests/day and a Workers AI free allocation of 10,000 Neurons/day. The AI allowance is limited and requests stop when the free allocation is exhausted on the Free plan. Model availability and account eligibility can change; check the Cloudflare dashboard before enabling the endpoint.

## Configure later

1. Create a Cloudflare Worker from this directory.
2. Enable the Workers AI binding named `AI`.
3. Create a Firebase project and enable a suitable sign-in provider. Do not use anonymous sign-in for a public deployment because users could evade per-user rate limits by creating fresh anonymous identities.
4. Set `FIREBASE_PROJECT_ID` as a Worker secret/variable.
5. Deploy only after reviewing Firebase app restrictions and the rate-limit configuration.
6. Add Firebase Auth to the Android app and send its short-lived ID token to `POST /v1/chat`.

The Firebase project and Cloudflare account must be controlled by the project owner (or a parent/guardian where account age rules require it). Never share account passwords or tokens in chat or commit them to GitHub.
