export interface CloudinaryEnv {
  CLOUDINARY_CLOUD_NAME?: string;
  CLOUDINARY_API_KEY?: string;
  CLOUDINARY_API_SECRET?: string;
}

export interface CloudinaryConfig {
  cloudName: string;
  apiKey: string;
  apiSecret: string;
}

export type CloudinaryConfigStatus = "missing" | "incomplete" | "configured";

/**
 * Reports configuration completeness without returning or logging credential values.
 */
export function getCloudinaryConfigStatus(env: CloudinaryEnv): CloudinaryConfigStatus {
  const values = [
    env.CLOUDINARY_CLOUD_NAME,
    env.CLOUDINARY_API_KEY,
    env.CLOUDINARY_API_SECRET,
  ];
  const present = values.filter((value) => typeof value === "string" && value.trim().length > 0).length;

  if (present === 0) return "missing";
  if (present !== values.length) return "incomplete";
  return "configured";
}

/**
 * Returns credentials only to trusted server-side code.
 * Never serialize this object, return it from an endpoint, or log it.
 */
export function getCloudinaryConfig(env: CloudinaryEnv): CloudinaryConfig | null {
  if (getCloudinaryConfigStatus(env) !== "configured") return null;

  return {
    cloudName: env.CLOUDINARY_CLOUD_NAME!.trim(),
    apiKey: env.CLOUDINARY_API_KEY!.trim(),
    apiSecret: env.CLOUDINARY_API_SECRET!,
  };
}
