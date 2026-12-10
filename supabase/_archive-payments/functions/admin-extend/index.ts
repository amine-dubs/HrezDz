import { jwtVerifierFromEnv } from "../_shared/auth.ts";
import { db } from "../_shared/supabase.ts";
import { adminExtendHandler } from "./handler.ts";

Deno.serve(adminExtendHandler({ verifyJwt: jwtVerifierFromEnv(), db: db() }));
