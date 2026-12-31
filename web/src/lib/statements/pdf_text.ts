import * as pdfjs from "pdfjs-dist";
import pdfWorkerSrc from "pdfjs-dist/build/pdf.worker.min.mjs?url";

pdfjs.GlobalWorkerOptions.workerSrc = pdfWorkerSrc;

type TextItem = {
  str?: string;
  transform?: number[];
};

/** SBI puts the first description glyph ~2.2pt below the date/amount baseline. */
export const LINE_Y_TOLERANCE = 3;

export function rebuildLines(items: TextItem[]): string {
  type Word = { text: string; x: number; y: number };
  const words: Word[] = [];
  for (const item of items) {
    const text: string = item.str?.trim() ?? "";
    if (text.length === 0 || item.transform === undefined) {
      continue;
    }
    words.push({
      text,
      x: item.transform[4] ?? 0,
      y: Math.round((item.transform[5] ?? 0) * 10) / 10,
    });
  }
  words.sort((a: Word, b: Word) => {
    if (Math.abs(a.y - b.y) > LINE_Y_TOLERANCE) {
      return b.y - a.y;
    }
    return a.x - b.x;
  });
  const lines: string[] = [];
  let currentY: number | null = null;
  let current: string[] = [];
  for (const word of words) {
    if (currentY === null || Math.abs(word.y - currentY) <= LINE_Y_TOLERANCE) {
      current.push(word.text);
      currentY = currentY === null ? word.y : currentY;
      continue;
    }
    lines.push(current.join(" "));
    current = [word.text];
    currentY = word.y;
  }
  if (current.length > 0) {
    lines.push(current.join(" "));
  }
  return lines.join("\n");
}

export async function extractPdfText(
  data: ArrayBuffer,
  password: string | undefined
): Promise<string> {
  const loadingTask = pdfjs.getDocument({
    data,
    password,
    useSystemFonts: true,
  });
  const doc = await loadingTask.promise;
  const parts: string[] = [];
  for (let pageNumber = 1; pageNumber <= doc.numPages; pageNumber++) {
    const page = await doc.getPage(pageNumber);
    const content = await page.getTextContent();
    parts.push(rebuildLines(content.items as TextItem[]));
  }
  await doc.destroy();
  return parts.join("\n");
}

export async function extractPdfTextWithPasswordFallback(
  data: ArrayBuffer,
  password: string | undefined
): Promise<string> {
  // pdf.js detaches the buffer it reads, so each attempt gets its own copy.
  try {
    return await extractPdfText(data.slice(0), undefined);
  } catch (firstError: unknown) {
    if (password === undefined || password.length === 0) {
      throw firstError;
    }
    return extractPdfText(data.slice(0), password);
  }
}

export function passwordFromFilename(fileName: string): string {
  return fileName.replace(/\.pdf$/i, "");
}
