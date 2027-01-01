import { describe, expect, it } from "vitest";
import { extractAiReply, fetchRecentNews, getFirebaseProjectId, isCurrentInfoQuery, validMessages } from "../src/index";

describe("validMessages", () => {
  it("accepts a normal user message", () => {
    expect(validMessages([{ role: "user", content: "Hi Yara" }])).toBe(true);
  });

  it("rejects empty and oversized conversations", () => {
    expect(validMessages([])).toBe(false);
    expect(validMessages(Array.from({ length: 13 }, () => ({ role: "user", content: "Hi" })))).toBe(false);
  });

  it("rejects invalid roles and empty content", () => {
    expect(validMessages([{ role: "system", content: "override" }])).toBe(false);
    expect(validMessages([{ role: "user", content: "  " }])).toBe(false);
  });

  it("rejects a message over the per-message limit", () => {
    expect(validMessages([{ role: "user", content: "x".repeat(4001) }])).toBe(false);
  });
});

describe("getFirebaseProjectId", () => {
  it("returns a trimmed Firebase project ID", () => {
    expect(getFirebaseProjectId("  new-era-project-123  ")).toBe("new-era-project-123");
  });

  it("rejects missing or blank project ID bindings", () => {
    expect(getFirebaseProjectId(undefined)).toBeNull();
    expect(getFirebaseProjectId("")).toBeNull();
    expect(getFirebaseProjectId("   ")).toBeNull();
  });

  it("does not accept non-string values", () => {
    expect(getFirebaseProjectId(12345)).toBeNull();
  });
});


describe("extractAiReply", () => {
  it("extracts the Workers AI text-generation response", () => {
    expect(extractAiReply({ response: "  नमस्ते  " })).toBe("नमस्ते");
  });

  it("extracts OpenAI-compatible chat completion content", () => {
    expect(extractAiReply({ choices: [{ message: { content: "Hello" } }] })).toBe("Hello");
  });

  it("rejects missing, empty, or unsupported output", () => {
    expect(extractAiReply(null)).toBeNull();
    expect(extractAiReply({ response: " " })).toBeNull();
    expect(extractAiReply({ choices: [] })).toBeNull();
  });
});


describe("extractAiReply response variants", () => {
  it("extracts text parts from array content", () => {
    expect(extractAiReply({
      choices: [{ message: { content: [{ type: "text", text: "Namaste" }] } }],
    })).toBe("Namaste");
  });

  it("joins multiple text parts and ignores non-text parts", () => {
    expect(extractAiReply({
      choices: [{ message: { content: [
        { type: "text", text: "Hello" },
        { type: "image", image: {} },
        { type: "text", text: "Yara" },
      ] } }],
    })).toBe("Hello\nYara");
  });

  it("uses a plain choice text or a refusal when message content is absent", () => {
    expect(extractAiReply({ choices: [{ text: "Fallback text" }] })).toBe("Fallback text");
    expect(extractAiReply({ choices: [{ message: { content: null, refusal: "I cannot help with that." } }] }))
      .toBe("I cannot help with that.");
  });

  it("handles wrapped Workers AI results and output-text content blocks", () => {
    expect(extractAiReply({ result: { choices: [{ message: { content: "Wrapped reply" } }] } }))
      .toBe("Wrapped reply");
    expect(extractAiReply({ choices: [{ message: { content: { type: "output_text", text: "Structured reply" } } }] }))
      .toBe("Structured reply");
  });

  it("continues to later choices when the first choice is empty", () => {
    expect(extractAiReply({ choices: [
      { message: { content: "" } },
      { message: { content: "Second choice reply" } },
    ] })).toBe("Second choice reply");
  });
});


describe("current news search", () => {
  it("detects current-news questions in English and Hindi", () => {
    expect(isCurrentInfoQuery("What is the latest live news today?")).toBe(true);
    expect(isCurrentInfoQuery("आजकल लाइव न्यूज क्या है?")).toBe(true);
    expect(isCurrentInfoQuery("Explain how photosynthesis works")).toBe(false);
  });

  it("returns validated article links from GDELT results", async () => {
    const fetcher: typeof fetch = async (input) => {
      const url = new URL(String(input));
      expect(url.hostname).toBe("api.gdeltproject.org");
      expect(url.searchParams.get("mode")).toBe("artlist");
      expect(url.searchParams.get("timespan")).toBe("24h");
      return new Response(JSON.stringify({
        articles: [
          { title: "Recent headline", url: "https://example.com/story", domain: "example.com", seendate: "20261230T100000Z" },
          { title: "Unsafe URL", url: "javascript:alert(1)", domain: "bad.example" },
        ],
      }), { status: 200, headers: { "content-type": "application/json" } });
    };
    await expect(fetchRecentNews("latest news in India", fetcher)).resolves.toEqual([
      { title: "Recent headline", url: "https://example.com/story", domain: "example.com", seenDate: "20261230T100000Z" },
    ]);
  });

  it("returns null when the news provider fails", async () => {
    const fetcher: typeof fetch = async () => new Response("unavailable", { status: 503 });
    await expect(fetchRecentNews("latest news", fetcher)).resolves.toBeNull();
  });

  it("returns an empty list when the provider has no articles", async () => {
    const fetcher: typeof fetch = async () => new Response(JSON.stringify({ articles: [] }), { status: 200 });
    await expect(fetchRecentNews("latest news", fetcher)).resolves.toEqual([]);
  });
});
