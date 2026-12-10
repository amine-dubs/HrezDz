import { jwtVerifierFromEnv } from "../_shared/auth.ts";
import { defaultLogger } from "../_shared/http.ts";
import { db, mailer, users } from "../_shared/supabase.ts";
import { reviewPaymentHandler } from "./handler.ts";

Deno.serve(reviewPaymentHandler({
  verifyJwt: jwtVerifierFromEnv(),
  db: db(),
  users: users(),
  mailer: mailer(),
  log: defaultLogger,
}));
