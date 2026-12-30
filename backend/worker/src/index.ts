export interface Env {
  AI: Ai;
  FIREBASE_ID: string;
  FIREBASE_SERVICE_ACCOUNT_JSON?: string;
  CHAT_LIMITER: RateLimit;
}

export function getFirebaseProjectId(value: unknown): string | null {
  if (typeof value !== "string") return null;
  const projectId = value.trim();
  return projectId.length > 0 ? projectId : null;
}

export type ServiceAccountJsonStatus =
  | "missing"
  | "invalid_json"
  | "invalid_format"
  | "project_mismatch"
  | "configured";

/**
 * Checks the optional service-account secret's JSON shape without returning
 * or logging any credential material. The Worker still verifies Firebase ID
 * tokens with Google's public JWKs; this secret is not used to authenticate users.
 */
export function getServiceAccountJsonStatus(
  value: unknown,
  expectedProjectId: string | null,
): ServiceAccountJsonStatus {
  if (typeof value !== "string" || value.trim().length === 0) return "missing";

  let parsed: unknown;
  try {
    parsed = JSON.parse(value);
  } catch {
    return "invalid_json";
  }

  if (!parsed || typeof parsed !== "object") return "invalid_format";
  const account = parsed as {
    type?: unknown;
    project_id?: unknown;
    client_email?: unknown;
    private_key?: unknown;
  };
  if (
    account.type !== "service_account" ||
    typeof account.project_id !== "string" ||
    typeof account.client_email !== "string" ||
    !account.client_email.includes("@") ||
    typeof account.private_key !== "string" ||
    !account.private_key.includes("PRIVATE KEY")
  ) return "invalid_format";

  if (!expectedProjectId || account.project_id !== expectedProjectId) {
    return "project_mismatch";
  }
  return "configured";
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
        firebaseServiceAccountJsonStatus: getServiceAccountJsonStatus(
          env.FIREBASE_SERVICE_ACCOUNT_JSON,
          projectId,
        ),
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
      const result = await env.AI.run("@cf/meta/llama-3.2-3b-instruct", {
        messages: prompt,
        max_tokens: 512,
      }) as { response?: string };
      if (typeof result.response !== "string" || !result.response.trim()) {
        return json({ error: "The AI service returned an empty response. Please try again." }, 502);
      }
      return json({ reply: result.response.trim() });
    } catch {
      return json({ error: "The AI service is temporarily unavailable. Please try again later." }, 502);
    }
  },
};

export { validMessages };
