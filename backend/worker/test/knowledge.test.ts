import { describe, expect, it } from "vitest";
import {
  decodeHtmlEntities,
  extractWikiTopic,
  fetchRecentNews,
  fetchWikipediaSummary,
  isCurrentInfoQuery,
  isFactualKnowledgeQuery,
  newsSearchTerms,
} from "../src/knowledge";
import { parseCacheMaxAge } from "../src/index";

describe("decodeHtmlEntities", () => {
  it("decodes common entities and numeric character references", () => {
    expect(decodeHtmlEntities("India&#39;s &amp; &quot;World&quot; News &#65;")).toBe('India\'s & "World" News A');
  });
});

describe("news detection and normalization", () => {
  it("detects Hinglish and Hindi news queries", () => {
    expect(isCurrentInfoQuery("aaj ki taaza khabar kya hai")).toBe(true);
    expect(isCurrentInfoQuery("ब्रेकिंग न्यूज़ बताओ")).toBe(true);
    expect(isCurrentInfoQuery("teach me Python loops")).toBe(false);
  });

  it("cleans search terms and falls back to India OR world", () => {
    expect(newsSearchTerms("today's latest news in India cricket")).toBe("India cricket");
    expect(newsSearchTerms("आज की खबर बताइए")).toBe("India OR world");
  });

  it("deduplicates repeated news URLs and titles", async () => {
    const fetcher: typeof fetch = async () => new Response(JSON.stringify({
      articles: [
        { title: "ISRO &amp; Moon Mission", url: "https://example.com/1", domain: "example.com", seendate: "20261231T010000Z" },
        { title: "ISRO & Moon Mission", url: "https://example.com/2", domain: "mirror.example", seendate: "20261231T010000Z" },
        { title: "Different Headline", url: "https://example.com/1", domain: "example.com", seendate: "20261231T010000Z" },
      ],
    }), { status: 200 });

    const articles = await fetchRecentNews("ISRO news", fetcher);
    expect(articles).toEqual([
      { title: "ISRO & Moon Mission", url: "https://example.com/1", domain: "example.com", seenDate: "20261231T010000Z" },
    ]);
  });
});

describe("factual Wikipedia grounding", () => {
  it("classifies factual questions and skips creative/code/news queries", () => {
    expect(isFactualKnowledgeQuery("What is the capital of France?")).toBe(true);
    expect(isFactualKnowledgeQuery("भारत की राजधानी क्या है?")).toBe(true);
    expect(isFactualKnowledgeQuery("Write an email to my manager")).toBe(false);
    expect(isFactualKnowledgeQuery("latest news today")).toBe(false);
    expect(isFactualKnowledgeQuery("आज की तारीख क्या है?")).toBe(false);
  });

  it("extracts concise Wikipedia topics", () => {
    expect(extractWikiTopic("Who is Mahatma Gandhi?")).toBe("Mahatma Gandhi");
    expect(extractWikiTopic("भारत के बारे में बताओ")).toBe("भारत");
  });

  it("returns validated Wikipedia summary and fails open on errors", async () => {
    const fetcher: typeof fetch = async (input) => {
      expect(String(input)).toContain("en.wikipedia.org/api/rest_v1/page/summary/");
      return new Response(JSON.stringify({
        type: "standard",
        title: "New Delhi",
        extract: "New Delhi is the capital of India and a part of the National Capital Territory of Delhi.",
        content_urls: { desktop: { page: "https://en.wikipedia.org/wiki/New_Delhi" } },
      }), { status: 200 });
    };
    const source = await fetchWikipediaSummary("What is New Delhi?", fetcher);
    expect(source?.type).toBe("wikipedia");
    expect(source?.domain).toBe("en.wikipedia.org");
    expect(source?.url).toBe("https://en.wikipedia.org/wiki/New_Delhi");

    const disambigFetcher: typeof fetch = async () => new Response(JSON.stringify({
      type: "disambiguation",
      title: "Mercury",
      extract: "Mercury may refer to several things...",
    }), { status: 200 });
    expect(await fetchWikipediaSummary("What is Mercury?", disambigFetcher)).toBeNull();

    const failFetcher: typeof fetch = async () => new Response("error", { status: 500 });
    expect(await fetchWikipediaSummary("What is Quantum computing?", failFetcher)).toBeNull();
  });
});

describe("parseCacheMaxAge", () => {
  it("clamps cache max-age safely", () => {
    expect(parseCacheMaxAge("public, max-age=1800")).toBe(1800);
    expect(parseCacheMaxAge("public, max-age=10")).toBe(300);
    expect(parseCacheMaxAge("public, max-age=999999")).toBe(21_600);
    expect(parseCacheMaxAge(null)).toBe(3600);
  });
});
