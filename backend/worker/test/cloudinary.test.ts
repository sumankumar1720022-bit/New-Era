import { describe, expect, it } from "vitest";
import { getCloudinaryConfig, getCloudinaryConfigStatus } from "../src/cloudinary";

describe("Cloudinary configuration", () => {
  it("reports missing when no credentials are supplied", () => {
    expect(getCloudinaryConfigStatus({})).toBe("missing");
    expect(getCloudinaryConfig({})).toBeNull();
  });

  it("reports incomplete when only some credentials are supplied", () => {
    expect(getCloudinaryConfigStatus({
      CLOUDINARY_CLOUD_NAME: "example-cloud",
      CLOUDINARY_API_KEY: "123456",
    })).toBe("incomplete");
    expect(getCloudinaryConfig({
      CLOUDINARY_CLOUD_NAME: "example-cloud",
      CLOUDINARY_API_KEY: "123456",
    })).toBeNull();
  });

  it("returns server-side credentials only when all values are present", () => {
    const env = {
      CLOUDINARY_CLOUD_NAME: " example-cloud ",
      CLOUDINARY_API_KEY: " 123456 ",
      CLOUDINARY_API_SECRET: "secret-value",
    };

    expect(getCloudinaryConfigStatus(env)).toBe("configured");
    expect(getCloudinaryConfig(env)).toEqual({
      cloudName: "example-cloud",
      apiKey: "123456",
      apiSecret: "secret-value",
    });
  });

  it("treats whitespace-only values as missing", () => {
    expect(getCloudinaryConfigStatus({
      CLOUDINARY_CLOUD_NAME: " ",
      CLOUDINARY_API_KEY: "123456",
      CLOUDINARY_API_SECRET: "\t",
    })).toBe("incomplete");
  });
});
