// AdMob rewarded-ad server-side verification (SSV).
// https://developers.google.com/admob/android/ssv
import { b64Decode } from "./b64.ts";

export const ADMOB_KEYS_URL = "https://www.gstatic.com/admob/reward/verifier-keys.json";

export type KeyFetcher = () => Promise<Map<string, CryptoKey>>;

/** Fetches AdMob's public keys and caches them for up to 24 h. */
export function cachedAdmobKeys(fetchFn: typeof fetch = fetch, ttlMs = 24 * 3600 * 1000): KeyFetcher {
  let cache: { at: number; keys: Map<string, CryptoKey> } | null = null;
  return async () => {
    if (cache && Date.now() - cache.at < ttlMs) return cache.keys;
    const res = await fetchFn(ADMOB_KEYS_URL);
    if (!res.ok) throw new Error("admob keys fetch failed");
    const body = (await res.json()) as { keys: { keyId: number | string; base64: string }[] };
    const keys = new Map<string, CryptoKey>();
    for (const k of body.keys) {
      keys.set(String(k.keyId), await crypto.subtle.importKey(
        "spki", b64Decode(k.base64), { name: "ECDSA", namedCurve: "P-256" }, false, ["verify"],
      ));
    }
    cache = { at: Date.now(), keys };
    return keys;
  };
}

/** DER-encoded ECDSA signature -> IEEE P1363 (r||s), which WebCrypto expects. */
export function derToRaw(der: Uint8Array, size = 32): Uint8Array {
  let i = 0;
  if (der[i++] !== 0x30) throw new Error("bad der");
  if (der[i] & 0x80) i += 1 + (der[i] & 0x7f); else i++;
  const readInt = () => {
    if (der[i++] !== 0x02) throw new Error("bad der");
    const len = der[i++];
    let v = der.slice(i, i + len);
    i += len;
    while (v.length > size && v[0] === 0) v = v.slice(1);
    if (v.length > size) throw new Error("bad der");
    const out = new Uint8Array(size);
    out.set(v, size - v.length);
    return out;
  };
  const r = readInt(), s = readInt();
  const raw = new Uint8Array(size * 2);
  raw.set(r, 0);
  raw.set(s, size);
  return raw;
}

export interface SsvParams {
  userId: string;
  customData: string;
  transactionId: string;
}

/** Returns params if the signature verifies, else null. `rawQuery` is the URL's query without '?'. */
export async function verifySsv(rawQuery: string, keys: KeyFetcher): Promise<SsvParams | null> {
  const sigIdx = rawQuery.indexOf("&signature=");
  if (sigIdx < 0) return null;
  const message = rawQuery.slice(0, sigIdx);
  const params = new URLSearchParams(rawQuery);
  const signature = params.get("signature");
  const keyId = params.get("key_id");
  if (!signature || !keyId) return null;
  const key = (await keys()).get(keyId);
  if (!key) return null;
  let raw: Uint8Array;
  try {
    raw = derToRaw(b64Decode(signature));
  } catch {
    return null;
  }
  const ok = await crypto.subtle.verify(
    { name: "ECDSA", hash: "SHA-256" }, key, raw, new TextEncoder().encode(message),
  );
  if (!ok) return null;
  const userId = params.get("user_id"), customData = params.get("custom_data"), tx = params.get("transaction_id");
  if (!userId || !customData || !tx) return null;
  return { userId, customData, transactionId: tx };
}
