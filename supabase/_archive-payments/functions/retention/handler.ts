import type { Db, ReceiptStore } from "../_shared/deps.ts";
import { forbidden, json } from "../_shared/http.ts";

/** Daily job (GitHub Actions cron with a shared secret): delete receipts 90 days after review. */
export function retentionHandler(deps: { secret: string; db: Db; store: ReceiptStore }) {
  return async (req: Request): Promise<Response> => {
    const given = req.headers.get("x-retention-secret") ?? "";
    if (!deps.secret || given !== deps.secret) return forbidden();
    const { data, error } = await deps.db.rpc<string[]>("retention_candidates");
    if (error) return json({ error: "server_error" }, 500);
    const paths = data ?? [];
    await deps.store.remove(paths);
    const r = await deps.db.rpc("retention_tx", { p_deleted_paths: paths });
    if (r.error) return json({ error: "server_error" }, 500);
    return json(r.data);
  };
}
