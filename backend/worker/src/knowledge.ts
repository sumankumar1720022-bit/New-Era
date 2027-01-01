export type GroundingSourceType = "news" | "wikipedia";

export type GroundingSource = {
  title: string;
  url: string;
  domain: string;
  seenDate: string;
  type: GroundingSourceType;
  snippet?: string;
};

export type NewsArticle = {
  title: string;
  url: string;
  domain: string;
  seenDate: string;
};

const HTML_ENTITIES: Record<string, string> = {
  "&amp;": "&",
  "&quot;": "\"",
  "&#39;": "'",
  "&apos;": "'",
  "&lt;": "<",
  "&gt;": ">",
  "&nbsp;": " ",
};

export function decodeHtmlEntities(input: string): string {
  return input
    .replace(/&(amp|quot|apos|lt|gt|nbsp|#39);/gi, (match) => HTML_ENTITIES[match.toLowerCase()] ?? match)
    .replace(/&#(\d+);/g, (_match, code: string) => {
      const value = Number.parseInt(code, 10);
      return Number.isFinite(value) && value >= 32 && value <= 0x10ffff
        ? String.fromCodePoint(value)
        : "";
    })
    .replace(/\s+/g, " ")
    .trim();
}

export function isCurrentInfoQuery(query: string): boolean {
  return /\b(latest|live|breaking|today'?s?|current|recent|news|headlines|current affairs|what happened today|khabar|samachar|taaza|taza)\b|आज की खबर|ताज़ा खबर|ताजा खबर|लाइव न्यूज़|लाइव न्यूज|समाचार|अभी की खबर|ब्रेकिंग न्यूज़|ब्रेकिंग न्यूज|आजकल.*न्यूज़|आजकल.*न्यूज|लेटेस्ट न्यूज़|लेटेस्ट न्यूज/iu.test(query);
}

export function newsSearchTerms(query: string): string {
  const cleaned = query
    .replace(/\b(what'?s|what is|tell me|show me|give me|latest|live|breaking|today'?s?|today|current|recent|news|headlines|please|in|for|about|khabar|samachar|taaza|taza|ki|ka|ke|kya|hai|batao|bataiye|aaj)\b/giu, " ")
    .replace(/आज की खबर|ताज़ा खबर|ताजा खबर|लाइव न्यूज़|लाइव न्यूज|ब्रेकिंग न्यूज़|ब्रेकिंग न्यूज|लेटेस्ट न्यूज़|लेटेस्ट न्यूज|समाचार|अभी की खबर|आजकल|क्या है|क्या चल रहा है|बताओ|बताइए|की|का|के|में|पर/giu, " ")
    .replace(/[?!।,;:]+/g, " ")
    .replace(/\s+/g, " ")
    .trim()
    .slice(0, 160);
  return cleaned || "India OR world";
}

function safeHttpUrl(raw: string): URL | null {
  try {
    const parsed = new URL(raw);
    if (parsed.protocol !== "https:" && parsed.protocol !== "http:") return null;
    return parsed;
  } catch {
    return null;
  }
}

export async function fetchRecentNews(
  query: string,
  fetcher: typeof fetch = fetch,
): Promise<NewsArticle[] | null> {
  const endpoint = new URL("https://api.gdeltproject.org/api/v2/doc/doc");
  endpoint.search = new URLSearchParams({
    query: newsSearchTerms(query),
    mode: "artlist",
    format: "json",
    maxrecords: "8",
    timespan: "24h",
    sort: "datedesc",
  }).toString();

  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 8000);
  try {
    const response = await fetcher(endpoint.toString(), {
      headers: { accept: "application/json" },
      signal: controller.signal,
    });
    if (!response.ok) return null;
    const payload = await response.json() as { articles?: unknown };
    if (!Array.isArray(payload.articles)) return [];

    const seenUrls = new Set<string>();
    const seenTitles = new Set<string>();
    const results: NewsArticle[] = [];

    for (const item of payload.articles) {
      if (results.length >= 5) break;
      if (!item || typeof item !== "object") continue;
      const article = item as { title?: unknown; url?: unknown; domain?: unknown; seendate?: unknown };
      if (typeof article.title !== "string" || typeof article.url !== "string") continue;
      const parsed = safeHttpUrl(article.url);
      if (!parsed) continue;
      const cleanTitle = decodeHtmlEntities(article.title).slice(0, 300);
      if (!cleanTitle) continue;
      const normalizedUrl = parsed.toString();
      const normalizedTitle = cleanTitle.toLowerCase();
      if (seenUrls.has(normalizedUrl) || seenTitles.has(normalizedTitle)) continue;

      seenUrls.add(normalizedUrl);
      seenTitles.add(normalizedTitle);
      results.push({
        title: cleanTitle,
        url: normalizedUrl,
        domain: typeof article.domain === "string" ? article.domain.slice(0, 120) : parsed.hostname,
        seenDate: typeof article.seendate === "string" ? article.seendate : "",
      });
    }
    return results;
  } catch {
    return null;
  } finally {
    clearTimeout(timeout);
  }
}

export function isFactualKnowledgeQuery(query: string): boolean {
  const trimmed = query.trim();
  if (trimmed.length < 6 || trimmed.length > 220) return false;
  if (isCurrentInfoQuery(trimmed)) return false;
  // Skip code requests, writing requests, or pure date/time questions.
  if (/\b(write|code|email|essay|poem|story|joke|translate|calculate|solve|debug|time|date|tarikh)\b|कविता|कहानी|ईमेल|लिखो|लिखिए|जोड़ो|घटाओ|तारीख|समय/iu.test(trimmed)) {
    return false;
  }
  return /\b(who is|who was|what is|what are|capital of|when was|where is|define|explain|history of|invented|discovered|founder of|population of|meaning of)\b|कौन है|कौन थे|क्या है|क्या होता है|राजधानी|इतिहास|खोज किसने|स्थापना कब|परिभाषा|कहाँ स्थित|कहां स्थित/iu.test(trimmed);
}

export function extractWikiTopic(query: string): string | null {
  const cleaned = query
    .trim()
    .replace(/[?!।,;:]+/g, " ")
    .replace(/\b(please|tell me|explain|shortly|briefly|in hindi|in english|about|who is|who was|what is|what are|the capital of|capital of|when was|where is|define|history of|founder of|population of|meaning of|ka|ki|ke|kya|hai|tha|thi|the|kaun|kahan|batao|bataiye)\b/giu, " ")
    .replace(/कृपया|बताओ|बताइए|कौन है|कौन थे|क्या है|क्या होता है|का मतलब|की परिभाषा|की राजधानी|का इतिहास|के बारे में|कहाँ स्थित है|कहां स्थित है|के संस्थापक|की जनसंख्या|क्या हैं/giu, " ")
    .replace(/\s+/g, " ")
    .trim();
  if (cleaned.length < 2 || cleaned.length > 80) return null;
  return cleaned;
}

export async function fetchWikipediaSummary(
  query: string,
  fetcher: typeof fetch = fetch,
): Promise<GroundingSource | null> {
  const topic = extractWikiTopic(query);
  if (!topic) return null;

  const isDevanagari = /[\u0900-\u097F]/.test(query);
  const langs = isDevanagari ? ["hi", "en"] : ["en"];

  for (const lang of langs) {
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 3500);
    try {
      const endpoint = `https://${lang}.wikipedia.org/api/rest_v1/page/summary/${encodeURIComponent(topic.replace(/\s+/g, "_"))}`;
      const response = await fetcher(endpoint, {
        headers: {
          accept: "application/json",
          "user-agent": "NewEraYaraAssistant/0.3 (+https://github.com/sumankumar1720022-bit/New-Era)",
        },
        signal: controller.signal,
      });
      if (!response.ok) continue;
      const data = await response.json() as {
        type?: unknown;
        title?: unknown;
        extract?: unknown;
        content_urls?: { desktop?: { page?: unknown } };
      };
      if (data.type === "disambiguation") continue;
      if (typeof data.title !== "string" || typeof data.extract !== "string") continue;
      const snippet = decodeHtmlEntities(data.extract).slice(0, 900);
      if (snippet.length < 20) continue;
      const rawUrl = typeof data.content_urls?.desktop?.page === "string"
        ? data.content_urls.desktop.page
        : `https://${lang}.wikipedia.org/wiki/${encodeURIComponent(data.title.replace(/\s+/g, "_"))}`;
      const parsed = safeHttpUrl(rawUrl);
      if (!parsed) continue;
      return {
        title: decodeHtmlEntities(data.title).slice(0, 200),
        url: parsed.toString(),
        domain: `${lang}.wikipedia.org`,
        seenDate: "",
        type: "wikipedia",
        snippet,
      };
    } catch {
      continue;
    } finally {
      clearTimeout(timeout);
    }
  }
  return null;
}
