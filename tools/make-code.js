#!/usr/bin/env node
// Issues an activation code for one install. Run on YOUR computer only.
//   node tools/make-code.js <INSTALL_ID> <days>        e.g.  node tools/make-code.js K7M2P-9XQ4R 365
// The private key never leaves owner-keys/. Each code works once, on that install only.
const crypto = require("crypto"), fs = require("fs"), path = require("path");
const keyPath = path.join(__dirname, "..", "owner-keys", "activation-private.pem");
const [, , rawId, rawDays] = process.argv;
const id = (rawId || "").replace(/[-\s]/g, "").toUpperCase();
const days = Number(rawDays);
if (!/^[A-HJ-NP-Z2-9]{10}$/.test(id) || !Number.isInteger(days) || days < 1 || days > 3650) {
  console.error("Usage: node tools/make-code.js <INSTALL_ID e.g. K7M2P-9XQ4R> <days 1-3650>");
  process.exit(1);
}
const nonce = crypto.randomBytes(5).toString("hex");
const payload = `H1|${id}|${days}|${nonce}`;
const sig = crypto.sign("sha256", Buffer.from(payload), { key: fs.readFileSync(keyPath), dsaEncoding: "der" });
const b64u = (b) => Buffer.from(b).toString("base64url");
const code = `${b64u(payload)}.${b64u(sig)}`;
const ledger = path.join(__dirname, "..", "owner-keys", "issued-codes.csv");
fs.appendFileSync(ledger, `${new Date().toISOString()},${id},${days},${nonce}\n`);
console.log("\nActivation code for install " + id + " (" + days + " days ad-free):\n\n" + code + "\n");
