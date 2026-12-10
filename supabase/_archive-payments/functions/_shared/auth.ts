import { createRemoteJWKSet, jwtVerify, type JWTPayload } from "jose";

export type VerifyJwt = (token: string) => Promise<JWTPayload>;

export interface Caller {
  userId: string;
  email: string | null;
  isAdminRole: boolean;
  aal: string;
}

/** HS256 (legacy JWT secret) or the project's JWKS (asymmetric signing keys). */
export function jwtVerifierFromEnv(): VerifyJwt {
  const secret = Deno.env.get("SUPABASE_JWT_SECRET") ?? Deno.env.get("JWT_SECRET");
  if (secret) {
    const key = new TextEncoder().encode(secret);
    return async (t) => (await jwtVerify(t, key, { audience: "authenticated" })).payload;
  }
  const url = Deno.env.get("SUPABASE_URL")!;
  const jwks = createRemoteJWKSet(new URL(`${url}/auth/v1/.well-known/jwks.json`));
  return async (t) => (await jwtVerify(t, jwks, { audience: "authenticated" })).payload;
}

export async function getCaller(req: Request, verify: VerifyJwt): Promise<Caller | null> {
  const h = req.headers.get("authorization") ?? "";
  const m = /^Bearer\s+(.+)$/i.exec(h);
  if (!m) return null;
  try {
    const p = await verify(m[1]);
    if (typeof p.sub !== "string" || p.role !== "authenticated") return null;
    const appMeta = (p.app_metadata ?? {}) as Record<string, unknown>;
    return {
      userId: p.sub,
      email: typeof p.email === "string" ? p.email : null,
      isAdminRole: appMeta.role === "admin",
      aal: typeof p.aal === "string" ? p.aal : "aal1",
    };
  } catch {
    return null;
  }
}

/** Admin actions need the admin claim (service-role-only app_metadata) AND MFA. */
export const isMfaAdmin = (c: Caller | null): c is Caller => !!c && c.isAdminRole && c.aal === "aal2";
