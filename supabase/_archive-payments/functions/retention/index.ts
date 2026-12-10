import { db, receiptStore } from "../_shared/supabase.ts";
import { retentionHandler } from "./handler.ts";

Deno.serve(retentionHandler({ secret: Deno.env.get("RETENTION_SECRET") ?? "", db: db(), store: receiptStore() }));
