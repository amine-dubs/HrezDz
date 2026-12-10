import { jwtVerifierFromEnv } from "../_shared/auth.ts";
import { db } from "../_shared/supabase.ts";
import { adminConfigHandler } from "./handler.ts";

Deno.serve(adminConfigHandler({ verifyJwt: jwtVerifierFromEnv(), db: db() }));
