#!/usr/bin/env bash
# Tries the app on an emulated phone with videos made here. Fails if one doesn't play, or if the app crashes or freezes.
#
# Usage: check_on_phone.sh <apk>
# PART says what to do: "formats" plays videos of many kinds, "screens" uses the app and saves pictures of it.
# Writes everything to $OUT (default: phone).
set -euo pipefail

apk="$1"
OUT="${OUT:-phone}"
PART="${PART:-formats}"
PKG=com.mira.player
PLAYER="$PKG/$PKG.player.PlayerActivity"
MOVIES=/sdcard/Movies
IMAGE='system-images;android-34;google_apis;x86_64'
export ANDROID_AVD_HOME="$HOME/.android/avd"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
work=$(mktemp -d)
mkdir -p "$OUT" "$ANDROID_AVD_HOME" "$work/videos"
wrong="$OUT/wrong.txt"

fault() { echo "$1" | tee -a "$wrong"; }

start_phone() {
  echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm4all.rules > /dev/null
  sudo udevadm control --reload-rules
  sudo udevadm trigger --name-match=kvm
  (yes || true) | sdkmanager --install emulator platform-tools "$IMAGE" > /dev/null
  echo no | avdmanager create avd --force -n phone -k "$IMAGE" -d pixel_7 > /dev/null
  emulator -avd phone -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 3072 -cores "$(nproc)" > "$OUT/emulator.log" 2>&1 &
  sleep 5
  timeout 300 adb wait-for-device
  timeout 300 bash -c 'until [ "$(adb shell getprop sys.boot_completed | tr -d "\r")" = 1 ]; do sleep 2; done'
  adb root > /dev/null
  adb wait-for-device
}

on_phone() { adb shell "$1" | tr -d '\r'; }
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }

# <file> <seconds> <what FFmpeg is to do>
make() {
  local file="$1" seconds="$2"
  shift 2
  ffmpeg -hide_banner -loglevel error -y -f lavfi -i "testsrc2=s=640x360:r=25:d=$seconds" -f lavfi -i "sine=f=330:b=2:d=$seconds" -shortest \
    -pix_fmt yuv420p "$@" "$work/videos/$file" < /dev/null || echo "Could not make $file" | tee -a "$OUT/not-made.txt"
}

make_formats() {
  local s=24
  make 'h264-aac.mp4' $s -c:v libx264 -c:a aac
  make 'hevc-ac3.mkv' $s -c:v libx265 -x265-params log-level=error -c:a ac3
  make 'hevc10-eac3.mkv' $s -pix_fmt yuv420p10le -c:v libx265 -x265-params log-level=error -c:a eac3
  make 'h264-10bit-flac.mkv' $s -pix_fmt yuv420p10le -c:v libx264 -c:a flac
  make 'vp9-opus.webm' $s -c:v libvpx-vp9 -deadline realtime -cpu-used 8 -c:a libopus
  make 'vp8-vorbis.webm' $s -c:v libvpx -deadline realtime -cpu-used 8 -c:a libvorbis
  make 'av1-opus.mkv' $s -c:v libsvtav1 -preset 12 -c:a libopus
  make 'mpeg2-mp2.ts' $s -c:v mpeg2video -b:v 2M -c:a mp2
  make 'mpeg4-mp3.avi' $s -c:v mpeg4 -b:v 1M -c:a libmp3lame
  make 'wmv-wma.wmv' $s -c:v wmv2 -b:v 1M -c:a wmav2
  make 'flv1-mp3.flv' $s -c:v flv -b:v 1M -ar 44100 -c:a libmp3lame
  make 'theora-vorbis.ogv' $s -c:v libtheora -b:v 1M -c:a libvorbis
  make 'prores-pcm.mov' $s -pix_fmt yuv422p10le -c:v prores_ks -profile:v 0 -c:a pcm_s16le
  make 'h264-dts.mkv' $s -c:v libx264 -strict -2 -ac 2 -ar 48000 -c:a dca
  make 'h264-truehd.mkv' $s -c:v libx264 -strict -2 -ac 2 -ar 48000 -c:a truehd
}

make_story() {
  printf '1\n00:00:02,000 --> 00:00:30,000\nThe first thing that is said\n\n2\n00:00:31,000 --> 00:01:58,000\nAnd what is said later\n' > "$work/words.srt"
  cat > "$work/chapters.txt" <<'TXT'
;FFMETADATA1
[CHAPTER]
TIMEBASE=1/1
START=0
END=30
title=The beginning
[CHAPTER]
TIMEBASE=1/1
START=30
END=75
title=A long way
[CHAPTER]
TIMEBASE=1/1
START=75
END=120
title=The end
TXT
  local n
  for n in 1 2 3; do
    ffmpeg -hide_banner -loglevel error -y -f lavfi -i "testsrc2=s=1280x720:r=25:d=120,hue=h=$((n * 70))" -f lavfi -i 'sine=f=330:b=2:d=120' -i "$work/words.srt" \
      -i "$work/chapters.txt" -map 0:v -map 1:a -map 1:a -map 2 -map_metadata 3 -pix_fmt yuv420p -c:v libx264 -preset veryfast -g 50 -c:a aac -c:s srt \
      -metadata:s:a:0 language=eng -metadata:s:a:1 language=deu -metadata:s:s:0 language=eng -disposition:s:0 0 "$work/videos/Blue.Planet.S01E0$n.1080p.x264.mkv" < /dev/null
  done
  make 'Inception.2010.1080p.BluRay.mkv' 60 -c:v libx264 -c:a aac
  ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=s=720x1280:r=25:d=40' -f lavfi -i 'sine=f=440:d=40' -pix_fmt yuv420p -c:v libx264 -preset veryfast -c:a aac \
    "$work/videos/20261225_143012.mp4" < /dev/null
}

put_videos() {
  adb shell mkdir -p "$MOVIES/Series" /sdcard/DCIM/Camera
  local file
  for file in "$work"/videos/*; do
    case "$file" in
      *Planet*) adb push "$file" "$MOVIES/Series/" > /dev/null ;;
      *2026*) adb push "$file" /sdcard/DCIM/Camera/ > /dev/null ;;
      *) adb push "$file" "$MOVIES/" > /dev/null ;;
    esac
  done
  adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null 2>&1 || true
  sleep 4
}

# Prints the state and the position in ms, such as "PLAYING 5210"
state() {
  on_phone 'dumpsys media_session' | grep -A 12 "package=$PKG" | sed -n 's/.*state=PlaybackState {state=\([A-Z]*\)([0-9]), position=\([0-9]*\).*/\1 \2/p' | head -1 || true
}

# Prints how colourful the middle of the screen is. A black picture has nearly nothing.
colour() {
  ffmpeg -hide_banner -loglevel error -i "$1" -vf 'crop=iw/2:ih/2,signalstats,metadata=print:file=-' -f null - < /dev/null | sed -n 's/.*SATAVG=//p' | head -1
}

# Both have to be there: time that passes and a picture. <file> <name for the picture>
plays() {
  local first='' now='' try
  for try in 1 2 3 4 5 6 7 8; do
    sleep 2
    now=$(state)
    if [[ "$now" == PLAYING* ]] && [ "${now#* }" -gt 1500 ]; then
      if [ -n "$first" ] && [ "${now#* }" -gt "${first#* }" ]; then
        shot "$2"
        local seen
        seen=$(colour "$OUT/$2.png")
        if python3 -c "import sys; sys.exit(0 if float('${seen:-0}') > 15 else 1)"; then
          echo "| $1 | plays | $(on_phone 'logcat -d -s Mira:I' | grep opened | tail -1 | sed 's/.*: picture/picture/') |" | tee -a "$OUT/plays.md"
        else
          echo "| $1 | no picture | |" | tee -a "$OUT/plays.md"
          fault "$1: time passes but there is no picture (colour ${seen:-none})"
        fi
        return
      fi
      first="$now"
    fi
  done
  shot "$2"
  echo "| $1 | does not play | ${now:-nothing} |" | tee -a "$OUT/plays.md"
  fault "$1: does not play (${now:-no player})"
}

set_decoding() {
  local uid
  adb shell am force-stop "$PKG"
  uid=$(on_phone "stat -c %u /data/data/$PKG")
  echo "{\"decoding\":\"$1\"}" > "$work/settings.json"
  adb push "$work/settings.json" /data/local/tmp/settings.json > /dev/null
  on_phone "mkdir -p /data/data/$PKG/files && cp /data/local/tmp/settings.json /data/data/$PKG/files/settings.json && chown -R $uid:$uid /data/data/$PKG/files && restorecon -R /data/data/$PKG"
}

check_formats() {
  local how file name
  for how in SOFTWARE AUTO; do
    set_decoding "$how"
    printf '\n%s\n\n| Video | Result | Decoded |\n|---|---|---|\n' "$how" >> "$OUT/plays.md"
    for file in "$work"/videos/*; do
      name=$(basename "$file")
      adb logcat -c || true
      adb shell am start -a android.intent.action.VIEW -d "file://$MOVIES/$name" -t 'video/*' -n "$PLAYER" > /dev/null
      plays "$name" "$how-$name"
      adb logcat -d >> "$OUT/app.log"
    done
    adb shell am force-stop "$PKG"
  done
}

# Taps what has this text or description. The last one if there are several, or the first with WHICH=head.
tap() {
  local bounds
  adb shell rm -f /data/local/tmp/ui.xml
  adb shell uiautomator dump /data/local/tmp/ui.xml > /dev/null 2>&1 || true
  bounds=$(on_phone 'cat /data/local/tmp/ui.xml 2>/dev/null' | grep -oE "(text|content-desc)=\"$1\"[^>]*bounds=\"[^\"]*\"" | "${WHICH:-tail}" -n 1 |
    grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | tr '[],' '   ') || true
  if [ -z "$bounds" ]; then
    fault "There is no \"$1\" to tap"
    shot "missing-$(echo "$1" | tr -c 'A-Za-z0-9\n' '-')"
    return 0
  fi
  # shellcheck disable=SC2086
  set -- $bounds
  adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2))
}

pause() { adb shell input keyevent MEDIA_PAUSE; sleep 1; }

check_screens() {
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 6
  shot 1-home
  tap 'Blue Planet'
  sleep 3
  shot 2-show
  tap 'Play episode 1'
  sleep 1
  plays 'An episode' 3-playing
  # The middle of the screen brings the buttons
  pause
  adb shell input tap 1200 300
  sleep 1
  shot 4-buttons
  tap 'Subtitles and sound'
  sleep 2
  shot 5-subtitles
  tap 'Sound'
  sleep 1
  shot 6-sound
  tap 'Clearer'
  tap 'Even volume'
  sleep 1
  tap 'Close'
  sleep 1
  adb shell input keyevent MEDIA_PLAY
  sleep 4
  plays 'With clearer voices' 7-filters
  pause
  adb shell input tap 1200 300
  sleep 1
  tap 'More'
  sleep 2
  shot 8-more
  tap 'Chapters'
  sleep 2
  shot 9-chapters
  tap 'A long way'
  sleep 3
  local at
  at=$(state)
  if [ "${at#* }" -lt 29000 ] || [ "${at#* }" -gt 45000 ]; then fault "The chapter begins at 30 s, but the player is at $at"; fi
  # A finger that stays on the timeline
  adb shell input tap 1200 300
  sleep 1
  (adb shell input swipe 400 960 1500 960 6000 || true) &
  sleep 4
  shot 10-preview
  wait $! || true
  sleep 2
  shot 11-after-preview
  # Skipping back shows subtitles
  adb shell input keyevent MEDIA_PLAY
  sleep 2
  adb shell 'input tap 300 400; input tap 300 400'
  sleep 2
  shot 12-what-did-they-say
  adb shell input swipe 300 700 300 400 400
  shot 13-brightness
  adb shell input keyevent HOME
  sleep 3
  shot 14-floating
  if ! on_phone 'dumpsys activity activities' | grep -q 'mode=pinned'; then fault 'No floating window opened'; fi
  plays 'In the floating window' 15-floating
  adb shell am start -n "$PKG/.MainActivity" > /dev/null
  sleep 3
  shot 16-home-and-floating
  adb shell am force-stop "$PKG"
  # Goes on where it was left
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 5
  shot 17-home-again
  tap 'Settings'
  sleep 2
  shot 18-settings
  tap 'Back'
  sleep 1
  tap 'Movies'
  sleep 3
  shot 19-folder
  adb shell input keyevent BACK
  sleep 1
  tap 'Camera'
  sleep 3
  tap '25 Dec 2026, 14:30'
  sleep 2
  plays 'An upright video' 20-upright
  pause
  adb shell input tap 540 500
  sleep 1
  tap 'More'
  sleep 2
  shot 21-upright-more
  tap 'About this video'
  sleep 2
  shot 22-details
  adb shell am force-stop "$PKG"
  # The end of one episode leads to the next
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 4
  tap 'Blue Planet'
  sleep 2
  WHICH=head tap 'Episode 1'
  sleep 5
  pause
  adb shell input tap 1200 300
  sleep 1
  adb shell input tap 2230 960
  sleep 1
  adb shell input keyevent MEDIA_PLAY
  sleep 5
  shot 23-next
  sleep 12
  shot 24-second-episode
  if ! on_phone 'logcat -d -s Mira:I' | grep -q 'opened Blue.Planet.S01E02'; then fault 'The second episode did not follow the first'; fi
  adb shell am force-stop "$PKG"
  adb shell cmd uimode night no > /dev/null
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 5
  shot 25-home-light
}

if ! command -v ffmpeg > /dev/null; then sudo apt-get update -qq && sudo apt-get install -y -qq ffmpeg > /dev/null; fi
if [ "$PART" = formats ]; then make_formats & else make_story & fi
making=$!
start_phone
wait "$making"
put_videos
adb install -r "$apk" > /dev/null
adb shell pm grant "$PKG" android.permission.READ_MEDIA_VIDEO
adb shell cmd uimode night yes > /dev/null
adb logcat -G 8M || true
if [ "$PART" = formats ]; then check_formats; else check_screens; fi
adb logcat -d > "$OUT/log.txt"
cat "$OUT/log.txt" "$OUT/app.log" 2> /dev/null > "$work/all.log" || true
grep -E "ANR in $PKG|FATAL EXCEPTION|Fatal signal" "$work/all.log" | sort -u | while read -r line; do fault "$line"; done
if [ -s "$wrong" ]; then
  echo '::error::The app does not work as it should:'
  cat "$wrong"
  exit 1
fi
echo 'Everything works.'
