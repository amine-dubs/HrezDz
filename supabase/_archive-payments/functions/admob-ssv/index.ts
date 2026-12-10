import { cachedAdmobKeys } from "../_shared/admob.ts";
import { defaultLogger } from "../_shared/http.ts";
import { db } from "../_shared/supabase.ts";
import { admobSsvHandler } from "./handler.ts";

Deno.serve(admobSsvHandler({ keys: cachedAdmobKeys(), db: db(), log: defaultLogger }));
