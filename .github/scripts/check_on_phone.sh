#!/usr/bin/env bash
# Tries the app on an emulated phone with videos made here. Fails if one doesn't play, or if the app crashes or freezes.
#
# Usage: check_on_phone.sh <apk>
# PART says what to do: "formats" plays videos of many kinds, "screens" uses the app and saves pictures of it,
# "more" tries the picture, the sound without one, the timer and the repeating,
# "learn" goes from line to line, and tries bookmarks, silence, links, collections and the lock,
# "pc" plays videos from a PC that shares a folder,
# "hdr" shows a video in HDR, "posters" finds some for films and shows, which needs the internet,
# "look" goes through the states of the screens, plays links, and tries large letters, small screens and other colours,
# "many" fills the phone with 5000 videos,
# "load" downloads files and streams from a server on this computer, and looks whether everything arrived,
# "extras" tries what is under "More" and in the settings, and measures how fast the app is.
# Writes everything to $OUT (default: phone).
set -euo pipefail

apk="$1"
OUT="${OUT:-phone}"
# "pc-2" does the same as "pc", to try something several times at once
PART="${PART:-formats}"
PART="${PART%%-*}"
PKG=com.mira.player
PLAYER="$PKG/$PKG.player.PlayerActivity"
MOVIES=/sdcard/Movies
# Without Google's apps, which keep a small computer busy
IMAGE='system-images;android-34;default;x86_64'
export ANDROID_AVD_HOME="$HOME/.android/avd"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
work=$(mktemp -d)
mkdir -p "$OUT" "$ANDROID_AVD_HOME" "$work/videos"
wrong="$OUT/wrong.txt"

fault() { echo "$1" | tee -a "$wrong"; }

# A phone that no longer answers would keep everything waiting. Then what it is stuck in is written down, and that was it
adb() {
  local code=0
  timeout 120 adb "$@" || code=$?
  if [ $code != 124 ]; then return $code; fi
  {
    echo "== $(date -u +%T) no answer to: adb $*"
    timeout 20 adb shell 'uptime; ps -A -o STAT,PID,PPID,WCHAN:30,ARGS | grep -E "^(D|T|Z)|mira|system_server|vold"' || echo 'not even to this'
    timeout 20 adb shell 'for p in $(pidof com.mira.player); do for t in /proc/$p/task/*; do echo "$(cat $t/comm): $(cat $t/wchan) $(grep State $t/status)"; done; done' || true
    timeout 20 adb shell 'dumpsys -t 10 activity activities | head -60' || true
    timeout 20 adb shell 'dumpsys -t 10 window | grep -E "mCurrentFocus|mFocusedApp"' || true
  } >> "$OUT/stuck.txt" 2>&1
  timeout 60 adb logcat -d > "$OUT/log.txt" 2> /dev/null || true
  timeout 60 adb pull /data/anr "$OUT/anr" > /dev/null 2>&1 || true
  fault "The phone no longer answers (adb $*)" >&2
  kill -TERM $$
}

start_phone() {
  echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm4all.rules > /dev/null
  sudo udevadm control --reload-rules
  sudo udevadm trigger --name-match=kvm
  (yes || true) | sdkmanager --install emulator platform-tools "$IMAGE" > /dev/null
  echo no | avdmanager create avd --force -n phone -k "$IMAGE" -d pixel_7 > /dev/null
  # What it would take otherwise is more than the computer has
  sed -i '/^disk.dataPartition.size/d' "$ANDROID_AVD_HOME/phone.avd/config.ini"
  echo 'disk.dataPartition.size=3G' >> "$ANDROID_AVD_HOME/phone.avd/config.ini"
  emulator -avd phone -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 3072 -cores "$(nproc)" > "$OUT/emulator.log" 2>&1 &
  local emulator=$!
  sleep 5
  if ! kill -0 "$emulator" 2> /dev/null; then
    tail -5 "$OUT/emulator.log"
    exit 1
  fi
  timeout 300 adb wait-for-device
  timeout 300 bash -c 'until [ "$(adb shell getprop sys.boot_completed | tr -d "\r")" = 1 ]; do sleep 2; done'
  adb root > /dev/null
  adb wait-for-device
  # Nothing of the phone's own may stand in front of the app
  adb shell settings put secure immersive_mode_confirmations confirmed
  adb shell settings put global hide_error_dialogs 1
  sleep 8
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
  if [ "$PART" = extras ]; then
    printf ';FFMETADATA1\n[CHAPTER]\nTIMEBASE=1/1\nSTART=0\nEND=26\ntitle=Intro\n[CHAPTER]\nTIMEBASE=1/1\nSTART=26\nEND=60\ntitle=Part one\n' > "$work/intro.txt"
    ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=s=960x720:r=25:d=60' -f lavfi -i 'sine=f=330:d=60' -i "$work/intro.txt" -map 0 -map 1 -map_metadata 2 \
      -pix_fmt yuv420p -c:v libx264 -preset veryfast -c:a aac "$work/videos/With intro.mkv" < /dev/null
  fi
  if [ "$PART" = more ]; then
    printf '1\n00:00:01,000 --> 00:00:58,000\nAnd what is said in German\n' > "$work/german.srt"
    ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=s=1280x536:r=25:d=60,pad=1280:720:0:92' -f lavfi -i 'sine=f=330:d=60' -i "$work/words.srt" -i "$work/german.srt" \
      -map 0 -map 1 -map 2 -map 3 -pix_fmt yuv420p -c:v libx264 -preset veryfast -c:a aac -c:s srt -metadata:s:s:0 language=eng -metadata:s:s:1 language=deu \
      -t 60 "$work/videos/Two languages.mkv" < /dev/null
  fi
  if [ "$PART" = hdr ]; then
    local pq='colorprim=bt2020:transfer=smpte2084:colormatrix=bt2020nc:max-cll=1000,400:hdr10=1:log-level=error'
    ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=s=1280x720:r=25:d=90' -f lavfi -i 'sine=f=330:d=90' \
      -vf 'drawbox=100:540:200:160:0x828282:fill,drawbox=366:540:200:160:0x949494:fill,drawbox=633:540:200:160:0xC0C0C0:fill,scale=out_color_matrix=bt2020nc,format=yuv420p10le' \
      -c:v libx265 -preset ultrafast -x265-params "$pq" -color_primaries bt2020 -color_trc smpte2084 -colorspace bt2020nc -c:a aac "$work/videos/Shining Sea (2024).mkv" < /dev/null
  fi
  if [ "$PART" = posters ]; then
    # Long enough for films, and small
    local long=(-hide_banner -loglevel error -y -f lavfi -i 'testsrc2=s=320x180:r=1:d=3000' -pix_fmt yuv420p -c:v libx264 -preset ultrafast)
    ffmpeg "${long[@]}" "$work/videos/Night.of.the.Living.Dead.1968.1080p.BluRay.mkv" < /dev/null
    cp "$work/videos/Night.of.the.Living.Dead.1968.1080p.BluRay.mkv" "$work/videos/Metropolis.1927.mkv"
    cp "$work/videos/Metropolis.1927.mkv" "$work/videos/holiday in rome.mkv"
    make 'Breaking.Bad.S01E01.720p.mkv' 20 -c:v libx264 -c:a aac
    make 'Breaking.Bad.S01E02.720p.mkv' 20 -c:v libx264 -c:a aac
  fi
  if [ "$PART" = learn ]; then
    # Loud for five seconds, then silent for a long time
    ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=s=640x360:r=25:d=120' -f lavfi -i 'sine=f=330:d=120' -af "volume=0:enable='gt(t,5)'" \
      -map 0 -map 1 -pix_fmt yuv420p -c:v libx264 -preset veryfast -c:a aac "$work/videos/Silence.mp4" < /dev/null
  fi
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
  ffmpeg -hide_banner -loglevel error -i "$1" -vf "crop=${CROP:-iw/2:ih/2},signalstats,metadata=print:file=-" -f null - < /dev/null | sed -n 's/.*SATAVG=//p' | head -1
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
          echo "| $1 | plays | $(on_phone 'logcat -d -s Mira:I' | grep ': opened' | tail -1 | sed 's/.*: picture/picture/')$(on_phone 'logcat -d -s Mira:W' | grep -q 'chip got stuck' && echo ', software took over') |" | tee -a "$OUT/plays.md"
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
# Writes down what is on the screen. Afterwards Android's tool locks the phone the way it was turned just then, which in a video
# is sideways. So back to upright, which a video doesn't care about
look() {
  adb shell 'uiautomator dump /data/local/tmp/ui.xml; settings put system user_rotation 0' > /dev/null 2>&1 || true
}

# Until the player has gone from the screen. Nobody can tap what isn't there yet
closed() {
  local try
  for try in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
    if ! on_phone 'dumpsys window' | grep mCurrentFocus | grep -qE 'PlayerActivity|null'; then return 0; fi
    sleep 0.2
  done
  fault 'The player does not close'
}

tap() {
  local bounds wanted="$1"
  adb shell rm -f /data/local/tmp/ui.xml
  look
  bounds=$(on_phone 'cat /data/local/tmp/ui.xml 2>/dev/null' | grep -oE "(text|content-desc)=\"$1\"[^>]*bounds=\"[^\"]*\"" | "${WHICH:-tail}" -n 1 |
    grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | tr '[],' '   ') || true
  # Further down the page, or the panel at the side
  if [ -z "$bounds" ] && [ "${DEEPER:-0}" -lt 3 ]; then
    if [[ "$(on_phone 'dumpsys window displays' | grep -m 1 -o 'cur=[0-9]*x[0-9]*')" == cur=2* ]]; then adb shell input swipe 2100 900 2100 500 500; else adb shell input swipe 540 1700 540 1100 500; fi
    sleep 1
    DEEPER=$((${DEEPER:-0} + 1)) tap "$wanted"
    return
  fi
  if [ -z "$bounds" ]; then
    fault "There is no \"$1\" to tap"
    shot "missing-$(echo "$1" | tr -c 'A-Za-z0-9\n' '-')"
    return 0
  fi
  # shellcheck disable=SC2086
  set -- $bounds
  local x=$((($1 + $3) / 2)) y=$((($2 + $4) / 2))
  # What is behind the phone's own bar can be seen but not touched. Then up with it, once
  if [ $y -gt 2260 ] && [ "${AGAIN:-}" != yes ]; then
    adb shell input swipe 540 1700 540 1000 600
    sleep 1
    AGAIN=yes tap "$wanted"
    return
  fi
  if [ "${HOLD:-}" = yes ]; then adb shell input swipe $x $y $x $y 900; else adb shell input tap $x $y; fi
}

hold() { HOLD=yes tap "$1"; }

# <percent> taps the timeline there. <percent> <percent> <ms> drags from one place to the other
timeline() {
  local place from to y
  look
  place=$(on_phone 'cat /data/local/tmp/ui.xml' | grep -oE 'content-desc="Timeline"[^>]*bounds="[^"]*"' | grep -oE '[0-9]+' | tail -4 | tr '\n' ' ')
  if [ -z "$place" ]; then
    fault 'There is no timeline'
    return 0
  fi
  read -r from y to _ <<< "$place"
  y=$((y + 60))
  if [ $# = 1 ]; then
    adb shell input tap $((from + (to - from) * $1 / 100)) $y
  else
    adb shell input swipe $((from + (to - from) * $1 / 100)) $y $((from + (to - from) * $2 / 100)) $y "$3" || true
  fi
}

pause() { adb shell input keyevent MEDIA_PAUSE; sleep 1; }

# Brings the buttons of the player. A tap hides them if they are there already. <x> <y> of a free place
buttons() {
  local try
  pause
  for try in 1 2 3; do
    if reads 'More'; then return 0; fi
    adb shell input tap "${1:-1200}" "${2:-300}"
    sleep 1
  done
  if ! reads 'More'; then fault 'The buttons do not come'; fi
}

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
  buttons
  shot 4-buttons
  tap 'Subtitles and sound'
  sleep 2
  shot 5-subtitles
  tap 'Sound'
  sleep 1
  shot 6-sound
  tap 'Clearer'
  adb shell input swipe 2000 950 2000 400 400
  sleep 1
  tap 'Even volume'
  sleep 1
  tap 'Close'
  sleep 1
  adb shell input keyevent MEDIA_PLAY
  sleep 4
  plays 'With clearer voices' 7-filters
  buttons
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
  buttons
  timeline 20 70 6000 &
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
  if ! floats; then fault 'No floating window opened'; fi
  # It is in the lower right
  CROP=iw*0.4:ih*0.1:iw*0.5:ih*0.82 plays 'In the floating window' 15-floating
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
  buttons 540 500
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
  buttons
  timeline 95
  sleep 1
  adb shell input keyevent MEDIA_PLAY
  sleep 5
  shot 23-next
  sleep 12
  shot 24-second-episode
  if ! on_phone 'logcat -d -s Mira:I' | grep -q 'opened Blue.Planet.S01E02'; then fault 'The second episode did not follow the first'; fi
  adb shell am force-stop "$PKG"
  put_data settings.json '{"look":"LIGHT"}'
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 5
  shot 25-home-light
}

floats() {
  local try
  for try in 1 2 3 4 5 6 7 8; do
    if on_phone 'dumpsys activity activities' > "$work/activities.txt" && grep -qiE 'pinned|mode=picture' "$work/activities.txt"; then return 0; fi
    sleep 1
  done
  return 1
}

# Waits until the phone asks for the PIN, and gives it
unlock() {
  local try window=''
  for try in 1 2 3 4 5 6 7 8 9 10; do
    window=$(on_phone 'dumpsys window' | grep -m 1 mCurrentFocus || true)
    if [[ "$window" != *"$PKG"* && "$window" != *null* && "$window" != *auncher* ]]; then break; fi
    sleep 1
  done
  echo "Asks for the PIN:$window" | tee -a "$OUT/positions.txt"
  sleep 1
  adb shell input text 1111
  adb shell input keyevent ENTER
  sleep 4
}

# Whether this text is on the screen. Private pages can't be photographed, but read by the tests.
reads() {
  adb shell rm -f /data/local/tmp/ui.xml
  look
  on_phone 'cat /data/local/tmp/ui.xml 2>/dev/null' | grep -cE "(text|content-desc)=\"$1\"" > /dev/null
}

# <text> <what it means if it isn't there>
expect() {
  local try
  for try in 1 2 3 4; do
    if reads "$1"; then return 0; fi
    sleep 1
  done
  shot "missing-$(echo "$1" | tr -c 'A-Za-z0-9\n' '-')"
  fault "$2"
}

# <from s> <to s> <what should have led there>
is_at() {
  local at
  at=$(state)
  at="${at#* }"
  echo "$3: at ${at:-nowhere} ms" | tee -a "$OUT/positions.txt"
  if [ "${at:-0}" -lt $(($1 * 1000)) ] || [ "${at:-0}" -gt $(($2 * 1000)) ]; then fault "$3 should lead to between $1 and $2 s, but it is at ${at:-nowhere} ms"; fi
}

# <name of the file> <JSON>
put_data() {
  local uid
  uid=$(on_phone "stat -c %u /data/data/$PKG")
  echo "$2" > "$work/data.json"
  adb push "$work/data.json" /data/local/tmp/data.json > /dev/null
  on_phone "mkdir -p /data/data/$PKG/files && cp /data/local/tmp/data.json /data/data/$PKG/files/$1 && chown -R $uid:$uid /data/data/$PKG/files && restorecon -R /data/data/$PKG"
}

open_video() {
  adb shell am start -a android.intent.action.VIEW -d "'file://$1'" -t 'video/*' -n "$PLAYER" > /dev/null
}

started() { on_phone 'logcat -d -s Mira:I' | grep -c 'first picture after' || true; }

# Waits until so many videos have shown their first picture
first_picture() {
  local try
  for try in $(seq 30); do
    if [ "$(started)" -ge "$1" ]; then return 0; fi
    sleep 0.5
  done
  fault "Video $1 showed no picture in time"
}

middle() { sort -n | awk '{ all[NR] = $1 } END { print all[int((NR + 1) / 2)] }'; }

check_speed() {
  local n
  for n in 1 2 3 4 5; do
    adb shell am force-stop "$PKG"
    sleep 2
    on_phone "am start -W -n $PKG/.MainActivity" | sed -n 's/^TotalTime: //p' >> "$work/opens.txt"
    sleep 4
  done
  adb logcat -c || true
  for n in 1 2 3 4 5; do
    open_video "$MOVIES/Inception.2010.1080p.BluRay.mkv"
    first_picture "$n"
    sleep 2
    adb shell input keyevent BACK
    sleep 2
  done
  on_phone 'logcat -d -s Mira:I' | sed -n 's/.*\(first picture after .*\)/\1/p' > "$OUT/starts.txt"
  cat "$OUT/starts.txt"
  on_phone 'logcat -d -s Mira:I' | sed -n 's/.*first picture after \([0-9]*\) ms.*/\1/p' > "$work/starts.txt"
  {
    echo '| What | Middle of 5, on a computer that plays phone |'
    echo '|---|---|'
    echo "| The app opens | $(middle < "$work/opens.txt") ms |"
    echo "| The first picture of a video | $(middle < "$work/starts.txt") ms |"
  } | tee "$OUT/speed.md"
  # One closed and the next opened at once, as fast as fingers are. The last one has to play
  open_video "$MOVIES/Inception.2010.1080p.BluRay.mkv"
  sleep 1
  adb shell input keyevent BACK
  closed
  open_video "$MOVIES/Inception.2010.1080p.BluRay.mkv"
  sleep 1
  adb shell input keyevent BACK
  closed
  open_video "$MOVIES/Series/Blue.Planet.S01E02.1080p.x264.mkv"
  plays 'Opened right after another' 0-one-after-another
  if [ "$(middle < "$work/opens.txt")" -gt 4000 ]; then fault 'The app takes too long to open'; fi
  if [ ! -s "$work/starts.txt" ]; then fault 'No video showed a first picture'; elif [ "$(middle < "$work/starts.txt")" -gt 8000 ]; then fault 'Videos take too long to start'; fi
  # How long all of it takes depends on this computer, which has no graphics chip and is shared with others. What the app itself
  # is to blame for doesn't: waiting although everything is ready, or being given another screen on the way
  sed -n 's/.*engine \([0-9]*\), asked \([0-9]*\).*/\1 \2/p' "$OUT/starts.txt" | while read -r ready asked; do
    if [ $((asked - ready)) -gt 1000 ]; then fault "The engine was ready after $ready ms, but the video was only asked for after $asked ms"; fi
  done
  if grep 'screen gone' "$OUT/starts.txt"; then fault 'A video lost its screen while it started'; fi
}

check_extras() {
  local one="Blue.Planet.S01E01.1080p.x264.mkv" size film="$MOVIES/Inception.2010.1080p.BluRay.mkv"
  check_speed
  adb shell am force-stop "$PKG"

  # Left five days ago
  size=$(stat -c %s "$work/videos/$one")
  put_data seen.json "{\"$one|$size\":{\"positionMs\":92000,\"durationMs\":120000,\"at\":$((($(date +%s) - 5 * 86400) * 1000))}}"
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 4
  tap 'Blue Planet'
  sleep 2
  local before
  before=$(started)
  tap 'Continue episode 1'
  first_picture $((before + 1))
  pause
  shot 1-where-was-i
  tap '5 days ago. Where was I[?]'
  sleep 2
  pause
  is_at 30 60 'Where was I?'
  shot 2-recap
  tap 'Back to where I was'
  sleep 2
  is_at 91 115 'Back to where I was'

  # What was said
  buttons
  tap 'Subtitles and sound'
  sleep 1
  tap 'Search what was said'
  sleep 3
  shot 3-what-was-said
  tap 'A word you remember' || true
  adb shell input text later
  sleep 2
  shot 4-search
  if reads 'The first thing that is said'; then fault 'The search shows what does not fit'; fi
  tap 'And what is said later'
  sleep 2
  is_at 30 36 'A line of the search'

  # An intro that is marked by hand
  put_intro_by_hand
  adb shell am force-stop "$PKG"

  # An intro that the chapters know, and the light around the picture
  put_data settings.json '{"glow":true}'
  open_video "$MOVIES/With intro.mkv"
  sleep 9
  buttons
  sleep 3
  shot 6-skip-and-glow
  local bar
  bar=$(ffmpeg -hide_banner -loglevel error -i "$OUT/6-skip-and-glow.png" -vf 'crop=60:ih/2:140:ih/4,signalstats,metadata=print:file=-' -f null - < /dev/null | sed -n 's/.*YAVG=//p' | head -1)
  echo "The bar next to the picture has a brightness of $bar" | tee -a "$OUT/positions.txt"
  if ! python3 -c "import sys; sys.exit(0 if float('${bar:-0}') > 22 else 1)"; then fault "There is no light next to the picture (${bar:-none})"; fi
  tap 'Skip the intro'
  sleep 2
  is_at 25 40 'Skip the intro'
  adb shell am force-stop "$PKG"

  # Two of the same
  adb shell "cp '$film' /sdcard/DCIM/Camera/Copy.mkv"
  adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null 2>&1 || true
  sleep 3
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 4
  tap 'Settings'
  sleep 2
  shot 7-settings
  tap 'Clean up'
  sleep 2
  tap 'Twice'
  sleep 2
  tap 'Pick all but one of each'
  sleep 1
  shot 8-clean-up
  expect 'Delete 1 video, .*' 'Clean up does not offer to delete the copy'
  tap 'Delete 1 video, .*'
  sleep 3
  shot 9-android-asks
  tap '[Aa][Ll][Ll][Oo][Ww]'
  sleep 4
  if [ "$(on_phone "ls '$film' /sdcard/DCIM/Camera/Copy.mkv 2>/dev/null | wc -l")" != 1 ]; then fault 'Not exactly one of two copies was deleted'; fi
  adb shell am force-stop "$PKG"

  check_private
}

hangs() { on_phone 'logcat -d -s Mira:E' | grep 'the engine hangs' || true; }

check_more() {
  local bars="$MOVIES/Two languages.mkv" at before
  # Black bars, and a second language
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 3
  adb shell am force-stop "$PKG"
  put_data settings.json '{"cutBars":true}'
  open_video "$bars"
  plays 'With black bars' 1-with-bars
  sleep 6
  shot 2-without-bars
  if ! on_phone 'logcat -d -s Mira:I' | grep -q 'without the black bars: 1280x5'; then fault 'The black bars were not cut off'; fi
  buttons
  tap 'Subtitles and sound'
  sleep 1
  tap 'English'
  sleep 1
  tap 'Learn a language'
  sleep 1
  tap 'German'
  sleep 1
  shot 3-second-language
  tap 'Close'
  sleep 1
  shot 4-two-languages

  # How the picture looks
  buttons
  tap 'More'
  sleep 1
  shot 5-more
  tap 'Picture'
  sleep 1
  # This phone has no graphics chip, so with this one picture takes it seconds. Only here may the engine be that slow
  hangs > "$work/hangs-before"
  tap 'Anime'
  sleep 1
  tap 'Strong'
  sleep 2
  shot 6-picture
  tap 'Close'
  adb shell input keyevent MEDIA_PLAY
  sleep 3
  plays 'Sharper and warmer' 7-sharper-and-warmer
  if on_phone 'logcat -d -s mpv' | grep -iE 'shader.*(error|fail)|error.*shader'; then fault 'A filter for the picture does not work'; fi
  adb shell am force-stop "$PKG"
  hangs | grep -vxFf "$work/hangs-before" > "$work/hangs-excused" || true
  put_data settings.json '{}'

  # A picture for the gallery, and the sound alone
  open_video "$MOVIES/Series/Blue.Planet.S01E01.1080p.x264.mkv"
  plays 'Before the snapshot' 8-before
  buttons
  tap 'More'
  sleep 1
  tap 'Snapshot'
  sleep 3
  shot 9-snapshot
  if ! on_phone 'ls /sdcard/Pictures/Mira/' | grep -q 'Blue Planet'; then fault 'The snapshot is not in the gallery'; else adb pull /sdcard/Pictures/Mira "$OUT/Mira" > /dev/null || true; fi
  tap 'Sound only'
  sleep 1
  tap 'Close'
  sleep 1
  adb shell input keyevent MEDIA_PLAY
  sleep 1
  shot 10-sound-only
  adb shell input keyevent HOME
  sleep 3
  before=$(state)
  sleep 5
  at=$(state)
  echo "Sound only, in the background: $before, then $at" | tee -a "$OUT/positions.txt"
  if [[ "$at" != PLAYING* ]] || [ "${at#* }" -le "$((${before#* } + 2000))" ]; then fault 'The sound does not go on in the background'; fi
  adb shell cmd statusbar expand-notifications
  sleep 2
  shot 11-notification
  adb shell cmd statusbar collapse
  sleep 1
  adb shell am start -n "$PLAYER" > /dev/null
  sleep 3
  tap 'Sound only. Tap for the picture'
  sleep 3
  plays 'The picture is back' 12-picture-again

  # Louder than loud
  adb shell media volume --stream 3 --set 15 > /dev/null 2>&1 || true
  (adb shell input swipe 2000 900 2000 300 3000 || true) &
  sleep 2
  shot 13-louder
  wait $! || true

  # Again and again
  buttons
  tap 'More'
  sleep 1
  tap 'Repeat'
  sleep 1
  adb shell input keyevent MEDIA_PLAY
  sleep 1
  tap 'Begin the part here[^"]*'
  before=$(state)
  before="${before#* }"
  sleep 3
  tap 'End it here[^"]*'
  sleep 15
  shot 14-repeat
  is_at $((before / 1000 - 4)) $((before / 1000 + 14)) 'Repeating'
  tap 'Save this part as a video'
  sleep 6
  if ! on_phone 'ls /sdcard/Movies/Mira/' | grep -q 'Blue Planet.*mp4'; then
    fault 'The clip was not saved'
  else
    adb pull /sdcard/Movies/Mira "$OUT/clips" > /dev/null || true
    ffprobe -v error -show_entries stream=codec_name,duration -of csv=p=0 "$OUT"/clips/*.mp4 | sed 's/^/The clip has /' | tee -a "$OUT/positions.txt"
    if ! ffmpeg -v error -xerror -i "$(ls "$OUT"/clips/*.mp4 | head -1)" -f null - < /dev/null; then fault 'The clip is damaged'; fi
  fi
  tap 'Stop repeating'
  sleep 1
  tap 'Back'
  sleep 1

  # Until the end, and no further
  tap 'Sleep'
  sleep 1
  shot 15-sleep
  tap 'When this video ends'
  sleep 1
  buttons
  timeline 95
  sleep 1
  adb shell input keyevent MEDIA_PLAY
  sleep 14
  shot 16-asleep
  if on_phone 'logcat -d -s Mira:I' | grep -q 'opened Blue.Planet.S01E02'; then fault 'The next episode started although one sleeps'; fi
  adb shell am force-stop "$PKG"

}

# The other half of it, on a phone of its own
check_learn() {
  local at before
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 3
  adb shell am force-stop "$PKG"

  # Line by line
  put_data settings.json '{"learn":true}'
  before=$(started)
  open_video "$MOVIES/Series/Blue.Planet.S01E02.1080p.x264.mkv"
  first_picture $((before + 1))
  sleep 4
  adb shell input swipe 1500 400 700 400 300
  sleep 2
  pause
  sleep 1
  is_at 30 40 'A swipe to the next line'
  shot 17-line-by-line
  expect 'later' 'The words of the line can not be tapped'
  tap 'later'
  sleep 3
  shot 18-look-up
  adb shell am start -n "$PLAYER" > /dev/null
  sleep 2
  buttons 1200 200
  tap 'More'
  sleep 1
  tap 'Bookmarks'
  sleep 1
  tap 'Mark 0:3.'
  sleep 1
  shot 19-bookmarks
  expect 'Bookmark' 'The bookmark is not there'
  adb shell am force-stop "$PKG"

  # Where nothing is to be heard
  put_data settings.json '{"skipSilence":true}'
  before=$(started)
  open_video "$MOVIES/Silence.mp4"
  first_picture $((before + 1))
  sleep 14
  is_at 24 100 'Fourteen seconds with silence skipped'
  adb shell am force-stop "$PKG"

  # An address in the search field, and a video for later
  put_data settings.json '{}'
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 4
  tap 'Search your videos'
  adb shell input text 'https://example.org/a.mp4'
  sleep 2
  expect 'Play this link' 'A link can not be played'
  adb shell am force-stop "$PKG"
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 4
  if on_phone 'dumpsys input_method' | grep -q 'mInputShown=true'; then
    shot keyboard-by-itself
    fault 'The keyboard comes although nobody asked for it'
    adb shell input keyevent BACK
    sleep 1
  fi
  tap 'Movies'
  sleep 2
  hold 'Inception .2010.'
  sleep 2
  tap 'Watch later'
  sleep 2
  adb shell input keyevent BACK
  sleep 1
  shot 20-watch-later
  expect 'Watch later' 'The video for later is not on the first page'
  tap 'Movies'
  sleep 2
  hold 'Inception .2010.'
  sleep 2
  tap 'Collections'
  sleep 2
  tap 'New collection'
  adb shell input text 'Rainy%sdays'
  sleep 1
  shot 22-collections
  tap 'Add'
  sleep 2
  adb shell input keyevent BACK
  sleep 1
  tap 'Rainy days'
  sleep 2
  shot 23-collection
  expect 'Delete the collection' 'The collection does not open'
  expect 'Inception .2010.' 'The video is not in its collection'
  adb shell input keyevent BACK
  sleep 1
  adb shell input swipe 540 900 540 2000 300
  sleep 1
  tap 'Settings'
  sleep 1
  adb shell input swipe 540 1900 540 500 500
  sleep 1
  shot 21-settings-below
  adb shell am force-stop "$PKG"
  check_lock
}

# The whole app behind the lock of the phone
check_lock() {
  adb shell locksettings set-pin 1111 > /dev/null
  put_data settings.json '{"lock":true}'
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 3
  if reads 'Search your videos'; then fault 'The app opens although it is locked'; fi
  unlock
  expect 'Search your videos' 'The app does not open after unlocking'
  adb shell input keyevent HOME
  sleep 3
  adb shell am start -n "$PKG/.MainActivity" > /dev/null
  expect 'Search your videos' 'The app locks although one was only away for a moment'
  adb shell input keyevent HOME
  sleep 65
  adb shell am start -n "$PKG/.MainActivity" > /dev/null
  sleep 3
  if reads 'Search your videos'; then fault 'The app stays open however long one is away'; fi
  unlock
  expect 'Search your videos' 'The app does not open again after unlocking'
  adb shell am force-stop "$PKG"
  # What another app hands over needs no lock
  open_video "$MOVIES/Inception.2010.1080p.BluRay.mkv"
  sleep 8
  local at
  at=$(state)
  if [[ "$at" != PLAYING* ]]; then fault "A video from another app does not play while the app is locked (${at:-no player})"; fi
  adb shell am force-stop "$PKG"
  adb shell locksettings clear --old 1111 > /dev/null || true
}

put_intro_by_hand() {
  buttons
  tap 'More'
  sleep 1
  tap 'Skip the intro'
  sleep 1
  tap 'It begins here[^"]*'
  sleep 1
  shot 5-mark-the-intro
  expect 'Marked at 0:3.' 'The beginning of the intro was not marked'
}

# This computer is the PC. The phone reaches it as 10.0.2.2
share_videos() {
  sudo apt-get install -y -qq samba > /dev/null
  sudo mkdir -p /srv/films/Series /srv/other
  sudo cp "$work"/videos/*Planet* /srv/films/Series/
  sudo cp "$work/videos/Inception.2010.1080p.BluRay.mkv" "/srv/films/Far.Away.2019.1080p.mkv"
  printf '1\n00:00:01,000 --> 00:00:58,000\nSaid far away\n' | sudo tee "/srv/films/Far.Away.2019.1080p.en.srt" > /dev/null
  # Too large to be kept in the phone as a whole
  ffmpeg -hide_banner -loglevel error -y -f lavfi -i "testsrc2=s=480x270:r=15:d=60" -f lavfi -i "sine=f=330:d=60" -shortest -pix_fmt yuv420p \
    -c:v rawvideo -c:a aac "$work/Long.Road.2020.mkv" < /dev/null
  sudo mv "$work/Long.Road.2020.mkv" /srv/films/
  echo 'no video' | sudo tee /srv/films/notes.txt > /dev/null
  sudo chmod -R a+rX /srv
  sudo tee /etc/samba/smb.conf > /dev/null <<'CONF'
[global]
netbios name = LIVINGROOM
map to guest = never
server min protocol = SMB2
[Films]
path = /srv/films
read only = yes
[Other things]
path = /srv/other
read only = yes
CONF
  sudo useradd -M anna
  printf 'secret1\nsecret1\n' | sudo smbpasswd -s -a anna > /dev/null
  sudo systemctl restart smbd nmbd
}

sign_in() {
  tap 'User name on the PC'
  adb shell input text anna
  sleep 1
  tap 'Password'
  adb shell input text "$1"
  sleep 1
  tap 'Sign in'
}

check_pc() {
  local before try at
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 4
  tap 'Settings'
  sleep 1
  tap 'Videos on your PC'
  sleep 8
  shot 1-found
  tap 'LIVINGROOM'
  sleep 2
  sign_in wrong
  sleep 4
  shot 2-wrong-password
  expect 'The PC doesn.t accept this name or password.' 'A wrong password is not called that'
  tap 'Not now'
  sleep 1
  tap 'LIVINGROOM'
  sleep 2
  sign_in secret1
  sleep 5
  shot 3-shares
  expect 'Films' 'The shared folders do not show'
  expect 'Other things' 'Not all shared folders show'
  if reads 'IPC.'; then fault 'What Windows shares for itself shows'; fi
  tap 'Films'
  sleep 6
  shot 4-folder
  expect 'Series' 'The folder on the PC does not show'
  before=$(started)
  tap 'Far Away .2019.'
  first_picture $((before + 1))
  plays 'From the PC' 5-far-away
  adb shell input tap 1200 300
  sleep 2
  shot 6-far-away-subtitles
  # Somewhere else in the file
  adb shell input keyevent MEDIA_FAST_FORWARD
  adb shell input keyevent MEDIA_FAST_FORWARD
  sleep 3
  is_at 24 59 'Skipping in a video on the PC'
  buttons
  tap 'Subtitles and sound'
  sleep 2
  shot 7-subtitles
  expect '[^"]*(SRT|srt)[^"]*' 'The subtitles next to the video on the PC are not there'
  adb shell input keyevent BACK
  sleep 1
  adb shell input keyevent BACK
  sleep 2
  tap 'Series'
  sleep 6
  shot 8-series
  tap 'Blue Planet, episode 2'
  sleep 8
  plays 'An episode from the PC' 9-episode
  adb shell input keyevent BACK
  sleep 2
  adb shell input keyevent BACK
  sleep 1
  # The PC stops answering while the app reads from it, and the app is ended. It has to open again all the same
  before=$(started)
  tap 'Long Road .2020.'
  first_picture $((before + 1))
  sudo pkill -STOP smbd
  sleep 3
  adb shell am force-stop "$PKG"
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  expect 'Search your videos' 'The app does not open again after it was ended while the PC did not answer'
  sudo pkill -CONT smbd
  sleep 2
  # The PC goes off in the middle of a video, and comes back
  tap 'LIVINGROOM'
  sleep 4
  tap 'Films'
  sleep 5
  before=$(started)
  tap 'Long Road .2020.'
  first_picture $((before + 1))
  sleep 2
  at=$(state)
  at="${at#* }"
  sudo systemctl stop smbd
  for try in $(seq 40); do
    if reads 'Your PC no longer answers.*'; then break; fi
    sleep 2
  done
  shot 10-gone-in-the-middle
  expect 'Your PC no longer answers.*' 'Nobody says that the PC went off in the middle of a video'
  sudo systemctl start smbd
  sleep 2
  before=$(started)
  tap 'Try again'
  first_picture $((before + 1))
  sleep 2
  is_at $((${at:-9000} / 1000)) 59 'Going on once the PC is back'
  plays 'After the PC came back' 11-goes-on
  adb shell input keyevent BACK
  sleep 2
  # The PC goes off
  sudo systemctl stop smbd
  adb shell am force-stop "$PKG"
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 4
  tap 'LIVINGROOM'
  sleep 8
  shot 12-pc-is-off
  expect 'The PC can.t be reached. Is it on, and on the same Wi-Fi.' 'Nobody says that the PC is off'
  sudo systemctl start smbd
  sleep 2
  tap 'Try again'
  sleep 5
  expect 'Films' 'The PC does not come back'
  adb shell input keyevent BACK
  sleep 1
  shot 13-home
}

check_private() {
  local film
  film=$(on_phone "ls /sdcard/Movies/Series/Blue.Planet.S01E03*")
  # Android ends the app when it is allowed more than before
  adb shell appops set --uid "$PKG" MANAGE_EXTERNAL_STORAGE allow
  sleep 4
  adb shell locksettings set-pin 1111 > /dev/null
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  expect 'Search your videos' 'The app does not come back'
  sleep 2
  tap 'Series'
  sleep 2
  hold 'Blue Planet, episode 3'
  sleep 2
  shot 10-options
  tap 'Make it private'
  sleep 4
  if on_phone "ls '$film' 2>/dev/null" | grep -q .; then fault 'The private video is still where everyone sees it'; fi
  if reads 'Blue Planet, episode 3'; then fault 'The private video is still in its folder'; fi
  adb shell input keyevent BACK
  sleep 1
  # Back to the top of the page
  adb shell input swipe 540 900 540 2000 300
  sleep 1
  tap 'Settings'
  sleep 1
  tap 'Private videos'
  sleep 3
  if reads 'Blue Planet, episode 3'; then fault 'The private videos can be seen without unlocking'; fi
  unlock
  expect 'Blue Planet, episode 3' 'The private video does not show after unlocking'
  tap 'Blue Planet, episode 3'
  sleep 6
  local at
  at=$(state)
  if [[ "$at" != PLAYING* ]]; then fault "The private video does not play (${at:-no player})"; fi
  adb shell input keyevent BACK
  sleep 2
  expect 'Blue Planet, episode 3' 'The private videos lock although one never left'
  adb shell input keyevent HOME
  sleep 2
  adb shell am start -n "$PKG/.MainActivity" > /dev/null
  sleep 3
  if reads 'Blue Planet, episode 3'; then fault 'The private videos stay open after leaving the app'; fi
  unlock
  hold 'Blue Planet, episode 3'
  sleep 2
  tap 'Put it back where it was'
  sleep 4
  if ! on_phone "ls '$film' 2>/dev/null" | grep -q .; then fault 'The private video did not come back'; fi
  adb shell locksettings clear --old 1111 > /dev/null || true
}

# <picture> <x> <y> prints how bright it is there, from 0 to 255
bright() {
  ffmpeg -hide_banner -loglevel error -i "$1" -vf "crop=40:40:$2:$3,format=gray,signalstats,metadata=print:file=-" -f null - < /dev/null | sed -n 's/.*YAVG=//p' | head -1
}

# The three grey fields of the HDR video: 100, 200 and 1000 nits
greys() {
  echo "$1: 100 nits $(bright "$OUT/$2.png" 460 880), 200 nits $(bright "$OUT/$2.png" 860 880), 1000 nits $(bright "$OUT/$2.png" 1260 880)" | tee -a "$OUT/positions.txt"
}

# What decodes the video, by what the app wrote down last
decoded() { on_phone 'logcat -d -s Mira:I' | sed -n 's/.*decoded by //p' | tail -1; }

# <name for the picture> <when>. The left half of the screen, because a panel may be at the right
has_picture() {
  local try seen
  for try in $(seq 15); do
    sleep 2
    shot "$1"
    seen=$(CROP=iw/3:ih/2:iw/8:ih/4 colour "$OUT/$1.png")
    if python3 -c "import sys; sys.exit(0 if float('${seen:-0}') > 15 else 1)"; then return 0; fi
  done
  fault "There is no picture $2"
}

# Whether Android takes the pictures of the player for HDR
is_hdr() {
  on_phone 'dumpsys SurfaceFlinger' > "$OUT/layers-$1.txt"
  # Its own list of what is on the screen names the colours of each layer
  grep -A 60 'SurfaceView.*PlayerActivity.*BLAST' "$OUT/layers-$1.txt" | grep -ciE '2084|_PQ' > /dev/null
}

check_hdr() {
  local before try chip file='Shining Sea (2024).mkv'
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 3
  adb shell am force-stop "$PKG"
  # First as on a phone without HDR
  open_video "$MOVIES/$file"
  plays 'HDR on a normal screen' 1-normal
  greys 'On a normal screen' 1-normal
  if is_hdr 1-normal; then fault 'The pictures are called HDR on a screen that has none'; fi
  adb shell am force-stop "$PKG"
  # The screen of this phone has no HDR, but Android fits the pictures into it, if it is told right what they are
  put_data hdr-test yes
  open_video "$MOVIES/$file"
  plays 'HDR' 2-hdr
  greys 'As HDR' 2-hdr
  for try in 1 2 3; do
    sleep 1
    shot 2-hdr-later-$try
  done
  if ! is_hdr 2-hdr; then fault 'Android does not know that the pictures are HDR'; fi
  buttons
  tap 'More'
  sleep 1
  tap 'Snapshot'
  # Without a graphics chip this takes long
  for try in $(seq 30); do
    if on_phone 'ls /sdcard/Pictures/Mira/ 2>/dev/null' | grep -q jpg; then break; fi
    sleep 2
  done
  sleep 1
  adb pull /sdcard/Pictures/Mira "$OUT/Mira" > /dev/null || fault 'There is no snapshot of an HDR video'
  chip=$(decoded)
  tap 'Picture'
  sleep 1
  shot 3-picture
  expect 'HDR brightness' 'HDR can not be turned off'
  tap 'HDR brightness'
  has_picture 4-off 'after turning HDR off, while it stands still'
  if [ "$(decoded)" != "$chip" ]; then fault "It was decoded by $chip, but without HDR it is by $(decoded)"; fi
  if is_hdr 4-off; then fault 'The pictures are still called HDR after turning it off'; fi
  tap 'HDR brightness'
  has_picture 5-on-again 'after turning HDR on again'
  if [ "$(decoded)" != "$chip" ]; then fault "It was decoded by $chip, but with HDR again it is by $(decoded)"; fi
  if ! is_hdr 5-on-again; then fault 'HDR does not come back'; fi
  tap 'Back'
  sleep 1
  tap 'About this video'
  sleep 2
  shot 6-details
  tap 'Close'
  adb shell input keyevent MEDIA_PLAY
  sleep 2
  adb shell input keyevent HOME
  sleep 4
  shot 7-floating
  if ! is_hdr 7-floating; then fault 'It is no longer HDR in the small window'; fi
  adb shell am start -n "$PLAYER" > /dev/null
  sleep 4
  plays 'HDR after the small window' 8-large-again
  if ! is_hdr 8-large-again; then fault 'It is no longer HDR after the small window'; fi
  adb shell input keyevent BACK
  closed
  # The next one is a normal one, and must not shine
  open_video "$MOVIES/Series/Blue.Planet.S01E02.1080p.x264.mkv"
  plays 'A normal video after an HDR one' 9-normal
  if is_hdr 9-normal; then fault 'A normal video is called HDR'; fi
  # From one to the other without leaving
  before=$(started)
  open_video "$MOVIES/$file"
  first_picture $((before + 1))
  plays 'HDR after a normal video' 10-hdr-again
  greys 'As HDR, after a normal one' 10-hdr-again
  if ! is_hdr 10-hdr-again; then fault 'A second HDR video is not HDR'; fi
  adb shell am force-stop "$PKG"
}

check_posters() {
  local try
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 6
  shot 1-without
  if on_phone "ls /data/data/$PKG/files/" | grep -q posters; then fault 'Posters are looked for although nobody asked for them'; fi
  tap 'Settings'
  sleep 1
  shot 2-settings
  tap 'Posters'
  sleep 1
  tap 'Back'
  for try in $(seq 30); do
    if [ "$(on_phone "ls /data/data/$PKG/files/posters 2>/dev/null | grep -c jpg")" -ge 3 ]; then break; fi
    sleep 1
  done
  sleep 2
  shot 3-with
  on_phone "cat /data/data/$PKG/files/posters.json" > "$OUT/posters.json"
  echo "Found after $try s: $(grep -o '"[a-z]*:[^"]*"' "$OUT/posters.json" | tr '\n' ' ')" | tee -a "$OUT/positions.txt"
  expect 'Films' 'The films do not show'
  expect 'Night of the Living Dead' 'A film is missing'
  if [ "$(grep -o '"file":"' "$OUT/posters.json" | wc -l)" -lt 3 ]; then fault 'Not all posters were found'; fi
  if grep -qi 'holiday' "$OUT/posters.json"; then fault 'The name of an own video was asked about'; fi
  tap 'Breaking Bad'
  sleep 2
  shot 4-show
  expect 'From TVmaze' 'Nobody says where the text comes from'
  tap 'Wrong one[?]'
  sleep 1
  shot 5-not-this-one
  if reads 'From TVmaze'; then fault 'A wrong poster stays'; fi
  tap 'Back'
  sleep 1
  hold 'Night of the Living Dead'
  sleep 2
  shot 6-film
  expect 'From Wikipedia' 'Nobody says where the text about the film comes from'
  adb shell input keyevent BACK
  sleep 1
  tap 'Night of the Living Dead'
  sleep 8
  if [[ "$(state)" != PLAYING* ]]; then fault 'A film does not play from its poster'; fi
  adb shell am force-stop "$PKG"
  put_data settings.json '{"look":"LIGHT","posters":true}'
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 4
  shot 7-light
}

# Everything that can be pressed has to have a name for those who can't see it, and to be large enough for a finger. <name>
fingers() {
  look
  on_phone 'cat /data/local/tmp/ui.xml' > "$work/ui.xml"
  python3 - "$1" "$(on_phone 'wm density' | grep -oE '[0-9]+' | tail -1)" "$work/ui.xml" <<'PY' | tee -a "$OUT/fingers.txt" || true
import re, sys, xml.etree.ElementTree as tree
name, density, file = sys.argv[1], int(sys.argv[2]) / 160, sys.argv[3]
def words(node): return ' '.join(filter(None, [n.get('text') or n.get('content-desc') for n in node.iter('node')]))
root = tree.parse(file).getroot()
for node in root.iter('node'):
    if node.get('clickable') != 'true' or node.get('package') != 'com.mira.player': continue
    x, y, to_x, to_y = map(int, re.findall(r'\d+', node.get('bounds')))
    # What is only half on the screen
    if to_y - y < 24 * density: continue
    if not words(node): print(f'{name}: something at {node.get("bounds")} has no name')
    if to_x - x < 47 * density or to_y - y < 47 * density: print(f'{name}: "{words(node)}" is only {(to_x - x) / density:.0f} by {(to_y - y) / density:.0f}')
PY
}

open_app() {
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 3
}

again() {
  adb shell am force-stop "$PKG"
  open_app
}

go_back() {
  adb shell input keyevent BACK
  sleep 1
}

check_look() {
  local before at
  mkdir -p "$work/web"
  ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=s=640x360:r=25:d=90' -f lavfi -i 'sine=f=330:d=90' -pix_fmt yuv420p -c:v libx264 -preset veryfast -c:a aac \
    -movflags +faststart "$work/web/Open.Sea.2021.mp4" < /dev/null
  (cd "$work/web" && python3 -m http.server 8000 > /dev/null 2>&1 &)

  # Nothing is allowed yet
  for at in READ_MEDIA_VIDEO READ_MEDIA_VISUAL_USER_SELECTED; do
    adb shell pm revoke "$PKG" android.permission.$at || true
    adb shell pm clear-permission-flags "$PKG" android.permission.$at user-set user-fixed || true
  done
  open_app
  shot 1-not-asked
  tap 'Show my videos'
  sleep 2
  tap 'Don.{1,3}t allow'
  sleep 2
  shot 2-refused-once
  tap '(Show my videos|Open settings)'
  sleep 2
  if reads 'Don.{1,3}t allow'; then tap 'Don.{1,3}t allow'; sleep 2; fi
  shot 3-refused
  expect 'Open settings' 'There is no way to the settings after refusing'
  tap 'Open settings'
  sleep 3
  shot 3-android-settings
  go_back
  adb shell am force-stop "$PKG"
  adb shell pm grant "$PKG" android.permission.READ_MEDIA_VIDEO
  open_app
  shot 4-no-videos
  expect 'There are no videos on this phone yet.' 'Nobody says that there are no videos'

  # Links
  WHICH=head tap 'Play a link'
  sleep 2
  shot 5-link
  fingers 'Play a link'
  tap 'Address of a video'
  adb shell input text 'https://example.org/'
  sleep 1
  tap 'Play'
  sleep 5
  shot 6-a-page
  expect 'This is a web page, not a video.*' 'A web page is not told from a video'
  tap 'Clear'
  adb shell input text 'http://10.0.2.2:8000/Open.Sea.2021.mp4'
  sleep 1
  before=$(started)
  tap 'Play'
  first_picture $((before + 1))
  plays 'A link' 7-link-plays
  buttons
  shot 8-link-buttons
  fingers 'The player'
  # Without a picture it goes on, and the bar in the app leads back to it
  tap 'More'
  sleep 1
  shot 9-more
  fingers 'More'
  tap 'Sound only'
  sleep 1
  tap 'Close'
  adb shell input keyevent MEDIA_PLAY
  sleep 1
  shot 10-sound-only
  go_back
  closed
  sleep 2
  shot 11-bar
  at=$(state)
  if [[ "$at" != PLAYING* ]]; then fault "The sound stops when one goes back to the app (${at:-no player})"; fi
  tap 'Open Sea .2021.'
  sleep 3
  tap 'Sound only. Tap for the picture'
  sleep 3
  plays 'From the bar back to the picture' 12-back-from-the-bar
  go_back
  closed
  # Where nothing is
  adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'see http://10.0.2.2:8000/nothing.mp4'" -n "$PLAYER" > /dev/null
  sleep 5
  shot 13-nothing-there
  expect 'This link can.t be played.*' 'Nobody says that there is nothing at a link'
  tap 'Go back'
  closed
  before=$(started)
  adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'see http://10.0.2.2:8000/Open.Sea.2021.mp4'" -n "$PLAYER" > /dev/null
  first_picture $((before + 1))
  sleep 12
  adb shell input keyevent BACK
  closed
  again
  shot 14-only-links
  expect 'Open Sea .2021.' 'A link that was begun is not there to go on with'

  # With videos, in every colour
  put_videos
  open_video "$MOVIES/Series/Blue.Planet.S01E01.1080p.x264.mkv"
  sleep 14
  adb shell input keyevent BACK
  closed
  sleep 1
  again
  shot 20-home
  fingers 'Home'
  tap 'Blue Planet'
  sleep 2
  shot 21-show
  fingers 'A show'
  go_back
  adb shell input swipe 540 1700 540 700 500
  sleep 1
  shot 22-home-below
  tap 'Settings'
  sleep 1
  shot 23-settings
  fingers 'Settings'
  tap 'Yellow'
  sleep 1
  shot 24-yellow
  go_back
  shot 25-home-yellow
  tap 'Search your videos'
  adb shell input text planet
  sleep 2
  shot 26-search
  adb shell am force-stop "$PKG"
  put_data settings.json '{"look":"LIGHT","tint":"RED"}'
  open_app
  shot 27-light-red
  tap 'Settings'
  sleep 1
  shot 28-light-settings
  adb shell am force-stop "$PKG"
  put_data settings.json '{"look":"BLACK"}'

  # Letters twice as large
  adb shell settings put system font_scale 2.0
  open_app
  shot 30-large-home
  tap 'Settings'
  sleep 1
  shot 31-large-settings
  go_back
  tap 'Movies'
  sleep 2
  shot 32-large-folder
  open_video "$MOVIES/Series/Blue.Planet.S01E02.1080p.x264.mkv"
  sleep 8
  buttons
  shot 33-large-player
  tap 'More'
  sleep 1
  shot 34-large-more
  adb shell am force-stop "$PKG"
  adb shell settings put system font_scale 1.0

  # On its side, then on a small phone
  adb shell settings put system user_rotation 1
  open_app
  shot 35-lying
  adb shell am force-stop "$PKG"
  adb shell settings put system user_rotation 0
  adb shell wm size 720x1280
  adb shell wm density 320
  sleep 2
  open_app
  shot 36-small-home
  open_video "$MOVIES/Series/Blue.Planet.S01E02.1080p.x264.mkv"
  sleep 8
  pause
  adb shell input tap 640 200
  sleep 1
  shot 37-small-player
  adb shell am force-stop "$PKG"
  open_video "/sdcard/DCIM/Camera/20261225_143012.mp4"
  sleep 8
  pause
  adb shell input tap 360 300
  sleep 1
  shot 38-small-upright
  adb shell am force-stop "$PKG"
  adb shell wm size reset
  adb shell wm density reset
}

check_many() {
  local n seen
  adb shell am force-stop "$PKG"
  ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=s=160x90:r=5:d=2' -pix_fmt yuv420p -c:v libx264 -preset veryfast "$work/tiny.mp4" < /dev/null
  adb push "$work/tiny.mp4" /data/local/tmp/tiny.mp4 > /dev/null
  for n in 0 1 2 3; do
    adb shell "mkdir -p /sdcard/Movies/Many && i=$((n * 1250 + 1)); while [ \$i -le $((n * 1250 + 1250)) ]; do cp /data/local/tmp/tiny.mp4 \"/sdcard/Movies/Many/A.rather.long.name.for.a.home.video.\$i.1080p.mp4\"; i=\$((i + 1)); done" &
  done
  wait $(jobs -p | tail -4) || true
  timeout 110 adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null 2>&1 || true
  for n in $(seq 40); do
    seen=$(on_phone 'content query --uri content://media/external/video/media --projection _id' | wc -l)
    if [ "$seen" -ge 5000 ]; then break; fi
    sleep 5
  done
  echo "$seen videos are on the phone" | tee -a "$OUT/positions.txt"
  if [ "$seen" -lt 5000 ]; then fault "Only $seen of 5000 videos are there to try"; fi
  adb shell am start -n "$PKG/.MainActivity" > /dev/null
  sleep 1
  shot 1-coming
  sleep 5
  shot 2-home
  tap 'Many'
  sleep 3
  shot 3-folder
  on_phone "dumpsys gfxinfo $PKG reset" > /dev/null
  for n in 1 2 3 4 5 6 7 8 9 10; do
    adb shell input swipe 540 1900 540 400 120
    sleep 0.4
  done
  sleep 3
  shot 4-far-below
  echo "Scrolling through 5000 videos:" >> "$OUT/positions.txt"
  on_phone "dumpsys gfxinfo $PKG" | grep -E 'Total frames|Janky frames:|percentile' | head -6 | tee -a "$OUT/positions.txt"
  # This phone has no graphics chip, so only what another list needs on it says anything
  adb shell am start -W -a android.settings.SETTINGS > /dev/null
  sleep 4
  on_phone "dumpsys gfxinfo com.android.settings reset" > /dev/null
  for n in 1 2 3 4 5; do
    adb shell input swipe 540 1900 540 400 120
    sleep 0.4
    adb shell input swipe 540 400 540 1900 120
    sleep 0.4
  done
  echo "Scrolling through Android's own settings:" | tee -a "$OUT/positions.txt"
  on_phone "dumpsys gfxinfo com.android.settings" | grep -E 'Total frames|Janky frames:|percentile' | head -6 | tee -a "$OUT/positions.txt"
  adb shell am start -n "$PKG/.MainActivity" > /dev/null
  sleep 2
  if ! reads 'A rather long name for a home video.*'; then fault 'The long list shows nothing after scrolling'; fi
  go_back
  tap 'Search your videos'
  adb shell input text 'video%s4321'
  sleep 3
  shot 5-found
  expect 'A rather long name for a home video 4321' 'One of 5000 is not found'
}

# <name> <file or address> <what its tracks should be, such as "video:und audio:eng"> <seconds>
arrived() {
  local tracks length sound picture
  if [ ! -s "$2" ]; then return 0; fi
  tracks=$(ffprobe -v error -show_entries stream=codec_type:stream_tags=language -of json "$2" | python3 -c 'import json, sys; print(" ".join(sorted(s["codec_type"] + ":" + s.get("tags", {}).get("language", "und") for s in json.load(sys.stdin)["streams"])))')
  length=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$2")
  picture=$(ffprobe -v error -select_streams v:0 -show_entries stream=start_time -of csv=p=0 "$2")
  sound=$(ffprobe -v error -select_streams a:0 -show_entries stream=start_time -of csv=p=0 "$2")
  echo "$1: $tracks, $length s, the picture begins at $picture and the sound at $sound" | tee -a "$OUT/positions.txt"
  if [ "$tracks" != "$3" ]; then fault "$1 has $tracks instead of $3"; fi
  if ! python3 -c "import sys; sys.exit(abs($length - $4) > 0.6)"; then fault "$1 is $length s long instead of $4"; fi
  if [ -n "$picture" ] && ! python3 -c "import sys; sys.exit(abs($picture - $sound) > 0.1)"; then fault "$1: picture and sound are apart"; fi
  if [ -n "$(ffmpeg -v error -i "$2" -f null - 2>&1 < /dev/null | tee "$work/damage.txt" | head -3)" ]; then fault "$1 is damaged: $(head -c 300 "$work/damage.txt")"; fi
}

# <seconds> <regex>
wait_for() {
  local n
  for n in $(seq "$1"); do
    if reads "$2"; then return 0; fi
    sleep 1
  done
  fault "It never says: $2"
}

# <address, below the server's>
look_at() {
  adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'http://10.0.2.2:8000/$1'" -n "$PKG/.MainActivity" > /dev/null
  wait_for 20 'Name'
}

check_load() {
  local web="$work/web" folder=/sdcard/Movies/Mira n
  bash "$(dirname "$0")/make_streams.sh" "$web"
  python3 "$(dirname "$0")/serve.py" "$web" 8000 > "$OUT/server.txt" 2>&1 &
  adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true
  adb shell am force-stop "$PKG"

  # A single file, from a server that gives little to each connection
  look_at slow/Open.Sea.2021.1080p.mkv
  sleep 1
  shot 1-one-file
  fingers 'One file'
  tap 'Download, [^"]*'
  sleep 5
  shot 2-loading
  fingers 'Links'
  adb shell cmd statusbar expand-notifications
  sleep 2
  shot 3-notification
  adb shell cmd statusbar collapse
  sleep 1
  tap 'Pause'
  sleep 2
  shot 4-paused
  tap 'Go on'
  sleep 4
  # The app is thrown out in the middle, and opened again
  adb shell am force-stop "$PKG"
  adb shell am start -n "$PKG/.MainActivity" --ez links true > /dev/null
  sleep 3
  shot 5-goes-on
  wait_for 120 'Saved, .*'
  shot 6-saved
  adb pull "$folder/Open.Sea.2021.1080p.mkv" "$work/one.mkv" > /dev/null || fault 'The file is not in Movies/Mira'
  if ! cmp "$work/one.mkv" "$web/Open.Sea.2021.1080p.mkv"; then fault 'The file is not the same as on the server'; fi
  n=$(grep -oE 'at once: [0-9]+' "$OUT/server.txt" | grep -oE '[0-9]+' | sort -n | tail -1)
  echo "Up to $n connections at once" | tee -a "$OUT/positions.txt"
  if [ "${n:-0}" -lt 6 ]; then fault "Only ${n:-0} connections at once"; fi

  # A stream with qualities, languages and subtitles
  look_at films/tide/master.m3u8
  sleep 1
  shot 10-stream
  fingers 'A stream'
  expect '720p' 'The qualities are not listed'
  tap '360p'
  adb shell input swipe 540 1700 540 700 300
  sleep 1
  shot 11-stream-below
  expect 'German' 'The languages are not listed'
  tap 'German'
  tap 'Download, about [^"]*'
  wait_for 60 'Saved, 360p.*'
  shot 12-stream-saved
  adb pull "$folder/tide.mp4" "$work/tide.mp4" > /dev/null || fault 'The stream is not in Movies/Mira'
  arrived 'The stream' "$work/tide.mp4" 'audio:deu audio:eng video:und' 20
  if ! ffprobe -v error -select_streams v -show_entries stream=height -of csv=p=0 "$work/tide.mp4" | grep -q 360; then fault 'It is another quality'; fi
  on_phone "ls -l $folder" | tee -a "$OUT/positions.txt"
  on_phone "cat '$folder/tide.en.srt'" > "$OUT/tide.en.srt"
  if ! tr -d '\r' < "$OUT/tide.en.srt" | grep -q '^00:00:02,000 --> 00:00:04,000$'; then fault 'The subtitles are not in time'; fi
  before=$(started)
  tap 'tide'
  first_picture $((before + 1))
  sleep 2
  plays 'The stream from the phone' 13-stream-plays
  buttons
  tap 'Subtitles and sound'
  sleep 2
  shot 14-its-subtitles
  adb shell am force-stop "$PKG"

  # The other kind of stream, and one whose clock begins anew in the middle
  look_at films/waves/manifest.mpd
  shot 20-dash
  tap 'Download, about [^"]*'
  wait_for 60 'Saved, 720p.*'
  adb pull "$folder/waves.mp4" "$work/waves.mp4" > /dev/null || fault 'The DASH stream is not in Movies/Mira'
  arrived 'DASH' "$work/waves.mp4" 'audio:eng video:und' 20
  look_at films/break/index.m3u8
  shot 20-one-quality
  tap 'Download[^"]*'
  wait_for 60 'Saved, As it is.*'
  shot 20-put-together
  adb pull "$folder/break.mp4" "$work/break.mp4" > /dev/null || fault 'The stream with a break is not in Movies/Mira'
  arrived 'With a break' "$work/break.mp4" 'audio:und video:und' 16
  look_at films/tide/master.m3u8
  tap 'Only the sound'
  sleep 1
  tap 'Download, about [^"]*'
  wait_for 60 'Saved, Sound.*'
  adb pull /sdcard/Music/Mira/tide.m4a "$work/tide.m4a" > /dev/null || fault 'The sound is not in Music/Mira'
  arrived 'Only the sound' "$work/tide.m4a" 'audio:eng' 20
  shot 21-all-saved

  # What can't be had
  for n in films/live.m3u8 films/locked.m3u8 page.html nothing.mp4; do
    adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'http://10.0.2.2:8000/$n'" -n "$PKG/.MainActivity" > /dev/null
    sleep 3
    shot "30-$(echo "$n" | tr './' '--')"
  done
  expect 'There is nothing at this address any more.' 'Nobody says that there is nothing'
  if [ -n "$(on_phone "ls /sdcard/Android/data/$PKG/files/downloads 2>/dev/null")" ]; then fault 'Pieces are left over'; fi

  # From the player, and with the settings for subtitles
  adb shell am start -a android.intent.action.VIEW -d "http://10.0.2.2:8000/Open.Sea.2021.1080p.mkv" -t video/x-matroska -n "$PLAYER" > /dev/null
  sleep 5
  buttons
  tap 'More'
  sleep 1
  adb shell input swipe 1900 900 1900 200 300
  sleep 1
  shot 40-more
  tap 'Download this video'
  wait_for 20 'Name'
  shot 41-from-the-player
  tap 'From OpenSubtitles.com'
  sleep 1
  shot 42-key
}

if ! command -v ffmpeg > /dev/null; then sudo apt-get update -qq && sudo apt-get install -y -qq ffmpeg > /dev/null; fi
if [ "$PART" = formats ]; then make_formats & else make_story & fi
making=$!
start_phone
wait "$making"
if [ "$PART" = pc ]; then share_videos; fi
if [ "$PART" != look ]; then put_videos; fi
adb install -r "$apk" > /dev/null
adb shell pm grant "$PKG" android.permission.READ_MEDIA_VIDEO
adb shell cmd uimode night yes > /dev/null
# Nobody holds this phone. Without this it stays as the player turned it
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb logcat -G 8M || true
: > "$work/hangs-excused"
case "$PART" in formats) check_formats ;; more) check_more ;; learn) check_learn ;; pc) check_pc ;; screens) check_screens ;; extras) check_extras ;; hdr) check_hdr ;; posters) check_posters ;; look) check_look ;; many) check_many ;; load) check_load ;; esac
adb logcat -d > "$OUT/log.txt"
# Where every thread stood, if the app froze
adb pull /data/anr "$OUT/anr" > /dev/null 2>&1 || true
cat "$OUT/log.txt" "$OUT/app.log" 2> /dev/null > "$work/all.log" || true
# Only what is about this app: the phone's own ones have their troubles too
(grep -E "Mira *: the engine hangs|ANR in $PKG|$PKG.*refused to die|E AndroidRuntime: Process: $PKG|Fatal signal.*(mira|Mira)" "$work/all.log" || true) | sort -u | (grep -vxFf "$work/hangs-excused" || true) | while read -r line; do fault "$line"; done
if [ -s "$wrong" ]; then
  echo '::error::The app does not work as it should:'
  cat "$wrong"
  exit 1
fi
echo 'Everything works.'
