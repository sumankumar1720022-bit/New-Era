import { describe, expect, it } from "vitest";
import { extractAiReply, getFirebaseProjectId, validMessages } from "../src/index";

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
    })).toBe("Hello\\nYara");
  });

  it("uses a plain choice text or a refusal when message content is absent", () => {
    expect(extractAiReply({ choices: [{ text: "Fallback text" }] })).toBe("Fallback text");
    expect(extractAiReply({ choices: [{ message: { content: null, refusal: "I cannot help with that." } }] }))
      .toBe("I cannot help with that.");
  });
});
