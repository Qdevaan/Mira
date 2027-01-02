#!/usr/bin/env bash
# Uses the version that people have for a while, and lets it bring itself up to date.
#
# Usage: before_upgrade.sh <folder of the old project> <old apk> <new apk> <build number of the new one>
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
new="$3" number="$4"
sed '/^if ! command -v ffmpeg/,$d; s/swiftshader_indirect/swangle/' "$1/.github/scripts/check_on_phone.sh" > "$RUNNER_TEMP/old-functions.sh"
# shellcheck disable=SC1091
source "$RUNNER_TEMP/old-functions.sh" "$2"
PART=upgrade
web="$RUNNER_TEMP/web"

# <ms> waits until the video got there, which takes a slow phone longer than a clock says
until_at() {
  local now try
  for try in $(seq 60); do
    now=$(state)
    if [[ "$now" == *' '* ]] && [ "${now#* }" -ge "$1" ]; then return 0; fi
    sleep 1
  done
}

keep() {
  local one
  mkdir -p "$OUT/$1"
  for one in $(on_phone "ls /data/data/$PKG/files | grep 'json$'; true"); do on_phone "cat /data/data/$PKG/files/$one" > "$OUT/$1/$one"; done
  on_phone "cd /data/data/$PKG && find files no_backup -type f -exec ls -la {} +" > "$OUT/$1/files.txt" || true
}

if ! command -v ffmpeg > /dev/null; then sudo apt-get update -qq && sudo apt-get install -y -qq ffmpeg > /dev/null; fi
make_story &
making=$!
bash "$here/make_streams.sh" "$web"
cp "$new" "$web/new.apk"
echo "v1.0.$number" > "$web/tag.txt"
nohup python3 "$here/serve.py" "$web" 8000 > "$OUT/server.txt" 2>&1 &
start_phone
wait "$making"
put_videos
adb install -r "$apk" > /dev/null
adb shell pm grant "$PKG" android.permission.READ_MEDIA_VIDEO
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true
adb shell cmd uimode night yes > /dev/null
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb logcat -G 8M || true
adb shell locksettings set-pin 1111 > /dev/null
on_phone "dumpsys package $PKG" | grep versionName | tee -a "$OUT/positions.txt"

# As somebody has it who tried everything
put_data settings.json '{"tint":"PINK","skipSeconds":15,"playNext":false,"voices":"CLEARER","subtitleLook":{"scale":1.3,"position":90,"bold":true,"ink":"YELLOW","edge":"BOX","letters":"SERIF"},"sortBy":"NAME","glow":true,"subtitleLanguage":"de","connections":6,"downloads":3,"tipFiles":false,"comfort":"SOFT","soundDelayMs":50,"bluetoothDelayMs":150,"picture":{"brightness":5,"contrast":-5},"equalizer":[1,2,0,-1,3],"soundLanguage":"en","textLanguage":"de","shown":"FOREIGN","holdSpeed":3.0,"swapSides":true,"hideAfter":6,"remaining":true,"clock":true,"shortcuts":["SPEED","LOCK","SLEEP"],"tipPersonal":false}'

# Begun, and left
before=$(started)
open_video "$MOVIES/Series/Blue.Planet.S01E01.1080p.x264.mkv"
first_picture $((before + 1))
until_at 20000
shot 1-watched
adb shell input keyevent BACK
closed
before=$(started)
adb shell am start -a android.intent.action.VIEW -d "http://10.0.2.2:8000/Open.Sea.2021.1080p.mkv" -t video/x-matroska -n "$PLAYER" > /dev/null
first_picture $((before + 1))
until_at 13000
adb shell input keyevent BACK
closed
again
shot 2-home

# What one likes, what one keeps for later, and a collection
options() {
  again
  tab 'Folders'
  tap 'Movies'
  sleep 2
  hold 'Inception .2010.'
  sleep 2
}
options
shot 3-options
tap 'Favourite'
sleep 1
options
tap 'Watch later'
sleep 1
options
tap 'Collections'
sleep 2
tap 'New collection'
adb shell input text 'Rainy%sdays'
sleep 1
tap 'Add'
sleep 2

# What nobody else may see, and encrypted
adb shell appops set --uid "$PKG" MANAGE_EXTERNAL_STORAGE allow
sleep 4
again
tab 'Folders'
tap 'Series'
sleep 2
hold 'Blue Planet, episode 3'
sleep 2
tap 'Make it private'
sleep 4
again
open_private
expect 'Blue Planet, episode 3' 'The private video does not show after unlocking'
tap 'Encrypt private videos'
sleep 2
look
code=$(on_phone 'cat /data/local/tmp/ui.xml' | grep -oE 'text="[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}[^"]*"' | head -1 | sed 's/&#10;/-/; s/text="//; s/"//')
echo "$code" > "$RUNNER_TEMP/code.txt"
tap 'Encrypt'
sleep 1
tap 'The last four characters'
adb shell input text "${code: -4}"
sleep 1
tap 'Encrypt'
sleep 8
expect 'Show the recovery code' 'The videos are not encrypted'
shot 4-encrypted

# One that is finished, and one that is not
again
look_at films/tide/master.m3u8
sleep 1
tap '360p'
tap 'Download, about [^"]*'
wait_for 60 'Saved, 360p.*'
look_at slower/Open.Sea.2021.1080p.mkv
sleep 1
tap 'Download, [^"]*'
sleep 8
tap 'Pause'
sleep 3
shot 5-downloads
adb shell am force-stop "$PKG"
sleep 1
keep before
on_phone "ls -laR /sdcard/Android/data/$PKG/files /sdcard/Movies/Mira '/sdcard/.Mira private'" > "$OUT/before/outside.txt" 2>&1 || true

# The new version, as it comes to everybody: the app finds it, gets it and hands it to Android
uid=$(on_phone "stat -c %u /data/data/$PKG")
echo '{"from":"http://10.0.2.2:8000/repos/Qdevaan/Mira"}' > "$work/updates.json"
adb push "$work/updates.json" /data/local/tmp/updates.json > /dev/null
on_phone "mkdir -p /data/data/$PKG/no_backup && cp /data/local/tmp/updates.json /data/data/$PKG/no_backup/updates.json && chown -R $uid:$uid /data/data/$PKG/no_backup && restorecon -R /data/data/$PKG"
open_app
wait_for 60 'A new version is ready'
shot 6-ready
was=$(on_phone "dumpsys package $PKG" | grep lastUpdateTime | tail -n 1)
tap 'A new version is ready'
sleep 3
shot 7-permission
adb shell appops set "$PKG" REQUEST_INSTALL_PACKAGES allow
adb shell input keyevent BACK
sleep 8
shot 8-installing
if [ "$(on_phone "dumpsys package $PKG" | grep lastUpdateTime | tail -n 1)" = "$was" ]; then
  tap '(Update|UPDATE|Install|INSTALL)'
  sleep 10
  shot 9-asked
fi
now=$(on_phone "dumpsys package $PKG" | grep versionName | tail -n 1)
echo "then $now" | tee -a "$OUT/positions.txt"
if [[ "$now" != *"1.0.$number" ]]; then
  fault 'The old version did not bring itself up to date'
  adb install -r "$new" > /dev/null
fi
adb logcat -d > "$OUT/log-before.txt"
grep -E "ANR in $PKG|E AndroidRuntime: Process: $PKG" "$OUT/log-before.txt" | sort -u | while read -r line; do fault "$line"; done || true
adb logcat -c || true
