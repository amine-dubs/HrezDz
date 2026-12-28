import test from "node:test";
import assert from "node:assert/strict";
import * as V from "../functions/verify-email/index.ts";
import * as S from "../functions/send-alert/index.ts";
import { dbStore, limited, mailbox } from "../functions/_shared/limit.ts";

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
  const code = sent[0].textContent.match(/\d{8}/)[0];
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
  const code = sent[0].textContent.match(/\d{8}/)[0];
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

const ids = (n: number) => { const a = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; let s = ""; for (let i = 0; i < 10; i++) { s = a[n % 32] + s; n = Math.floor(n / 32); } return s; };

test("changing the install ID does not buy more guesses against one address", async () => {
  const d = mkDeps();
  const r: number[] = [];
  for (let i = 0; i < 40; i++) r.push((await V.handle(post({ action: "verify", email: "victim@b.com", install_id: ids(i), code: "00000000" }), env, d)).status);
  assert.equal(r.filter((s) => s === 429).length, 30);
});

const request = (i: number, ip?: string) => new Request("http://x", {
  method: "POST", headers: ip ? { "x-forwarded-for": ip } : {},
  body: JSON.stringify({ action: "request", email: `u${i}@b.com`, install_id: ids(i) }),
});

test("one network address cannot send codes to endless mailboxes", async () => {
  const d = mkDeps();
  const r: number[] = [];
  for (let i = 0; i < 12; i++) r.push((await V.handle(request(i, "203.0.113.9"), env, d)).status);
  assert.equal(r.filter((s) => s === 429).length, 2);
});

test("all callers together cannot use up the day's mail quota with codes", async () => {
  const d = mkDeps();
  const r: number[] = [];
  for (let i = 0; i < 105; i++) r.push((await V.handle(request(i), env, d)).status);
  assert.equal(r.filter((s) => s === 200).length, 100);
});

// A stand-in for the database counters: it outlives the function instance.
const sharedStore = () => {
  const n = new Map<string, number>(), seen: string[] = [];
  const store = async (key: string, max: number) => { seen.push(key); n.set(key, (n.get(key) ?? 0) + 1); return n.get(key)! <= max; };
  return { store, seen };
};

test("stored counters still limit after an instance restarts, and hold no address", async () => {
  const { store, seen } = sharedStore();
  const r: number[] = [];
  for (let i = 0; i < 12; i++) {
    const d = { ...mkDeps(), store }; // a fresh instance each time: empty memory
    r.push((await V.handle(post({ action: "verify", email: "victim@b.com", install_id: ids(i), code: "00000000" }), env, d)).status);
  }
  assert.equal(r.filter((s) => s === 429).length, 2);
  assert.ok(seen.every((k) => /^[0-9a-f]{64}$/.test(k)));
});

test("if the counter database is down, the memory limits still work", async () => {
  const d = { ...mkDeps(), store: async () => { throw new Error("down"); } };
  const log = console.error; console.error = () => {};
  try {
    assert.equal(await limited(d, "s", [["k", 1, 3600]]), false);
    assert.equal(await limited(d, "s", [["k", 1, 3600]]), true);
  } finally { console.error = log; }
});

test("the store calls rate_hit with the project's secret key", async () => {
  const calls: { url: string; init: any }[] = [];
  const fetcher = (async (url: string, init: any) => { calls.push({ url, init }); return new Response("true"); }) as any;
  const vars: Record<string, string> = { SUPABASE_URL: "https://p.supabase.co", SUPABASE_SECRET_KEYS: '{"default":"sb_secret_x"}' };
  assert.equal(await dbStore((n) => vars[n], fetcher)!("hash", 3, 60), true);
  assert.equal(calls[0].url, "https://p.supabase.co/rest/v1/rpc/rate_hit");
  assert.equal(calls[0].init.headers.apikey, "sb_secret_x");
  assert.equal(calls[0].init.headers.authorization, undefined);
  assert.deepEqual(JSON.parse(calls[0].init.body), { p_key: "hash", p_max: 3, p_window: 60 });
  assert.equal(dbStore(() => undefined), undefined);
});

test("send-alert takes only JPEG photos, survives a silly time and limits each address", async () => {
  const token = await V.tokenFor(env.HMAC_SECRET, "a@b.com", ID);
  assert.equal((await S.handle(post({ email: "a@b.com", install_id: ID, token, photo_b64: "UEsDBBQA" }), env, mkDeps())).status, 400);
  assert.equal((await S.handle(post({ email: "a@b.com", install_id: ID, token, ts: 1e20 }), env, mkDeps())).status, 200);
  const d = mkDeps();
  const r: number[] = [];
  for (let i = 0; i < 32; i++) r.push((await S.handle(post({ email: "a@b.com", install_id: ids(i), token: await V.tokenFor(env.HMAC_SECRET, "a@b.com", ids(i)) }), env, d)).status);
  assert.equal(r.filter((s) => s === 429).length, 2);
});

test("aliases of one inbox share its limits", async () => {
  assert.equal(mailbox("j.o.e+x1@googlemail.com"), "joe@gmail.com");
  assert.equal(mailbox("joe+tag@outlook.com"), "joe@outlook.com");
  assert.equal(mailbox("j.oe@outlook.com"), "j.oe@outlook.com"); // only Gmail ignores dots
  const d = mkDeps();
  const r: number[] = [];
  for (let i = 0; i < 4; i++) r.push((await V.handle(post({ action: "request", email: `joe+${i}@gmail.com`, install_id: ids(i) }), env, d)).status);
  assert.deepEqual(r, [200, 200, 200, 429]);
  const a: number[] = [];
  for (let i = 0; i < 42; i++) {
    const email = `joe+${i}@gmail.com`, install_id = ids(i);
    const d2 = { ...d, now: () => 1_800_000_000_000 + i * 3_600_000 / 20 }; // spread over the day, under the hourly caps
    a.push((await S.handle(post({ email, install_id, token: await V.tokenFor(env.HMAC_SECRET, email, install_id) }), env, d2)).status);
  }
  assert.equal(a.filter((s) => s === 429).length, 2); // 40 a day for the whole inbox, not 40 per alias
});

test("one network address cannot send endless alerts with many verified inboxes", async () => {
  const d = mkDeps();
  const r: number[] = [];
  for (let i = 0; i < 62; i++) {
    const email = `u${i}@b.com`, install_id = ids(i);
    const req = new Request("http://x", { method: "POST", headers: { "x-forwarded-for": "203.0.113.7" },
      body: JSON.stringify({ email, install_id, token: await V.tokenFor(env.HMAC_SECRET, email, install_id) }) });
    r.push((await S.handle(req, env, d)).status);
  }
  assert.equal(r.filter((s) => s === 429).length, 2);
});

test("send-alert supports optional extra_photo_b64 and restart/sim kinds", async () => {
  const sent: Array<Record<string, unknown>> = [];
  const d = {
    now: () => 10_000,
    hits: new Map(),
    fetch: async (_: string | URL | Request, init?: RequestInit) => {
      sent.push(JSON.parse(String(init?.body)));
      return new Response("{}", { status: 200 });
    },
  };
  const email = "u@b.com", install_id = "ABCDEFGHJK";
  const token = await V.tokenFor(env.HMAC_SECRET, email, install_id);
  const ok = await S.handle(new Request("http://x", {
    method: "POST",
    body: JSON.stringify({ email, install_id, token, kind: "sim", lang: "en", lat: 999, lng: 0, photo_b64: "/9j/AA==", extra_photo_b64: "/9j/BB==" }),
  }), env, d);
  assert.equal(ok.status, 200);
  const body = sent[0];
  assert.equal((body.attachment as Array<unknown>).length, 2);
  assert.ok(String(body.subject).includes("SIM card"));
  assert.ok(String(body.textContent).includes("SIM card"));
  assert.ok(!String(body.textContent).includes("maps.google.com"));

  const bad = await S.handle(new Request("http://x", {
    method: "POST",
    body: JSON.stringify({ email, install_id, token, extra_photo_b64: "NOTJPEG" }),
  }), env, d);
  assert.equal(bad.status, 400);

  const tooBig = await S.handle(new Request("http://x", {
    method: "POST",
    body: JSON.stringify({ email, install_id, token, photo_b64: "/9j/" + "A".repeat(1_600_000), extra_photo_b64: "/9j/" + "B".repeat(1_600_000) }),
  }), env, d);
  assert.equal(tooBig.status, 400);
});
