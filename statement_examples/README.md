# Statement fixtures

All data here is synthetic. Names, addresses, account/CIF/CKYCR numbers, IFSC/MICR/branch details, UPI references and payees use fake values while preserving the formats needed by the parsers.

- `SBI_SAVING_ACCOUNT/sample.txt` — layout-preserved savings statement text.
- `SBI_SAVING_ACCOUNT/sample.pdf` — generated from `sample.txt` with `node statement_examples/make_sample_pdf.mjs statement_examples/SBI_SAVING_ACCOUNT/sample.txt`. The password is the filename stem: `sample`.
- `HDFC_CREDIT_CARD/sample.txt` — synthetic credit-card statement text.

## Adding a new sample

1. Never commit a real PDF. Extract its text locally with `pdftotext -layout -upw <password> input.pdf output.txt`.
2. Replace names, addresses, email, phone, account/card/CIF/customer IDs, IFSC/MICR/branch details, UPI references, UTRs, and person payees/VPAs with fake values of the same format and length.
3. Keep amounts, dates, balances, and column layout so parser and balance-chain checks remain useful.
4. Name samples `sample.txt` / `sample.pdf`, never with an account or customer number.
5. Regenerate the PDF with `make_sample_pdf.mjs`, add parser coverage, and search the repository for every original value before committing.
