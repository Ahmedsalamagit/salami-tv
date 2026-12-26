#!/usr/bin/env bash
# Opens each Salama TV screen in the Android TV emulator (debug build) and saves
# 1920x1080 screenshots for the Amazon Appstore listing. All titles, posters and
# channels come from store/screenshots/fake_xtream.py (invented sample content).
set -x
APK=app/build/outputs/apk/debug/app-debug.apk
OUT=store/screenshots/out
rm -rf "$OUT"; mkdir -p "$OUT"
PKG=com.salama.tv

shot()  { sleep "${2:-3}"; adb exec-out screencap -p > "$OUT/$1.png"; }
key()   { for k in "$@"; do adb shell input keyevent "$k"; sleep 1.5; done; }
open_() { adb shell am force-stop $PKG; sleep 1; adb shell am start -n $PKG/.MainActivity "$@"; }

adb install -r "$APK"

# 1. Sign-in screen with the phone QR code (no account yet)
open_
shot 01-sign-in 10

# 2. Sign in to the sample provider, then reopen the app like a normal day: Home
open_ --es server http://10.0.2.2:8000 --es user demo --es pass demo
sleep 30
open_
sleep 15
key KEYCODE_DPAD_RIGHT
shot 02-home 6

# 3. Movie details
open_ --ei movie 1005
shot 03-movie-details 12

# 4. Show details with seasons and episodes
open_ --ei series 1090
shot 04-show-details 12

# 5. View all grid: first card in the New Movies row
open_
sleep 15
key KEYCODE_DPAD_LEFT KEYCODE_DPAD_CENTER
sleep 3
key KEYCODE_DPAD_RIGHT
shot 05-view-all 6

# 6. Live TV guide
open_ --es tab live
sleep 12
key KEYCODE_DPAD_RIGHT KEYCODE_DPAD_DOWN
shot 06-live-tv 6

# 7. Franco search: "beit el 3ela" finds بيت العائلة
adb shell am force-stop $PKG; sleep 1
adb shell "am start -n $PKG/.MainActivity --es tab search --es query 'beit el 3ela' --ez franco true"
sleep 12
key KEYCODE_DPAD_DOWN
shot 07-franco-search 5

# 8. Movies tab
open_ --es tab movies
sleep 12
key KEYCODE_DPAD_RIGHT KEYCODE_DPAD_RIGHT
shot 08-movies 6

adb logcat -d -v time > "$OUT/logcat.txt" || true
grep -A 30 "FATAL EXCEPTION" "$OUT/logcat.txt" | head -80 || true
ls -la "$OUT"
