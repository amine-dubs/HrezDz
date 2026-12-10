import { getCaller, isMfaAdmin, type VerifyJwt } from "../_shared/auth.ts";
import type { Db } from "../_shared/deps.ts";
import { badRequest, forbidden, json, methodNotAllowed, readJson } from "../_shared/http.ts";

/** Body: { key, value }. Edits CCP details / contact handles. Admin + aal2 only; audited. */
export function adminConfigHandler(deps: { verifyJwt: VerifyJwt; db: Db }) {
  return async (req: Request): Promise<Response> => {
    if (req.method !== "POST") return methodNotAllowed();
    const caller = await getCaller(req, deps.verifyJwt);
    if (!isMfaAdmin(caller)) return forbidden("admin with MFA required");
    const b = await readJson(req);
    if (!b || typeof b.key !== "string" || !("value" in b)) return badRequest("key and value required");
    const { data, error } = await deps.db.rpc("admin_set_config_tx", {
      p_admin: caller.userId,
      p_key: b.key,
      p_value: b.value,
    });
    if (error) return json({ error: error.message }, 400);
    return json({ config: data });
  };
}
