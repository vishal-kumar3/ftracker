# Supported Transaction Patterns

Regex registry source: `IndianBankTransactionPatterns.kt`.  
Parser gate + scoring: `RegexTransactionParser.kt`.  
Device used for ADB checks: `moto g96 5G` (notification access on, Ftracker in foreground).

> E-mail footer stripping, labelled payer/payee names (`Sent by:`, `Info NEFT-…-NAME`), iMobile IMPS, account SMS, and Amazon Pay wallet alerts are supported (P-E4, P-N1, P-E2, P-E3). Remaining identity UI is tracked in [`parsing-identity-plan.md`](../../docs/features/parsing-identity-plan.md).

## ADB notification format (this device)

```shell
adb shell "cmd notification post -t \"TITLE\" tag \"BODY TEXT\""
```

- `-t` / `--title` sets the notification title (used as bank hint, e.g. `HDFCBK`).
- `tag` is a unique string so posts do not overwrite each other.
- Final quoted string is the notification body.
- Posts come from `com.android.shell`. The listener captures them only in a debuggable build (the **Ftracker Dev** debug app); a release build ignores `com.android.shell`, so adb test rows never reach a real ledger.
- Android keeps at most **50 active notifications per app**. After 50 `cmd notification post` calls with different tags, further shell posts are dropped silently and never reach Ftracker. Reuse a few tags (a post with an existing tag replaces it), or clear them: `for k in $(adb shell dumpsys notification --noredact | grep -o "key=0|com.android.shell|[^ ]*" | sed 's/^key=//' | sort -u); do adb shell "cmd notification snooze --for 31536000000 '$k'"; done`. A snoozed key stays snoozed: a later post with the same tag is swallowed too, so after this cleanup always post with new unique tags (for example `qa_$(date +%s%N)`).
- Keep ~0.7–1.0s between posts. Bursting many shell notifications can drop later `onNotificationPosted` deliveries on this device.
- Leave the Inbox screen open while posting, or reopen it afterward. Parsed posts appear on the card queue; unmatched posts land in compact view as **Unsupported**. Rows persist in Room across process restarts. Exact duplicate callbacks are ignored by fingerprint.

Example the device accepts:

```shell
adb shell "cmd notification post -t \"Amazon Wow\" sale \"Get Rs.500 off on shoes today\""
```

## Pre-match gate (all patterns)

Before any bank regex runs, the NFKC-normalized `title + body` must:

1. Usually contain a nonzero INR amount (`₹` / `Rs.` / `Rs` / `INR` + number) and a strong verb: `debited`, `credited`, `deducted`, `spent`, `paid`, `withdrawn`, `transferred`, `received`, `deposited`, `has been used`, `refunded`, `reversed`, `refund`, `reversal`, `repayment`, `bill payment`, `payment of`, `payment received`, `credited by`, `credited with`. Verbs are letter-bounded, so `Prepaid` / `unpaid` do not count as `paid`; a digit may touch a verb (`Rs.500debited`).
2. Narrow exception: a trusted bank sender plus an INR or common foreign-currency amount and a money word may remain a financial candidate even when the normal English gate does not recognize it. This keeps Hindi payment alerts and unsupported currencies visible as unparsed Inbox candidates; foreign amounts are not converted to paise or parsed as INR. OTPs and non-bank/chat alerts do not use this exception.
3. Promotional DLT `-P` headers are always noise. For other trusted bank senders, hard promo signals (`cashback offer`, `apply now`, `pre-approved`, `pre approved`, `voucher`, `payment reminder`, `bill payment is due`, `points worth`) veto only when there is no account mask and no completed-payment verb; a real spend can carry a cashback-offer footer. An EMI-conversion promo (`eligible for conversion to EMI`, including “Ignore if paid”) is noise before the gate. Order confirmation (`order #`, `order is confirmed`, `order confirmation`) is noise when there is no account mask and the sender is not a trusted bank. Soft promo words (`offer`, `sale`, `discount`) drop the alert only when there is no completed-payment verb (`debited`, `paid`, `spent`, …).
4. Not contain failed-payment wording: `has failed`.

Bare “statement” (Gmail brokerage, “statement is ready”, marketing “statement-making”) is not a finance signal. Credit-card bill SMS with total due + pay-by date still match via `parseStatement` before this gate.

Fail the gate → UI shows `Not parsed as a transaction`. Visible unmatched rows are reparsed on process start (`reparseUnmatchedAlerts`); noise is dismissed, newly supported formats become candidates.

Without NFKC, alerts whose verbs are Unicode lookalikes (e.g. Mathematical Sans-Serif `𝗌𝗉𝖾𝗇𝗍`) fail step 2 even though they look like normal English on screen. `RegexTransactionParser` applies NFKC after joining title + body and collapsing whitespace.

`FtrackerNotificationListener` prefers the longest of `EXTRA_BIG_TEXT`, joined `EXTRA_TEXT_LINES`, last MessagingStyle message, and `EXTRA_TEXT` so collapsed one-line previews (e.g. BHIM cut off at `from`) do not starve the parser.

A group summary (`FLAG_GROUP_SUMMARY`, e.g. Gmail's "3 new messages") with `EXTRA_TEXT_LINES` is handled apart:

- While any notification of the same group (one email) is showing on its own, the summary is skipped; that email is captured from its own notification.
- Otherwise each line is parsed as its own input (`NotificationBundle.split`) with an empty title and the source id `<summary key>#<epoch>#line<n>`: the epoch is the first post time seen for that summary since it was last removed (`BundleEpochs`, in memory), and `n` counts identical lines before it. A re-post of the growing bundle refreshes the same alerts; a later bundle with the same subject ("₹60 spent") is stored again. If the app process restarts while a bundle is showing, its lines are stored once more (visible in Inbox, never dropped).
- Lines that are not money (a work email subject) are dropped by the finance gate. Every line takes the summary's post time.

**Bank code.** A trusted sender wins: an SMS sender id as the title (`VA-HDFCBK-S`, `JD-SBIINB`, `ICICIBK`, `SBICARD`, `BOBBNK`, …), or any title from an SMS or email app (`slice`, `HDFC Bank InstaAlerts` in Gmail). It overrides a pattern's own bank; when the two disagree the bank confidence bonus is dropped, and when the pattern has no bank the sender earns the bonus. Otherwise the pattern's bank, then any other title (a chat name never overrides a pattern), the app package, and the body. Bank names match on word boundaries (`ICICIDIRECT` is not ICICI, `AXIS MUTUAL FUND` is not Axis, a contact called `Bob` is not Bank of Baroda, and a group insurer, fund house, or broker such as `HDFC Life`, `ICICI Prudential`, or `SBI Mutual Fund` is not the bank), and a bank named within three words after `to` / `towards` (but not `to your`) is the payee, not the source; a phone number or `-` is not a payee word, so `SMS BLOCK to 919000000000 Axis Bank` keeps Axis. The channel keywords (`upi`, `pos`, …) must be whole words, so `purpose` or `possible` is not POS. Zero-width characters (U+200B–U+200D, U+FEFF) are removed before matching, so `Rs. 11,‌000` reads as ₹11,000.

**Merchant.** The merchant may contain `*`, and a known payment-gateway prefix (`RAZ*`, `RSP*`, `RZP*`, `PYU*`, `PAYTM*`, … in `MerchantNames`) is removed: `RAZ*sample shop` is stored as `sample shop`. Case is kept as the alert prints it.

## Pattern order

First match wins. Bank-specific rules sit above generics:

1. `hdfc-upi-debit`
2. `hdfc-credit-card-debit`
2a. `icici-neft-credit-info`
2b. `axis-upi-p2m-debit`
3. `sbi-credit-card-spent`
4. `slice-credit-card-spent`
4a. `slice-paid-to`
4b. `slice-spent-at`
4c. `hdfc-card-spent-on`
4d. `upi-autopay-mandate-debit`
4e. `slice-gmail-spent`
5. `axis-credit-card-spent`
6. `yes-upi-debit`
7. `idfc-upi-debit`
8. `bob-upi-debit`
9. `pnb-upi-debit`
10. `axis-upi-debit`
11. `sbi-upi-debit`
12. `icici-credit-card-used`
13. `icici-debit`
14. `generic-paid-to`
15. `kotak-upi-credit`
16. `kotak-upi-debit`
17. `slice-credit-card-repayment`
17b. `card-issuer-repayment-received`
17c. `credit-card-online-payment-credited`
17d. `bill-app-card-payment-successful`
17e. `cc-billpay-debit`
17f. `generic-bill-payment`
18. `credit-card-payment-received`
19. `generic-refund-of`
20. `generic-refund`
21. `generic-cashback`
21a. `generic-cashback-of`
21b. `slice-savings-transfer`
22. `generic-received-in-account`
23. `sbi-imps-credit`
23a. `icici-imobile-imps-credit-email`
23b. `icici-imobile-imps-debit-email`
23c. `generic-account-credited-colon-rs`
23d. `generic-acct-debited-with-credit`
24. `generic-account-credited-by`
25. `generic-account-credited-with`
26. `generic-debit-towards`
27. `generic-debit-no-balance`
28. `generic-debit`
29. `generic-credit`
29b. `sbi-neft-credit-email`
29c. `received-from-deposited-in-bank`
30. `sbi-neft-credit`
31. `generic-money-in`

`sbi-credit-card-spent`, `slice-credit-card-spent`, and `axis-credit-card-spent` must stay above `axis-upi-debit`. They default to `CARD` and use `UPI` only when the text says UPI; after NFKC, `spent … at MERCHANT` otherwise matches the Axis UPI rule and would mis-label those credit-card alerts. The ICICI NEFT-info credit and Axis UPI/P2M debit patterns also precede generic fallbacks so their payee, balance, and reference fields are retained.

`generic-refund` / `generic-refund-of` / `generic-cashback` / `generic-cashback-of` must stay above `generic-credit` / `generic-money-in` so those CREDITS are not treated as ordinary money-in. `slice-savings-transfer` is a `TRANSFER` (out of spend).

`kotak-upi-credit` stays above `generic-received-in-account` (same verb-first shape, Kotak-specific). `kotak-upi-debit` stays above generic debits. `generic-debit-no-balance` stays above `generic-debit` and fails when `avl|available|bal` remains so those bodies keep the balance capture. `axis-upi-debit` / `icici-debit` use `\bto\b` so `towards MERCHANT` is not stolen as `to` + `wards`.

Merchant captures are bounded twice: lead-ins `to` / `at` / `for` / `from` / `by` are whole words (so `related queries` no longer reads as `at` + `ed queries`), and the parser cuts e-mail / SMS footer text from a merchant (`via`, `using`, `please`, `if you`, `not you`, `for any|related|more`, `report`, `powered by`, `to block`, `call <digits>`, `sms block`, `sender bank`, `ifsc`, `successful`). A merchant over 60 characters is dropped (shown as Unknown) rather than kept as boilerplate.

Occurred-at reads ISO `On yyyy-MM-dd:HH:mm:ss` (HDFC card SMS), e-mail table labels `Date: dd/MM/yyyy`, and 24-hour or `a.m./p.m.` times attached to `on DATE`. iMobile's `at 10:15 a.m. on DATE` order is supported; 12 a.m. maps to 00:xx, 12 p.m. to 12:xx, and invalid 12-hour values are treated as unknown time.

CC repayment / bill-payment CREDITS reduce card usage via `AccountMetrics` (`ΣDEBIT − ΣCREDIT`). Capture auto-approves those kinds (and refund/cashback; cashback and repayment only when an account is identified) and links repayment/bill-payment CREDITs to statements via `statement_payments` (see `transaction_parser.md`, Statement payments) — not merchant refunds.

A repayment CREDIT with no card digits goes to the issuer's only active credit card (`AccountMatcher.findSingleCreditCard`); with none or several it waits in Inbox. One payment often sends an issuer email, a bank SMS and a bill-app confirmation: once a repayment exists on that card for the same amount and IST day, later ones are kept as evidence only (alert dismissed, no second credit). A `CC BILLPAY` payment from a bank app or wallet is a `bill_payment` DEBIT (out of spend), not a card credit.

## Shared capture fragments

| Fragment | Regex idea |
| --- | --- |
| amount | `(?<amount>[0-9,]+(?:\.[0-9]{1,2})?)` |
| balance | `(?<balance>[0-9,]+(?:\.[0-9]{1,2})?)` |
| instrument | `(?<instrument>[xX*•·\-\s]*[0-9]{3,6})` |
| reference | `(?<reference>[a-zA-Z0-9]{6,})` |
| merchant | `(?<merchant>[a-zA-Z0-9 ._&/@\-]+?)` |

Amounts are stored as paise (`Rs.450.00` → `45000`).

Instrument last digits are also recovered by a shared fallback in `RegexTransactionParser` when a pattern does not capture `instrument`: masks after `a/c|acct|account|card` (optional `no.` / `:` / `#`), and bare digits after `ending` / `ending with`. A period after `account` is not a mask, so `account. ₹200` does not count as an instrument signal.

---

## 1. `hdfc-upi-debit`

**Bank:** `HDFC` · **Type:** `DEBIT` · **Channel:** `UPI`

**Matches:** `Rs|INR` amount + `debited|spent|paid` (+ optional `has been`) + account/card mask + optional `UPI/<ref>` + merchant after `-|to|at|for`.

**ADB example:**

```shell
adb shell "cmd notification post -t \"HDFCBK\" hdfc_upi \"Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET. Avl Bal: Rs. 23,450.00\""
```

**Device result:** `DEBIT ₹450.00 • UPI • APR for UPI/412839-BIGBASKET • **1234 • 0.95`  
Merchant capture is noisy on this fixture because `-` / `for` can bind early in `15-APR for ...` (same fixture as the unit test).

---

## 2. `hdfc-credit-card-debit`

**Bank:** `HDFC` · **Type:** `DEBIT` · **Channel:** resolved (`CARD` / `UPI` from keywords) · **Instrument:** `CREDIT_CARD`

**Matches:** amount + `is|has been debited from your HDFC Bank (RuPay) Credit Card` + last digits + merchant after `towards|to|at`.

**ADB example (real TechnoFino wording):**

```shell
adb shell "cmd notification post -t \"HDFCBK\" hdfc_cc \"Rs.2541.00 is debited from your HDFC Bank Credit Card ending 5521 towards Swiggy on 13 Mar, 2026 at 10:07:49.\""
```

**Expected parse:** `DEBIT ₹2,541.00 • CARD • Swiggy • **5521`

RuPay UPI variant (same pattern):

- Reference: read from "Your UPI transaction reference number is …", so a matching UPI-app alert with the same ref is flagged as a possible duplicate.

```shell
adb shell "cmd notification post -t \"HDFCBK\" hdfc_rupay \"Rs.20.00 has been debited from your HDFC Bank RuPay Credit Card XX4719 to paytm.s000ek@pty on 01-03-26. Your UPI transaction reference number is 00000000000001.\""
```

---

## 3. `sbi-credit-card-spent`

**Bank:** `SBI` · **Type:** `DEBIT` · **Channel:** `CARD` (unless the text explicitly says UPI) · **Instrument:** `CREDIT_CARD`

**Matches:** amount + `spent on your (Add-on) SBI Credit Card ending [with] / XX` last digits + merchant after `at` + optional date + optional `Ref No.` reference. Lives above `axis-upi-debit` so `spent … at MERCHANT` is not mis-labeled as Axis.

Captures: `amount`, `instrument` (e.g. `6402`), `merchant`, optional `reference` (e.g. `600000000103`).

**ADB example (ASCII body — host shells often mangle lookalike Unicode):**

```shell
adb shell "cmd notification post -t \"SBICARD\" sbi_cc \"Rs.70.00 spent on your SBI Credit Card ending with 6402 at SAMPLEMERCHANTSONAME on 12-07-26 via UPI (Ref No. 600000000103).\""
```

**Expected parse:** `DEBIT ₹70.00 • UPI • SAMPLEMERCHANTSONAME • **6402 • Ref 600000000103` (this fixture explicitly says UPI; otherwise channel is `CARD`)

Short real variant (no `with`, no Ref — TechnoFino):

```shell
adb shell "cmd notification post -t \"SBICARD\" sbi_cc_short \"Rs.764.00 spent on your SBI Credit Card ending 3817 at AMAZONPAYINDIAPRIVATET on 01/03/26.\""
```

**Lookalike note:** Real SBICARD SMS may use Mathematical Sans-Serif letters (`𝗌𝗉𝖾𝗇𝗍`, `𝗈𝗇`, `𝖢𝖺𝗋𝖽`, …). Unit test `parseSbiCreditCardSpentWithLookalikeUnicode` covers that path via NFKC. For ADB prefer the ASCII body above, or write the body to a device file first so the host shell does not corrupt code points:

```shell
adb shell 'cat > /data/local/tmp/sbi_cc_body.txt <<EOF
Rs.70.00 spent on your SBI Credit Card ending with 6402 at SAMPLEMERCHANTSONAME on 12-07-26 via UPI (Ref No. 600000000103).
EOF'
adb shell 'BODY=$(cat /data/local/tmp/sbi_cc_body.txt); cmd notification post -t "SBICARD" sbi_cc "$BODY"'
```

---

## 4. `slice-credit-card-spent`

**Bank:** `SLICE` · **Type:** `DEBIT` · **Channel:** `CARD` (unless the text explicitly says UPI) · **Instrument:** `CREDIT_CARD`

**Matches:** amount + `spent on your credit card` + last digits (`xx1357` / `ending with`) + merchant after `at` + optional `UPI Ref`. Lives above `axis-upi-debit` so Slice CC is not mis-labeled as Axis.

**ADB example (synthetic card ••••1357):**

```shell
adb shell "cmd notification post -t \"SLICE\" slice_cc \"Rs. 124 spent on your credit card xx1357 at TESTMERCHANT on 16-Jul-26 (UPI Ref: 616982957103). Not you? Call 080-4832-9999 - slice\""
```

**Expected parse:** `DEBIT ₹124.00 • UPI • TESTMERCHANT • **1357 • Ref 616982957103` (the fixture says `UPI Ref`; otherwise channel is `CARD`)

---

## 4a. `slice-paid-to`

**Bank:** `SLICE` · **Type:** `DEBIT` · **Channel:** `UPI` · **Instrument:** `CREDIT_CARD`

**Matches:** Slice app / e-mail bodies `payment of ₹N to PAYEE` or `₹N (was) paid to PAYEE`, where `slice` appears before or after. PAYEE may be a name or a VPA (`name@okaxis`, kept as is). Ends before `via` / `using` / `on` / `from` / `successful` / punctuation. Placed above `slice-gmail-spent` so a Gmail subject + body notification keeps the payee from the body.

**Expected parse (synthetic):** `slice ₹60 spent on your credit card Hi there, you made a UPI payment of ₹60 to SAMPLE CAFE using your slice credit card xx4321` → `DEBIT ₹60.00 • SLICE • card 4321 • SAMPLE CAFE`

---

## 4b. `slice-spent-at`

**Bank:** `SLICE` · **Type:** `DEBIT` · **Instrument:** `CREDIT_CARD`

**Matches:** `You've spent ₹N at MERCHANT on slice` (verb before amount).

---

## 4c. `hdfc-card-spent-on`

**Bank:** `HDFC` · **Type:** `DEBIT` · **Instrument:** `CREDIT_CARD`

**Matches:** HDFC card SMS `Spent Rs.N On HDFC Bank Card NNNN At MERCHANT On yyyy-MM-dd:HH:mm:ss`. Gateway prefixes (`PTM*`, `RAZ*`, …) are stripped from the merchant; the ISO timestamp is the occurred time.

**Expected parse (synthetic):** `Spent Rs.285 On HDFC Bank Card 1234 At PTM*SAMPLE STORE On 2026-12-08:23:12:59.Not You? …` → `DEBIT ₹285.00 • HDFC • card 1234 • SAMPLE STORE • 8 Dec 2026 23:12:59 IST`

---

## 4d. `upi-autopay-mandate-debit`

**Bank:** from sender/body · **Type:** `DEBIT` · **Channel:** `UPI` · **Instrument:** `ACCOUNT`

**Matches:** UPI AutoPay / mandate e-mails `INR N has been debited from your A/c no. XXNNNN … AutoPay | Mandate …`; payee is the first `to NAME` after the account (optional), cut before footer text.

---

## 4e. `slice-gmail-spent`

**Bank:** `SLICE` · **Type:** `DEBIT` · **Instrument:** `CREDIT_CARD`

**Matches:** the Slice email subject `slice ₹N spent on your credit card` (sender `slice` in the title, or `slice` at the start of a Gmail bundle line), with an optional `at MERCHANT`. No card digits, so the row has no account until approved. Above `axis-upi-debit` so it is never coded Axis.

**ADB example:**

```shell
adb shell "cmd notification post -t \"slice\" slice_gmail \"₹60 spent on your credit card\""
```

**Expected parse:** `DEBIT ₹60.00 • SLICE • credit card • no merchant`

---

## 4f. `amazon-pay-wallet-payment-successful`

**Bank:** `AMAZON` · **Type:** `DEBIT` · **Channel:** `WALLET` · **Instrument:** `WALLET`

**Matches:** Amazon Pay `Your payment of ₹N to MERCHANT was successful`, with an Amazon Pay/title or Amazon in-text signal. No card digits or account fallback are inferred.

**ADB example:**

```shell
adb shell "cmd notification post -t \"Amazon Pay\" amazon_pay_success \"Your payment of ₹799.0 to SAMPLE CAFE PRIVATE LIMITED was successful.\""
```

**Expected parse:** `DEBIT ₹799.00 • AMAZON • wallet • SAMPLE CAFE PRIVATE LIMITED`

---

## 4g. `amazon-pay-wallet-was-paid-on`

**Bank:** `AMAZON` · **Type:** `DEBIT` · **Channel:** `WALLET` · **Instrument:** `WALLET`

**Matches:** Amazon Pay `Rs.N was paid on SHOP`, including Gmail bundle lines that retain `Amazon Pay`, `Amazon.in`, or `Amazon.com`. No card digits or account fallback are inferred.

**ADB example:**

```shell
adb shell "cmd notification post -t \"Amazon Pay\" amazon_pay_paid \"Rs.350.00 was paid on BLUEMART from your Amazon Pay wallet on 12-12-26.\""
```

**Expected parse:** `DEBIT ₹350.00 • AMAZON • wallet • BLUEMART`

---

## 5. `axis-credit-card-spent`

**Bank:** `AXIS` · **Type:** `DEBIT` · **Channel:** `CARD` (unless the text explicitly says UPI) · **Instrument:** credit card

**Matches:** amount + `spent on your Axis Bank Credit Card` + mask + `at` merchant + optional UPI ref.

**ADB example:**

```shell
adb shell "cmd notification post -t \"AXISBK\" axis_cc \"Rs.999.00 spent on your Axis Bank Credit Card XX1234 at AMAZON on 15-Jul-26. UPI Ref: 771122334455.\""
```

**Expect:** `DEBIT ₹999.00 • AXIS • CREDIT_CARD • AMAZON • **1234`

---

## 6. `yes-upi-debit`

**Bank:** `YES` · **Type:** `DEBIT` · **Channel:** `UPI`

**Matches:** amount + debit verb + `YES BANK` + account/card mask + `towards|to|at` merchant.

**ADB example:**

```shell
adb shell "cmd notification post -t \"YESBNK\" yes_upi \"Rs.500.00 debited from YES BANK Account XX5678 towards swiggy@ybl. UPI Ref 998877665544.\""
```

**Expect:** `DEBIT ₹500.00 • YES • swiggy@ybl • **5678`

---

## 7. `idfc-upi-debit`

**Bank:** `IDFC` · **Type:** `DEBIT` · **Channel:** `UPI`

**Matches:** amount + debit verb + `IDFC` + account mask + `via UPI to|to|at` merchant.

**ADB example:**

```shell
adb shell "cmd notification post -t \"IDFCFB\" idfc_upi \"Rs.180.00 debited from IDFC FIRST Bank A/c XX4567 via UPI to SWIGGY. UPI Ref: ABC123456789.\""
```

**Expect:** `DEBIT ₹180.00 • IDFC • SWIGGY • **4567`

---

## 8. `bob-upi-debit`

**Bank:** `BOB` · **Type:** `DEBIT` · **Channel:** `UPI`

**Matches:** amount + debit verb + `Bank of Baroda|BOB` + account mask + `for UPI/|to|at` merchant.

**ADB example:**

```shell
adb shell "cmd notification post -t \"BOBBNK\" bob_upi \"Rs.100.00 debited from your Bank of Baroda A/c XX2222 for UPI/ZOMATO.\""
```

**Expect:** `DEBIT ₹100.00 • BOB • ZOMATO • **2222`

---

## 9. `pnb-upi-debit`

**Bank:** `PNB` · **Type:** `DEBIT` · **Channel:** `UPI`

**Matches:** amount + debit verb + `PNB` + account mask + `towards|to|at` merchant.

**ADB example:**

```shell
adb shell "cmd notification post -t \"PNBSMS\" pnb_upi \"INR 300.00 has been debited from your PNB account XX3333 towards BIGBASKET.\""
```

**Expect:** `DEBIT ₹300.00 • PNB • BIGBASKET • **3333`

---

## 10. `axis-upi-debit`

**Bank:** from the sender or body (none forced) · **Type:** `DEBIT` · **Channel:** `UPI` when the text says UPI, else from the text

**Matches:** the catch-all amount + `spent|debited|paid` + merchant after `upi to|to|at` (word-bounded `to` and `at`), ending at `RRN N` (kept as the reference), ` on`, or punctuation. The id is kept for docs and stored rows; it no longer means Axis.

**ADB example:**

```shell
adb shell "cmd notification post -t \"AXISBK\" axis_upi \"INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400.\""
```

**Device result:** `DEBIT ₹120.00 • UPI • OLA-CABS • 0.91`

**Note:** `to` / `at` are whole words, so `related` or `Date` no longer start a merchant. Texts with `at MERCHANT` from other banks still hit this rule before `icici-debit`, but now keep the sender's bank instead of Axis. SBI and Slice credit-card spent rules stay ordered above it.

---

## 11. `sbi-upi-debit`

**Bank:** `SBI` · **Type:** `DEBIT` · **Channel:** `UPI`

**Matches:** amount + `transferred|debited|paid` + `upi|ref` + merchant after `to|at`.

**ADB example:**

```shell
adb shell "cmd notification post -t \"SBIBNK\" sbi_upi \"Rs.500 transferred through UPI Ref 412345678901 to ZOMATO.\""
```

**Device result:** `DEBIT ₹500.00 • UPI • ZOMATO • 0.91`

---

## 12. `icici-credit-card-used`

**Bank:** `ICICI` · **Type:** `DEBIT` · **Channel:** `CARD` · **Instrument:** `CREDIT_CARD`

**Matches:** `ICICI Bank Credit Card XX… has been used for a transaction of INR|Rs amount`, including `on Sep 18, 2023` and an optional `Info:` payee. `Info:` values starting `UPI-` with x-masking (e.g. `UPI-362xxxxx-2497-PAxxx-SH`) are not a payee: merchant and reference stay null. Gate requires phrase `has been used`.

**ADB example:**

```shell
adb shell "cmd notification post -t \"ICICIBK\" icici_cc \"Dear Customer, Your ICICI Bank Credit Card XX9264 has been used for a transaction of INR 1185.00 on Sep 18, 2023 at 01:46:33. Info: UPI-362xxxxx-2497-PAxxx-SH.\""
```

**Expected parse:** `DEBIT ₹1,185.00 • CARD • **9264 • no merchant (masked Info) • 18 Sep 2023 01:46 IST`

---

## 13. `icici-debit`

**Bank:** `ICICI` · **Type:** `DEBIT` · **Channel:** pattern `UNKNOWN` (then keyword resolution may set `UPI` / `CARD` / etc.)

**Matches:** amount + `debited|spent|paid` + `from|on` + optional account/card mask + merchant after `at|to|for`.

**ADB example (intended shape):**

```shell
adb shell "cmd notification post -t \"ICICIBK\" icici_debit \"Rs.999.00 debited from A/c XX4321 at AMAZON.\""
```

**Device result on that text (before parser hygiene A + H3):** parsed as debit with merchant `AMAZON`, but **matched `axis-upi-debit` first** (`at AMAZON` + channel forced to `UPI`). It still matches that rule first, now with bank `ICICI` from the title and no forced channel.

Use a fixture without bare `to`/`at` tokens if you need to exercise the ICICI rule itself; otherwise expect Axis to win.

---

## 14. `generic-paid-to`

**Bank:** none (GPay / PhonePe / verb-first UPI) · **Type:** `DEBIT` · **Channel:** `UPI`

**Matches:** `paid` + `₹`/`Rs`/`INR` + amount + `to` + merchant, then `using`/`via`/`from`/`successfully` or end of text. Amount-first bank rules (`Rs.X debited…`) stay above this.

**ADB example:**

```shell
adb shell "cmd notification post -t \"GPay\" gpay_paid \"Paid ₹120 to OLA CABS using HDFC Bank\""
```

**Expected parse:** `DEBIT ₹120.00 • UPI • OLA CABS`

Device (moto g96 5G, 2026-08-14): Inbox card `−₹187.00` · `E2ERUPEE…` · 73% after a unique `Paid ₹… to … using HDFC Bank` post.

---

## 14. `kotak-upi-credit`

**Bank:** `KOTAK` · **Type:** `CREDIT` · **Channel:** `UPI` · **Instrument:** `ACCOUNT`

**Matches:** `Received Rs|INR amount in your Kotak Bank AC|A/c … from MERCHANT`.

**ADB example (real TechnoFino SMS paste):**

```shell
adb shell "cmd notification post -t \"KOTAKB\" kotak_upi_cr \"Received Rs.2000.00 in your Kotak Bank AC X1836 from yesbnk5@ybl on 03-03-26. UPI Ref:600000000104.\""
```

**Expected parse:** `CREDIT ₹2,000.00 • UPI • **2025`

---

## 16. `kotak-upi-debit`

**Bank:** `KOTAK` · **Type:** `DEBIT` · **Channel:** `UPI` · **Instrument:** `ACCOUNT`

**Matches:** amount + `debited|spent|paid` + `Kotak Bank` + `AC|A/c` mask + merchant after `towards|to|at`. No available-balance clause.

**ADB example:**

```shell
adb shell "cmd notification post -t \"KOTAKB\" kotak_upi_dr \"Rs.350.00 has been debited from your Kotak Bank AC X1836 to SWIGGY on 14-08-26. UPI Ref:600000000105.\""
```

**Expected parse:** `DEBIT ₹350.00 • UPI • SWIGGY • **2025`

---

## 15. `slice-credit-card-repayment`

**Bank:** `SLICE` · **Type:** `CREDIT` · **Instrument:** `CREDIT_CARD`

**Matches:** `Repayment of Rs|INR amount received for the slice credit card`.

**ADB example:**

```shell
adb shell "cmd notification post -t \"AD-SLCBNK-T\" slice_repay \"Repayment of Rs.1,567 received for the slice credit card. The amount has been credited to your card account - slice\""
```

**Expected parse:** `CREDIT ₹1,567.00 • SLICE • CREDIT_CARD` (usage drops by repaid amount after approve).

---

## 15b. `card-issuer-repayment-received`

**Bank:** sender / body · **Type:** `CREDIT` · **Instrument:** `CREDIT_CARD` · **Tag:** `repayment`

**Matches:** card-issuer email `received your repayment of ₹N for the <Issuer> credit card` (digits optional).

**ADB example:**

```shell
adb shell "cmd notification post -t \"HDFC Bank\" issuer_repay \"We've received your repayment of ₹2,345.00 for the HDFC Bank credit card.\""
```

**Expected parse:** `CREDIT ₹2,345.00 • HDFC • CREDIT_CARD`; with no digits, capture links it to the issuer's only active credit card.

---

## 15c. `credit-card-online-payment-credited`

**Bank:** sender · **Type:** `CREDIT` · **Instrument:** `CREDIT_CARD` · **Tag:** `repayment`

**Matches:** bank SMS `Online Payment of Rs.N vide Ref# R was credited to your card ending NNNN`.

**ADB example:**

```shell
adb shell "cmd notification post -t \"AX-HDFCBK-S\" card_online_pay \"Online Payment of Rs.4,500.00 vide Ref# AB12CD34EF56 was credited to your card ending 1234.\""
```

**Expected parse:** `CREDIT ₹4,500.00 • **1234 • ref AB12CD34EF56`.

---

## 15d. `bill-app-card-payment-successful`

**Bank:** body · **Type:** `CREDIT` · **Instrument:** `CREDIT_CARD` · **Tag:** `repayment`

**Matches:** bill-payment app `credit card payment was successful … Amount paid: ₹N … UTR: R`. Evidence of the same repayment as 15b/15c: when one already exists on the card for that amount and IST day, no second credit is created.

**ADB example:**

```shell
adb shell "cmd notification post -t \"Bill app\" bill_app_pay \"Your HDFC Bank credit card payment was successful. Card: XXXX 1234. Amount paid: ₹4,500.00. UTR: 612345678901\""
```

**Expected parse:** `CREDIT ₹4,500.00 • HDFC • **1234 • ref 612345678901`.

---

## 15e. `cc-billpay-debit`

**Bank:** title / package · **Type:** `DEBIT` · **Tag:** `bill_payment`

**Matches:** bank app / wallet `Your payment of Rs.N to <Issuer> CC BILLPAY was successful` (optional `Ref No`).

**ADB example:**

```shell
adb shell "cmd notification post -t \"Payment successful\" cc_billpay \"Your payment of Rs.3,000.00 to HDFC CC BILLPAY was successful. Ref No 612345678901\""
```

**Expected parse:** `DEBIT ₹3,000.00 • HDFC CC BILLPAY • ref 612345678901`, auto-approved, not spend.

---

## 16. `credit-card-payment-received`

**Bank:** detected (e.g. HDFC) · **Type:** `CREDIT` · **Instrument:** `CREDIT_CARD`

**Matches:** `PAYMENT OF Rs|INR amount RECEIVED TOWARDS YOUR CREDIT CARD … AVAILABLE LIMIT IS RS|INR balance`.

**ADB example:**

```shell
adb shell "cmd notification post -t \"HDFCBK\" hdfc_pay \"DEAR HDFCBANK CARDMEMBER, PAYMENT OF Rs. 5000.00 RECEIVED TOWARDS YOUR CREDIT CARD ENDING WITH 0518 ON 16-4-2025.YOUR AVAILABLE LIMIT IS RS. 420518\""
```

**Expected parse:** `CREDIT ₹5,000.00 • **0518` with `availableBalanceMinor` from available limit.

---

## 17. `generic-refund-of`

**Bank:** detected · **Type:** `CREDIT` · **Instrument:** `CREDIT_CARD` · **Tag:** `refund`

**Matches:** `Refund of Rs|INR amount from MERCHANT has been successfully processed … credit card mask`.

**ADB example:**

```shell
adb shell "cmd notification post -t \"AD-SLCBNK-S\" slice_refund \"Refund of Rs. 388.68 from Uber has been successfully processed to your credit card xxxx1357 - slice\""
```

**Expected parse:** `CREDIT ₹388.68 • Uber • **1357` with tag `refund`.

---

## 18. `generic-refund`

**Bank:** detected from title/text when possible · **Type:** `CREDIT` · **Tag:** `refund`

**Matches:** amount + `refunded|reversed|credited as refund` + optional instrument + optional merchant (`from|by|at|towards`).

**How it works:** `generic-refund` parses as `CREDIT`. Capture classifies it as `CaptureKind.REFUND`, sets `tagsJson` to `["refund"]` and `categoryId` to `refund`, and auto-approves (skip Inbox) unless it is a possible duplicate. `PeriodSpend` subtracts tagged refunds. Merchant refunds do not pay statements.

**ADB example:**

```shell
adb shell "cmd notification post -t \"HDFCBK\" generic_refund \"Rs.499.00 has been refunded to your credit card XX1234 from AMAZON on 18-Jul-26.\""
```

**Expect:** `CREDIT ₹499.00 • **1234 • AMAZON` with tag `refund` (auto-approved).

---

## 19. `generic-cashback`

**Bank:** detected from title/text when possible · **Type:** `CREDIT` · **Tag:** `cashback`

**Matches:** `Rs|INR amount cashback` or `Rs|INR amount as cashback`. The named amount group appears once (Java forbids duplicates across alternatives). Promo `cashback offer` still fails the finance gate.

**ADB example:**

```shell
adb shell "cmd notification post -t \"HDFCBK\" generic_cashback \"Rs.50.00 cashback has been credited to your credit card XX1234 on 13-Aug-26.\""
```

**Expect:** `CREDIT ₹50.00 • **1234` with tag `cashback`, category `cashback`, auto-approved.

---

## 19a. `generic-cashback-of`

**Bank:** detected from title/text when possible · **Type:** `CREDIT` · **Tag:** `cashback`

**Matches:** `cashback of Rs|INR amount`. Card digits are optional. Cashback with no identified account stays in Inbox.

**Synthetic example:** `Cashback of Rs.25.00 has been credited to your HDFC Bank Credit Card.`

**Expect:** `CREDIT ₹25.00 • HDFC` with tag `cashback`. Promo `cashback offer` still fails the finance gate.

---

## 19b. `slice-savings-transfer`

**Bank:** `SLICE` · **Type:** `TRANSFER` · **Instrument:** `ACCOUNT`

**Matches:** `You transferred Rs|INR amount from … to slice xxNNNN savings`.

**Synthetic example:** `You transferred Rs. 1,100.00 from Emergency fund to slice xx2468 savings successfully.`

**Expect:** `TRANSFER ₹1,100.00 • SLICE • **2468` (not spend).

---

## 20. `generic-received-in-account`

**Bank:** detected via aliases (`State Bank Of India` → `SBI`) · **Type:** `CREDIT` · **Channel:** `UPI` · **Instrument:** `ACCOUNT`

**Matches:** BHIM-style `Received INR|Rs amount in your … account(XX) from MERCHANT` (merchant optional when truncated).

**ADB examples:**

```shell
adb shell "cmd notification post -t \"Bharat Interface for Money\" bhim_full \"Received INR 15000.00 in your State Bank Of India account(XX7310) from SAMPLE PAYER (9000000005@axl). For further details, please check the transaction history on your BHIM app.\""

adb shell "cmd notification post -t \"Bharat Interface for Money\" bhim_trunc \"Received INR 3.00 in your State Bank Of India account(XX7310) from\""
```

**Expected parse:** `CREDIT ₹15,000.00 • SBI • **7310 • SAMPLE PAYER` (truncated still CREDIT with last4).

---

## 21. `generic-account-credited-by`

**Bank:** detected · **Type:** `CREDIT` · **Channel:** `UPI` · **Instrument:** `ACCOUNT`

**Matches:** `A/c mask-credited by Rs|INR amount … transfer from|from MERCHANT Ref No reference`.

**ADB example:**

```shell
adb shell "cmd notification post -t \"AX-SBIUPI-S\" sbi_cr \"Dear UPI User, your A/c XXXXXX7310-credited by Rs.3000.00 on 18-07-26 transfer from DEMO SENDER Ref No 600000000101 -SBI\""
```

**Expected parse:** `CREDIT ₹3,000.00 • SBI • **7310 • DEMO SENDER`.

---

## 22. `generic-account-credited-with`

**Bank:** detected · **Type:** `CREDIT` · **Instrument:** `ACCOUNT`

**Matches:** `account|A/c mask … credited with INR|Rs amount` (SBM-style).

---

## `generic-debit-no-balance`

**Bank:** detected from title/text when possible · **Type:** `DEBIT`

**Matches:** amount + debit-like verb + `a/c|acct|account|card` mask + optional `towards|to|at|for` merchant. No `avl|available|bal` clause (those stay on `generic-debit`). Requires the mask so “debited for mystery rail” stays unmatched.

**ADB example:**

```shell
adb shell "cmd notification post -t \"BANK\" generic_debit_nb \"INR 500 debited from A/c XX1234 towards MERCHANT.\""
```

**Expected parse:** `DEBIT ₹500.00 • **1234 • MERCHANT`

---

## 23. `generic-debit`

**Bank:** detected from title/text when possible · **Type:** `DEBIT`

**Matches:** amount + debit-like verb + optional instrument + available balance (`avl|available|bal` + `Rs|INR` amount).

**ADB example:**

```shell
adb shell "cmd notification post -t \"BANK\" generic_debit \"INR 750.00 debited from A/c XX5555. Avl Bal INR 8,000.00\""
```

**Device result:** `DEBIT ₹750.00 • UNKNOWN • **5555 • 0.69`

---

## 24. `generic-credit`

**Bank:** detected from title/text when possible · **Type:** `CREDIT`

**Matches:** amount + `credited|received|deposited` + optional instrument + available balance.

**ADB example:**

```shell
adb shell "cmd notification post -t \"BANK\" generic_credit \"INR 2,000.50 credited to A/c XX9876. Available Bal INR 10,000.75\""
```

**Device result:** `CREDIT ₹2,000.50 • UNKNOWN • **9876 • 0.69`

---

## 25. `generic-money-in`

**Bank:** detected from title/text when possible · **Type:** `CREDIT`

**Matches:** amount + `credited|received|deposited` + required instrument + optional `from|by` merchant — **no** available-balance requirement (salary / UPI credit alerts often omit bal).

**How it works:** Lives below `generic-credit` so balance-bearing credits keep the higher-confidence rule. Ordinary money-in is **not** tagged `refund`, so Home period spend ignores it (income ≠ spend reduction).

**ADB example:**

```shell
adb shell "cmd notification post -t \"SBIBNK\" generic_money_in \"INR 25,000.00 credited to A/c XX4321 from EMPLOYER PVT LTD on 01-Jul-26.\""
```

**Expect:** `CREDIT ₹25,000.00 • **4321 • EMPLOYER PVT LTD` (no `refund` tag).

`generic-money-in` also accepts `A/c No XX1234` (optional `no`) so NEFT-shaped credits still parse if `sbi-neft-credit` does not fire.

---

## 26. `sbi-imps-credit`

**Bank:** `SBI` · **Type:** `CREDIT` · **Channel:** `IMPS` · **Instrument:** `ACCOUNT`

**Matches:** `a/c no. mask is credited by Rs|INR amount …` then last `-MERCHANT (IMPS Ref# reference)` (greedy hyphen so `28-07-26` is not the merchant).

**ADB example:**

```shell
adb shell "cmd notification post -t \"JK-SBIPSG-T\" sbi_imps \"Dear Customer, Your a/c no. XXXXXXXX7310 is credited by Rs.5465.92 on 28-07-26 by a/c linked to mobile 6XXXXXX111-GROWW INVE (IMPS Ref# 600000000102)-SBI\""
```

**Expect:** `CREDIT ₹5,465.92 • IMPS • SBI • **7310 • GROWW INVE • Ref 600000000102`

---

## 23a. `icici-imobile-imps-credit-email`

**Bank:** `ICICI` · **Type:** `CREDIT` · **Channel:** `IMPS` · **Instrument:** `ACCOUNT`

**Matches:** iMobile email `IMPS transferred Rs.N to your a/c XXNNNN at HH:mm a.m. on DATE. Ref R`. The time-before-date form is parsed as an exact IST wall-clock time.

**Synthetic example:** `IMPS transferred Rs.2,000.00 to your a/c XX1234 at 10:15 a.m. on 12-12-2026. Ref 612345678901.`

**Expect:** `CREDIT ₹2,000.00 • IMPS • ICICI • **1234 • Ref 612345678901`

---

## 23b. `icici-imobile-imps-debit-email`

**Bank:** `ICICI` · **Type:** `DEBIT` · **Channel:** `IMPS` · **Instrument:** `ACCOUNT`

**Matches:** iMobile email `IMPS payment of Rs.N towards NAME on DATE at HH:mm p.m. from your account XXXXNNNN. The Transaction ID is R`.

**Synthetic example:** `Online IMPS payment of Rs.1,234.56 towards SAMPLE USER on Dec 12, 2026 at 04:44 p.m. from your Test Bank Savings Account XXXX2468. The Transaction ID is 600000002468.`

**Expect:** `DEBIT ₹1,234.56 • IMPS • ICICI • **2468 • SAMPLE USER • Ref 600000002468`

---

## 23c. `generic-account-credited-colon-rs`

**Bank:** trusted sender (for example `SBIINB`) · **Type:** `CREDIT` · **Channel:** resolved from text · **Instrument:** `ACCOUNT`

**Matches:** `A/c XXNNNN credited:Rs.N`, optional `from NAME`, optional balance as `Avl Bal: Rs.N` or `Available Balance is Rs.N`. Channel is inferred from UPI/IMPS/NEFT wording when present. ICICI salary/NEFT SMS often omit `from NAME` and put the rail in `Info …`.

**Synthetic example:** `A/c XX1234 credited:Rs.500.00 on 12-12-26 by UPI from BLUEMART. Avl Bal: Rs.4,000.00.`

**Expect:** `CREDIT ₹500.00 • UPI • **1234 • BLUEMART • balance ₹4,000.00`

**ICICI without from:** `ICICI Bank Account XX2468 credited:Rs. 1,234.00 on 12-Dec-26. Info INF*INFT*600000001357*SALARY. Available Balance is Rs. 2,000.00.` → `CREDIT ₹1,234.00 • ICICI • **2468 • balance ₹2,000.00`

---

## 23d. `generic-acct-debited-with-credit`

**Bank:** trusted sender · **Type:** `DEBIT` · **Channel:** `IMPS` · **Instrument:** `ACCOUNT`

**Matches:** `Acct XXNNNN debited with Rs.N`, optional date, then `& Acct XXNNN credited`, then `IMPS Ref: R` or `IMPS:R`. The first mask is parsed as the debited account; the second stays in the raw alert for later own-account matching.

**Synthetic example:** `Acct XX2468 debited with Rs.123.45 & Acct XX135 credited on 12-12-26. IMPS Ref: 600000000123.`

**Expect:** `DEBIT ₹123.45 • IMPS • **2468 • Ref 600000000123`

**ICICI colon ref:** `ICICI Bank Acct XX2468 debited with Rs 1,000.00 on 12-Dec-26 & Acct XX1357 credited.IMPS:600000001357.` → `DEBIT ₹1,000.00 • IMPS • ICICI • **2468 • Ref 600000001357`

---

## 29b. `sbi-neft-credit-email`

**Bank:** `SBI` · **Type:** `CREDIT` · **Channel:** `NEFT` · **Instrument:** `ACCOUNT`

**Matches:** SBI NEFT credit e-mail table `Credited to Your A/c: XXNNNN Amount: INR N UTR No.: REF Date: dd/MM/yyyy Sent by: NAME Sender Bank IFSC: …`. Counterparty = `Sent by`, reference = UTR, date from `Date:`.

**Expected parse (synthetic):** `… Credited to Your A/c: XX1234 Amount: INR 10,000.00 UTR No.: ABCDH00000000001 Date: 01/12/2026 Sent by: ACME PRIVATE LIMITED …` → `CREDIT ₹10,000.00 • SBI • a/c 1234 • ACME PRIVATE LIMITED • NEFT`

---

## 29c. `received-from-deposited-in-bank`

**Bank:** from body (e.g. `State Bank of India` → `SBI`) · **Type:** `CREDIT` · **Instrument:** `ACCOUNT`

**Matches:** Navi-style app alerts `Received ₹N from NAME Deposited in your <Bank> account.` No digits, so the row has no account until approved.

---

## 27. `sbi-neft-credit`

**Bank:** `SBI` · **Type:** `CREDIT` · **Channel:** `NEFT` · **Instrument:** `ACCOUNT`

**Matches:** `INR|Rs amount credited to your A/c No mask … NEFT … UTR reference by MERCHANT`.

**ADB example:**

```shell
adb shell "cmd notification post -t \"JD-SBIPSG-S\" sbi_neft \"Dear Customer, INR 50,000.00 credited to your A/c No XX7310 on 01/08/2026 through NEFT with UTR IBKL260801000001 by SAMPLE EMPLOYER PVT LTD, INFO: BATCHID:0034 NEFT//-SBI\""
```

**Expect:** `CREDIT ₹50,000.00 • NEFT • SBI • **7310 • SAMPLE EMPLOYER PVT LTD • Ref IBKL260801000001`

---

## 28. `generic-debit-towards`

**Bank:** detected when possible · **Type:** `DEBIT`

**Matches:** amount + `has been debited|deducted|paid from your account towards MERCHANT` (no available-balance required). BHIM standing-instruction alerts use this shape.

**ADB example:**

```shell
adb shell "cmd notification post -t \"Bharat Interface for Money\" bhim_si \"Rs. 1.00 has been debited from your account towards JioHotstar. Please check SI history for further details.\""
```

**Expect:** `DEBIT ₹1.00 • JioHotstar`

---

## Manual AccountMatcher ADB

Run via `./post_test_notifications.sh` (ids below). Open **Accounts** after posting.

| Id | Expect |
| --- | --- |
| `matcher-merge-vague` then `matcher-merge-credit` | One `HDFC ••••8888`; kind upgrades `BANK` → `CREDIT_CARD` |
| `matcher-separate-last4` | Separate `HDFC ••••7777` |
| `matcher-credit-vs-debit-cc` then `matcher-credit-vs-debit-dc` | Two accounts for last4 `9999`: `CREDIT_CARD` and `DEBIT_CARD` |

---

## Rejected (gate / promo)

### Pre-approved offer

```shell
adb shell "cmd notification post -t \"BANK\" promo_offer \"Get a pre-approved credit card offer and spend Rs.5000 to earn vouchers.\""
```

**Device result:** `Not parsed as a transaction` (promo signal `offer` / `pre-approved`).

### Sale / marketing (device format)

```shell
adb shell "cmd notification post -t \"Amazon Wow\" sale \"Get Rs.500 off on shoes today\""
```

**Device result:** `Not parsed as a transaction` (no strong transaction verb; title/body also lack a debit/credit shape).

### Brokerage / statement-ready / failed payment (device inbox)

These fail the gate (no amount+verb, zero amount, or `has failed`) or are classified noise. They are not Inbox candidates:

- Groww / Zerodha / eCAS Gmail “Statement of Accounts”
- Slice “credit card statement for August 2026 is ready” (no total/due; import the PDF instead)
- SBI Rewardz points snapshot (`points worth Rs.30`, even when the title names SBI) — stored as promo noise
- Payment reminder / `bill payment is due` — stored as promo noise
- Merchant order confirmation (`order #` / `order is confirmed`) with no account mask — stored as promo noise
- Card bill “eligible for conversion to EMI” (`Ignore if paid` does not keep it financial) — stored as promo noise
- Flipkart WhatsApp merchant refund (amount without `Rs`/`INR`)
- JioTunes `Charges : Rs 0.0`
- Slice `Your repayment of Rs.1,000 has failed`

---

## Unit tests

From `mobile/`:

```shell
./gradlew :app:testDebugUnitTest --tests 'com.ftracker.mobile.core.transactions.RegexTransactionParserTest'
```

Last run: **BUILD SUCCESSFUL** (includes `generic-refund`, `generic-money-in`, `MoneyInSignals`, period-spend refund netting).

## Regression corpus

`mobile/app/src/test/resources/parser-corpus/*.jsonl` holds synthetic notifications: one `tx` line per pattern id, plus statement, info, noise and known-gap lines. `ParserCorpusTest` replays every line through `RegexTransactionParser.parseResult`.

Each line is one JSON object:

- `id`, `pattern`, `kind` (`tx`, `statement`, `info`, `noise`, `known-gap`), `title`, `text`.
- `package` (default `com.android.messaging`) and `postedAt` (default `0`).
- `expect` (every key optional): for `tx`, `type`, `amountMinor`, `bank`, `digits` (length of `lastDigits`, `0` when none), `payee` (case-insensitive), `refKind` (`none`, `upi`, `imps`, `neft`, `utr`, `other`). For `statement`, `totalDueMinor`, `bank`, `digits`.
- `known-gap` lines also carry `gap`, the future slice that will parse them (P-E3, P-E4 or P-N1). They must parse to no transaction and no statement. When a slice lands, the test fails and the line moves to `tx`.

The test enforces:

- Every id in `IndianBankTransactionPatterns.all` has a `tx` line, and that line's first matching pattern is that id.
- `info` lines are financial candidates with no transaction or statement. `noise` lines are not financial candidates (at least 10).
- No parsed merchant name contains a date, URL, `ref`, `utr`, `www`, `avl` or `balance` word.
- Payee accuracy is at least 95% over the `tx` lines that pin a payee.

Corpus rules: pin only the correct value the parser returns. If the parser is wrong, omit that key (or make the line a known-gap). Never pin wrong behaviour. Use synthetic data only: fake merchants (`BLUEMART`, `SAMPLE CAFE`), masked accounts (`XX1234`), and made-up references. Do not copy a real notification or a line from the parser accuracy notes.

Parser quirks the corpus works around (not fixed in P-R1):

- `generic-debit-no-balance` can match a `… A/c XX… Avl Bal: Rs.N.` text, because the `.` after `Rs` passes its lookahead, so the balance is dropped. The `generic-debit` line uses a card with no digits.
- `axis-upi-debit` does not capture its `RRN`, so that line omits `refKind`.
- The corpus schema does not pin channel; credit-card `spent … at` patterns default to `CARD`, with explicit UPI wording selecting `UPI`.

Run: `cd mobile && ./gradlew :app:testDebugUnitTest --tests '*ParserCorpusTest*'`.

## Device checklist result (2026-07-12)

| Case | Parsed? | Observed summary |
| --- | --- | --- |
| HDFC UPI debit | Yes | DEBIT ₹450 · UPI · \*\*1234 · 0.95 |
| SBI Credit Card spent | Yes (unit) | DEBIT ₹70 · UPI · SAMPLEMERCHANTSONAME · \*\*6402 · Ref 600000000103 |
| Axis UPI debit | Yes | DEBIT ₹120 · UPI · OLA-CABS · 0.91 |
| SBI UPI debit | Yes | DEBIT ₹500 · UPI · ZOMATO · 0.91 |
| ICICI-shaped debit with `at` | Yes (via Axis) | DEBIT · UPI · AMAZON |
| Generic debit + bal | Yes | DEBIT ₹750 · \*\*5555 · 0.69 |
| Generic credit + bal | Yes | CREDIT ₹2,000.50 · \*\*9876 · 0.69 |
| Pre-approved offer | No | Not parsed as a transaction |
| Amazon Wow sale | No | Not parsed as a transaction |

## Device checklist result (2026-07-17) — M1 bank expansion

Posted via `post_test_notifications.sh` on `moto g96 5G`; Room rows confirmed (`hasParsedTransaction=1`):

| Case | Bank | Amount | Merchant | Digits |
| --- | --- | --- | --- | --- |
| `axis-credit-card-spent` | AXIS | ₹999.00 | AMAZON | 1234 |
| `yes-upi-debit` | YES | ₹500.00 | swiggy@ybl | 5678 |
| `idfc-upi-debit` | IDFC | ₹180.00 | SWIGGY | 4567 |
| `bob-upi-debit` | BOB | ₹100.00 | ZOMATO | 2222 |
| `pnb-upi-debit` | PNB | ₹300.00 | BIGBASKET | 3333 |

For already-supported IMPS, NEFT and UPI formats, generic patterns also retain a labeled `Ref#`, `Ref No` or `UTR` when present. Opposite legs on different known accounts can then match as described in `transaction_parser.md`.

## Statement alerts → `card_statements` (2026-07-17)

Parser now accepts HDFC “statement for Rs”, SBI/ICICI “Total Amount Due”, and Axis “Total Due / Pay by” (unit-tested). On-device Room dues confirmed for:

| Case | Bank | Total | Min | Due |
| --- | --- | --- | --- | --- |
| `hdfc-statement` | HDFC ••••1234 | ₹45,000 | ₹4,500 | 2026-03-28 |
| `axis-statement` | AXIS ••••5678 | ₹8,500 | ₹850 | 2026-08-20 |
| Total Amount Due (TESTBANK) | ••••8888 | ₹8,888 | ₹888 | 2026-08-05 |

SBI/ICICI statement bodies are covered by unit tests; use a unique `cmd notification post` tag each run — this device sometimes drops shell posts that reuse tags.

## Statement alerts — bill / amount payable (2026-07-18)

**How it works** in `RegexTransactionParser`:

1. `statementPatterns` (4th rule) matches `bill of` / `amount payable` / `outstanding …` + total + `pay by|due date`.
2. `minimumDuePattern` also accepts acronym **MAD** (Minimum Amount Due).
3. Due dates accept an optional comma (`22 Aug, 2026`) via `dueDateToken` + `d MMM, yyyy` parsers.
4. On match, capture writes a `card_statements` row (not a ledger txn) — same path as HDFC/SBI statement alerts.

**ADB:**

```shell
./post_test_notifications.sh kotak-bill-statement
```

Device Room confirm (`moto g96 5G`, 2026-07-18):

| Case | Bank | Total | Min (MAD) | Due |
| --- | --- | --- | --- | --- |
| `kotak-bill-statement` | KOTAK ••••7788 | ₹6,250.50 | ₹625 | 2026-08-22 |

## Statement alerts — bill app and UPI app (S1, 2026-12-01)

**How it works** in `RegexTransactionParser` and `RoomTransactionInboxRepository`:

1. Two shapes run first in `statementPatterns`: a bill app's "smart statement … Bill amount … Due date: Month d, yyyy" and a UPI app's "Credit Card bill from <Issuer> … is now generated. Due in N days yyyy-MM-dd".
2. Due dates accept full month names, `Month d, yyyy`, ordinals and ISO dates, case-insensitive, stored at IST start of day.
3. "is now generated" sets `statementDateEpochMs` to the IST post day; a printed "statement date …" wins.
4. "eligible for conversion to EMI" offers are not statements.
5. A bill with no digits goes to the issuer's single active credit card, else it is dropped. A bill already stored for that card with the same total and IST due day is not written again.

Unit tests (synthetic): `parseBillAppSmartStatement`, `parseUpiAppBillGeneratedWithoutDigits`, `parseStatementDueDateFormats`, `ignoreEmiConversionOfferAsStatement`, `parseGeneratedStatementTakesPostDayAsStatementDate`, `parsePrintedStatementDateWinsOverPostDay`; Room: `captureDigitlessStatementLinksIssuersOnlyCard`, `captureDigitlessStatementDroppedWhenIssuerCardIsAmbiguous`, `captureRepostedStatementKeepsOneRow`.

**ADB:**

```shell
./post_test_notifications.sh billapp-smart-statement
./post_test_notifications.sh upi-bill-generated   # needs exactly one SLICE credit card
```

| Case | Bank | Total | Due | Statement date |
| --- | --- | --- | --- | --- |
| `billapp-smart-statement` | HDFC ••••1234 | ₹12,345.67 | 2026-12-20 | — |
| `upi-bill-generated` | SLICE (single card) | ₹1,234.56 | 2026-12-16 | post day (IST) |

Not yet run on a device (no AVD on the build machine); S9 covers the on-device pass.

## Device checklist result (2026-07-18) — refunds / money-in (G7/G8)

Posted via `post_test_notifications.sh` on `moto g96 5G`; Room rows confirmed:

| Case | Type | Amount | Merchant | Digits | `tagsJson` |
| --- | --- | --- | --- | --- | --- |
| `generic-refund` | CREDIT | ₹499.00 | AMAZON | 1234 | `["refund"]` |
| `generic-money-in` | CREDIT | ₹25,000.00 | EMPLOYER PVT LTD | 4321 | (null — not a refund) |

Flow: notification → `RegexTransactionParser` → `MoneyInSignals.classify` → tag/category/auto-approve → `PeriodSpend` nets refund and cashback credits.

SBI Credit Card spent (including Mathematical Sans-Serif lookalike body) is covered by unit tests. Re-post the ASCII ADB example on device after installing a build that includes NFKC + `sbi-credit-card-spent` to refresh the hardware row.

Screenshot from a live pass: `docs/ftracker_parser_adb_test.png`.

## Device checklist result (2026-07-21) — BHIM / Slice / SBI credits (M1 close)

Posted via `post_test_notifications.sh` on `moto g96 5G` with `com.ftracker.mobile.debug`; Room confirmed `hasParsedTransaction=1` (not Unsupported). Corpus also locked in `RegexTransactionParserTest.parseTmpShouldBeSupportedCreditCorpus`.

| Case | Pattern id | Type | Amount | Digits / note |
| --- | --- | --- | --- | --- |
| BHIM truncated receive | `generic-received-in-account` | CREDIT | ₹3.00 | **7310 |
| BHIM full receive | `generic-received-in-account` | CREDIT | ₹15,000.00 | **7310 · SAMPLE PAYER |
| Slice refund of | `generic-refund-of` | CREDIT | ₹388.68 | **1357 · Uber · `["refund"]` |
| Slice repayment | `slice-credit-card-repayment` | CREDIT | ₹1,567.00 | SLICE · usage drops via AccountMetrics |
| SBI A/c credited by | `generic-account-credited-by` | CREDIT | ₹3,000.00 | **7310 · DEMO SENDER |
