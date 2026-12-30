export interface Env {
  AI: Ai;
  FIREBASE_ID: string;
  CHAT_LIMITER: RateLimit;
}

export function getFirebaseProjectId(value: unknown): string | null {
  if (typeof value !== "string") return null;
  const projectId = value.trim();
  return projectId.length > 0 ? projectId : null;
}


type ChatRole = "user" | "assistant";
type ChatMessage = { role: ChatRole; content: string };

const JSON_HEADERS = {
  "content-type": "application/json; charset=utf-8",
  "cache-control": "no-store",
};

function json(data: unknown, status = 200): Response {
  return new Response(JSON.stringify(data), { status, headers: JSON_HEADERS });
}

function decodeBase64Url(value: string): string {
  const normalized = value.replace(/-/g, "+").replace(/_/g, "/");
  return atob(normalized.padEnd(Math.ceil(normalized.length / 4) * 4, "="));
}

async function readJsonLimited(request: Request): Promise<unknown | undefined> {
  if (!request.body) return undefined;
  const reader = request.body.getReader();
  const chunks: Uint8Array[] = [];
  let total = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      total += value.byteLength;
      if (total > 16_384) {
        await reader.cancel();
        throw new Error("BODY_TOO_LARGE");
      }
      chunks.push(value);
    }
  } finally {
    reader.releaseLock();
  }
  const merged = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    merged.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return JSON.parse(new TextDecoder().decode(merged));
}

function textFromContent(value: unknown): string | null {
  if (typeof value === "string") return value.trim() || null;
  if (!Array.isArray(value)) return null;
  const parts = value
    .filter((part): part is { type?: unknown; text?: unknown } =>
      part !== null && typeof part === "object"
    )
    .filter((part) => part.type === "text" && typeof part.text === "string")
    .map((part) => (part.text as string).trim())
    .filter(Boolean);
  return parts.length ? parts.join("\\n") : null;
}

export function extractAiReply(value: unknown): string | null {
  if (!value || typeof value !== "object") return null;
  const result = value as {
    response?: unknown;
    choices?: Array<{
      text?: unknown;
      message?: { content?: unknown; refusal?: unknown };
    }>;
  };
  const direct = textFromContent(result.response);
  if (direct) return direct;

  const choice = result.choices?.[0];
  const messageContent = textFromContent(choice?.message?.content);
  if (messageContent) return messageContent;

  const choiceText = textFromContent(choice?.text);
  if (choiceText) return choiceText;

  const refusal = typeof choice?.message?.refusal === "string"
    ? choice.message.refusal.trim()
    : "";
  return refusal || null;
}

function validMessages(value: unknown): value is ChatMessage[] {
  if (!Array.isArray(value) || value.length < 1 || value.length > 12) return false;
  return value.every((item) =>
    item !== null &&
    typeof item === "object" &&
    ((item as ChatMessage).role === "user" || (item as ChatMessage).role === "assistant") &&
    typeof (item as ChatMessage).content === "string" &&
    (item as ChatMessage).content.trim().length > 0 &&
    (item as ChatMessage).content.length <= 4000
  );
}

async function verifyFirebaseToken(token: string, projectId: string): Promise<string | null> {
  const parts = token.split(".");
  if (parts.length !== 3) return null;

  try {
    const decode = (part: string) => JSON.parse(decodeBase64Url(part));
    const header = decode(parts[0]) as { alg?: string; kid?: string };
    const payload = decode(parts[1]) as {
      aud?: string; iss?: string; sub?: string; exp?: number; iat?: number;
    };
    if (header.alg !== "RS256" || !header.kid) return null;
    if (payload.aud !== projectId || payload.iss !== `https://securetoken.google.com/${projectId}`) return null;
    if (!payload.sub || payload.sub.length > 128) return null;
    const now = Math.floor(Date.now() / 1000);
    if (!payload.exp || payload.exp <= now || !payload.iat || payload.iat > now + 60) return null;

    const keyResponse = await fetch("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com");
    if (!keyResponse.ok) return null;
    const keySet = await keyResponse.json() as { keys?: JsonWebKey[] };
    const jwk = keySet.keys?.find((key) => (key as JsonWebKey & { kid?: string }).kid === header.kid);
    if (!jwk) return null;

    const publicKey = await crypto.subtle.importKey(
      "jwk", jwk, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["verify"]
    );
    const signatureBytes = Uint8Array.from(
      decodeBase64Url(parts[2]),
      (character) => character.charCodeAt(0)
    );
    const data = new TextEncoder().encode(`${parts[0]}.${parts[1]}`);
    const valid = await crypto.subtle.verify("RSASSA-PKCS1-v1_5", publicKey, signatureBytes, data);
    return valid ? payload.sub : null;
  } catch {
    return null;
  }
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);

    if (request.method === "GET" && url.pathname === "/health") {
      const projectId = getFirebaseProjectId(env.FIREBASE_ID);
      return json({
        ok: true,
        service: "new-era-ai",
        aiConfigured: Boolean(env.AI),
        authConfigured: projectId !== null,
        firebaseProjectIdStatus: projectId
          ? "configured"
          : env.FIREBASE_ID === undefined
            ? "missing"
            : "empty",
      });
    }

    if (url.pathname !== "/v1/chat") return json({ error: "Not found" }, 404);
    if (request.method !== "POST") return json({ error: "Method not allowed" }, 405);
    const projectId = getFirebaseProjectId(env.FIREBASE_ID);
    if (!projectId || !env.AI || !env.CHAT_LIMITER) {
      return json({ error: "Service is not configured yet" }, 503);
    }

    const authorization = request.headers.get("authorization") ?? "";
    if (!authorization.startsWith("Bearer ")) return json({ error: "Authentication required" }, 401);
    const userId = await verifyFirebaseToken(authorization.slice(7), projectId);
    if (!userId) return json({ error: "Invalid or expired session" }, 401);

    const rate = await env.CHAT_LIMITER.limit({ key: userId });
    if (!rate.success) return json({ error: "Too many requests. Please wait a moment." }, 429);

    let body: unknown;
    try {
      body = await readJsonLimited(request);
    } catch (error) {
      if (error instanceof Error && error.message === "BODY_TOO_LARGE") {
        return json({ error: "Request is too large" }, 413);
      }
      return json({ error: "Invalid JSON body" }, 400);
    }
    const messages = (body as { messages?: unknown } | null)?.messages;
    if (!validMessages(messages)) {
      return json({ error: "Send 1–12 valid messages; each message must be 1–4000 characters." }, 400);
    }

    const prompt = [
      { role: "system" as const, content: "You are Yara, a helpful and respectful assistant. Reply clearly and concisely. Match the user's language, including Hindi and Hinglish. Do not claim to perform actions you cannot perform." },
      ...messages.map((message) => ({ role: message.role, content: message.content })),
    ];

    try {
      const result = await env.AI.run("@cf/google/gemma-4-26b-a4b-it", {
        messages: prompt,
        max_completion_tokens: 512,
        chat_template_kwargs: { enable_thinking: false },
      }) as unknown;
      const reply = extractAiReply(result);
      if (!reply) {
        const output = result && typeof result === "object"
          ? result as { choices?: Array<{ message?: { content?: unknown; refusal?: unknown }; finish_reason?: unknown }> }
          : null;
        const firstChoice = output?.choices?.[0];
        const content = firstChoice?.message?.content;
        console.error("Workers AI returned an unrecognized or empty output", {
          outputKeys: result && typeof result === "object" ? Object.keys(result) : [],
          choiceCount: output?.choices?.length ?? 0,
          choiceKeys: firstChoice ? Object.keys(firstChoice) : [],
          messageKeys: firstChoice?.message ? Object.keys(firstChoice.message) : [],
          contentType: Array.isArray(content) ? "array" : typeof content,
          contentPartTypes: Array.isArray(content)
            ? content.map((part) => part && typeof part === "object" ? (part as { type?: unknown }).type : typeof part)
            : [],
          hasRefusal: typeof firstChoice?.message?.refusal === "string",
          finishReason: firstChoice?.finish_reason ?? null,
        });
        return json({ error: "The AI service returned an empty response. Please try again." }, 502);
      }
      return json({ reply });
    } catch (error) {
      const detail = error instanceof Error
        ? { name: error.name, message: error.message.slice(0, 500) }
        : { name: "UnknownError", message: String(error).slice(0, 500) };
      console.error("Workers AI inference failed", detail);
      return json({ error: "The AI service is temporarily unavailable. Please try again later." }, 502);
    }
  },
};

export { validMessages };
