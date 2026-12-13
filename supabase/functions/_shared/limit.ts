// Request limits for the relay, in two layers: memory (fast, but reset whenever an instance restarts) and counters in
// Postgres that survive restarts. The database only ever sees an HMAC of each key, never an email or network address.
export type Rule = [key: string, max: number, windowSec: number];
export type Store = (keyHash: string, max: number, windowSec: number) => Promise<boolean>; // true = within the limit
export type LimitDeps = { now: () => number; hits: Map<string, number[]>; store?: Store };

/** The caller's network address, for limits only (stored as a keyed hash). Cloudflare sets cf-connecting-ip. */
export const ipOf = (req: Request) =>
  req.headers.get("cf-connecting-ip") ?? req.headers.get("x-forwarded-for")?.split(",")[0].trim() ?? "";

/**
 * One limit key per inbox: name+anything@ reaches name@, and Gmail ignores dots, so aliases cannot multiply the
 * limits. Used only for counting; mail still goes to the exact address given. Expects a lower-case, valid address.
 */
export function mailbox(email: string): string {
  const at = email.lastIndexOf("@");
  let user = email.slice(0, at).split("+")[0];
  let domain = email.slice(at + 1);
  if (domain === "googlemail.com") domain = "gmail.com";
  if (domain === "gmail.com") user = user.replaceAll(".", "");
  return `${user}@${domain}`;
}

const enc = new TextEncoder();
async function hmacHex(secret: string, msg: string) {
  const key = await crypto.subtle.importKey("raw", enc.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const sig = new Uint8Array(await crypto.subtle.sign("HMAC", key, enc.encode(msg)));
  return Array.from(sig, (b) => b.toString(16).padStart(2, "0")).join("");
}

/** True when a rule is over its limit. Rules are counted in order, so a shared cap goes last. */
export async function limited(d: LimitDeps, secret: string, rules: Rule[]): Promise<boolean> {
  const t = d.now();
  for (const [key, max, windowSec] of rules) {
    const recent = (d.hits.get(key) ?? []).filter((x) => t - x < windowSec * 1000);
    if (recent.length >= max) return true;
    d.hits.set(key, [...recent, t]);
  }
  if (!d.store) return false;
  for (const [key, max, windowSec] of rules) {
    try {
      if (!(await d.store(await hmacHex(secret, `r|${key}`), max, windowSec))) return true;
    } catch (e) {
      console.error("rate store unavailable:", (e as Error).message); // the memory limits above still apply
      break;
    }
  }
  return false;
}

/** Counters kept by the rate_hit() database function. Undefined when the project keys are absent (tests). */
export function dbStore(env: (name: string) => string | undefined, fetcher: typeof fetch = fetch): Store | undefined {
  const url = env("SUPABASE_URL");
  let key = env("SUPABASE_SERVICE_ROLE_KEY");
  try {
    key = JSON.parse(env("SUPABASE_SECRET_KEYS") ?? "{}").default ?? key;
  } catch { /* keep the legacy key */ }
  if (!url || !key) return undefined;
  const headers: Record<string, string> = { apikey: key, "content-type": "application/json" };
  if (key.startsWith("eyJ")) headers.authorization = `Bearer ${key}`; // legacy JWT keys need both headers
  return async (p_key, p_max, p_window) => {
    const r = await fetcher(`${url}/rest/v1/rpc/rate_hit`, { method: "POST", headers, body: JSON.stringify({ p_key, p_max, p_window }) });
    if (!r.ok) throw new Error(`rate_hit ${r.status}`);
    return (await r.json()) === true;
  };
}
