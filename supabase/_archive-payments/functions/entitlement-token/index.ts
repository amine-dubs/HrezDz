import { jwtVerifierFromEnv } from "../_shared/auth.ts";
import { importSigningKey } from "../_shared/entitlement.ts";
import { db } from "../_shared/supabase.ts";
import { entitlementTokenHandler } from "./handler.ts";

let key: Promise<CryptoKey> | null = null;
Deno.serve(entitlementTokenHandler({
  verifyJwt: jwtVerifierFromEnv(),
  db: db(),
  signingKey: () => (key ??= importSigningKey(Deno.env.get("ENTITLEMENT_SIGNING_KEY_PKCS8")!)),
  kid: Deno.env.get("ENTITLEMENT_KEY_ID") ?? "k1",
}));
