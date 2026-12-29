import { describe, expect, it } from "vitest";
import { validMessages } from "../src/index";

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
