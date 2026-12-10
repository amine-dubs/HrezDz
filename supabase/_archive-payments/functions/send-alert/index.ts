import { jwtVerifierFromEnv } from "../_shared/auth.ts";
import { defaultLogger } from "../_shared/http.ts";
import { db, mailer } from "../_shared/supabase.ts";
import { sendAlertHandler } from "./handler.ts";

// Deliberately no storage client here: alerts are relayed, never stored.
Deno.serve(sendAlertHandler({ verifyJwt: jwtVerifierFromEnv(), db: db(), mailer: mailer(), log: defaultLogger }));
