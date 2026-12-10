import { getCaller, isMfaAdmin, type VerifyJwt } from "../_shared/auth.ts";
import type { Db } from "../_shared/deps.ts";
import { badRequest, forbidden, json, methodNotAllowed, readJson } from "../_shared/http.ts";

/** Body: { user_id, days, note }. Admin + aal2 only; audited by admin_extend_tx. */
export function adminExtendHandler(deps: { verifyJwt: VerifyJwt; db: Db }) {
  return async (req: Request): Promise<Response> => {
    if (req.method !== "POST") return methodNotAllowed();
    const caller = await getCaller(req, deps.verifyJwt);
    if (!isMfaAdmin(caller)) return forbidden("admin with MFA required");
    const b = await readJson(req);
    if (typeof b?.user_id !== "string" || typeof b?.days !== "number") return badRequest("user_id and days required");
    const { data, error } = await deps.db.rpc("admin_extend_tx", {
      p_user: b.user_id,
      p_admin: caller.userId,
      p_days: Math.floor(b.days),
      p_note: typeof b.note === "string" ? b.note.slice(0, 500) : null,
    });
    if (error) return json({ error: error.message }, 400);
    return json({ grant: data });
  };
}
