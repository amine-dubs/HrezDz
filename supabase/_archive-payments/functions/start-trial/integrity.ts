// Play Integrity: decode the token server-side with a Google service account.
import { importPKCS8, SignJWT } from "jose";
import type { IntegrityCheck } from "./handler.ts";

export function playIntegrityFromEnv(): IntegrityCheck | null {
  const sa = Deno.env.get("PLAY_INTEGRITY_SERVICE_ACCOUNT_JSON");
  const pkg = Deno.env.get("ANDROID_PACKAGE_NAME");
  if (!sa || !pkg) return null;
  const creds = JSON.parse(sa) as { client_email: string; private_key: string };
  return async (token, expectedNonce) => {
    const key = await importPKCS8(creds.private_key, "RS256");
    const now = Math.floor(Date.now() / 1000);
    const assertion = await new SignJWT({ scope: "https://www.googleapis.com/auth/playintegrity" })
      .setProtectedHeader({ alg: "RS256" })
      .setIssuer(creds.client_email)
      .setAudience("https://oauth2.googleapis.com/token")
      .setIssuedAt(now)
      .setExpirationTime(now + 600)
      .sign(key);
    const tok = await fetch("https://oauth2.googleapis.com/token", {
      method: "POST",
      headers: { "content-type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion }),
    }).then((r) => r.json());
    const res = await fetch(`https://playintegrity.googleapis.com/v1/${pkg}:decodeIntegrityToken`, {
      method: "POST",
      headers: { authorization: `Bearer ${tok.access_token}`, "content-type": "application/json" },
      body: JSON.stringify({ integrity_token: token }),
    });
    if (!res.ok) return false;
    const p = (await res.json()).tokenPayloadExternal ?? {};
    const nonceOk = p.requestDetails?.nonce === expectedNonce || p.requestDetails?.requestHash === expectedNonce;
    const appOk = p.appIntegrity?.appRecognitionVerdict === "PLAY_RECOGNIZED" && p.appIntegrity?.packageName === pkg;
    const devOk = (p.deviceIntegrity?.deviceRecognitionVerdict ?? []).includes("MEETS_DEVICE_INTEGRITY");
    return nonceOk && appOk && devOk;
  };
}
