// Confirms that a user controls an email address. Stores NOTHING.
// code  = 6 digits derived from HMAC(secret, email|install|10-minute window)
// token = HMAC(secret, email|install), returned only after the right code; send-alert checks it.
const enc = new TextEncoder();
const WINDOW = 10 * 60 * 1000;
const EMAIL = /^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$/;
const INSTALL = /^[A-HJ-NP-Z2-9]{10}$/;
// Keeps code emails from using up the daily email quota that the intruder alerts need.
const MAX_CODES_PER_HOUR = 30;

export async function hmacHex(secret: string, msg: string): Promise<string> {
  const key = await crypto.subtle.importKey("raw", enc.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const sig = new Uint8Array(await crypto.subtle.sign("HMAC", key, enc.encode(msg)));
  return Array.from(sig, (b) => b.toString(16).padStart(2, "0")).join("");
}
export async function codeFor(secret: string, email: string, install: string, win: number) {
  const h = await hmacHex(secret, `c|${email}|${install}|${win}`);
  return (parseInt(h.slice(0, 8), 16) % 1_000_000).toString().padStart(6, "0");
}
export const tokenFor = (secret: string, email: string, install: string) => hmacHex(secret, `t|${email}|${install}`);

const TEXT: Record<string, { subject: string; body: (c: string) => string }> = {
  en: { subject: "Your Hrez verification code", body: (c) => `Your Hrez code is ${c}. It expires in 10 minutes. If you did not ask for it, ignore this email.` },
  fr: { subject: "Votre code de vérification Hrez", body: (c) => `Votre code Hrez est ${c}. Il expire dans 10 minutes. Si vous ne l'avez pas demandé, ignorez cet e-mail.` },
  ar: { subject: "رمز التحقق من Hrez", body: (c) => `رمزك في Hrez هو ${c}. ينتهي خلال 10 دقائق. إذا لم تطلبه فتجاهل هذه الرسالة.` },
};

export type Env = { HMAC_SECRET: string; BREVO_API_KEY: string; SENDER_EMAIL: string };
export type Deps = { now: () => number; fetch: typeof fetch; hits: Map<string, number[]> };

function limited(d: Deps, key: string, max: number, per: number) {
  const t = d.now();
  const arr = (d.hits.get(key) ?? []).filter((x) => t - x < per);
  if (arr.length >= max) { d.hits.set(key, arr); return true; }
  arr.push(t); d.hits.set(key, arr); return false;
}
const json = (o: unknown, status = 200) => new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json" } });

export async function handle(req: Request, env: Env, d: Deps): Promise<Response> {
  if (req.method !== "POST") return json({ error: "method" }, 405);
  let b: Record<string, unknown>;
  try { b = await req.json(); } catch { return json({ error: "json" }, 400); }
  const email = String(b.email ?? "").trim().toLowerCase();
  const install = String(b.install_id ?? "");
  if (!EMAIL.test(email) || email.length > 254 || !INSTALL.test(install)) return json({ error: "input" }, 400);
  const win = Math.floor(d.now() / WINDOW);

  // Limits live in memory on one instance only, so they slow abuse down but are not a hard cap.
  // The caller picks the install ID, so every limit that matters is also keyed on the email or the caller's IP.
  const ip = (req.headers.get("x-forwarded-for") ?? "").split(",")[0].trim() || "unknown";

  if (b.action === "request") {
    if (limited(d, `e:${email}`, 3, 3600_000) || limited(d, `i:${install}`, 6, 3600_000) ||
        limited(d, `ip:${ip}`, 6, 3600_000) || limited(d, "all", MAX_CODES_PER_HOUR, 3600_000)) return json({ error: "rate" }, 429);
    const lang = TEXT[String(b.lang)] ? String(b.lang) : "en";
    const code = await codeFor(env.HMAC_SECRET, email, install, win);
    const r = await d.fetch("https://api.brevo.com/v3/smtp/email", {
      method: "POST",
      headers: { "api-key": env.BREVO_API_KEY, "content-type": "application/json", accept: "application/json" },
      body: JSON.stringify({ sender: { name: "Hrez", email: env.SENDER_EMAIL }, to: [{ email }], subject: TEXT[lang].subject, textContent: TEXT[lang].body(code) }),
    });
    if (!r.ok) return json({ error: "mail" }, 502);
    return json({ ok: true });
  }

  if (b.action === "verify") {
    // Keyed on the email too: otherwise a new install ID per guess gives unlimited tries at the 6-digit code.
    if (limited(d, `v:${install}`, 10, 3600_000) || limited(d, `ve:${email}`, 10, 3600_000) ||
        limited(d, `vip:${ip}`, 20, 3600_000)) return json({ error: "rate" }, 429);
    const given = String(b.code ?? "");
    const ok = (await codeFor(env.HMAC_SECRET, email, install, win)) === given || (await codeFor(env.HMAC_SECRET, email, install, win - 1)) === given;
    if (!ok) return json({ error: "code" }, 403);
    return json({ token: await tokenFor(env.HMAC_SECRET, email, install) });
  }
  return json({ error: "action" }, 400);
}

// deno-lint-ignore no-explicit-any
const D = (globalThis as any).Deno;
if (D) {
  const hits = new Map<string, number[]>();
  D.serve((req: Request) =>
    handle(req, { HMAC_SECRET: D.env.get("HMAC_SECRET")!, BREVO_API_KEY: D.env.get("BREVO_API_KEY")!, SENDER_EMAIL: D.env.get("SENDER_EMAIL")! }, { now: Date.now, fetch, hits }));
}
