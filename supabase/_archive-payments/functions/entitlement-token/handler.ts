import { getCaller, type VerifyJwt } from "../_shared/auth.ts";
import type { Db } from "../_shared/deps.ts";
import { claimsFor, signEntitlement } from "../_shared/entitlement.ts";
import { json, methodNotAllowed, unauthorized } from "../_shared/http.ts";

export interface TokenDeps {
  verifyJwt: VerifyJwt;
  db: Db;
  signingKey: () => Promise<CryptoKey>;
  kid: string;
  now?: () => Date;
}

/** Issues a short-lived Ed25519 token valid until min(expires_at, now + 7 days). */
export function entitlementTokenHandler(deps: TokenDeps) {
  return async (req: Request): Promise<Response> => {
    if (req.method !== "POST" && req.method !== "GET") return methodNotAllowed();
    const caller = await getCaller(req, deps.verifyJwt);
    if (!caller) return unauthorized();
    const now = deps.now?.() ?? new Date();
    const { data, error } = await deps.db.rpc<string | null>("premium_expiry", { p_user: caller.userId });
    if (error) return json({ error: "server_error" }, 500);
    if (!data) return json({ premium: false, server_time: Math.floor(now.getTime() / 1000) });
    const claims = claimsFor(caller.userId, new Date(data), now);
    const token = await signEntitlement(claims, await deps.signingKey(), deps.kid);
    return json({ premium: true, token, premium_until: claims.premium_until, server_time: claims.iat });
  };
}
