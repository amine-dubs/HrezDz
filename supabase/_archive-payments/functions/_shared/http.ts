export function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json" },
  });
}

export const forbidden = (msg = "forbidden") => json({ error: msg }, 403);
export const unauthorized = () => json({ error: "unauthorized" }, 401);
export const badRequest = (msg: string) => json({ error: msg }, 400);
export const methodNotAllowed = () => json({ error: "method not allowed" }, 405);

export async function readJson(req: Request): Promise<Record<string, unknown> | null> {
  try {
    const v = await req.json();
    return v && typeof v === "object" ? (v as Record<string, unknown>) : null;
  } catch {
    return null;
  }
}

/** Logger that never receives request bodies. Handlers log short, fixed messages only. */
export type Logger = (msg: string) => void;
export const defaultLogger: Logger = (msg) => console.log(msg);
