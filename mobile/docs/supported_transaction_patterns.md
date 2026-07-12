# Supported Transaction Patterns

Regex registry source: `IndianBankTransactionPatterns.kt`.  
Parser gate + scoring: `RegexTransactionParser.kt`.  
Device used for ADB checks: `moto g96 5G` (notification access on, Ftracker in foreground).

## ADB notification format (this device)

```shell
adb shell "cmd notification post -t \"TITLE\" tag \"BODY TEXT\""
```

- `-t` / `--title` sets the notification title (used as bank hint, e.g. `HDFCBK`).
- `tag` is a unique string so posts do not overwrite each other.
- Final quoted string is the notification body.
- Posts come from `com.android.shell`. The listener ignores only Ftracker’s own package, so shell posts are captured.
- Keep ~0.7–1.0s between posts. Bursting many shell notifications can drop later `onNotificationPosted` deliveries on this device.
- Leave the Transaction inbox screen open while posting, or reopen it afterward. Rows persist in Room across process restarts. Exact duplicate callbacks are ignored by fingerprint.

Example the device accepts:

```shell
adb shell "cmd notification post -t \"Amazon Wow\" sale \"Get Rs.500 off on shoes today\""
```

## Pre-match gate (all patterns)

Before any bank regex runs, the NFKC-normalized `title + body` must:

1. Contain an INR amount (`Rs.` / `Rs` / `INR` + number).
2. Contain a strong verb: `debited`, `credited`, `deducted`, `spent`, `paid`, `withdrawn`, `transferred`, `received`, `deposited`.
3. Not contain a promo signal: `offer`, `cashback offer`, `apply now`, `pre-approved`, `pre approved`, `sale`, `discount`.

Fail the gate → UI shows `Not parsed as a transaction`.

Without NFKC, alerts whose verbs are Unicode lookalikes (e.g. Mathematical Sans-Serif `𝗌𝗉𝖾𝗇𝗍`) fail step 2 even though they look like normal English on screen. `RegexTransactionParser` applies NFKC after joining title + body and collapsing whitespace.

## Pattern order

First match wins. Bank-specific rules sit above generics:

1. `hdfc-upi-debit`
2. `sbi-credit-card-spent`
3. `axis-upi-debit`
4. `sbi-upi-debit`
5. `icici-debit`
6. `generic-debit`
7. `generic-credit`

`sbi-credit-card-spent` must stay above `axis-upi-debit`. After NFKC, `spent … at MERCHANT` matches the Axis rule and would mis-label SBI Credit Card alerts as Axis.

## Shared capture fragments

| Fragment | Regex idea |
| --- | --- |
| amount | `(?<amount>[0-9,]+(?:\.[0-9]{1,2})?)` |
| balance | `(?<balance>[0-9,]+(?:\.[0-9]{1,2})?)` |
| instrument | `(?<instrument>[xX*•·\-\s]*[0-9]{3,6})` |
| reference | `(?<reference>[a-zA-Z0-9]{6,})` |
| merchant | `(?<merchant>[a-zA-Z0-9 ._&/@\-]+?)` |

Amounts are stored as paise (`Rs.450.00` → `45000`).

Instrument last digits are also recovered by a shared fallback in `RegexTransactionParser` when a pattern does not capture `instrument`: masks after `a/c|acct|account|card`, and bare digits after `ending with`.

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

## 2. `sbi-credit-card-spent`

**Bank:** `SBI` · **Type:** `DEBIT` · **Channel:** `UPI` · **Instrument:** `CREDIT_CARD`

**Matches:** amount + `spent on your SBI Credit Card ending with` last digits + merchant after `at` + date `on` + `Ref No.` reference. Lives above `axis-upi-debit` so `spent … at MERCHANT` is not mis-labeled as Axis.

Captures: `amount`, `instrument` (e.g. `4028`), `merchant`, `reference` (e.g. `619347360282`).

**ADB example (ASCII body — host shells often mangle lookalike Unicode):**

```shell
adb shell "cmd notification post -t \"SBICARD\" sbi_cc \"Rs.70.00 spent on your SBI Credit Card ending with 4028 at MANISHKUMARSOSUNILKU on 12-07-26 via UPI (Ref No. 619347360282).\""
```

**Expected parse:** `DEBIT ₹70.00 • UPI • MANISHKUMARSOSUNILKU • **4028 • Ref 619347360282`

**Lookalike note:** Real SBICARD SMS may use Mathematical Sans-Serif letters (`𝗌𝗉𝖾𝗇𝗍`, `𝗈𝗇`, `𝖢𝖺𝗋𝖽`, …). Unit test `parseSbiCreditCardSpentWithLookalikeUnicode` covers that path via NFKC. For ADB prefer the ASCII body above, or write the body to a device file first so the host shell does not corrupt code points:

```shell
adb shell 'cat > /data/local/tmp/sbi_cc_body.txt <<EOF
Rs.70.00 spent on your SBI Credit Card ending with 4028 at MANISHKUMARSOSUNILKU on 12-07-26 via UPI (Ref No. 619347360282).
EOF'
adb shell 'BODY=$(cat /data/local/tmp/sbi_cc_body.txt); cmd notification post -t "SBICARD" sbi_cc "$BODY"'
```

---

## 3. `axis-upi-debit`

**Bank:** `AXIS` · **Type:** `DEBIT` · **Channel:** `UPI`

**Matches:** amount + `spent|debited|paid` + merchant after `upi to|to|at`.

**ADB example:**

```shell
adb shell "cmd notification post -t \"AXISBK\" axis_upi \"INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400.\""
```

**Device result:** `DEBIT ₹120.00 • UPI • OLA-CABS • 0.91`

**Note:** `to` / `at` are substring matches (no word boundary). Texts with `at MERCHANT` from other banks often hit this rule before `icici-debit`. SBI Credit Card spent is intentionally ordered above Axis so those alerts are not claimed here.

---

## 4. `sbi-upi-debit`

**Bank:** `SBI` · **Type:** `DEBIT` · **Channel:** `UPI`

**Matches:** amount + `transferred|debited|paid` + `upi|ref` + merchant after `to|at`.

**ADB example:**

```shell
adb shell "cmd notification post -t \"SBIBNK\" sbi_upi \"Rs.500 transferred through UPI Ref 412345678901 to ZOMATO.\""
```

**Device result:** `DEBIT ₹500.00 • UPI • ZOMATO • 0.91`

---

## 5. `icici-debit`

**Bank:** `ICICI` · **Type:** `DEBIT` · **Channel:** pattern `UNKNOWN` (then keyword resolution may set `UPI` / `CARD` / etc.)

**Matches:** amount + `debited|spent|paid` + `from|on` + optional account/card mask + merchant after `at|to|for`.

**ADB example (intended shape):**

```shell
adb shell "cmd notification post -t \"ICICIBK\" icici_debit \"Rs.999.00 debited from A/c XX4321 at AMAZON.\""
```

**Device result on that text:** parsed as debit with merchant `AMAZON`, but **matched `axis-upi-debit` first** (`at AMAZON` + channel forced to `UPI`). Confidence showed `0.95`.

Use a fixture without bare `to`/`at` tokens if you need to exercise the ICICI rule itself; otherwise expect Axis to win.

---

## 6. `generic-debit`

**Bank:** detected from title/text when possible · **Type:** `DEBIT`

**Matches:** amount + debit-like verb + optional instrument + available balance (`avl|available|bal` + `Rs|INR` amount).

**ADB example:**

```shell
adb shell "cmd notification post -t \"BANK\" generic_debit \"INR 750.00 debited from A/c XX5555. Avl Bal INR 8,000.00\""
```

**Device result:** `DEBIT ₹750.00 • UNKNOWN • **5555 • 0.69`

---

## 7. `generic-credit`

**Bank:** detected from title/text when possible · **Type:** `CREDIT`

**Matches:** amount + `credited|received|deposited` + optional instrument + available balance.

**ADB example:**

```shell
adb shell "cmd notification post -t \"BANK\" generic_credit \"INR 2,000.50 credited to A/c XX9876. Available Bal INR 10,000.75\""
```

**Device result:** `CREDIT ₹2,000.50 • UNKNOWN • **9876 • 0.69`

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

---

## Unit tests

From `mobile/`:

```shell
./gradlew :app:testDebugUnitTest --tests 'com.ftracker.mobile.core.transactions.RegexTransactionParserTest'
```

Last run: **BUILD SUCCESSFUL** (HDFC, Axis, SBI UPI, SBI Credit Card spent ASCII + lookalike Unicode, generic credit, promo rejection).

## Device checklist result (2026-07-12)

| Case | Parsed? | Observed summary |
| --- | --- | --- |
| HDFC UPI debit | Yes | DEBIT ₹450 · UPI · \*\*1234 · 0.95 |
| SBI Credit Card spent | Yes (unit) | DEBIT ₹70 · UPI · MANISHKUMARSOSUNILKU · \*\*4028 · Ref 619347360282 |
| Axis UPI debit | Yes | DEBIT ₹120 · UPI · OLA-CABS · 0.91 |
| SBI UPI debit | Yes | DEBIT ₹500 · UPI · ZOMATO · 0.91 |
| ICICI-shaped debit with `at` | Yes (via Axis) | DEBIT · UPI · AMAZON |
| Generic debit + bal | Yes | DEBIT ₹750 · \*\*5555 · 0.69 |
| Generic credit + bal | Yes | CREDIT ₹2,000.50 · \*\*9876 · 0.69 |
| Pre-approved offer | No | Not parsed as a transaction |
| Amazon Wow sale | No | Not parsed as a transaction |

SBI Credit Card spent (including Mathematical Sans-Serif lookalike body) is covered by unit tests. Re-post the ASCII ADB example on device after installing a build that includes NFKC + `sbi-credit-card-spent` to refresh the hardware row.

Screenshot from a live pass: `docs/ftracker_parser_adb_test.png`.
