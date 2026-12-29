import { describe, expect, it } from "vitest";
import { getFirebaseProjectId, validMessages } from "../src/index";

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
