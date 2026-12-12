import test from "node:test";
import assert from "node:assert/strict";
import * as V from "../functions/verify-email/index.ts";
import * as S from "../functions/send-alert/index.ts";

const env = { HMAC_SECRET: "s3cret", BREVO_API_KEY: "k", SENDER_EMAIL: "from@x.dz" };
const sent: any[] = [];
const mkDeps = (now = 1_800_000_000_000) => ({
  now: () => now, hits: new Map<string, number[]>(),
  fetch: (async (_u: string, init: any) => { sent.push(JSON.parse(init.body)); return new Response("{}", { status: 201 }); }) as any,
});
const post = (o: unknown) => new Request("http://x", { method: "POST", body: JSON.stringify(o) });
const ID = "K7M2P9XQ4R";

test("request emails a code; verify accepts it and returns a token send-alert accepts", async () => {
  const d = mkDeps(); sent.length = 0;
  assert.equal((await V.handle(post({ action: "request", email: "A@B.com", install_id: ID, lang: "fr" }), env, d)).status, 200);
  const code = sent[0].textContent.match(/\d{6}/)[0];
  assert.equal(sent[0].to[0].email, "a@b.com");
  const bad = await V.handle(post({ action: "verify", email: "a@b.com", install_id: ID, code: "000000" }), env, d);
  assert.equal(bad.status, 403);
  const ok = await V.handle(post({ action: "verify", email: "a@b.com", install_id: ID, code }), env, d);
  const { token } = await ok.json();
  sent.length = 0;
  const a = await S.handle(post({ email: "a@b.com", install_id: ID, token, lang: "ar", ts: 1800000000, lat: 36.7, lng: 3.05, photo_b64: "/9j/4AAQ" }), env, mkDeps());
  assert.equal(a.status, 200);
});

test("code expires after two windows and is bound to the install", async () => {
  const d = mkDeps(); sent.length = 0;
  await V.handle(post({ action: "request", email: "a@b.com", install_id: ID }), env, d);
  const code = sent[0].textContent.match(/\d{6}/)[0];
  const late = mkDeps(1_800_000_000_000 + 25 * 60_000);
  assert.equal((await V.handle(post({ action: "verify", email: "a@b.com", install_id: ID, code }), env, late)).status, 403);
  assert.equal((await V.handle(post({ action: "verify", email: "a@b.com", install_id: "AAAAAAAAAA", code }), env, d)).status, 403);
});

test("send-alert rejects forged token, bad input and oversized photo", async () => {
  const token = await V.tokenFor(env.HMAC_SECRET, "a@b.com", ID);
  assert.equal((await S.handle(post({ email: "a@b.com", install_id: ID, token: "nope" }), env, mkDeps())).status, 403);
  assert.equal((await S.handle(post({ email: "other@b.com", install_id: ID, token }), env, mkDeps())).status, 403);
  assert.equal((await S.handle(post({ email: "bad", install_id: ID, token }), env, mkDeps())).status, 400);
  assert.equal((await S.handle(post({ email: "a@b.com", install_id: ID, token, photo_b64: "A".repeat(2_000_001) }), env, mkDeps())).status, 400);
});

test("rate limits stop code spam", async () => {
  const d = mkDeps();
  const r = [];
  for (let i = 0; i < 4; i++) r.push((await V.handle(post({ action: "request", email: "a@b.com", install_id: ID }), env, d)).status);
  assert.deepEqual(r, [200, 200, 200, 429]);
});

test("verify is limited per email, so a new install ID per guess does not help", async () => {
  const d = mkDeps();
  const ids = ["AAAAAAAAAA", "BBBBBBBBBB", "CCCCCCCCCC", "DDDDDDDDDD", "EEEEEEEEEE", "FFFFFFFFFF",
    "GGGGGGGGGG", "HHHHHHHHHH", "JJJJJJJJJJ", "KKKKKKKKKK", "LLLLLLLLLL"];
  const r = [];
  for (const id of ids) r.push((await V.handle(post({ action: "verify", email: "victim@b.com", install_id: id, code: "123456" }), env, d)).status);
  assert.equal(r.at(-1), 429);
  assert.equal(r.filter((s) => s === 403).length, 10);
});

test("code requests are capped per caller IP across emails", async () => {
  const d = mkDeps();
  const r = [];
  for (let i = 0; i < 7; i++) {
    const req = new Request("http://x", { method: "POST", headers: { "x-forwarded-for": "1.2.3.4" },
      body: JSON.stringify({ action: "request", email: `u${i}@b.com`, install_id: ID }) });
    r.push((await V.handle(req, env, d)).status);
  }
  assert.deepEqual(r, [200, 200, 200, 200, 200, 200, 429]);
});

test("send-alert only attaches JPEG photos", async () => {
  const token = await V.tokenFor(env.HMAC_SECRET, "a@b.com", ID);
  assert.equal((await S.handle(post({ email: "a@b.com", install_id: ID, token, photo_b64: "TVqQAAMAAAAEAAAA" }), env, mkDeps())).status, 400);
});
