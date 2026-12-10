import { getCaller, type VerifyJwt } from "../_shared/auth.ts";
import { sha256Hex } from "../_shared/b64.ts";
import type { Db } from "../_shared/deps.ts";
import { badRequest, forbidden, json, methodNotAllowed, readJson, unauthorized } from "../_shared/http.ts";

/** Play Integrity check for the `play` flavour; resolves true when the verdict is acceptable. */
export type IntegrityCheck = (token: string, expectedNonce: string) => Promise<boolean>;

export interface StartTrialDeps {
  verifyJwt: VerifyJwt;
  db: Db;
  pepper: string;
  integrity: IntegrityCheck | null; // null = integrity not configured
}

/** Nonce the app must put in its Play Integrity request; binds the token to user + device. */
export const integrityNonce = (userId: string, deviceIdHash: string) => sha256Hex(`${userId}:${deviceIdHash}`);

/**
 * Body: { device_id_hash: hex sha256 of ANDROID_ID, install_id: uuid, flavour: "play" | "direct",
 *         integrity_token?: string }
 * The server re-hashes device_id_hash with a secret pepper so stored hashes can't be reversed
 * or joined with other datasets.
 */
export function startTrialHandler(deps: StartTrialDeps) {
  return async (req: Request): Promise<Response> => {
    if (req.method !== "POST") return methodNotAllowed();
    const caller = await getCaller(req, deps.verifyJwt);
    if (!caller) return unauthorized();
    const body = await readJson(req);
    const deviceIdHash = body?.device_id_hash;
    if (typeof deviceIdHash !== "string" || !/^[0-9a-f]{64}$/.test(deviceIdHash)) {
      return badRequest("device_id_hash required");
    }
    if (body?.flavour === "play") {
      if (!deps.integrity) return forbidden("integrity unavailable");
      const token = body?.integrity_token;
      const nonce = await integrityNonce(caller.userId, deviceIdHash);
      if (typeof token !== "string" || !(await deps.integrity(token, nonce))) {
        return forbidden("integrity check failed");
      }
    }
    const deviceHash = await sha256Hex(`${deps.pepper}:${deviceIdHash}`);
    const { data, error } = await deps.db.rpc("grant_trial_tx", { p_user: caller.userId, p_device_hash: deviceHash });
    if (error) {
      if (error.hint === "trial_used_user" || error.hint === "trial_used_device") {
        return json({ error: "trial_already_used", reason: error.hint }, 409);
      }
      return json({ error: "server_error" }, 500);
    }
    return json({ grant: data });
  };
}
