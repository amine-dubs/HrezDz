import { jwtVerifierFromEnv } from "../_shared/auth.ts";
import { receiptStore, users } from "../_shared/supabase.ts";
import { deleteAccountHandler } from "./handler.ts";

Deno.serve(deleteAccountHandler({ verifyJwt: jwtVerifierFromEnv(), store: receiptStore(), users: users() }));
