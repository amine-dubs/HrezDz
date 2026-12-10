// Narrow interfaces so handlers can be tested with fakes and never see the service-role key.

export interface RpcError {
  message: string;
  code?: string;
  hint?: string;
}

export interface Db {
  rpc<T = unknown>(fn: string, args?: Record<string, unknown>): Promise<{ data: T | null; error: RpcError | null }>;
}

export interface ReceiptStore {
  signedUrl(path: string, expiresInSeconds: number): Promise<string>;
  listUserFiles(userId: string): Promise<string[]>;
  remove(paths: string[]): Promise<void>;
}

export interface Mailer {
  send(msg: {
    to: string;
    subject: string;
    text: string;
    attachments?: { filename: string; contentBase64: string }[];
  }): Promise<void>;
}

export interface Users {
  emailOf(userId: string): Promise<string | null>;
  delete(userId: string): Promise<void>;
}
