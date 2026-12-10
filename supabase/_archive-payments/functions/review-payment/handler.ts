import { getCaller, isMfaAdmin, type VerifyJwt } from "../_shared/auth.ts";
import type { Db, Mailer, Users } from "../_shared/deps.ts";
import { badRequest, forbidden, json, type Logger, methodNotAllowed, readJson } from "../_shared/http.ts";

export interface ReviewDeps {
  verifyJwt: VerifyJwt;
  db: Db;
  users: Users;
  mailer: Mailer;
  log: Logger;
}

export interface ReviewResult {
  request: { id: string; user_id: string; reference_code: string; status: string; reviewer_note: string | null };
  grant: { expires_at: string } | null;
  idempotent: boolean;
}

/** Body: { request_id, decision: "approve" | "reject", note? }. Admin + aal2 only. */
export function reviewPaymentHandler(deps: ReviewDeps) {
  return async (req: Request): Promise<Response> => {
    if (req.method !== "POST") return methodNotAllowed();
    const caller = await getCaller(req, deps.verifyJwt);
    if (!isMfaAdmin(caller)) return forbidden("admin with MFA required");
    const body = await readJson(req);
    const requestId = body?.request_id;
    const decision = body?.decision;
    const note = typeof body?.note === "string" ? body.note.slice(0, 500) : null;
    if (typeof requestId !== "string" || (decision !== "approve" && decision !== "reject")) {
      return badRequest("request_id and decision required");
    }
    if (decision === "reject" && !note?.trim()) return badRequest("a reason is required to reject");
    const { data, error } = await deps.db.rpc<ReviewResult>("review_payment_tx", {
      p_request_id: requestId,
      p_reviewer: caller.userId,
      p_approve: decision === "approve",
      p_note: note,
    });
    if (error || !data) {
      if (error?.hint === "conflict") return json({ error: "already_reviewed" }, 409);
      if (error?.code === "P0002") return json({ error: "not_found" }, 404);
      return json({ error: "server_error" }, 500);
    }
    if (!data.idempotent) {
      try {
        const to = await deps.users.emailOf(data.request.user_id);
        if (to) {
          await deps.mailer.send({
            to,
            subject: decision === "approve" ? "Premium activated / Premium activé" : "Payment request / Demande de paiement",
            text: decision === "approve"
              ? `Your payment ${data.request.reference_code} was approved. Premium until ${data.grant?.expires_at}.`
              : `Your payment ${data.request.reference_code} was not approved: ${note}`,
          });
        }
      } catch {
        deps.log("review-payment: status email failed"); // non-fatal; the app shows the status
      }
    }
    return json(data);
  };
}
