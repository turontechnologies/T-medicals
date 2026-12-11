import { z } from "zod";

/**
 * Reusable Zod primitives. Feature schemas live next to this file as
 * `<feature>.schema.ts` and compose these.
 */
export const emailSchema = z.email("Enter a valid email address");

export const passwordSchema = z
  .string()
  .min(8, "Password must be at least 8 characters")
  .regex(/[A-Z]/, "Include at least one uppercase letter")
  .regex(/[0-9]/, "Include at least one number");

export const phoneSchema = z.string().regex(/^\+?[0-9]{7,15}$/, "Enter a valid phone number");

export const uuidSchema = z.uuid();
