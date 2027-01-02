#!/usr/bin/env bash
# Looks whether everything is still there after a newer version came over an older one that was used.
#
# Usage: after_upgrade.sh <apk>
# WHAT=story if before_upgrade.sh was there before, which already put the new version over the old one.
# WHAT=part if it was a part of the old check. Then the new version is put over it here.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
what="$WHAT"
sed '/^if ! command -v ffmpeg/,$d' "$here/check_on_phone.sh" > "$RUNNER_TEMP/new-functions.sh"
# shellcheck disable=SC1091
source "$RUNNER_TEMP/new-functions.sh" "$1"

keep() {
  local one
  mkdir -p "$OUT/$1"
  for one in $(on_phone "ls /data/data/$PKG/files | grep 'json$'; true"); do on_phone "cat /data/data/$PKG/files/$one" > "$OUT/$1/$one"; done
  on_phone "cd /data/data/$PKG && find files no_backup -type f -exec ls -la {} +" > "$OUT/$1/files.txt" || true
}

if [ "$what" = part ]; then
  adb shell am force-stop "$PKG"
  sleep 1
  keep before
  on_phone "dumpsys package $PKG" | grep versionName | tee -a "$OUT/positions.txt"
  adb logcat -c || true
  adb install -r "$apk" > /dev/null
fi
on_phone "dumpsys package $PKG" | grep versionName | tee -a "$OUT/positions.txt"
adb shell locksettings clear --old 1111 > /dev/null 2>&1 || true
adb shell locksettings set-pin 1111 > /dev/null 2>&1 || true
adb shell wm size reset
adb shell wm density reset
adb shell settings put system font_scale 1.0
adb shell cmd uimode night yes > /dev/null
adb shell svc wifi enable
adb shell input keyevent HOME
sleep 1
tidy

# By its icon, as somebody would
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1
sleep 6
shot 01-first
if on_phone 'dumpsys window' | grep mCurrentFocus | has -v "$PKG"; then unlock; fi
sleep 2
calm 02-first
adb shell am force-stop "$PKG"
sleep 1
keep after
python3 "$here/kept.py" "$OUT/before" "$OUT/after" | tee "$OUT/kept.txt"
grep '^LOST' "$OUT/kept.txt" | while read -r line; do fault "$line"; done || true

again
tab 'Library'
look
page=$(on_phone 'cat /data/local/tmp/ui.xml')
none=' '
for one in Films Shows; do
  if [[ "$page" != *"text=\"$one\""* ]]; then none="$none$one "; fi
done
eval "$(declare -f tab | sed '1s/^tab /new_tab /')"
tab() {
  if [[ "$none" == *" $1 "* ]]; then return 0; fi
  new_tab "$1"
}
looks u
tap 'Settings'
sleep 1
calm u-50-settings
go_back

if [ "$what" = story ]; then
  web="$RUNNER_TEMP/web"
  # Goes on where one left it with the old version
  before=$(started)
  open_video "$MOVIES/Series/Blue.Planet.S01E01.1080p.x264.mkv"
  first_picture $((before + 1))
  sleep 3
  is_at 10 60 'What was begun with the old version'
  buttons
  shot u-60-player
  tap 'Subtitles'
  sleep 2
  shot u-61-subtitles
  adb shell am force-stop "$PKG"

  again
  # It lies below what one watches, wherever the phone's height puts it
  for _ in 1 2 3; do
    if reads 'Watch later'; then break; fi
    adb shell input swipe 540 1700 540 900 400
    sleep 1
  done
  shot u-62-home-below
  expect 'Watch later' 'What was kept for later is gone'
  tab 'Folders'
  tap 'Rainy days'
  sleep 2
  shot u-63-collection
  expect 'Inception .2010.' 'The collection is empty'

  again
  open_private
  expect 'Blue Planet, episode 3' 'The private video is gone'
  shot u-64-private
  tap 'Blue Planet, episode 3'
  at=$(plays_soon)
  sleep 2
  shot u-65-private-plays
  if [[ "$at" != PLAYING* ]]; then fault "The encrypted video of the old version does not play (${at:-no player})"; fi
  adb shell am force-stop "$PKG"

  again
  tab 'Downloads'
  calm u-66-downloads
  expect 'Paused, .*' 'The download that was paused is gone'
  tap 'Resume'
  sleep 3
  shot u-67-goes-on
  for _ in $(seq 150); do
    if on_phone 'ls /sdcard/Movies/Mira' | has -x 'Open.Sea.2021.1080p.mkv'; then break; fi
    sleep 1
  done
  sleep 2
  shot u-68-finished
  adb pull "/sdcard/Movies/Mira/Open.Sea.2021.1080p.mkv" "$work/one.mkv" > /dev/null || fault 'The download that was paused never finishes'
  if ! cmp "$work/one.mkv" "$web/Open.Sea.2021.1080p.mkv"; then fault 'What the old version began is not the same as on the server'; fi
  grep 'slower' "$OUT/server.txt" 2> /dev/null | tail -20 || true
  before=$(started)
  WHICH=head tap '[Tt]ide'
  first_picture $((before + 1))
  sleep 2
  plays 'What the old version downloaded' u-69-plays
  adb shell am force-stop "$PKG"
  again
  tap 'Settings'
  sleep 1
  row 'Updates'
  sleep 2
  calm u-70-updates
fi

adb logcat -d > "$OUT/log.txt"
adb pull /data/anr "$OUT/anr" > /dev/null 2>&1 || true
(grep -E "Mira *: the engine (hangs|refuses)|ANR in $PKG|$PKG.*refused to die|E AndroidRuntime: Process: $PKG|Fatal signal.*(mira|Mira)" "$OUT/log.txt" || true) | sort -u | while read -r line; do fault "$line"; done
if [ -s "$wrong" ]; then
  echo '::error::Something is not as it was:'
  cat "$wrong"
  exit 1
fi
echo 'Everything is still there.'
