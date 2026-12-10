import { jwtVerifierFromEnv } from "../_shared/auth.ts";
import { receiptStore } from "../_shared/supabase.ts";
import { receiptUrlHandler } from "./handler.ts";

Deno.serve(receiptUrlHandler({ verifyJwt: jwtVerifierFromEnv(), store: receiptStore() }));
