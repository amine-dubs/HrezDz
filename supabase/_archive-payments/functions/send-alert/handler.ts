import { getCaller, type VerifyJwt } from "../_shared/auth.ts";
import type { Db, Mailer } from "../_shared/deps.ts";
import {
  badRequest,
  forbidden,
  json,
  type Logger,
  methodNotAllowed,
  readJson,
  unauthorized,
} from "../_shared/http.ts";

export const MAX_PHOTO_B64 = 2_800_000; // ~2 MB JPEG

export interface AlertDeps {
  verifyJwt: VerifyJwt;
  db: Db;
  mailer: Mailer;
  log: Logger;
}

/**
 * Relays an intruder photo + location to the account owner's own email and keeps no copy:
 * this handler gets no storage dependency at all, and logs never include the body.
 * Body: { photo_jpeg_base64?, lat?, lng?, accuracy_m?, address?, captured_at (epoch seconds) }
 */
export function sendAlertHandler(deps: AlertDeps) {
  return async (req: Request): Promise<Response> => {
    if (req.method !== "POST") return methodNotAllowed();
    const caller = await getCaller(req, deps.verifyJwt);
    if (!caller) return unauthorized();
    if (!caller.email) return badRequest("account has no email");
    const { data: expiry, error } = await deps.db.rpc<string | null>("premium_expiry", { p_user: caller.userId });
    if (error) return json({ error: "server_error" }, 500);
    if (!expiry) return forbidden("premium required");

    const b = await readJson(req);
    if (!b) return badRequest("bad body");
    const photo = typeof b.photo_jpeg_base64 === "string" ? b.photo_jpeg_base64 : null;
    if (photo && (photo.length > MAX_PHOTO_B64 || !/^[A-Za-z0-9+/=]+$/.test(photo))) return badRequest("bad photo");
    const lat = num(b.lat);
    const lng = num(b.lng);
    const acc = num(b.accuracy_m);
    const address = typeof b.address === "string" ? b.address.slice(0, 300) : null;
    const when = num(b.captured_at);

    const lines = [
      "Someone failed to unlock your phone. / Quelqu'un a échoué à déverrouiller votre téléphone. / حاول شخص فتح هاتفك.",
      when !== null ? `Time: ${new Date(when * 1000).toISOString()}` : null,
      lat !== null && lng !== null
        ? `Location: https://maps.google.com/?q=${lat},${lng}${acc !== null ? ` (±${Math.round(acc)} m)` : ""}`
        : "Location: unavailable",
      address ? `Address: ${address}` : null,
      "",
      "Do not confront anyone. Share the location with the police (1548 / 17) or the gendarmerie (1055).",
      "Do not post this photo publicly.",
    ].filter((l) => l !== null).join("\n");

    try {
      await deps.mailer.send({
        to: caller.email,
        subject: "Intruder alert / Alerte intrus",
        text: lines,
        attachments: photo ? [{ filename: "intruder.jpg", contentBase64: photo }] : undefined,
      });
    } catch {
      deps.log("send-alert: provider error");
      return json({ error: "email_failed" }, 502); // the app's WorkManager retries
    }
    deps.log(`send-alert: sent photo=${photo ? "yes" : "no"} location=${lat !== null ? "yes" : "no"}`);
    return json({ ok: true });
  };
}

function num(v: unknown): number | null {
  return typeof v === "number" && Number.isFinite(v) ? v : null;
}
