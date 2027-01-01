import { CloudinaryEnv, getCloudinaryConfigStatus } from "./cloudinary";
import {
  fetchRecentNews,
  fetchWikipediaSummary,
  GroundingSource,
  isCurrentInfoQuery,
  isFactualKnowledgeQuery,
  NewsArticle,
} from "./knowledge";
import {
  buildSystemPrompt,
  ChatMessage,
  extractAiReply,
  generateAssistantReply,
  isExternalProviderConfigured,
  parseResponseMode,
  ProviderEnv,
} from "./providers";

export interface Env extends CloudinaryEnv, ProviderEnv {
  FIREBASE_ID: string;
  CHAT_LIMITER: RateLimit;
}

export type { GroundingSource, NewsArticle };
export { extractAiReply, fetchRecentNews, isCurrentInfoQuery };

export function getFirebaseProjectId(value: unknown): string | null {
  if (typeof value !== "string") return null;
  const projectId = value.trim();
  return projectId.length > 0 ? projectId : null;
}

const SERVICE_VERSION = "0.3.0";

const JSON_HEADERS = {
  "content-type": "application/json; charset=utf-8",
  "cache-control": "no-store",
  "x-content-type-options": "nosniff",
  "access-control-allow-origin": "*",
  "access-control-allow-methods": "GET, POST, OPTIONS",
  "access-control-allow-headers": "authorization, content-type",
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

const FIREBASE_JWKS_URL = "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";
let cachedJwks: { keys: JsonWebKey[]; expiresAt: number } | null = null;

export function parseCacheMaxAge(header: string | null, fallbackSeconds = 3600): number {
  if (!header) return fallbackSeconds;
  const match = /max-age=(\d+)/i.exec(header);
  if (!match) return fallbackSeconds;
  const parsed = Number.parseInt(match[1], 10);
  if (!Number.isFinite(parsed)) return fallbackSeconds;
  return Math.max(300, Math.min(21_600, parsed));
}

async function getFirebaseJwks(fetcher: typeof fetch = fetch): Promise<JsonWebKey[] | null> {
  const now = Date.now();
  if (cachedJwks && cachedJwks.expiresAt > now) {
    return cachedJwks.keys;
  }
  const keyResponse = await fetcher(FIREBASE_JWKS_URL);
  if (!keyResponse.ok) return cachedJwks?.keys ?? null;
  const keySet = await keyResponse.json() as { keys?: JsonWebKey[] };
  if (!Array.isArray(keySet.keys) || keySet.keys.length === 0) return cachedJwks?.keys ?? null;
  const maxAgeMs = parseCacheMaxAge(keyResponse.headers.get("cache-control")) * 1000;
  cachedJwks = { keys: keySet.keys, expiresAt: now + maxAgeMs };
  return keySet.keys;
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

    const keys = await getFirebaseJwks();
    const jwk = keys?.find((key) => (key as JsonWebKey & { kid?: string }).kid === header.kid);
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
    const startedAt = Date.now();
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: JSON_HEADERS });
    }

    if (request.method === "GET" && url.pathname === "/health") {
      const projectId = getFirebaseProjectId(env.FIREBASE_ID);
      return json({
        ok: true,
        service: "new-era-ai",
        version: SERVICE_VERSION,
        aiConfigured: Boolean(env.AI),
        externalProviderConfigured: isExternalProviderConfigured(env),
        authConfigured: projectId !== null,
        newsLookup: true,
        knowledgeLookup: true,
        modes: ["accurate", "concise", "detailed", "creative"],
        cloudinaryConfigStatus: getCloudinaryConfigStatus(env),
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
    const payload = (body && typeof body === "object")
      ? body as { messages?: unknown; mode?: unknown; inlineSources?: unknown }
      : null;
    const messages = payload?.messages;
    if (!validMessages(messages)) {
      return json({ error: "Send 1–12 valid messages; each message must be 1–4000 characters." }, 400);
    }
    const mode = parseResponseMode(payload?.mode);
    const inlineSources = payload?.inlineSources !== false;

    const latestUserMessage = [...messages].reverse().find((message) => message.role === "user")?.content ?? "";
    let groundingType: "none" | "news" | "wikipedia" = "none";
    let sources: GroundingSource[] = [];

    if (isCurrentInfoQuery(latestUserMessage)) {
      const articles = await fetchRecentNews(latestUserMessage);
      if (articles === null) {
        return json({ error: "Live news is temporarily unavailable. Please try again later." }, 502);
      }
      if (articles.length === 0) {
        return json({
          reply: "मुझे पिछले 24 घंटों में इस विषय पर भरोसेमंद समाचार परिणाम नहीं मिले। इसलिए मैं ताज़ा खबर का अनुमान लगाकर नहीं बताऊँगी।",
          sources: [],
          meta: {
            provider: "grounding-guard",
            mode,
            grounded: "news",
            responseTimeMs: Date.now() - startedAt,
          },
        });
      }
      groundingType = "news";
      sources = articles.map((article) => ({
        title: article.title,
        url: article.url,
        domain: article.domain,
        seenDate: article.seenDate,
        type: "news",
      }));
    } else if (isFactualKnowledgeQuery(latestUserMessage)) {
      const wikiSource = await fetchWikipediaSummary(latestUserMessage);
      if (wikiSource) {
        groundingType = "wikipedia";
        sources = [wikiSource];
      }
    }

    const prompt = [
      ...buildSystemPrompt(new Date(), mode, groundingType, sources),
      ...messages.map((message) => ({ role: message.role, content: message.content })),
    ];

    try {
      const generated = await generateAssistantReply(env, prompt, mode);
      if (!generated) {
        return json({ error: "The AI service returned an empty response. Please try again." }, 502);
      }

      const publicSources = sources.map(({ snippet: _snippet, ...rest }) => rest);
      const responseTimeMs = Date.now() - startedAt;
      let reply = generated.reply;

      if (inlineSources && groundingType === "news" && publicSources.length > 0) {
        const sourceList = publicSources
          .map((article, index) => `${index + 1}. ${article.title} — ${article.domain} (${article.seenDate || "date unavailable"})\n${article.url}`)
          .join("\n");
        reply = `${reply}\n\nSources (GDELT recent-news index):\n${sourceList}\nData: https://www.gdeltproject.org/`;
      } else if (inlineSources && groundingType === "wikipedia" && publicSources.length > 0) {
        const wikiList = publicSources
          .map((source) => `- ${source.title} (${source.domain})\n${source.url}`)
          .join("\n");
        reply = `${reply}\n\nReference:\n${wikiList}`;
      }

      return json({
        reply,
        ...(publicSources.length > 0 ? { sources: publicSources } : {}),
        meta: {
          provider: generated.provider,
          mode,
          grounded: groundingType,
          responseTimeMs,
        },
      });
    } catch (error) {
      const detail = error instanceof Error
        ? { name: error.name, message: error.message.slice(0, 500) }
        : { name: "UnknownError", message: String(error).slice(0, 500) };
      console.error("AI inference failed", detail);
      return json({ error: "The AI service is temporarily unavailable. Please try again later." }, 502);
    }
  },
};

export { validMessages };
