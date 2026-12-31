import { beforeEach, describe, expect, it, vi } from "vitest";

const getDocument = vi.fn();

vi.mock("pdfjs-dist", () => ({
  GlobalWorkerOptions: { workerSrc: "" },
  getDocument: (...args: unknown[]) => getDocument(...args),
}));
vi.mock("pdfjs-dist/build/pdf.worker.min.mjs?url", () => ({ default: "worker.js" }));

/** Like pdf.js: reading a buffer detaches it, so a second attempt must get a fresh copy. */
function fakePdfJs(data: ArrayBuffer, password: string | undefined): Promise<unknown> {
  if (data.byteLength === 0) {
    return Promise.reject(new TypeError("detached ArrayBuffer"));
  }
  structuredClone(data, { transfer: [data] });
  if (password !== "sample") {
    const err = new Error("No password given");
    err.name = "PasswordException";
    return Promise.reject(err);
  }
  return Promise.resolve({ numPages: 0, destroy: async () => undefined });
}

describe("extractPdfTextWithPasswordFallback", () => {
  beforeEach(() => {
    getDocument.mockReset();
    getDocument.mockImplementation(({ data, password }: { data: ArrayBuffer; password?: string }) => ({
      promise: fakePdfJs(data, password),
    }));
  });

  it("retries an encrypted PDF with the password on a fresh copy of the bytes", async () => {
    const { extractPdfTextWithPasswordFallback } = await import("./pdf_text");
    const bytes: ArrayBuffer = new TextEncoder().encode("%PDF-synthetic").buffer;

    await expect(extractPdfTextWithPasswordFallback(bytes, "sample")).resolves.toBe("");

    expect(getDocument).toHaveBeenCalledTimes(2);
    expect(getDocument.mock.calls[1][0].password).toBe("sample");
    expect(bytes.byteLength).toBeGreaterThan(0);
  });
});
