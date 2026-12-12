// Relays one intruder alert to the owner's verified email. Stores NOTHING and logs no content.
const enc = new TextEncoder();
const EMAIL = /^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$/;
const INSTALL = /^[A-HJ-NP-Z2-9]{10}$/;
const MAX_PHOTO_B64 = 2_000_000;

async function hmacHex(secret: string, msg: string) {
  const key = await crypto.subtle.importKey("raw", enc.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const sig = new Uint8Array(await crypto.subtle.sign("HMAC", key, enc.encode(msg)));
  return Array.from(sig, (b) => b.toString(16).padStart(2, "0")).join("");
}
function same(a: string, b: string) {
  if (a.length !== b.length) return false;
  let x = 0; for (let i = 0; i < a.length; i++) x |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return x === 0;
}

const T: Record<string, { subject: string; test: string; intro: string; when: string; where: string; none: string }> = {
  en: { subject: "Hrez: someone entered the wrong code on your phone", test: "Hrez test alert: your email is set up correctly.", intro: "Someone failed to unlock your phone. Photo attached when available.", when: "Time (UTC)", where: "Last known location", none: "Location unavailable" },
  fr: { subject: "Hrez : quelqu'un a saisi un mauvais code sur votre téléphone", test: "Alerte de test Hrez : votre e-mail est bien configuré.", intro: "Quelqu'un n'a pas réussi à déverrouiller votre téléphone. Photo jointe si disponible.", when: "Heure (UTC)", where: "Dernière position connue", none: "Position indisponible" },
  ar: { subject: "Hrez: شخص أدخل رمزاً خاطئاً على هاتفك", test: "تنبيه تجريبي من Hrez: بريدك مُعدّ بشكل صحيح.", intro: "حاول شخص فتح هاتفك وفشل. الصورة مرفقة إن توفرت.", when: "الوقت (UTC)", where: "آخر موقع معروف", none: "الموقع غير متوفر" },
};

export type Env = { HMAC_SECRET: string; BREVO_API_KEY: string; SENDER_EMAIL: string };
export type Deps = { now: () => number; fetch: typeof fetch; hits: Map<string, number[]> };
const json = (o: unknown, status = 200) => new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json" } });

export async function handle(req: Request, env: Env, d: Deps): Promise<Response> {
  if (req.method !== "POST") return json({ error: "method" }, 405);
  let b: Record<string, unknown>;
  try { b = await req.json(); } catch { return json({ error: "json" }, 400); }
  const email = String(b.email ?? "").trim().toLowerCase();
  const install = String(b.install_id ?? "");
  if (!EMAIL.test(email) || !INSTALL.test(install)) return json({ error: "input" }, 400);
  const expected = await hmacHex(env.HMAC_SECRET, `t|${email}|${install}`);
  if (!same(expected, String(b.token ?? ""))) return json({ error: "token" }, 403);

  const t = d.now();
  const arr = (d.hits.get(install) ?? []).filter((x) => t - x < 3600_000);
  if (arr.length >= 20) return json({ error: "rate" }, 429);
  arr.push(t); d.hits.set(install, arr);

  const photo = typeof b.photo_b64 === "string" ? b.photo_b64 : "";
  // Only a JPEG may be attached (base64 of a JPEG starts with "/9j/"), so the relay cannot carry other files.
  if (photo.length > MAX_PHOTO_B64 || !/^[A-Za-z0-9+/=]*$/.test(photo) || (photo && !photo.startsWith("/9j/"))) {
    return json({ error: "photo" }, 400);
  }
  const tx = T[String(b.lang)] ?? T.en;
  const lat = Number(b.lat), lng = Number(b.lng);
  const hasLoc = Number.isFinite(lat) && Number.isFinite(lng) && b.lat != null && b.lng != null;
  const ts = Number(b.ts) > 0 ? new Date(Number(b.ts) * 1000).toISOString().replace("T", " ").slice(0, 19) : "";
  const lines = b.test === true
    ? [tx.test]
    : [tx.intro, `${tx.when}: ${ts}`, hasLoc ? `${tx.where}: https://maps.google.com/?q=${lat},${lng}` : tx.none];
  const payload: Record<string, unknown> = {
    sender: { name: "Hrez", email: env.SENDER_EMAIL }, to: [{ email }], subject: tx.subject, textContent: lines.join("\n\n"),
  };
  if (photo) payload.attachment = [{ name: "intruder.jpg", content: photo }];
  const r = await d.fetch("https://api.brevo.com/v3/smtp/email", {
    method: "POST", headers: { "api-key": env.BREVO_API_KEY, "content-type": "application/json", accept: "application/json" }, body: JSON.stringify(payload),
  });
  return r.ok ? json({ ok: true }) : json({ error: "mail" }, 502);
}

// deno-lint-ignore no-explicit-any
const D = (globalThis as any).Deno;
if (D) {
  const hits = new Map<string, number[]>();
  D.serve((req: Request) =>
    handle(req, { HMAC_SECRET: D.env.get("HMAC_SECRET")!, BREVO_API_KEY: D.env.get("BREVO_API_KEY")!, SENDER_EMAIL: D.env.get("SENDER_EMAIL")! }, { now: Date.now, fetch, hits }));
}
