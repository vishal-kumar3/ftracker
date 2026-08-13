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
DUMP="$(mktemp)"
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"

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
  dump_ui
  local bounds
  bounds="$(node_attr "$1" "bounds")" || die "cannot tap missing id $1"
  python3 - "$bounds" <<'PY'
import sys, re, subprocess
m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", sys.argv[1].strip())
if not m:
    sys.exit(1)
l, t, r, b = map(int, m.groups())
x, y = (l + r) // 2, (t + b) // 2
subprocess.check_call(["adb", "shell", "input", "tap", str(x), str(y)])
PY
}

tap_text() {
  dump_ui
  python3 - "$DUMP" "$1" <<'PY'
import sys, re, xml.etree.ElementTree as ET, subprocess
path, needle = sys.argv[1], sys.argv[2]
root = ET.parse(path).getroot()
for node in root.iter():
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

is_displayed() {
  local value
  value="$(node_attr "$1" "displayed" || true)"
  [[ "$value" == "true" ]]
}

require_device
command -v python3 >/dev/null || die "python3 is required to parse uiautomator dumps"

adb shell am start -n "${PKG}/${ACTIVITY}" >/dev/null
sleep 2
tap_text "Inbox" || die "could not open Inbox tab"
sleep 1

printf 'posting SBI + HDFC credit-card fixtures\n'
DELAY_SEC=1 "${SCRIPT_DIR}/post_test_notifications.sh" sbi-credit-card-spent
DELAY_SEC=1 "${SCRIPT_DIR}/post_test_notifications.sh" hdfc-credit-card-debit
sleep 2
dump_ui
has_id amountText || die "review card amountText missing (enable notification access and prefer an empty inbox)"

for id in amountText accountText cardNumberText dateTimeText merchantText confidenceText remainingCountText rawToggle categoryChipGroup discardButton approveButton; do
  has_id "$id" || die "missing review card id $id"
done
printf 'hero + actions ids ok\n'

if is_displayed rawBodyText; then
  die "rawBodyText should be collapsed by default"
fi
tap_id rawToggle
sleep 0.5
dump_ui
is_displayed rawBodyText || die "rawBodyText should show after Show alert"
has_text "SBICARD" || has_text "HDFCBK" || die "raw alert body missing package/title"
tap_id rawToggle
sleep 0.5
dump_ui
if is_displayed rawBodyText; then
  die "rawBodyText should hide after Hide alert"
fi
printf 'raw alert toggle ok\n'

for label in Dining Groceries Transport Shopping Bills Add; do
  has_text "$label" || die "category chip '$label' not in dump (chips should list the catalog)"
done
printf 'category chips ok\n'

tap_id inbox_add_category_chip
sleep 0.8
require_id categoryNameInput
require_id categoryMatchList
printf 'category search dialog ok\n'
adb shell input text "Dining"
sleep 0.5
tap_text "Dining" || die "could not select Dining from matches"
sleep 0.5
dump_ui
has_text "Dining" || die "Dining chip missing after select"
printf 'select existing category ok\n'

tap_id inbox_add_category_chip
sleep 0.8
require_id categoryNameInput
UNIQUE="E2ECat$(date +%s)"
adb shell input text "$UNIQUE"
sleep 0.4
dump_ui
has_text "Create" || has_text "$UNIQUE" || die "create hint or unique label missing"
tap_text "Create" || die "could not tap Create"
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
tap_id inbox_filter_more_chip
sleep 0.8
require_id filterParseChipGroup
require_id filterDateChipGroup
require_id filterAccountChipGroup
printf 'filter sheet ok\n'
tap_id filterCloseButton || tap_text "Close" || true
sleep 0.4

tap_id discardButton
sleep 1
dump_ui
has_id amountText || die "next card missing after discard"
tap_id approveButton
sleep 1
printf 'discard + approve ok\n'

tap_text "Accounts" || die "could not open Accounts tab"
sleep 1
dump_ui
if has_id approveAccountButton; then
  tap_id approveAccountButton
  sleep 0.8
  require_id lastDigitsInput
  printf 'approve-card lastDigitsInput ok\n'
else
  die "approveAccountButton missing (need a pending detected card from the posted CC alerts)"
fi

printf 'inbox_review_e2e.sh passed\n'
rm -f "$DUMP"
