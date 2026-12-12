#!/usr/bin/env bash
# Posts every ADB notification fixture from supported_transaction_patterns.md.
# Requires: adb, USB/wireless debugging, notification access for Ftracker Dev
# (com.ftracker.mobile.debug). Prefer disallowing the daily Ftracker listener while testing:
#   adb shell cmd notification disallow_listener com.ftracker.mobile/com.ftracker.mobile.core.notifications.FtrackerNotificationListener
#   adb shell cmd notification allow_listener com.ftracker.mobile.debug/com.ftracker.mobile.core.notifications.FtrackerNotificationListener
# Keep the Ftracker Dev inbox open.
set -euo pipefail

DELAY_SEC="${DELAY_SEC:-0.8}"
FILTER="${1:-all}"

die() {
  printf 'error: %s\n' "$1" >&2
  exit 1
}

require_device() {
  local devices
  devices="$(adb devices | awk 'NR>1 && $2=="device" {print $1}')"
  [[ -n "$devices" ]] || die "no adb device in 'device' state (run: adb devices)"
}

post() {
  local id="$1" title="$2" tag="$3" body="$4"
  local escaped_body
  if [[ "$FILTER" != "all" && "$FILTER" != "$id" ]]; then
    return 0
  fi
  printf '→ %s\n' "$id"
  # One remote command string so spaces/parens survive /system/bin/sh
  # (adb shell ARGV joining drops local quotes; see supported_transaction_patterns.md)
  escaped_body="${body//\\/\\\\}"
  escaped_body="${escaped_body//\"/\\\"}"
  escaped_body="${escaped_body//\$/\\\$}"
  escaped_body="${escaped_body//\`/\\\`}"
  adb shell "cmd notification post -t \"${title}\" ${tag} \"${escaped_body}\""
  sleep "$DELAY_SEC"
}

usage() {
  cat <<'EOF'
Usage: post_test_notifications.sh [all|<pattern-id>]

Pattern ids:
  amazon-pay-wallet-payment-successful
  amazon-pay-wallet-was-paid-on
  hdfc-upi-debit
  sbi-credit-card-spent
  slice-credit-card-spent
  axis-credit-card-spent
  yes-upi-debit
  idfc-upi-debit
  bob-upi-debit
  pnb-upi-debit
  axis-upi-debit
  sbi-upi-debit
  icici-debit
  generic-paid-to
  generic-refund
  generic-cashback
  generic-debit
  generic-credit
  generic-money-in
  hdfc-credit-card-debit
  hdfc-rupay-cc-upi
  sbi-credit-card-ending
  icici-credit-card-used
  icici-credit-card-info
  kotak-upi-credit
  kotak-upi-debit
  generic-debit-no-balance
  slice-credit-card-repayment
  credit-card-payment-received
  generic-refund-of
  generic-received-in-account
  generic-account-credited-by
  sbi-imps-credit
  sbi-neft-credit
  generic-debit-towards
  hdfc-statement
  sbi-statement
  axis-statement
  icici-statement
  kotak-bill-statement
  billapp-smart-statement
  upi-bill-generated
  matcher-merge-vague
  matcher-merge-credit
  matcher-separate-last4
  matcher-credit-vs-debit-cc
  matcher-credit-vs-debit-dc
  promo-offer
  sale
  groww-statement
  slice-statement-ready
  failed-repayment
  jiotunes-zero

Env:
  DELAY_SEC  seconds between posts (default 0.8)

Examples:
  ./post_test_notifications.sh
  ./post_test_notifications.sh hdfc-credit-card-debit
  ./post_test_notifications.sh matcher-merge-vague
  DELAY_SEC=1 ./post_test_notifications.sh all
EOF
}

if [[ "${1:-}" == "-h" || "${1:-}" == "--help" ]]; then
  usage
  exit 0
fi

require_device

# Matched patterns (first match wins on device)
post "amazon-pay-wallet-payment-successful" "Amazon Pay" "amazon_pay_success" \
  "Your payment of ₹799.0 to SAMPLE CAFE PRIVATE LIMITED was successful."

post "amazon-pay-wallet-was-paid-on" "Amazon Pay" "amazon_pay_paid" \
  "Rs.350.00 was paid on BLUEMART from your Amazon Pay wallet on 12-12-26."

post "hdfc-upi-debit" "HDFCBK" "hdfc_upi" \
  "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET. Avl Bal: Rs. 23,450.00"

post "sbi-credit-card-spent" "SBICARD" "sbi_cc" \
  "Rs.70.00 spent on your SBI Credit Card ending with 6402 at SAMPLEMERCHANTSONAME on 12-07-26 via UPI (Ref No. 600000000103)."

# Slice CC (synthetic last4 1357) — must stay above axis-upi-debit
post "slice-credit-card-spent" "SLICE" "slice_cc" \
  "Rs. 124 spent on your credit card xx1357 at TESTMERCHANT on 16-Jul-26 (UPI Ref: 616982957103). Not you? Call 080-4832-9999 - slice"

post "axis-credit-card-spent" "AXISBK" "axis_cc" \
  "Rs.999.00 spent on your Axis Bank Credit Card XX1234 at AMAZON on 15-Jul-26. UPI Ref: 771122334455."

post "yes-upi-debit" "YESBNK" "yes_upi" \
  "Rs.500.00 debited from YES BANK Account XX5678 towards swiggy@ybl. UPI Ref 998877665544."

post "idfc-upi-debit" "IDFCFB" "idfc_upi" \
  "Rs.180.00 debited from IDFC FIRST Bank A/c XX4567 via UPI to SWIGGY. UPI Ref: ABC123456789."

post "bob-upi-debit" "BOBBNK" "bob_upi" \
  "Rs.100.00 debited from your Bank of Baroda A/c XX2222 for UPI/ZOMATO."

post "pnb-upi-debit" "PNBSMS" "pnb_upi" \
  "INR 300.00 has been debited from your PNB account XX3333 towards BIGBASKET."

post "axis-upi-debit" "AXISBK" "axis_upi" \
  "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400."

post "sbi-upi-debit" "SBIBNK" "sbi_upi" \
  "Rs.500 transferred through UPI Ref 412345678901 to ZOMATO."

# Docs note: bare "at" often matches axis-upi-debit first
post "icici-debit" "ICICIBK" "icici_debit" \
  "Rs.999.00 debited from A/c XX4321 at AMAZON."

post "generic-paid-to" "GPay" "gpay_paid" \
  "Paid ₹120 to OLA CABS using HDFC Bank"

post "generic-refund" "HDFCBK" "generic_refund" \
  "Rs.499.00 has been refunded to your credit card XX1234 from AMAZON on 18-Jul-26."

post "generic-cashback" "HDFCBK" "generic_cashback" \
  "Rs.50.00 cashback has been credited to your credit card XX1234 on 13-Aug-26."

post "generic-debit" "BANK" "generic_debit" \
  "INR 750.00 debited from A/c XX5555. Avl Bal INR 8,000.00"

post "generic-credit" "BANK" "generic_credit" \
  "INR 2,000.50 credited to A/c XX9876. Available Bal INR 10,000.75"

post "generic-money-in" "SBIBNK" "generic_money_in" \
  "INR 25,000.00 credited to A/c XX4321 from EMPLOYER PVT LTD on 01-Jul-26."

# === A) Real bank SMS (manual parse check) ===
post "hdfc-credit-card-debit" "HDFCBK" "hdfc_cc" \
  "Rs.2541.00 is debited from your HDFC Bank Credit Card ending 5521 towards Swiggy on 13 Mar, 2026 at 10:07:49."

post "hdfc-rupay-cc-upi" "HDFCBK" "hdfc_rupay" \
  "Rs.20.00 has been debited from your HDFC Bank RuPay Credit Card XX4719 to paytm.s000ek@pty on 01-03-26. Your UPI transaction reference number is 00000000000001."

post "sbi-credit-card-ending" "SBICARD" "sbi_cc_short" \
  "Rs.764.00 spent on your SBI Credit Card ending 3817 at AMAZONPAYINDIAPRIVATET on 01/03/26."

post "icici-credit-card-used" "ICICIBK" "icici_cc" \
  "Dear Customer, Your ICICI Bank Credit Card XX9264 has been used for a transaction of INR 1185.00 on Sep 18, 2023 at 01:46:33. Info: UPI-362xxxxx-2497-PAxxx-SH."

post "icici-credit-card-info" "ICICIBK" "icici_cc_info" \
  "Dear Customer, Your ICICI Bank Credit Card XX9264 has been used for a transaction of INR 1185.00 on Sep 18, 2023 at 01:46:33. Info: SWIGGY."

post "kotak-upi-credit" "KOTAKB" "kotak_upi_cr" \
  "Received Rs.2000.00 in your Kotak Bank AC X1836 from yesbnk5@ybl on 03-03-26. UPI Ref:600000000104."

post "kotak-upi-debit" "KOTAKB" "kotak_upi_dr" \
  "Rs.350.00 has been debited from your Kotak Bank AC X1836 to SWIGGY on 14-08-26. UPI Ref:600000000105."

post "generic-debit-no-balance" "BANK" "generic_debit_nb" \
  "INR 500 debited from A/c XX1234 towards MERCHANT."

post "slice-credit-card-repayment" "AD-SLCBNK-T" "slice_repay" \
  "Repayment of Rs.1,567 received for the slice credit card. The amount has been credited to your card account - slice"

post "credit-card-payment-received" "HDFCBK" "hdfc_pay" \
  "DEAR HDFCBANK CARDMEMBER, PAYMENT OF Rs. 5000.00 RECEIVED TOWARDS YOUR CREDIT CARD ENDING WITH 0518 ON 16-4-2025.YOUR AVAILABLE LIMIT IS RS. 420518"

post "generic-refund-of" "AD-SLCBNK-S" "slice_refund" \
  "Refund of Rs. 388.68 from Uber has been successfully processed to your credit card xxxx1357 - slice"

post "generic-received-in-account" "Bharat Interface for Money" "bhim_full" \
  "Received INR 15000.00 in your State Bank Of India account(XX7310) from SAMPLE PAYER (9000000005@axl). For further details, please check the transaction history on your BHIM app."

post "generic-account-credited-by" "AX-SBIUPI-S" "sbi_cr" \
  "Dear UPI User, your A/c XXXXXX7310-credited by Rs.3000.00 on 18-07-26 transfer from DEMO SENDER Ref No 600000000101 -SBI"

post "sbi-imps-credit" "JK-SBIPSG-T" "sbi_imps" \
  "Dear Customer, Your a/c no. XXXXXXXX7310 is credited by Rs.5465.92 on 28-07-26 by a/c linked to mobile 6XXXXXX111-GROWW INVE (IMPS Ref# 600000000102)-SBI"

post "sbi-neft-credit" "JD-SBIPSG-S" "sbi_neft" \
  "Dear Customer, INR 50,000.00 credited to your A/c No XX7310 on 01/08/2026 through NEFT with UTR IBKL260801000001 by SAMPLE EMPLOYER PVT LTD, INFO: BATCHID:0034 NEFT//-SBI"

post "generic-debit-towards" "Bharat Interface for Money" "bhim_si" \
  "Rs. 1.00 has been debited from your account towards JioHotstar. Please check SI history for further details."

# Statement → dues (open Accounts after posting)
post "hdfc-statement" "HDFCBK" "hdfc_stmt" \
  "Your statement for HDFC Bank Card ending XX1234 for Rs.45,000.00 is generated. Min amount due is Rs.4,500. Payment due date is 28 Mar 2026."

post "sbi-statement" "SBICARD" "sbi_stmt" \
  "Total Amount Due for your SBI Card XX6402 is Rs.12,345.00. Minimum Amount Due is Rs.1,234. Payment Due Date: 05/08/2026."

post "axis-statement" "AXISBK" "axis_stmt" \
  "Your Axis Bank Credit Card XX5678 statement is generated. Total Due: Rs.8,500.00. Min Due: Rs.850. Pay by 20 Aug 2026."

post "icici-statement" "ICICIBK" "icici_stmt" \
  "ICICI Bank Credit Card XX9264 Statement. Total Amount Due Rs.5,000.00. Min Amt Due Rs.500. Payment Due Date 15-Aug-2026."

# bill of / amount payable + MAD + comma due date (Kotak-style)
post "kotak-bill-statement" "KOTAKB" "kotak_bill_stmt" \
  "Your Kotak Credit Card XX7788 bill of INR 6,250.50 is generated. MAD Rs.625. Pay by 22 Aug, 2026."

# Bill-app smart statement (full month name due date). Posting it twice keeps one card_statements row.
post "billapp-smart-statement" "Bill app" "billapp_smart_stmt" \
  "New smart statement for your HDFC Bank XXXX-1234. Your November's statement is here. Bill amount: ₹12,345.67 Due date: December 20, 2026"

# UPI-app bill with no card digits: links only when SLICE has exactly one credit card (e.g. after slice-credit-card-spent)
post "upi-bill-generated" "UPI app" "upi_bill_generated" \
  "Credit Card bill from SLICE Credit Card of ₹1,234.56 is now generated. Due in 15 days 2026-12-16"

# === B) AccountMatcher manual scenarios (Accounts screen) ===
# expect: two HDFC ••••8888 accounts (Bank account + Credit card); a bank account never becomes a card
post "matcher-merge-vague" "HDFCBK" "matcher_merge_vague" \
  "INR 10.00 debited from A/c XX8888. Avl Bal INR 1,000.00"
post "matcher-merge-credit" "HDFCBK" "matcher_merge_cc" \
  "Rs.99.00 is debited from your HDFC Bank Credit Card ending 8888 towards TESTMERGE on 14 Jul, 2026 at 12:00:00."

# expect: second account HDFC ••••7777 (different last4 stays separate)
post "matcher-separate-last4" "HDFCBK" "matcher_sep_last4" \
  "Rs.50.00 is debited from your HDFC Bank Credit Card ending 7777 towards TESTSEP on 14 Jul, 2026 at 12:01:00."

# expect: two accounts for HDFC ••••9999 — CREDIT_CARD and DEBIT_CARD stay separate
post "matcher-credit-vs-debit-cc" "HDFCBK" "matcher_cvd_cc" \
  "Rs.30.00 is debited from your HDFC Bank Credit Card ending 9999 towards TESTCC on 14 Jul, 2026 at 12:02:00."
# generic-debit + "Debit Card" keyword → PaymentInstrumentType.DEBIT_CARD
post "matcher-credit-vs-debit-dc" "HDFCBK" "matcher_cvd_dc" \
  "INR 40.00 debited from Debit Card XX9999. Avl Bal INR 900.00"

# Gate rejects
post "promo-offer" "BANK" "promo_offer" \
  "Get a pre-approved credit card offer and spend Rs.5000 to earn vouchers."

post "sale" "Amazon Wow" "sale" \
  "Get Rs.500 off on shoes today"

post "groww-statement" "Groww" "groww_stmt" \
  "Report: Statement of Accounts of Funds"

post "slice-statement-ready" "slice" "slice_stmt_ready" \
  "Your slice credit card statement for August 2026 is ready"

post "failed-repayment" "AD-SLCBNK-S" "slice_repay_fail" \
  "Your repayment of Rs.1,000 has failed. Any amount deducted would be credited back in 5-7 days to your original source account. Please try again - slice"

post "jiotunes-zero" "JX-JIOSVC-S" "jio_zero" \
  "Jiotunes song has been changed as per the request received from you. Charges : Rs 0.0 To Deactivate, please Call or SMS STOP."

printf 'done (filter=%s, delay=%ss)\n' "$FILTER" "$DELAY_SEC"
