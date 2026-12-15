#!/usr/bin/env bash
# Inbox review card + detected-card last-digits ADB e2e.
# Requires: adb device, Ftracker Dev installed, notification access for
# com.ftracker.mobile.debug, python3. Prefer an empty inbox so the posted
# SBI/HDFC cards are the ones on screen.
#
#   adb shell cmd notification allow_listener \
#     com.ftracker.mobile.debug/com.ftracker.mobile.core.notifications.FtrackerNotificationListener
#   ./gradlew :app:installDebug
#   ./inbox_review_e2e.sh
set -euo pipefail

PKG="com.ftracker.mobile.debug"
ACTIVITY="com.ftracker.mobile.MainActivity"
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
DUMP="${SCRIPT_DIR}/.inbox-review-ui.xml"
trap 'rm -f "$DUMP"' EXIT

die() {
  printf 'error: %s\n' "$1" >&2
  exit 1
}

require_device() {
  local devices
  devices="$(adb devices | awk 'NR>1 && $2=="device" {print $1}')"
  [[ -n "$devices" ]] || die "no adb device in 'device' state (run: adb devices)"
}

dump_ui() {
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null
  adb pull /sdcard/window_dump.xml "$DUMP" >/dev/null
}

node_attr() {
  local id="$1"
  local attr="$2"
  python3 - "$DUMP" "$PKG" "$id" "$attr" <<'PY'
import sys, xml.etree.ElementTree as ET
path, pkg, rid, attr = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4]
wanted = f"{pkg}:id/{rid}"
root = ET.parse(path).getroot()
for node in root.iter():
    if node.attrib.get("resource-id") == wanted:
        print(node.attrib.get(attr, ""))
        sys.exit(0)
sys.exit(1)
PY
}

has_id() {
  node_attr "$1" "resource-id" >/dev/null 2>&1
}

has_text() {
  local needle="$1"
  python3 - "$DUMP" "$needle" <<'PY'
import sys, xml.etree.ElementTree as ET
path, needle = sys.argv[1], sys.argv[2]
root = ET.parse(path).getroot()
for node in root.iter():
    if needle in node.attrib.get("text", ""):
        sys.exit(0)
    if needle in node.attrib.get("content-desc", ""):
        sys.exit(0)
sys.exit(1)
PY
}

require_id() {
  dump_ui
  has_id "$1" || die "missing view id $1"
}

require_text() {
  dump_ui
  has_text "$1" || die "missing text/desc '$1'"
}

tap_id() {
  local bounds
  local attempt
  for attempt in 1 2 3; do
    dump_ui
    if bounds="$(node_attr "$1" "bounds" 2>/dev/null)"; then
      python3 - "$bounds" <<'PY'
import sys, re, subprocess
m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", sys.argv[1].strip())
if not m:
    sys.exit(1)
l, t, r, b = map(int, m.groups())
x, y = (l + r) // 2, (t + b) // 2
subprocess.check_call(["adb", "shell", "input", "tap", str(x), str(y)])
PY
      return 0
    fi
    sleep 0.4
  done
  return 1
}

swipe_review_lower() {
  dump_ui
  local bounds
  bounds="$(node_attr reviewSwipeArea bounds)" || die "reviewSwipeArea missing for swipe"
  python3 - "$bounds" <<'PY'
import sys, re, subprocess
m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", sys.argv[1].strip())
if not m:
    sys.exit(1)
l, t, r, b = map(int, m.groups())
width = r - l
height = b - t
if width < 80 or height < 40:
    sys.exit(1)
x1 = l + width // 5
x2 = r - width // 10
y = t + int(height * 0.8)
subprocess.check_call(["adb", "shell", "input", "swipe", str(x1), str(y), str(x2), str(y), "250"])
PY
}

save_limit_if_asked() {
  # New credit cards need a limit before their first approve (Add a limit to approve).
  dump_ui
  if has_id creditLimitInput; then
    adb shell input text 100000 >/dev/null
    tap_android_id button1 || die "could not tap Save and approve"
    sleep 1
  fi
}

tap_android_id() {
  dump_ui
  python3 - "$DUMP" "android:id/$1" <<'PY'
import sys, re, xml.etree.ElementTree as ET, subprocess
for node in ET.parse(sys.argv[1]).getroot().iter():
    if node.attrib.get("resource-id") == sys.argv[2]:
        l, t, r, b = map(int, re.findall(r"\d+", node.attrib["bounds"]))
        subprocess.check_call(["adb", "shell", "input", "tap", str((l + r) // 2), str((t + b) // 2)])
        sys.exit(0)
sys.exit(1)
PY
}

tap_text() {
  dump_ui
  python3 - "$DUMP" "$1" <<'PY'
import sys, re, xml.etree.ElementTree as ET, subprocess
path, needle = sys.argv[1], sys.argv[2]
root = ET.parse(path).getroot()
for node in root.iter():
    cls = node.attrib.get("class", "")
    if cls.endswith("EditText"):
        continue
    text = node.attrib.get("text", "")
    desc = node.attrib.get("content-desc", "")
    if needle != text and needle != desc:
        continue
    m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds", ""))
    if not m:
        continue
    l, t, r, b = map(int, m.groups())
    x, y = (l + r) // 2, (t + b) // 2
    subprocess.check_call(["adb", "shell", "input", "tap", str(x), str(y)])
    sys.exit(0)
sys.exit(1)
PY
}

is_visible() {
  python3 - "$DUMP" "$PKG" "$1" <<'PY'
import sys, re, xml.etree.ElementTree as ET
path, pkg, rid = sys.argv[1], sys.argv[2], sys.argv[3]
wanted = f"{pkg}:id/{rid}"
root = ET.parse(path).getroot()
for node in root.iter():
    if node.attrib.get("resource-id") != wanted:
        continue
    if node.attrib.get("displayed") == "false":
        sys.exit(1)
    m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds", ""))
    if not m:
        sys.exit(1)
    l, t, r, b = map(int, m.groups())
    if r <= l or b <= t:
        sys.exit(1)
    sys.exit(0)
sys.exit(1)
PY
}

require_device
command -v python3 >/dev/null || die "python3 is required to parse uiautomator dumps"

adb shell am force-stop "$PKG" >/dev/null
adb shell am start --user 0 -n "${PKG}/${ACTIVITY}" >/dev/null
sleep 2
dump_ui
if has_text "Allow notification access?"; then
  tap_text "Continue" || tap_text "Not now" || true
  sleep 1
fi
tap_id notificationsFragment || tap_text "Inbox" || die "could not open Inbox tab"
sleep 1
dump_ui
if has_text "Clear inbox" && has_text "Export CSV"; then
  adb shell input keyevent KEYCODE_BACK >/dev/null || true
  sleep 0.3
fi

printf 'posting unique SBI + HDFC credit-card fixtures\n'
UNIQ="$(date +%s)"
SBI_RS="$((UNIQ % 50 + 21))"
HDFC_RS="$((UNIQ % 3000 + 1100))"
REFUND_RS="$((UNIQ % 200 + 300))"
REPAY_RS="$((UNIQ % 2000 + 1600))"
CASHBACK_RS="$((UNIQ % 40 + 11))"
PENDING_RS="$((UNIQ % 30 + 81))"
HDFC_COMMA="$(printf '%s' "$HDFC_RS" | sed 's/\([0-9]\)\([0-9]\{3\}\)$/\1,\2/')"
REPAY_COMMA="$(printf '%s' "$REPAY_RS" | sed 's/\([0-9]\)\([0-9]\{3\}\)$/\1,\2/')"
post_alert() {
  local title="$1" tag="$2" body="$3"
  local escaped_body
  escaped_body="${body//\\/\\\\}"
  escaped_body="${escaped_body//\"/\\\"}"
  adb shell "cmd notification post -t \"${title}\" ${tag} \"${escaped_body}\""
  sleep 1
}
post_alert "HDFCBK" "e2e_refund_${UNIQ}" \
  "Rs.${REFUND_RS}.00 has been refunded to your credit card XX1234 from AMAZON on 18-Jul-26. Ref ${UNIQ}r."
post_alert "AD-SLCBNK-T" "e2e_repay_${UNIQ}" \
  "Repayment of Rs.${REPAY_COMMA} received for the slice credit card. The amount has been credited to your card account - slice ${UNIQ}"
post_alert "HDFCBK" "e2e_cashback_${UNIQ}" \
  "Rs.${CASHBACK_RS}.00 cashback has been credited to your credit card XX${UNIQ: -4} on 13-Aug-26."
post_alert "SBICARD" "e2e_sbi_${UNIQ}" \
  "Rs.${SBI_RS}.00 spent on your SBI Credit Card ending with 6402 at SAMPLEMERCHANTSONAME on 12-07-26 via UPI (Ref No. ${UNIQ}1)."
HDFC_SEC="$(printf '%02d' "$((UNIQ % 50 + 10))")"
post_alert "HDFCBK" "e2e_hdfc_${UNIQ}" \
  "Rs.${HDFC_RS}.00 is debited from your HDFC Bank Credit Card ending 5521 towards Swiggy on 13 Mar, 2026 at 10:07:${HDFC_SEC}."
sleep 2
dump_ui
has_id triageAmount || die "review card triageAmount missing (enable notification access and prefer an empty inbox)"
AMOUNT="$(node_attr triageAmount content-desc || true)"
printf 'inbox amount: %s\n' "$AMOUNT"
if printf '%s' "$AMOUNT" | grep -Eq "Credit ₹${REFUND_RS}"; then
  die "refund with an identified card must skip Inbox, got amount '$AMOUNT'"
fi
if ! printf '%s' "$AMOUNT" | grep -Eq "Debit ₹(${SBI_RS}|${HDFC_COMMA}|${HDFC_RS})"; then
  die "expected merchant spend on review card, got amount '$AMOUNT'"
fi
printf 'refund and merchant-spend Inbox rules ok\n'

for id in triageAmount triageAccount triageTime triageMerchant remainingCountText triageAlertToggle categoryKeyPager discardButton approveButton; do
  has_id "$id" || die "missing review card id $id"
done
printf 'hero + actions ids ok\n'

if is_visible triageAlertExpanded; then
  die "triageAlertExpanded should be collapsed by default"
fi
tap_id triageAlertToggle || die "could not expand the original alert"
sleep 0.5
dump_ui
is_visible triageAlertExpanded || die "triageAlertExpanded should show after toggle"
has_text "Sample" || has_text "SBICARD" || has_text "HDFCBK" || die "raw alert body missing"
tap_id triageAlertToggle || die "could not collapse the original alert"
sleep 0.5
dump_ui
if is_visible triageAlertExpanded; then
  die "triageAlertExpanded should hide after toggle"
fi
printf 'raw alert toggle ok\n'

for label in Dining Groceries Transport Shopping Bills More; do
  has_text "$label" || die "category chip '$label' not in dump (chips should list budgetable catalog)"
done
if has_text "Refund" && has_text "Cashback" && has_text "Repayment"; then
  die "money-in chips should stay off a grocery spend card"
fi
printf 'category chips ok\n'

tap_id inbox_add_category_chip || die "could not tap Add category"
sleep 0.8
require_id categoryNameInput
require_id categoryMatchList
printf 'category search dialog ok\n'
adb shell input text "Dining"
sleep 0.5
tap_text "Dining" || die "could not select Dining from matches"
sleep 1
dump_ui
has_text "Dining" || die "Dining chip missing after select"
printf 'select existing category ok\n'

tap_id inbox_add_category_chip || die "could not tap Add category for create"
sleep 0.8
require_id categoryNameInput
UNIQUE="E2ECat$(date +%s)"
adb shell input text "$UNIQUE"
sleep 0.4
dump_ui
has_text "Create" || has_text "$UNIQUE" || die "create hint or unique label missing"
tap_id categoryPickCreateMatch || die "could not tap Create"
sleep 0.8
dump_ui
has_text "$UNIQUE" || die "created category chip '$UNIQUE' missing"
printf 'create new category ok\n'

tap_text "Filters" || die "could not open filter row"
sleep 0.5
dump_ui
has_text "Supported" || die "quick filter Supported missing"
has_text "Today" || die "quick filter Today missing"
has_text "This month" || die "quick filter This month missing"
has_text "More" || die "quick filter More missing"
if has_text "Unknown account"; then
  die "quick row should not list Unknown account"
fi
if has_text "Last 7 days"; then
  die "quick row should not list Last 7 days"
fi
tap_id inbox_filter_more_chip || die "could not open More filters"
sleep 0.8
require_id filterParseChipGroup
require_id filterDateChipGroup
require_id filterAccountChipGroup
printf 'filter sheet ok\n'
tap_id filterCloseButton || tap_text "Close" || true
sleep 0.4

BEFORE_REMAINING="$(node_attr remainingCountText text || true)"
swipe_review_lower
sleep 1
save_limit_if_asked
dump_ui
has_id triageAmount || die "next card missing after lower-body swipe"
AFTER_REMAINING="$(node_attr remainingCountText text || true)"
if [[ "$BEFORE_REMAINING" == "$AFTER_REMAINING" ]]; then
  die "remaining count unchanged after swipe ('$AFTER_REMAINING')"
fi
printf 'lower-body swipe ok (%s -> %s)\n' "$BEFORE_REMAINING" "$AFTER_REMAINING"
tap_id approveButton || die "could not tap Approve"
sleep 1
save_limit_if_asked
sleep 1
printf 'swipe + approve ok\n'

# Approve also markAccountApproveds the linked account, so reviewed spends
# never leave a pending card. Post one more CC and leave it unreviewed.
post_alert "SBICARD" "e2e_pending_${UNIQ}" \
  "Rs.${PENDING_RS}.00 spent on your SBI Credit Card ending with 9999 at E2EPENDING on 12-07-26 via UPI (Ref No. ${UNIQ}9)."
sleep 2

adb shell input tap 540 200 >/dev/null
sleep 0.5
tap_id accountsFragment || die "could not open Accounts tab"
sleep 2
dump_ui
if has_id approveAccountButton; then
  tap_id approveAccountButton
  sleep 0.8
  require_id lastDigitsInput
  printf 'approve-card lastDigitsInput ok\n'
else
  die "approveAccountButton missing (need a pending detected card from an unreviewed CC alert)"
fi

printf 'inbox_review_e2e.sh passed\n'
rm -f "$DUMP"
