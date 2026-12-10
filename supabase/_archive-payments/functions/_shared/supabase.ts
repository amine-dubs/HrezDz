// Real dependencies. The service-role key is read from edge-function secrets only.
import { createClient, type SupabaseClient } from "@supabase/supabase-js";
import type { Db, Mailer, ReceiptStore, Users } from "./deps.ts";

let client: SupabaseClient | null = null;
export function serviceClient(): SupabaseClient {
  if (!client) {
    client = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
      auth: { persistSession: false, autoRefreshToken: false },
    });
  }
  return client;
}

export const db = (): Db => ({
  rpc: async (fn, args) => {
    const { data, error } = await serviceClient().rpc(fn, args ?? {});
    return { data, error: error ? { message: error.message, code: error.code, hint: error.hint } : null };
  },
});

export const receiptStore = (): ReceiptStore => ({
  async signedUrl(path, ttl) {
    const { data, error } = await serviceClient().storage.from("receipts").createSignedUrl(path, ttl);
    if (error || !data) throw new Error("sign failed");
    return data.signedUrl;
  },
  async listUserFiles(userId) {
    const { data, error } = await serviceClient().storage.from("receipts").list(userId, { limit: 1000 });
    if (error) throw new Error("list failed");
    return (data ?? []).map((f) => `${userId}/${f.name}`);
  },
  async remove(paths) {
    if (paths.length === 0) return;
    const { error } = await serviceClient().storage.from("receipts").remove(paths);
    if (error) throw new Error("remove failed");
  },
});

export const users = (): Users => ({
  async emailOf(id) {
    const { data } = await serviceClient().auth.admin.getUserById(id);
    return data?.user?.email ?? null;
  },
  async delete(id) {
    const { error } = await serviceClient().auth.admin.deleteUser(id);
    if (error) throw new Error("delete failed");
  },
});

/** Resend (provider is an open owner decision; swap here for Brevo). */
export const mailer = (): Mailer => ({
  async send({ to, subject, text, attachments }) {
    const res = await fetch("https://api.resend.com/emails", {
      method: "POST",
      headers: {
        authorization: `Bearer ${Deno.env.get("EMAIL_API_KEY")}`,
        "content-type": "application/json",
      },
      body: JSON.stringify({
        from: Deno.env.get("EMAIL_FROM"),
        to: [to],
        subject,
        text,
        attachments: attachments?.map((a) => ({ filename: a.filename, content: a.contentBase64 })),
      }),
    });
    if (!res.ok) throw new Error(`email provider status ${res.status}`);
  },
});
