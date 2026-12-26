#!/usr/bin/env bash
# Drives Salama TV in the Android TV emulator with remote-control key presses and
# saves 1920x1080 screenshots for the Amazon Appstore listing.
set -x
APK=app/build/outputs/apk/debug/app-debug.apk
OUT=store/screenshots/out
mkdir -p "$OUT"
PKG=com.salama.tv

shot() { sleep "${2:-3}"; adb exec-out screencap -p > "$OUT/$1.png"; }
key()  { for k in "$@"; do adb shell input keyevent "$k"; sleep 1.5; done; }

adb install -r "$APK"

# 1. Sign-in screen with the phone QR code
adb shell am start -n $PKG/.MainActivity
shot 01-sign-in 10

# Sign in to the fake provider (debug builds only)
adb shell am force-stop $PKG
adb shell am start -n $PKG/.MainActivity --es server http://10.0.2.2:8000 --es user demo --es pass demo
sleep 25

# 2. Home: spotlight + rows
key KEYCODE_DPAD_RIGHT
shot 02-home 6

# 3. Movie details
key KEYCODE_DPAD_CENTER
shot 03-movie-details 7
key KEYCODE_BACK
sleep 3

# 4. Show details (next row down: New Episodes)
key KEYCODE_DPAD_DOWN
sleep 3
key KEYCODE_DPAD_CENTER
shot 04-show-details 7
key KEYCODE_BACK
sleep 3

# 5. View all grid (first card in the row)
key KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT
key KEYCODE_DPAD_CENTER
key KEYCODE_DPAD_RIGHT
shot 05-view-all 6
key KEYCODE_BACK
sleep 3

# 6. Live TV guide
key KEYCODE_BACK              # focus the side menu (on Home)
key KEYCODE_DPAD_DOWN         # Live TV
key KEYCODE_DPAD_CENTER
sleep 4
key KEYCODE_DPAD_RIGHT KEYCODE_DPAD_DOWN
shot 06-live-tv 6

# 7. Franco search
key KEYCODE_BACK              # side menu
key KEYCODE_DPAD_UP KEYCODE_DPAD_UP   # Search
key KEYCODE_DPAD_CENTER
sleep 3
key KEYCODE_DPAD_RIGHT KEYCODE_DPAD_CENTER   # Franco: On
key KEYCODE_DPAD_LEFT KEYCODE_DPAD_CENTER    # edit the search box
adb shell input text "beit%sel%s3ela"
sleep 2
key KEYCODE_BACK              # hide the keyboard
shot 07-franco-search 6

# 8. Settings
key KEYCODE_BACK
for i in 1 2 3 4 5; do key KEYCODE_DPAD_DOWN; done
key KEYCODE_DPAD_CENTER
shot 08-settings 5

adb logcat -d -v time > "$OUT/logcat.txt" || true
grep -A 30 "FATAL EXCEPTION" "$OUT/logcat.txt" | head -80 || true
ls -la "$OUT"
