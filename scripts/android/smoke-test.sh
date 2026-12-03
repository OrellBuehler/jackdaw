#!/usr/bin/env bash
# Starts the installed app on a booted emulator and walks through the basics: onboarding,
# adding a sample pack, answering a flashcard, the stats and settings tabs, and a second
# cold start on the database the first one wrote. It fails when a screen never shows up,
# when the process dies or when the system logged a crash of the app.
#
# Meant for the minified release build: R8 problems only show at runtime, and no unit
# test or debug build sees them.
#
# Usage: smoke-test.sh <output dir for the screens of a failed step>
# Needs: adb with exactly one emulator (API 33 or newer) running and the app installed.
set -euo pipefail

OUT_DIR="$1"
PKG="ch.orellbuehler.jackdaw"
ACTIVITY="$PKG/.MainActivity"
TIMEOUT="${TIMEOUT:-60}"

WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

log() { echo "[smoke-test] $*" >&2; }

# The accessibility tree of the screen, or nothing when the UI never goes idle.
dump_ui() {
  adb shell uiautomator dump /sdcard/smoke-test-ui.xml >"$WORK_DIR/dump.log" 2>&1 || return 1
  adb exec-out cat /sdcard/smoke-test-ui.xml >"$WORK_DIR/ui.xml"
}

# locate <exact|contains> <text>; prints the centre of the first node whose text or
# content description matches, from the last dump.
locate() {
  python3 - "$WORK_DIR/ui.xml" "$1" "$2" <<'PY'
import re
import sys
import xml.etree.ElementTree as ET

path, mode, wanted = sys.argv[1:4]
try:
    root = ET.parse(path).getroot()
except ET.ParseError:
    sys.exit(1)
for node in root.iter("node"):
    for value in (node.get("text", ""), node.get("content-desc", "")):
        if value == wanted if mode == "exact" else wanted in value:
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds", "")))
            print((x1 + x2) // 2, (y1 + y2) // 2)
            sys.exit(0)
sys.exit(1)
PY
}

fail() {
  log "FAILED: $*"
  mkdir -p "$OUT_DIR"
  adb exec-out screencap -p >"$OUT_DIR/screen.png" || true
  cp "$WORK_DIR/ui.xml" "$OUT_DIR/ui.xml" 2>/dev/null || true
  adb logcat -d -b crash >"$OUT_DIR/crash.txt" || true
  adb logcat -d -t 2000 >"$OUT_DIR/logcat.txt" || true
  cat "$OUT_DIR/crash.txt" >&2 || true
  exit 1
}

alive() { [ -n "$(adb shell pidof "$PKG" | tr -d '\r')" ]; }

# await <exact|contains> <text>; waits until it is on screen and prints its centre.
# Scrolls down now and then, for what is below the fold on a small screen.
await() {
  local mode="$1" text="$2" waited=0 point
  while [ "$waited" -lt "$TIMEOUT" ]; do
    if dump_ui; then
      if point="$(locate "$mode" "$text")"; then
        echo "$point"
        return 0
      fi
      if locate contains "responding" >/dev/null; then
        adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null || true
      fi
    fi
    alive || fail "the app is not running any more while waiting for '$text'"
    waited=$((waited + 1))
    if [ $((waited % 10)) -eq 0 ]; then adb shell input swipe 540 1400 540 700 300; fi
    sleep 1
  done
  return 1
}

see() {
  log "expect '$1'"
  await "${2:-exact}" "$1" >/dev/null || fail "'$1' never showed up"
}

tap() {
  local point
  log "tap '$1'"
  point="$(await "${2:-exact}" "$1")" || fail "'$1' never showed up"
  # shellcheck disable=SC2086
  adb shell input tap $point
}

adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ]; do sleep 2; done
adb shell input keyevent 82 || true
adb shell wm dismiss-keyguard || true
adb shell settings put global hide_error_dialogs 1
# Offline, so that nothing here depends on the network.
adb shell svc wifi disable || true
adb shell svc data disable || true
adb shell pm clear "$PKG" >/dev/null
adb shell cmd locale set-app-locales "$PKG" --user 0 --locales en-CH
adb logcat -b crash -c || true

log "first start"
adb shell am start -W -n "$ACTIVITY" >/dev/null
tap "Skip"

see "Start with a sample"
tap "Add"
see "Your packs"

tap "% learned" contains
tap "Flashcards"
tap "Show answer"
tap "Good"
tap "Close session"
tap "End session"

# Back to the library from wherever ending the session leads.
for _ in 1 2 3; do
  if dump_ui && locate exact "Stats" >/dev/null; then break; fi
  adb shell input keyevent 4
  sleep 2
done
tap "Stats"
see "Activity"
tap "Settings"
see "About"

log "second start"
adb shell am force-stop "$PKG"
adb shell am start -W -n "$ACTIVITY" >/dev/null
see "Your packs"

alive || fail "the app is not running at the end"
if adb logcat -d -b crash | grep -q "$PKG"; then fail "the system logged a crash of the app"; fi
log "ok"
