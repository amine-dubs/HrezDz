// Confirms that a user controls an email address. Stores no address, only short-lived counters (see _shared/limit.ts).
// code  = 8 digits derived from HMAC(secret, email|install|10-minute window)
// token = HMAC(secret, email|install), returned only after the right code; send-alert checks it.
import { dbStore, ipOf, limited, mailbox, type LimitDeps, type Rule } from "../_shared/limit.ts";

const enc = new TextEncoder();
// Code emails a day, for everyone together: well under the mail quota, so intruder alerts always have room.
const CODES_PER_DAY = 100;
const WINDOW = 10 * 60 * 1000;
const EMAIL = /^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$/;
const INSTALL = /^[A-HJ-NP-Z2-9]{10}$/;

export async function hmacHex(secret: string, msg: string): Promise<string> {
  const key = await crypto.subtle.importKey("raw", enc.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const sig = new Uint8Array(await crypto.subtle.sign("HMAC", key, enc.encode(msg)));
  return Array.from(sig, (b) => b.toString(16).padStart(2, "0")).join("");
}
export async function codeFor(secret: string, email: string, install: string, win: number) {
  const h = await hmacHex(secret, `c|${email}|${install}|${win}`);
  return (parseInt(h.slice(0, 12), 16) % 100_000_000).toString().padStart(8, "0");
}
export const tokenFor = (secret: string, email: string, install: string) => hmacHex(secret, `t|${email}|${install}`);

const TEXT: Record<string, { subject: string; body: (c: string) => string }> = {
  en: { subject: "Your Hrez verification code", body: (c) => `Your Hrez code is ${c}. It expires in 10 minutes. If you did not ask for it, ignore this email.` },
  fr: { subject: "Votre code de vérification Hrez", body: (c) => `Votre code Hrez est ${c}. Il expire dans 10 minutes. Si vous ne l'avez pas demandé, ignorez cet e-mail.` },
  ar: { subject: "رمز التحقق من Hrez", body: (c) => `رمزك في Hrez هو ${c}. ينتهي خلال 10 دقائق. إذا لم تطلبه فتجاهل هذه الرسالة.` },
  es: { subject: "Tu código de verificación de Hrez", body: (c) => `Tu código de Hrez es ${c}. Caduca en 10 minutos. Si no lo pediste, ignora este correo.` },
  pt: { subject: "Seu código de verificação do Hrez", body: (c) => `Seu código do Hrez é ${c}. Ele expira em 10 minutos. Se você não o pediu, ignore este e-mail.` },
  de: { subject: "Dein Hrez-Bestätigungscode", body: (c) => `Dein Hrez-Code ist ${c}. Er läuft in 10 Minuten ab. Wenn du ihn nicht angefordert hast, ignoriere diese E-Mail.` },
  it: { subject: "Il tuo codice di verifica Hrez", body: (c) => `Il tuo codice Hrez è ${c}. Scade tra 10 minuti. Se non l'hai richiesto, ignora questa email.` },
  tr: { subject: "Hrez doğrulama kodunuz", body: (c) => `Hrez kodunuz: ${c}. 10 dakika içinde geçersiz olur. Siz istemediyseniz bu e-postayı yok sayın.` },
  ur: { subject: "آپ کا Hrez تصدیقی کوڈ", body: (c) => `آپ کا Hrez کوڈ ${c} ہے۔ یہ 10 منٹ میں ختم ہو جائے گا۔ اگر آپ نے نہیں مانگا تو اس ای میل کو نظر انداز کریں۔` },
  hi: { subject: "आपका Hrez पुष्टि कोड", body: (c) => `आपका Hrez कोड ${c} है। यह 10 मिनट में ख़त्म हो जाएगा। अगर आपने नहीं माँगा, तो इस ईमेल को अनदेखा करें।` },
  bn: { subject: "আপনার Hrez যাচাই কোড", body: (c) => `আপনার Hrez কোড ${c}। এর মেয়াদ ১০ মিনিট। আপনি না চেয়ে থাকলে এই ইমেইল উপেক্ষা করুন।` },
  fil: { subject: "Ang verification code mo sa Hrez", body: (c) => `Ang Hrez code mo ay ${c}. Mag-e-expire ito sa loob ng 10 minuto. Kung hindi mo ito hiningi, huwag pansinin ang email na ito.` },
  id: { subject: "Kode verifikasi Hrez Anda", body: (c) => `Kode Hrez Anda adalah ${c}. Berlaku selama 10 menit. Jika Anda tidak memintanya, abaikan email ini.` },
  zh: { subject: "您的 Hrez 验证码", body: (c) => `您的 Hrez 验证码是 ${c}，10 分钟内有效。如果不是您本人请求的，请忽略此邮件。` },
  ru: { subject: "Ваш код подтверждения Hrez", body: (c) => `Ваш код Hrez: ${c}. Он действует 10 минут. Если вы его не запрашивали, не обращайте внимания на это письмо.` },
  ja: { subject: "Hrez の確認コード", body: (c) => `Hrez の確認コードは ${c} です。有効期限は 10 分です。心当たりがない場合は、このメールを無視してください。` },
  ko: { subject: "Hrez 인증 코드", body: (c) => `Hrez 코드는 ${c}입니다. 10분 후 만료됩니다. 요청하지 않았다면 이 이메일을 무시하세요.` },
  vi: { subject: "Mã xác minh Hrez của bạn", body: (c) => `Mã Hrez của bạn là ${c}. Mã hết hạn sau 10 phút. Nếu bạn không yêu cầu, hãy bỏ qua email này.` },
  fa: { subject: "کد تأیید Hrez شما", body: (c) => `کد Hrez شما ${c} است. این کد تا ۱۰ دقیقه معتبر است. اگر شما درخواست نکرده‌اید، این ایمیل را نادیده بگیرید.` },
  th: { subject: "รหัสยืนยัน Hrez ของคุณ", body: (c) => `รหัส Hrez ของคุณคือ ${c} รหัสจะหมดอายุใน 10 นาที หากคุณไม่ได้ขอรหัสนี้ โปรดละเว้นอีเมลนี้` },
  pl: { subject: "Twój kod weryfikacyjny Hrez", body: (c) => `Twój kod Hrez to ${c}. Wygasa za 10 minut. Jeśli to nie Twoja prośba, zignoruj ten e-mail.` },
  nl: { subject: "Je Hrez-verificatiecode", body: (c) => `Je Hrez-code is ${c}. De code verloopt over 10 minuten. Heb je er niet om gevraagd? Negeer dan deze e-mail.` },
  sw: { subject: "Msimbo wako wa uthibitisho wa Hrez", body: (c) => `Msimbo wako wa Hrez ni ${c}. Muda wake unaisha baada ya dakika 10. Ikiwa hukuuomba, puuza barua pepe hii.` },
};

export type Env = { HMAC_SECRET: string; BREVO_API_KEY: string; SENDER_EMAIL: string };
export type Deps = LimitDeps & { fetch: typeof fetch };

const json = (o: unknown, status = 200) => new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json" } });

export async function handle(req: Request, env: Env, d: Deps): Promise<Response> {
  if (req.method !== "POST") return json({ error: "method" }, 405);
  let b: Record<string, unknown>;
  try { b = await req.json(); } catch { return json({ error: "json" }, 400); }
  const email = String(b.email ?? "").trim().toLowerCase();
  const install = String(b.install_id ?? "");
  if (!EMAIL.test(email) || email.length > 254 || !INSTALL.test(install)) return json({ error: "input" }, 400);
  const win = Math.floor(d.now() / WINDOW);
  const ip = ipOf(req); // the install ID is chosen by the caller, so it cannot be the only limit
  const box = mailbox(email);

  if (b.action === "request") {
    const rules: Rule[] = [[`e:${box}`, 3, 3600], [`i:${install}`, 6, 3600], ["codes", CODES_PER_DAY, 86400]];
    if (ip) rules.unshift([`pr:${ip}`, 10, 3600]);
    if (await limited(d, env.HMAC_SECRET, rules)) return json({ error: "rate" }, 429);
    const asked = String(b.lang) === "in" ? "id" : String(b.lang);  // older Androids call Indonesian "in"
    const lang = TEXT[asked] ? asked : "en";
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
    // Limited per address as well: the caller picks the install ID, so a new one per guess must not help.
    const rules: Rule[] = [[`ve:${box}`, 10, 3600], [`v:${install}`, 10, 3600]];
    if (ip) rules.unshift([`pv:${ip}`, 60, 3600]);
    if (await limited(d, env.HMAC_SECRET, rules)) return json({ error: "rate" }, 429);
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
    handle(req, { HMAC_SECRET: D.env.get("HMAC_SECRET")!, BREVO_API_KEY: D.env.get("BREVO_API_KEY")!, SENDER_EMAIL: D.env.get("SENDER_EMAIL")! }, { now: Date.now, fetch, hits, store: dbStore((n) => D.env.get(n)) }));
}
