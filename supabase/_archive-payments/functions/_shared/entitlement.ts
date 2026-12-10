// Ed25519-signed entitlement JWT. The app verifies it offline with the bundled public key.
import { b64Decode, b64urlEncode } from "./b64.ts";

export const MAX_OFFLINE_SECONDS = 7 * 24 * 3600;

export interface EntitlementClaims {
  sub: string;
  iat: number;
  exp: number;
  premium_until: number;
}

export function claimsFor(userId: string, premiumUntil: Date, now: Date): EntitlementClaims {
  const iat = Math.floor(now.getTime() / 1000);
  const until = Math.floor(premiumUntil.getTime() / 1000);
  return { sub: userId, iat, exp: Math.min(until, iat + MAX_OFFLINE_SECONDS), premium_until: until };
}

/** Field order is fixed so tokens are byte-identical across implementations (fixture test). */
export function encodeUnsigned(c: EntitlementClaims, kid: string): string {
  const header = { alg: "EdDSA", typ: "JWT", kid };
  const payload = { sub: c.sub, iat: c.iat, exp: c.exp, premium_until: c.premium_until };
  const enc = (o: unknown) => b64urlEncode(new TextEncoder().encode(JSON.stringify(o)));
  return `${enc(header)}.${enc(payload)}`;
}

export async function importSigningKey(pkcs8Base64: string): Promise<CryptoKey> {
  return await crypto.subtle.importKey("pkcs8", b64Decode(pkcs8Base64), { name: "Ed25519" }, false, ["sign"]);
}

export async function signEntitlement(c: EntitlementClaims, key: CryptoKey, kid: string): Promise<string> {
  const unsigned = encodeUnsigned(c, kid);
  const sig = new Uint8Array(await crypto.subtle.sign({ name: "Ed25519" }, key, new TextEncoder().encode(unsigned)));
  return `${unsigned}.${b64urlEncode(sig)}`;
}

export async function verifyEntitlement(token: string, publicKeyRawBase64: string): Promise<EntitlementClaims | null> {
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  const key = await crypto.subtle.importKey("raw", b64Decode(publicKeyRawBase64), { name: "Ed25519" }, false, ["verify"]);
  const ok = await crypto.subtle.verify(
    { name: "Ed25519" }, key, b64Decode(parts[2]), new TextEncoder().encode(`${parts[0]}.${parts[1]}`),
  );
  if (!ok) return null;
  return JSON.parse(new TextDecoder().decode(b64Decode(parts[1])));
}
