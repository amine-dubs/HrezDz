import { getCaller, type VerifyJwt } from "../_shared/auth.ts";
import type { ReceiptStore, Users } from "../_shared/deps.ts";
import { json, methodNotAllowed, unauthorized } from "../_shared/http.ts";

/**
 * In-app account deletion: removes the user's receipt files, then the auth user.
 * All rows cascade from auth.users (payment_requests, grants, nonces, ad_rewards).
 */
export function deleteAccountHandler(deps: { verifyJwt: VerifyJwt; store: ReceiptStore; users: Users }) {
  return async (req: Request): Promise<Response> => {
    if (req.method !== "POST") return methodNotAllowed();
    const caller = await getCaller(req, deps.verifyJwt);
    if (!caller) return unauthorized();
    await deps.store.remove(await deps.store.listUserFiles(caller.userId));
    await deps.users.delete(caller.userId);
    return json({ deleted: true });
  };
}
