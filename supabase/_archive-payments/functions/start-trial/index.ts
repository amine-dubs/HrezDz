import { jwtVerifierFromEnv } from "../_shared/auth.ts";
import { db } from "../_shared/supabase.ts";
import { startTrialHandler } from "./handler.ts";
import { playIntegrityFromEnv } from "./integrity.ts";

Deno.serve(startTrialHandler({
  verifyJwt: jwtVerifierFromEnv(),
  db: db(),
  pepper: Deno.env.get("DEVICE_HASH_PEPPER")!,
  integrity: playIntegrityFromEnv(),
}));
