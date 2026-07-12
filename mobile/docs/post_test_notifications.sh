#!/usr/bin/env bash
# Posts every ADB notification fixture from supported_transaction_patterns.md.
# Requires: adb, USB/wireless debugging, notification access for Ftracker, inbox open.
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
  hdfc-upi-debit
  sbi-credit-card-spent
  axis-upi-debit
  sbi-upi-debit
  icici-debit
  generic-debit
  generic-credit
  promo-offer
  sale

Env:
  DELAY_SEC  seconds between posts (default 0.8)

Examples:
  ./post_test_notifications.sh
  ./post_test_notifications.sh hdfc-upi-debit
  DELAY_SEC=1 ./post_test_notifications.sh all
EOF
}

if [[ "${1:-}" == "-h" || "${1:-}" == "--help" ]]; then
  usage
  exit 0
fi

require_device

# Matched patterns (first match wins on device)
post "hdfc-upi-debit" "HDFCBK" "hdfc_upi" \
  "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET. Avl Bal: Rs. 23,450.00"

post "sbi-credit-card-spent" "SBICARD" "sbi_cc" \
  "Rs.70.00 spent on your SBI Credit Card ending with 4028 at MANISHKUMARSOSUNILKU on 12-07-26 via UPI (Ref No. 619347360282)."

post "axis-upi-debit" "AXISBK" "axis_upi" \
  "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400."

post "sbi-upi-debit" "SBIBNK" "sbi_upi" \
  "Rs.500 transferred through UPI Ref 412345678901 to ZOMATO."

# Docs note: bare "at" often matches axis-upi-debit first
post "icici-debit" "ICICIBK" "icici_debit" \
  "Rs.999.00 debited from A/c XX4321 at AMAZON."

post "generic-debit" "BANK" "generic_debit" \
  "INR 750.00 debited from A/c XX5555. Avl Bal INR 8,000.00"

post "generic-credit" "BANK" "generic_credit" \
  "INR 2,000.50 credited to A/c XX9876. Available Bal INR 10,000.75"

# Gate rejects
post "promo-offer" "BANK" "promo_offer" \
  "Get a pre-approved credit card offer and spend Rs.5000 to earn vouchers."

post "sale" "Amazon Wow" "sale" \
  "Get Rs.500 off on shoes today"

printf 'done (filter=%s, delay=%ss)\n' "$FILTER" "$DELAY_SEC"
