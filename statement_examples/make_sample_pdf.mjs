// Regenerates sample.pdf from sample.txt using only MuPDF's built-in Courier font.
// Usage: node statement_examples/make_sample_pdf.mjs statement_examples/SBI_SAVING_ACCOUNT/sample.txt
import { execFileSync } from "node:child_process";
import { mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { basename, dirname, join } from "node:path";
import { tmpdir } from "node:os";

const txtPath = process.argv[2];
if (!txtPath) {
  throw new Error("Usage: node make_sample_pdf.mjs path/to/sample.txt");
}
const stem = basename(txtPath, ".txt");
const outPdf = join(dirname(txtPath), `${stem}.pdf`);
const work = mkdtempSync(join(tmpdir(), "ftracker-pdf-"));
const escapePdfText = (value) => value.replace(/[\\()]/g, (character) => `\\${character}`);
const pages = readFileSync(txtPath, "utf8").split("\f").filter((page) => page.trim().length > 0);
const pageFiles = pages.map((pageText, pageIndex) => {
  const operations = ["%%MediaBox 0 0 595 842", "%%Font F1 Courier", "BT /F1 7 Tf"];
  pageText.split(/\r?\n/).forEach((line, rowIndex) => {
    if (line.length === 0) {
      return;
    }
    const y = 820 - rowIndex * 11;
    operations.push(`1 0 0 1 20 ${y} Tm (${escapePdfText(line)}) Tj`);
  });
  operations.push("ET");
  const pageFile = join(work, `page-${pageIndex + 1}.txt`);
  writeFileSync(pageFile, operations.join("\n"));
  return pageFile;
});
const plainPdf = join(work, "plain.pdf");
execFileSync("mutool", ["create", "-o", plainPdf, ...pageFiles]);
execFileSync("mutool", [
  "clean",
  "-E",
  "aes-256",
  "-U",
  stem,
  "-O",
  stem,
  plainPdf,
  outPdf,
]);
console.log(`wrote ${outPdf}`);
