#!/usr/bin/env bash
# Home period total vs Inbox approve / undo / discard.
# THEME=light|dark (default light). Requires adb, Ftracker Dev, notification access.
#
#   THEME=dark ./home_totals_e2e.sh
set -euo pipefail

PKG="com.ftracker.mobile.debug"
ACTIVITY="com.ftracker.mobile.MainActivity"
THEME="${THEME:-light}"
DUMP="$(mktemp)"

die() {
  printf 'error: %s\n' "$1" >&2
  exit 1
}

dump_ui() {
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null
  adb pull /sdcard/window_dump.xml "$DUMP" >/dev/null
}

node_attr() {
  python3 - "$DUMP" "$PKG" "$1" "$2" <<'PY'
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

has_text() {
  python3 - "$DUMP" "$1" <<'PY'
import sys, xml.etree.ElementTree as ET
path, needle = sys.argv[1], sys.argv[2]
root = ET.parse(path).getroot()
for node in root.iter():
    if needle in node.attrib.get("text", "") or needle in node.attrib.get("content-desc", ""):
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
    if node.attrib.get("text") == needle or node.attrib.get("content-desc") == needle:
        m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds", ""))
        if not m:
            continue
        l, t, r, b = map(int, m.groups())
        subprocess.check_call(["adb", "shell", "input", "tap", str((l + r) // 2), str((t + b) // 2)])
        sys.exit(0)
sys.exit(1)
PY
}

tap_id() {
  local bounds
  dump_ui
  bounds="$(node_attr "$1" bounds)" || return 1
  python3 - "$bounds" <<'PY'
import sys, re, subprocess
m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", sys.argv[1].strip())
if not m:
    sys.exit(1)
l, t, r, b = map(int, m.groups())
subprocess.check_call(["adb", "shell", "input", "tap", str((l + r) // 2), str((t + b) // 2)])
PY
}

paise_of() {
  python3 - "$1" <<'PY'
import re, sys
text = sys.argv[1]
match = re.search(r"₹\s*([0-9,]+(?:\.[0-9]+)?)", text)
if not match:
    print("0")
    sys.exit(0)
rupees = float(match.group(1).replace(",", ""))
print(int(round(rupees * 100)))
PY
}

read_total() {
  dump_ui
  local desc
  if desc="$(node_attr periodSpendAmount content-desc 2>/dev/null)"; then
    paise_of "$desc"
  else
    echo 0
  fi
}

approve_or_limit() {
  tap_id approveButton || return 1
  sleep 1
  dump_ui
  if has_text "Add a limit to approve"; then
    tap_id creditLimitInput || return 1
    adb shell input text 100000
    tap_text "Save and approve" || return 1
    sleep 1
    dump_ui
  fi
}

post_spend() {
  local rupees="$1" tag="$2" ref="$3" today
  today="$(TZ=Asia/Kolkata date +%d-%m-%y)"
  adb shell "cmd notification post -t SBICARD ${tag} \"Rs.${rupees}.00 spent on your SBI Credit Card ending with 1234 at SAMPLEMERCHANTSONAME on ${today} via UPI (Ref No. ${ref}).\""
  sleep 1
}

adb devices | awk 'NR>1 && $2=="device" {found=1} END {exit !found}' || die "no adb device"
if [[ "$THEME" == "dark" ]]; then
  adb shell cmd uimode night yes >/dev/null
else
  adb shell cmd uimode night no >/dev/null
fi
adb shell am force-stop "$PKG" >/dev/null
adb shell am start --user 0 -n "${PKG}/${ACTIVITY}" >/dev/null
sleep 2
dump_ui
if has_text "Allow notification access?"; then
  tap_text "Continue" || true
  sleep 1
fi
tap_id homeFragment || die "could not open Home"
sleep 1
BASE="$(read_total)"
printf 'baseline paise %s theme %s\n' "$BASE" "$THEME"
UNIQ="$(date +%s)"
SPEND_RS="$((UNIQ % 40 + 17))"
SPEND_PAISE="$((SPEND_RS * 100))"
post_spend "$SPEND_RS" "home_e2e_${UNIQ}" "${UNIQ}1"
tap_id notificationsFragment || die "could not open Inbox"
sleep 1
approve_or_limit || die "could not approve"
sleep 1
tap_id homeFragment || die "could not return Home"
sleep 1
AFTER="$(read_total)"
[[ "$AFTER" -eq "$((BASE + SPEND_PAISE))" ]] || die "total $AFTER did not rise by $SPEND_PAISE from $BASE"
tap_id notificationsFragment || true
sleep 0.4
dump_ui
if has_text "Undo"; then
  python3 - "$DUMP" <<'PY'
import sys, re, xml.etree.ElementTree as ET, subprocess
root = ET.parse(sys.argv[1]).getroot()
for node in root.iter():
    if node.attrib.get("text") == "Undo" or node.attrib.get("content-desc") == "Undo":
        m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds", ""))
        if not m:
            continue
        l, t, r, b = map(int, m.groups())
        subprocess.check_call(["adb", "shell", "input", "tap", str((l+r)//2), str((t+b)//2)])
        sys.exit(0)
sys.exit(1)
PY
  sleep 1
  tap_id homeFragment || true
  sleep 1
  UNDONE="$(read_total)"
  [[ "$UNDONE" -eq "$BASE" ]] || die "undo left total $UNDONE, expected $BASE"
  printf 'undo restored %s\n' "$UNDONE"
else
  printf 'undo toast already gone; skip restore check\n'
fi
DISCARD_RS="$((UNIQ % 20 + 61))"
post_spend "$DISCARD_RS" "home_discard_${UNIQ}" "${UNIQ}2"
tap_id homeFragment || die "could not open Home before discard"
sleep 1
BEFORE_DISCARD="$(read_total)"
tap_id notificationsFragment || die "could not open Inbox to discard"
sleep 1
tap_id discardButton || die "could not discard"
sleep 1
tap_id homeFragment || die "could not open Home after discard"
sleep 1
AFTER_DISCARD="$(read_total)"
[[ "$AFTER_DISCARD" -eq "$BEFORE_DISCARD" ]] || die "discard changed total $BEFORE_DISCARD -> $AFTER_DISCARD"
DUP_RS="$((UNIQ % 15 + 81))"
post_spend "$DUP_RS" "home_dup_a_${UNIQ}" "${UNIQ}3"
post_spend "$DUP_RS" "home_dup_b_${UNIQ}" "${UNIQ}3"
tap_id notificationsFragment || true
sleep 1
approve_or_limit || die "could not approve first of duplicate pair"
sleep 1
dump_ui
if has_text "Possible duplicate"; then
  tap_id discardButton || true
  sleep 1
fi
tap_id homeFragment || true
sleep 1
DUP_TOTAL="$(read_total)"
EXPECTED="$((AFTER_DISCARD + DUP_RS * 100))"
[[ "$DUP_TOTAL" -eq "$EXPECTED" ]] || die "duplicate pair total $DUP_TOTAL, expected one copy $EXPECTED"
printf 'home totals ok (%s)\n' "$THEME"
