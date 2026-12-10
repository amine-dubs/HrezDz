import { type KeyFetcher, verifySsv } from "../_shared/admob.ts";
import type { Db } from "../_shared/deps.ts";
import { forbidden, json, type Logger, methodNotAllowed } from "../_shared/http.ts";

export interface SsvDeps {
  keys: KeyFetcher;
  db: Db;
  log: Logger;
}

/** Called by AdMob, not by the app. The client-side reward callback never grants anything. */
export function admobSsvHandler(deps: SsvDeps) {
  return async (req: Request): Promise<Response> => {
    if (req.method !== "GET") return methodNotAllowed();
    const url = new URL(req.url);
    const rawQuery = url.search.startsWith("?") ? url.search.slice(1) : url.search;
    const params = await verifySsv(rawQuery, deps.keys);
    if (!params) {
      deps.log("admob-ssv: signature rejected");
      return forbidden("bad signature");
    }
    const { error } = await deps.db.rpc("grant_ad_tx", {
      p_user: params.userId,
      p_nonce: params.customData,
      p_transaction_id: params.transactionId,
    });
    if (error) {
      if (error.hint === "replay") return json({ error: "replay" }, 409);
      // Valid ad but inside the 20 h cooldown: no grant; 200 so AdMob stops retrying.
      if (error.hint === "cooldown") return json({ error: "cooldown" }, 200);
      return json({ error: "server_error" }, 500);
    }
    return json({ ok: true });
  };
}
