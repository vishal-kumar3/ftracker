# Privacy and fixtures

- Never commit real bank/UPI data, account or card numbers, names, phone numbers, UPI IDs, statements, screenshots, or screen recordings.
- Fixtures use the real format with fake values, e.g. `AXIS ••••1234`; PDFs use password `sample`.
- Mask identifiers in logs and tests.
- Before committing, check `git diff --cached` for any of the above.
