import { getCaller, isMfaAdmin, type VerifyJwt } from "../_shared/auth.ts";
import type { ReceiptStore } from "../_shared/deps.ts";
import { badRequest, forbidden, json, methodNotAllowed, readJson } from "../_shared/http.ts";

const PATH_RE = /^[0-9a-f-]{36}\/[0-9a-f-]{36}\.jpg$/;

/** Body: { path }. Returns a 5-minute signed URL. Admin + aal2 only. */
export function receiptUrlHandler(deps: { verifyJwt: VerifyJwt; store: ReceiptStore }) {
  return async (req: Request): Promise<Response> => {
    if (req.method !== "POST") return methodNotAllowed();
    if (!isMfaAdmin(await getCaller(req, deps.verifyJwt))) return forbidden("admin with MFA required");
    const path = (await readJson(req))?.path;
    if (typeof path !== "string" || !PATH_RE.test(path)) return badRequest("bad path");
    return json({ url: await deps.store.signedUrl(path, 300), expires_in: 300 });
  };
}
