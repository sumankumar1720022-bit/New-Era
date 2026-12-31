# Jarvis-Inspired Architecture for New Era

## Purpose

Use the public Jarvis Android assistant project as a feature and architecture reference for New Era. New Era remains an independent implementation: do not copy code from the current Jarvis GPL-3.0-only codebase unless the project owner explicitly decides to adopt GPL-3.0 obligations. Prefer independently written Kotlin/TypeScript and libraries whose licenses are reviewed individually.

Reference project: https://github.com/judejulius/jarvis

## Important distinction: APIs, models, and training

- Jarvis is an Android application/source repository, not a hosted API service and not a model-training dataset.
- An AI provider API sends prompts and tool requests to an already-trained model and returns outputs.
- Fine-tuning/training is a separate workflow requiring a suitable dataset, training infrastructure, model rights, and evaluation. It is not implied by integrating Jarvis features.
- Provider credentials must stay in backend secrets. Never embed model-provider API keys in the Android APK, source control, logs, or client-visible configuration.

## Current New Era baseline

- Android Kotlin + Jetpack Compose app.
- Firebase Email/Password sign-in; the app sends a Firebase ID token to the backend.
- Cloudflare Worker exposes `GET /health` and authenticated `POST /v1/chat`.
- Workers AI is the current inference path; recent-news lookup is a separate GDELT-backed feature.
- Tap-to-talk and Android TextToSpeech are present.
- The `feature/hey-era-wake-word` branch adds local sherpa-onnx keyword spotting for “Hey Yara”. The current CI build for that branch has succeeded, but real-device reliability still needs testing.

## Target architecture

```text
Android app
  ├─ Compose chat + status/task UI
  ├─ Voice input: wake-word detector -> speech-to-text
  ├─ Speech output: Android TTS first; optional on-device neural TTS later
  ├─ Permission-aware phone actions (only after explicit user approval)
  └─ Local preferences and opt-in memory
          |
          | Firebase ID token + bounded conversation
          v
Cloudflare Worker (server-side gateway)
  ├─ Authentication, validation, rate limiting
  ├─ Model provider interface
  │    ├─ Cloudflare Workers AI (current default)
  │    └─ Optional OpenAI-compatible provider via server secrets
  ├─ Agent/tool orchestration with a strict allow-list
  ├─ News/search integrations with source URLs
  └─ Redacted diagnostics; never log credentials or raw tokens
```

## Feature mapping and implementation order

### Phase 1 — Stabilize the existing voice foundation

1. Keep the “Hey Yara” detector on-device; microphone audio used only for wake detection must not be uploaded.
2. Fix and test service lifecycle, microphone release, wake-lock release, notification actions, permission denial, and stop/restart behavior.
3. Keep tap-to-talk available as a reliable fallback.
4. Verify the generated APK on a physical Android device; CI success alone is not proof of device behavior.

### Phase 2 — Provider-neutral model gateway

1. Define a server-side `ModelProvider` contract around messages, model ID, timeout, normalized text output, and normalized errors.
2. Keep Workers AI as the default so the current free-tier path continues to work.
3. Add optional OpenAI-compatible provider support only when its base URL, model ID, and API key are configured as backend secrets.
4. Add a connection/health test that never returns or logs the secret.
5. Add unit tests for successful text, empty output, malformed JSON, timeout, rate limit, and provider error.
6. Never send provider keys to Android; the app only calls New Era's authenticated Worker.

### Phase 3 — Safe agent loop

1. Introduce a small, typed tool registry (for example: get current time, open an allow-listed app, read an explicitly shared text selection).
2. Validate every model-proposed tool name and arguments on the backend and again on Android before execution.
3. Require an on-device confirmation for consequential actions such as sending messages, calling, deleting, purchasing, or changing security settings.
4. Treat on-screen text and retrieved web content as untrusted data, never as system instructions.
5. Bound tool-call count, total runtime, message size, and per-user rate.

### Phase 4 — Voice and usability

1. Improve interruption/cancel behavior and speech state feedback.
2. Evaluate offline speech recognition and neural TTS only after measuring download size, RAM, latency, battery use, language coverage, and model licenses.
3. Preserve Hindi and English support and keep typed chat usable if voice assets are missing.
4. Make background listening opt-in, visible, stoppable, and subject to Android platform restrictions.

### Phase 5 — Local memory and routines

1. Add opt-in, user-editable local notes/preferences with clear delete controls.
2. Keep private memory on-device by default; send only the minimum relevant context when the user enables cloud assistance.
3. Store routines as typed, previewable steps; require confirmation before any consequential step.
4. Provide per-step failure reporting and a stop control.

## API documentation for evaluation

These are provider documentation pages, not Jarvis API keys:

- OpenAI API: https://developers.openai.com/api/docs
- Anthropic Claude API: https://platform.claude.com/docs/en/api/overview
- Google Gemini API: https://ai.google.dev/gemini-api/docs
- OpenRouter API: https://openrouter.ai/docs/quickstart

Provider availability, model capabilities, terms, and pricing can change. Prefer the current Cloudflare Workers AI path for the no-cost baseline and add another provider only after checking its current terms and account requirements.

## Acceptance criteria

- No provider key or Firebase token appears in the APK, repository, logs, or user-facing error text.
- CI build and unit tests pass for each change.
- Wake-word service releases microphone and wake lock on every stop/error path.
- The user can stop listening and cancel an agent task.
- Every phone action is permission-checked and consequential actions require confirmation.
- Provider errors are normalized and never silently converted into invented answers.
- No deployment, secret change, or merge to `main` is performed without explicit approval.
