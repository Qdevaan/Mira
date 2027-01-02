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
# "packed" tries the look of subtitles, the colours, the shape, old letters and all pages of the settings,
# "words" goes through the main pages in the six other languages, two of them written from the right,
# "update" gets a new version from a server that behaves like GitHub, and installs it,
# "codecs" opens many kinds of files, among them old and rare ones that FFmpeg's makers collected,
# "show" takes the pictures for the first page of the project, with films made of photographs that anybody may use,
# "heard" lets the phone write down what is said, for which it needs the internet once,
# "pages" saves videos from web pages, some made here and some real ones,
# "files" looks for videos in folders that are out of sight, renames one, throws some away and takes them back, and saves the sound of one,
# "pace" measures how long the app needs for each picture while something moves, with the films of "show",
# "rest" turns videos with and without the button, and looks what the app needs while nobody uses it,
# "manners" calls the phone while a video plays, pulls out the headphones, and locks it,
# "forgotten" leaves it alone for ten minutes,
# "stress" uses it without any plan, throws it out again and again, and opens files that are broken,
# "rescue" lets the engine hang, as a video chip that got stuck does it, and looks whether the app finds its way out by itself,
# "extras" tries what is under "More" and in the settings, and measures how fast the app is.
# Writes everything to $OUT (default: phone).
set -euo pipefail

apk="$1"
OUT="${OUT:-phone}"
PART="${PART:-formats}"
# What draws on a phone without a graphics chip. That of Android 17 breaks down with the usual one. "screens-17-guest" tries another
GPU=swangle
# That of Android 17 also falls over when a picture is read, unless it gets a way to do so that is left out without a graphics chip
FEATURES=''
case "$PART" in *-17*) GPU=swiftshader_indirect FEATURES='-feature GLDirectMem,HasSharedSlotsHostMemoryAllocator' ;; esac
case "${PART##*-}" in guest | lavapipe | software | host | swangle | swiftshader_indirect) GPU="${PART##*-}" PART="${PART%-*}" ;; esac
# "show-s25" has the screen of a Galaxy S25 Ultra as it is when one buys it: as wide as the others, but everything on it is larger
S25=''
if [ "${PART##*-}" = s25 ]; then S25=yes PART="${PART%-*}"; fi
# Without Google's apps, which keep a small computer busy
case "$PART" in
  *-15) IMAGE='system-images;android-35;default;x86_64' ;;
  *-16) IMAGE='system-images;android-36;default;x86_64' ;;
  *-17) IMAGE='system-images;android-37.0;default;x86_64' ;;
  *) IMAGE='system-images;android-34;default;x86_64' ;;
esac
# "pc-2" does the same as "pc", to try something several times at once
PART="${PART%%-*}"
PKG=com.mira.player
PLAYER="$PKG/$PKG.player.PlayerActivity"
MOVIES=/sdcard/Movies
export ANDROID_AVD_HOME="$HOME/.android/avd"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
work=$(mktemp -d)
mkdir -p "$OUT" "$ANDROID_AVD_HOME" "$work/videos"
wrong="$OUT/wrong.txt"

fault() { echo "$1" | tee -a "$wrong"; }

# What the phone wrote down is needed most when a check ends too early
ended() {
  if [ -f "$OUT/log.txt" ]; then
    rm -f "$OUT/live.txt"
    return
  fi
  timeout 60 adb logcat -d > "$OUT/log.txt"
  timeout 60 adb pull /data/anr "$OUT/anr"
  if ! kill -0 "${EMULATOR:-0}"; then
    # Then only what it said until then is left, and what the computer knows about it
    wait "$EMULATOR" || echo "The phone broke down itself ($?)" >> "$wrong"
    { date -u; free -m; df -h /; sudo dmesg | tail -40; ls -la /tmp/android-*/; } > "$OUT/broke-down.txt"
  fi
}
trap 'ended > /dev/null 2>&1 || true' EXIT

# A phone that no longer answers would keep everything waiting. Then what it is stuck in is written down, and that was it
adb() {
  local code try said="$work/said-$BASHPID.txt"
  for try in 1 2 3; do
    code=0
    timeout 120 adb "$@" 2> "$said" || code=$?
    # Now and then the line is cut before anything was sent. Then it is simply said again
    if [ $code = 0 ] || ! grep -qE 'connect failed: closed|device offline|protocol fault' "$said"; then break; fi
    sleep 2
  done
  cat "$said" >&2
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
  emulator -avd phone -no-window -no-audio -no-boot-anim -no-snapshot -gpu "$GPU" $FEATURES -memory 3072 -cores "$(nproc)" > "$OUT/emulator.log" 2>&1 &
  EMULATOR=$!
  sleep 5
  if ! kill -0 "$EMULATOR" 2> /dev/null; then
    tail -5 "$OUT/emulator.log"
    exit 1
  fi
  timeout 300 adb wait-for-device
  timeout 300 bash -c 'until [ "$(adb shell getprop sys.boot_completed | tr -d "\r")" = 1 ]; do sleep 2; done'
  # Just after the start the phone sometimes hangs up on the first call
  for try in 1 2 3 4 5; do
    if adb root > /dev/null; then break; fi
    if [ $try = 5 ]; then exit 1; fi
    sleep 4
    adb wait-for-device
  done
  adb wait-for-device
  # Written down all the time, in case that the phone breaks down
  (command adb logcat -v threadtime > "$OUT/live.txt" 2> /dev/null &)
  # Nothing of the phone's own may stand in front of the app
  adb shell settings put secure immersive_mode_confirmations confirmed
  adb shell settings put global hide_error_dialogs 1
  sleep 8
}

on_phone() { adb shell "$1" | tr -d '\r'; }

# Writes down what every thread of the app is doing when its engine doesn't answer any more. That can't be seen afterwards
stuck_where() {
  local n=0
  command adb logcat -T 1 -v raw -s Mira:W 2> /dev/null | grep --line-buffered 'the engine takes long to answer' | while read -r _; do
    n=$((n + 1))
    if [ $n -gt 4 ]; then return 0; fi
    timeout 60 adb shell "debuggerd -b \$(pidof $PKG)" > "$OUT/hang-$n.txt" 2>&1 || true
  done
}

# Since Android 15 the app is made ready for the processor while it is installed. Otherwise the first minutes are slower than they need to be
ready() {
  local how
  if [ "$(on_phone 'getprop ro.build.version.sdk')" -lt 35 ]; then return 0; fi
  how=$(on_phone "pm art dump $PKG" | grep -oE 'status=[a-z-]+\].*reason=[a-z-]+' | head -1 || true)
  echo "Android $(on_phone 'getprop ro.build.version.release') installed it with ${how:-nothing}" | tee -a "$OUT/positions.txt"
  if [[ "$how" != *speed-profile*reason=install* ]]; then
    on_phone "pm art dump $PKG" > "$OUT/art.txt" || true
    fault 'The app is not made ready when it is installed'
  fi
}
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

# Without a phone's chip for any of them, so short ones do. Those of the collection are only a moment long
make_codecs() {
  local s=8 name
  make 'h264-444.mkv' $s -pix_fmt yuv444p -c:v libx264 -c:a alac
  make 'h264-422-10.mkv' $s -pix_fmt yuv422p10le -c:v libx264 -c:a wavpack
  make 'hevc-12.mkv' $s -pix_fmt yuv420p12le -c:v libx265 -x265-params log-level=error -c:a tta
  make 'hevc-444.mkv' $s -pix_fmt yuv444p -c:v libx265 -x265-params log-level=error -c:a pcm_s24le
  make 'av1-10.mkv' $s -pix_fmt yuv420p10le -c:v libsvtav1 -preset 12 -c:a libopus
  make 'vp9-10.webm' $s -pix_fmt yuv420p10le -profile:v 2 -c:v libvpx-vp9 -deadline realtime -cpu-used 8 -c:a libvorbis
  make 'mpeg1.mpg' $s -c:v mpeg1video -b:v 2M -c:a mp2
  make 'dvd.vob' $s -s 720x576 -c:v mpeg2video -b:v 4M -c:a ac3
  make 'bluray.m2ts' $s -mpegts_m2ts_mode 1 -c:v libx264 -strict -2 -ac 2 -ar 48000 -c:a pcm_bluray
  make 'broadcast.mxf' $s -s 1280x720 -c:v mpeg2video -b:v 8M -ar 48000 -c:a pcm_s16le
  make 'phone.3gp' $s -s 352x288 -c:v h263 -c:a aac
  make 'divx3.avi' $s -c:v msmpeg4 -b:v 1M -c:a libmp3lame
  make 'camera.avi' $s -pix_fmt yuvj420p -c:v mjpeg -c:a adpcm_ms
  make 'camcorder.dv' $s -s 720x576 -c:v dvvideo -ar 48000 -ac 2 -c:a pcm_s16le
  make 'dnxhd.mov' $s -s 1280x720 -pix_fmt yuv422p -c:v dnxhd -b:v 60M -c:a pcm_s16be
  make 'prores4444.mov' $s -pix_fmt yuva444p10le -c:v prores_ks -profile:v 4 -c:a pcm_s16le
  make 'ffv1.mkv' $s -c:v ffv1 -c:a flac
  make 'huffyuv.avi' $s -pix_fmt yuv422p -c:v huffyuv -c:a adpcm_ima_wav
  make 'utvideo.avi' $s -c:v utvideo -c:a pcm_s16le
  make 'jpeg2000.mov' $s -c:v jpeg2000 -c:a aac
  make 'realvideo.rm' $s -s 352x288 -c:v rv10 -b:v 1M -ac 2 -ar 44100 -c:a ac3
  make 'wmv1.asf' $s -c:v wmv1 -b:v 1M -c:a wmav1
  make 'sorenson.mov' $s -s 352x288 -c:v svq1 -c:a adpcm_ima_qt
  make 'cinepak.avi' $s -s 320x240 -c:v cinepak -c:a pcm_u8
  make 'opus.mp4' $s -c:v libx264 -strict -2 -c:a libopus
  make 'mlp.mkv' $s -c:v libx264 -strict -2 -ac 2 -ar 48000 -c:a mlp
  make 'speex.ogv' $s -c:v libtheora -ar 16000 -ac 1 -c:a libspeex
  make 'moving.gif' $s -an -pix_fmt rgb8 -s 320x180 -c:v gif
  make 'moving.png' $s -an -pix_fmt rgb24 -s 320x180 -c:v apng -f apng
  # A collection that FFmpeg tests itself with. Not made here, because nothing free can make them any more
  while read -r name; do
    (cd "$work/videos" && curl -sfL --retry 3 -o "$(echo "$name" | tr '/' '-')" "https://fate-suite.ffmpeg.org/$name" || echo "Could not get $name" >> "$OUT/not-made.txt") &
    if [ "$(jobs -r | wc -l)" -gt 6 ]; then wait -n || true; fi
  done <<'TXT'
vc1/SA10143.vc1
vc1/SMM0015.rcv
wmv8/wmv8_x8intra.wmv
real/rv30.rm
real/spygames-2MB.rmvb
rv60/test512x512.rmhd
vp4/KTkvw8dg1J8.avi
vp5/potter512-400-partial.avi
flash-vp6/300x180-Scr-f8-056alpha.flv
vp7/potter-40.vp7
vvc/Hierarchical.bit
apv/profile_422-10.apv
cavs/bunny.mp4
dirac/vts.profile-main.drc
cfhd/cfhd_422.avi
iv32/cubes.mov
iv41/indeo41-partial.avi
iv50/Educ_Movie_DeadlyForce.avi
svq3/svq3_watermark.mov
msmpeg4v1/mpg4.avi
canopus/hq.avi
hap/hapy.mov
lagarith/lag-yv12.avi
tscc/oneminute.avi
bink/binkaudio_dct.bik
smacker/wetlogo.smk
interplay-mve/interplay-logo-2MB.mve
nellymoser/nellymoser.flv
mxf/Sony-00001.mxf
hevc-conformance/AMP_D_Hisilicon.bit
h264-444/444_10bit_cabac.h264
dts/dts_es.dts
dts/dtsx_7.1.4_24bit.dts
truehd/atmos.thd
eac3/csi_miami_5.1_256_spx_small.eac3
wmapro/Beethovens_9th-1_small.wma
wmavoice/streaming_CBR-19K.wma
lossless-audio/NoLegacy-cut.ape
lossless-audio/als_00_2ch48k16b.mp4
musepack/inside-mp7.mpc
musepack/inside-mp8.mpc
realaudio/RA5.0_16kbps_voice_wideband.ra
real/ra_cook.rm
sipr/sipr_16k.rm
atrac3/mc_sich_at3_132_small.wav
atrac3p/at3p_sample1.oma
atrac1/test_tones_small.aea
amrnb/12.2k.amr
amrwb/deus-23k85.awb
qcp/evrc.qcp
gsm/ciao.wav
aac/al04sf_48.mp4
dst/dst-64fs44-2ch.dff
TXT
  wait
}

# <file> opens, and its first moment is there. No matter how short it is
opens() {
  local try log
  adb logcat -c || true
  adb shell am start -a android.intent.action.VIEW -d "file://$MOVIES/$1" -t 'video/*' -n "$PLAYER" > /dev/null
  for try in $(seq 24); do
    sleep 0.5
    log=$(on_phone 'logcat -d -s Mira:I')
    if echo "$log" | grep -cE "first picture after|can't open" > /dev/null; then break; fi
  done
  local what
  what=$(echo "$log" | grep ': opened' | tail -1 | sed 's/.*: picture/picture/' || true)
  # One of a few pictures may be over before the app could ask what it is
  if [ "$what" = 'picture null, sound null' ] && [ -z "${2:-}" ]; then
    opens "$1" again
    return 0
  fi
  sleep 0.5
  adb exec-out screencap -p | ffmpeg -hide_banner -loglevel error -y -i - -vf scale=480:-2 "$OUT/$1.png" < /dev/stdin || true
  if echo "$log" | has 'first picture after' && [ "$what" != 'picture null, sound null' ]; then
    echo "| $1 | plays | $what |" | tee -a "$OUT/plays.md"
  else
    echo "| $1 | does not play | $what |" | tee -a "$OUT/plays.md"
    fault "$1: does not play"
    { echo "== $1"; on_phone 'logcat -d' | grep -E ' (mpv|Mira) *:' | grep -vE 'property|event:' | tail -n 15; } >> "$OUT/why.txt" || true
  fi
}

check_codecs() {
  local file
  open_app
  tab 'Settings'
  row 'Supported formats'
  sleep 4
  shot 0-all
  adb shell input swipe 540 1900 540 700 300
  sleep 1
  shot 0-all-below
  on_phone 'logcat -d -s Mira:I' | grep 'can decode' > "$OUT/decoders.txt" || fault 'The engine does not say what it can decode'
  printf '| Video | Result | Decoded |\n|---|---|---|\n' >> "$OUT/plays.md"
  # Without this Android only lets the app read what it takes for a video itself. That has nothing to do with decoding
  if [ "${WHOLE:-codecs}" = codecs ]; then
    adb shell am start -a android.intent.action.VIEW -d "file://$MOVIES/dvd.vob" -t 'video/*' -n "$PLAYER" > /dev/null
    sleep 5
    expect 'Android hides this file from Mira.' 'Nobody says that Android has to allow it'
    shot 0-hidden
    # What the app says it opens for others
    for file in audio/mpeg audio/flac application/ogg video/x-msvideo; do
      if ! on_phone "cmd package query-activities --brief -a android.intent.action.VIEW -t $file -d content://media/external/file/1" | has "$PKG"; then fault "Mira is not offered for $file"; fi
    done
    if ! on_phone "cmd package query-activities --brief -a android.intent.action.VIEW -t application/octet-stream -d content://files/Movies/film.vob" | has "$PKG"; then fault 'Mira is not offered for a .vob without a kind'; fi
  fi
  if [ "${WHOLE:-codecs}" = codecs ]; then adb shell appops set --uid "$PKG" MANAGE_EXTERNAL_STORAGE allow; fi
  if [ "${WHOLE:-codecs}" = codecs ]; then
    # Once it is allowed, the video begins by itself when one comes back to it
    adb shell input keyevent HOME
    sleep 2
    adb logcat -c || true
    open_app
    sleep 5
    shot 0-allowed
    if ! on_phone 'logcat -d -s Mira:I' | has 'first picture after'; then fault 'After allowing it the video does not begin by itself'; fi
    again
    sleep 3
    shot 0-first-page
    search
    adb shell input text 'broadcast'
    sleep 3
    expect 'broadcast' 'The rarer files are not in the list'
    shot 0-found
    adb shell input keyevent BACK
    sleep 1
  fi
  for file in "$work"/videos/*; do opens "$(basename "$file")"; done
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
  if [ "$PART" = extras ] || [ "$PART" = words ]; then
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
  if [ "$PART" = heard ]; then
    ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=s=1920x1080:r=25:d=20' -f lavfi -i 'sine=f=330:d=20' -pix_fmt yuv420p \
      -c:v libx264 -preset ultrafast -b:v 24M -minrate 24M -maxrate 24M -bufsize 24M -x264-params nal-hrd=cbr -c:a aac "$work/videos/Too large.mp4" < /dev/null
    # President Kennedy in 1961, which belongs to everybody. Twice, with a pause
    curl -sfL --retry 3 -o "$work/jfk.wav" https://raw.githubusercontent.com/ggml-org/whisper.cpp/96ec4d9823e9d0211944172da35f9f29134af990/samples/jfk.wav
    ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=s=1280x720:r=25:d=100' -i "$work/jfk.wav" -i "$work/jfk.wav" \
      -filter_complex '[1:a]adelay=2000[a];[2:a]adelay=62000[b];[a][b]amix=inputs=2:duration=longest:normalize=0,apad=whole_dur=100[s]' -map 0:v -map '[s]' \
      -pix_fmt yuv420p -c:v libx264 -preset veryfast -c:a aac "$work/videos/Speech.mkv" < /dev/null
  fi
  if [ "$PART" = learn ]; then
    # Loud for five seconds, then silent for a long time. With little to draw, so that a slow phone can play it four times as fast
    ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=s=320x180:r=10:d=120' -f lavfi -i 'sine=f=330:d=120' -af "volume=0:enable='gt(t,5)'" \
      -map 0 -map 1 -pix_fmt yuv420p -c:v libx264 -preset veryfast -c:a aac "$work/videos/Silence.mp4" < /dev/null
  fi
  make 'Inception.2010.1080p.BluRay.mkv' 60 -c:v libx264 -c:a aac
  ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=s=720x1280:r=25:d=40' -f lavfi -i 'sine=f=440:d=40' -pix_fmt yuv420p -c:v libx264 -preset veryfast -c:a aac \
    "$work/videos/20261225_143012.mp4" < /dev/null
}

# The films of gallery.txt. They stand still, since nobody can see in a picture whether something moves, and so two hours of them are small.
# Their sound ends early: to find a picture Android reads on until it has seen twenty whole ones, and here those are minutes apart
make_gallery() {
  local file photo long day
  mkdir -p "$work/photos" "$work/gallery"
  printf '1\n00:00:05,000 --> 00:30:00,000\nWe reach base camp before the storm,\nor not at all.\n\n2\n00:30:02,000 --> 01:10:00,000\nBase to north station, do you read me?\n\n3\n01:10:02,000 --> 01:33:00,000\nWho leaves a tent this far from base?\n' > "$work/said.srt"
  printf '1\n00:00:05,000 --> 01:33:00,000\nWir erreichen das Basislager vor dem Sturm\n' > "$work/gesagt.srt"
  printf ';FFMETADATA1\n[CHAPTER]\nTIMEBASE=1/1\nSTART=0\nEND=1240\ntitle=The Last Ferry\n[CHAPTER]\nTIMEBASE=1/1\nSTART=1240\nEND=2860\ntitle=North Station\n[CHAPTER]\nTIMEBASE=1/1\nSTART=2860\nEND=4300\ntitle=White Out\n[CHAPTER]\nTIMEBASE=1/1\nSTART=4300\nEND=5640\ntitle=Morning\n' > "$work/parts.txt"
  one() {
    local size=1920:1080 more=()
    curl -sfL --retry 4 --max-time 60 -o "$work/photos/$2.jpg" "https://picsum.photos/id/$2/1920/1080" || { echo "No photograph $2" | tee -a "$OUT/not-made.txt"; return 0; }
    case "$1" in
      *20270101_16* | *20261230_10* | *20261221_142* | *WA00* | *status*)
        curl -sfL --retry 4 --max-time 60 -o "$work/photos/$2.jpg" "https://picsum.photos/id/$2/1080/1920" || true
        size=1080:1920 ;;
      *Polar*)
        # As wide as in a cinema, and as a phone that lies
        size=1920:886
        more=(-i "$work/said.srt" -i "$work/gesagt.srt" -i "$work/parts.txt" -map 0:v -map 1:a -map 1:a -map 2 -map 3 -map_metadata 4 -c:s srt
          -metadata:s:a:0 language=eng -metadata:s:a:1 language=deu -metadata:s:s:0 language=eng -metadata:s:s:1 language=deu -disposition:s:0 default) ;;
    esac
    mkdir -p "$(dirname "$work/gallery/$4/$1")"
    ffmpeg -hide_banner -loglevel error -y -loop 1 -framerate 1/5 -i "$work/photos/$2.jpg" -t 60 -f lavfi -i 'anullsrc=r=22050:cl=mono' "${more[@]}" -t "$3" \
      -vf "scale=$size:force_original_aspect_ratio=increase,crop=$size,setsar=1,format=yuv420p" \
      -c:v libx264 -preset ultrafast -tune stillimage -crf 21 -g 24 -threads 1 -c:a aac -b:a 8k "$work/gallery/$4/$1" < /dev/null || echo "Could not make $1" | tee -a "$OUT/not-made.txt"
  }
  while IFS='|' read -r file photo long day _; do
    if [[ -z "$file" || "$file" == \#* ]]; then continue; fi
    while [ "$(jobs -rp | wc -l)" -ge 6 ]; do sleep 0.2; done
    one "$file" "$photo" "$long" "$day" &
  done < "$(dirname "$0")/gallery.txt"
  wait
}

# Puts them onto the phone, the oldest first, each on its day. Then the app is told what was watched already
put_gallery() {
  local day now
  adb shell settings put global auto_time 0
  now=$(date +%s)
  for day in 12 3 1 0; do
    adb shell "date @$((now - day * 86400))" > /dev/null
    adb push "$work/gallery/$day/." /sdcard/ > /dev/null
    adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null 2>&1 || true
    sleep 3
  done
  python3 "$(dirname "$0")/watched.py" "$work/gallery" "$(dirname "$0")/gallery.txt" > "$work/seen.json"
  put_data seen.json "$(cat "$work/seen.json")"
}

# <name> The picture of a page, once nothing on it changes any more
calm() {
  local before='' now
  for _ in $(seq 12); do
    shot "$1"
    now=$(md5sum < "$OUT/$1.png")
    if [ "$now" = "$before" ]; then return 0; fi
    before="$now"
    sleep 0.8
  done
}

# <name> Scrolls down a page, and takes its picture there
further() {
  adb shell input swipe 540 1700 540 600 400
  sleep 1.5
  calm "$1"
}

# <what the pictures begin with> Every first page, and what one can reach from there
looks() {
  again
  sleep 2
  calm "$1-10-home"
  further "$1-11-home-below"
  tab 'All'
  calm "$1-20-all"
  tab 'Films'
  calm "$1-21-films"
  tab 'Shows'
  calm "$1-22-shows"
  tab 'Folders'
  calm "$1-23-folders"
  further "$1-24-folders-below"
  tab 'Personal'
  calm "$1-30-personal"
  tab 'Downloads'
  calm "$1-40-downloads"
}

# A phone as in a shop window: always the same time, a full battery, nothing else at the top, and no buttons below
tidy() {
  local one
  if [ -n "$S25" ]; then
    adb shell wm size 1080x2340
    adb shell wm density 450
  fi
  adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural > /dev/null 2>&1 || true
  adb shell settings put global sysui_demo_allowed 1
  for one in 'enter' 'clock -e hhmm 0941' 'battery -e level 100 -e plugged false' 'network -e mobile hide' 'notifications -e visible false'; do
    # shellcheck disable=SC2086
    adb shell am broadcast -a com.android.systemui.demo -e command $one > /dev/null || true
  done
  sleep 2
}

check_show() {
  local polar="$MOVIES/Polar.Night.2024.1080p.BluRay.mkv" one
  tidy
  put_data settings.json '{"look":"DARK"}'
  looks d
  tab 'Shows'
  tap 'Deep Blue World'
  sleep 2
  calm d-25-show
  go_back
  tab 'Home'
  hold 'Polar Night .2024.'
  sleep 1.5
  calm d-26-options
  go_back
  tab 'Personal'
  tap 'Select'
  sleep 1
  adb shell input tap 250 800
  sleep 0.5
  adb shell input tap 900 700
  sleep 1
  calm d-31-select
  go_back
  tap 'Search'
  sleep 2
  calm d-50-search-empty
  adb shell input text 'base'
  sleep 3
  calm d-51-search
  again
  tap 'Settings'
  sleep 1.5
  calm d-60-settings
  further d-61-settings-below
  for one in Subtitles Sound Picture 'Gestures and buttons' Watching 'Library and privacy' Downloads; do
    again
    tap 'Settings'
    sleep 1
    row "$one"
    sleep 1.5
    calm "d-62-$(tr 'A-Z' 'a-z' <<< "${one%% *}")"
  done
  # The player, lying and standing
  open_video "$polar"
  sleep 6
  shot d-70-plain
  buttons
  calm d-71-player
  tap 'Subtitles'
  sleep 2
  calm d-72-subtitles
  go_back
  buttons
  tap 'Sound'
  sleep 2
  calm d-73-sound
  go_back
  buttons
  tap 'More'
  sleep 2
  calm d-74-more
  go_back
  buttons
  tap 'Speed'
  sleep 2
  calm d-75-speed
  go_back
  buttons
  timeline 20 60 7000 d-76-scrub
  sleep 1
  buttons
  tap 'Rotate'
  sleep 3
  calm d-80-upright
  buttons 540 700
  calm d-81-upright-buttons
  tap 'More'
  sleep 2
  calm d-82-upright-more
  adb shell am force-stop "$PKG"
  put_data settings.json '{"look":"LIGHT"}'
  looks l
  tab 'Shows'
  tap 'Deep Blue World'
  sleep 2
  calm l-25-show
  again
  tap 'Settings'
  sleep 1.5
  calm l-60-settings
  adb shell am force-stop "$PKG"
  put_data settings.json '{"look":"BLACK","tint":"PINK"}'
  again
  sleep 2
  calm b-10-home
  tab 'All'
  calm b-20-all
  adb shell am force-stop "$PKG"
}

put_videos() {
  adb shell mkdir -p "$MOVIES/Series" /sdcard/DCIM/Camera
  local file
  for file in "$work"/videos/*; do
    case "$file" in
      *Planet* | *Caminandes*) adb push "$file" "$MOVIES/Series/" > /dev/null ;;
      *2026*) adb push "$file" /sdcard/DCIM/Camera/ > /dev/null ;;
      *) adb push "$file" "$MOVIES/" > /dev/null ;;
    esac
  done
  adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null 2>&1 || true
  sleep 4
}

# Prints the state and the position in ms, such as "PLAYING 5210"
state() {
  # Where it was when Android was last told, and how long it has played since
  on_phone 'cut -d " " -f 1 /proc/uptime; dumpsys media_session' | awk -v app="package=$PKG" '
    NR == 1 { now = $1 * 1000 }
    index($0, app) { near = NR }
    near && NR <= near + 12 && match($0, /state=PlaybackState \{state=[A-Z]*/) {
      name = substr($0, RSTART + 21 + 6, RLENGTH - 21 - 6)
      at = $0; sub(/.*[)], position=/, "", at); sub(/,.*/, "", at)
      speed = $0; sub(/.* speed=/, "", speed); sub(/,.*/, "", speed)
      told = $0; sub(/.* updated=/, "", told); sub(/,.*/, "", told)
      if (name == "PLAYING") at += (now - told) * speed
      printf "%s %d\n", name, at
      exit
    }' || true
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
          echo "| $1 | plays | $(on_phone 'logcat -d -s Mira:I' | grep ': opened' | tail -1 | sed 's/.*: picture/picture/')$(on_phone 'logcat -d -s Mira:W' | has 'chip got stuck' && echo ', software took over') |" | tee -a "$OUT/plays.md"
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
  echo "{\"guided\":true,\"decoding\":\"$1\"}" > "$work/settings.json"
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

# Writes down what is on the screen. Afterwards Android's tool locks the phone the way it was turned just then, which in a video
# is sideways. So back to upright, which a video doesn't care about
look() {
  adb shell 'uiautomator dump /data/local/tmp/ui.xml; settings put system user_rotation 0' > /dev/null 2>&1 || true
}

# Until the player has gone from the screen. Nobody can tap what isn't there yet
closed() {
  local try
  for try in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
    if ! on_phone 'dumpsys window' | grep mCurrentFocus | has -E 'PlayerActivity|null'; then
      upright
      return 0
    fi
    sleep 0.2
  done
  fault 'The player does not close'
}

# Until the phone has turned back after a video that lay on its side. What is tapped while it turns goes somewhere else
upright() {
  local try still=0 wide high
  for try in $(seq 24); do
    read -r wide high < <(on_phone 'dumpsys window displays' | sed -nE 's/.* cur=([0-9]+)x([0-9]+).*/\1 \2/p' | head -1) || true
    if [ "${wide:-0}" -lt "${high:-1}" ]; then still=$((still + 1)); else still=0; fi
    if [ $still = 3 ]; then return 0; fi
    sleep 0.25
  done
}

# Android's own panel lies over everything once a swipe has pulled it down
no_shade() {
  local try
  for try in $(seq 12); do
    adb shell cmd statusbar collapse
    sleep 0.5
    if ! on_phone 'dumpsys window' | grep mCurrentFocus | has NotificationShade; then return 0; fi
  done
}

# Now and then the test phone begins without a way out of its Wi-Fi. Nothing that comes from this computer would arrive there
reaches() {
  local try
  for try in 1 2 3; do
    if on_phone 'ping -c 1 -W 3 10.0.2.2 > /dev/null 2>&1 && echo yes' | has yes; then return 0; fi
    echo "The phone does not reach this computer, try $try" | tee -a "$OUT/positions.txt"
    adb shell svc wifi disable
    sleep 3
    adb shell svc wifi enable
    online || true
    sleep 3
  done
}

# A page is written down in one line, so ".*" would go on until its end
within() { echo "${1//.\*/[^\"]*}"; }

# What of it is called like this, as "left top right bottom" for each. <text>, from what comes through the pipe
places_of() { grep -oE "(text|content-desc)=\"$(within "$1")\"[^>]*bounds=\"[^\"]*\"" | grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | tr '[],' '   '; }

# Taps what has this text or description. The last one if there are several, or the first with WHICH=head, or with WHICH=page the first
# that isn't in the dock at the bottom of the app
tap() {
  local bounds='' wanted="$1" all page dock='' low=2260
  adb shell rm -f /data/local/tmp/ui.xml
  look
  all=$(on_phone 'cat /data/local/tmp/ui.xml 2>/dev/null' || true)
  # The dock comes after the page, and lies over it
  page="${all%%resource-id=\"dock\"*}"
  if [ "$page" != "$all" ]; then
    dock="${all#*resource-id=\"dock\"}"
    low=$(grep -oE 'bounds="\[[0-9]+,[0-9]+' <<< "$dock" | head -1 | grep -oE '[0-9]+$' || echo 2260)
    if [ -z "${WHICH:-}" ]; then bounds=$(places_of "$1" <<< "$dock" | tail -n 1) || true; fi
  fi
  if [ -n "$bounds" ]; then
    low=9999
  elif [ "${WHICH:-}" = page ]; then
    bounds=$(places_of "$1" <<< "$page" | head -n 1) || true
  else
    bounds=$(places_of "$1" <<< "$page" | "${WHICH:-tail}" -n 1) || true
    if [ -z "$bounds" ] && [ -n "${WHICH:-}" ]; then
      bounds=$(places_of "$1" <<< "$dock" | head -n 1) || true
      if [ -n "$bounds" ]; then low=9999; fi
    fi
  fi
  # Perhaps it is only on its way
  if [ -z "$bounds" ] && [ -z "${DEEPER:-}" ] && [ -z "${PATIENT:-}" ]; then
    sleep 1.5
    PATIENT=yes tap "$wanted"
    return
  fi
  # Further down the page, or the panel at the side
  if [ -z "$bounds" ] && [ "${DEEPER:-0}" -lt "${DEEPEST:-5}" ]; then
    if [[ "$(on_phone 'dumpsys window displays' | grep -m 1 -o 'cur=[0-9]*x[0-9]*')" == cur=2* ]]; then adb shell input swipe 2100 950 2100 350 500; else adb shell input swipe 540 1700 540 1100 500; fi
    sleep 1
    DEEPER=$((${DEEPER:-0} + 1)) tap "$wanted"
    return
  fi
  if [ -z "$bounds" ]; then
    fault "There is no \"$1\" to tap"
    shot "missing-$(echo "$1" | tr -c 'A-Za-z0-9\n' '-')"
    # Back to where the page began, so that what comes next has a chance. A sheet would go with it
    if [ -n "$dock" ]; then
      for _ in $(seq "${DEEPER:-0}"); do adb shell input swipe 540 900 540 1700 200; done
      sleep 1
    fi
    return 0
  fi
  # shellcheck disable=SC2086
  set -- $bounds
  local x=$((($1 + $3) / 2)) y=$((($2 + $4) / 2))
  # What is behind the dock or the phone's own bar can be seen but not touched. Then up with it, once
  if [ $y -gt "$low" ] && [ "${AGAIN:-}" != yes ]; then
    adb shell input swipe 540 1600 540 900 600
    sleep 1
    AGAIN=yes tap "$wanted"
    return
  fi
  if [ -n "${HOLD:-}" ]; then adb shell input swipe $x $y $x $y "$HOLD"; else adb shell input tap $x $y; fi
}

hold() { HOLD=900 tap "$1"; }

# For what can't be undone the finger has to stay for a while
press() { HOLD=2500 tap "$1"; }

# One of the pages at the bottom, or one of the ways to look at the videos
tab() {
  case "$1" in All | Films | Shows | Folders)
    tap 'Library'
    sleep 1.5
    WHICH=page tap "$1" ;;
  *) tap "$1" ;;
  esac
  sleep 1.5
}

# A row of a page, even if one of the pages at the bottom is called the same
row() { WHICH=page tap "$1"; }

# Opens the field to search in
search() {
  tap 'Search'
  sleep 1
}

# A sheet goes with a pull, a tap beside it, or the way back. It has no button for it
shut() {
  adb shell input keyevent BACK
  sleep 1
}

# What one rarely does with a video lies under a row of its own. <what> of it
convert() {
  tap 'Convert and send'
  sleep 1
  tap "$1"
}

# <percent> taps the timeline there. <percent> <percent> <ms> drags from one place to the other, and with a <picture> as well it keeps what
# one sees while the finger is still down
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
  elif [ $# = 3 ]; then
    adb shell input swipe $((from + (to - from) * $1 / 100)) $y $((from + (to - from) * $2 / 100)) $y "$3" || true
  else
    adb shell input swipe $((from + (to - from) * $1 / 100)) $y $((from + (to - from) * $2 / 100)) $y "$3" &
    sleep $(($3 / 1000 - 2))
    shot "$4"
    wait $! || true
  fi
}

pause() { adb shell input keyevent MEDIA_PAUSE; sleep 1; }

# Brings the buttons of the player. A tap hides them if they are there already. <x> <y> of a free place
buttons() {
  local try
  pause
  if sees 1 'More'; then return 0; fi
  for try in 1 2 3; do
    adb shell input tap "${1:-1200}" "${2:-300}"
    # A second tap would hide them again, if the phone only was slow
    if sees 5 'More'; then return 0; fi
  done
  fault 'The buttons do not come'
}

# Two fingers, of which the second comes late, and after the first has already moved to the side as if it wanted to go somewhere else in
# the video. Android's own tool has only one finger, so this tells the screen itself
check_pinch() {
  local screen most before after
  # Some phones have eleven of them, one for each screen they could have. The first one is the real one
  on_phone 'getevent -pl' > "$work/devices.txt"
  screen=$(awk '/^add device/ { device = $4; name = "" } /name:/ { name = $0 } /ABS_MT_POSITION_X/ { if (name ~ /multi_touch_1"/ && !real) real = device; if (!first) first = device } END { print real ? real : first }' "$work/devices.txt")
  # The phone with Android 17 has none: whoever taps there goes past the glass
  if [ -z "$screen" ]; then
    echo 'This phone has no glass for two fingers, so nothing is pinched' | tee -a "$OUT/positions.txt"
    return 0
  fi
  most=$(on_phone "getevent -pl $screen" | sed -n 's/.*ABS_MT_POSITION_X.*max \([0-9]*\).*/\1/p' | head -1)
  echo "The screen is $screen, up to $most" | tee -a "$OUT/positions.txt"
  python3 - "$screen" "${most:-32767}" > "$work/pinch.sh" <<'PY'
import sys
device, most = sys.argv[1], int(sys.argv[2])
# The phone lies on its left side: to the right on the video is down on the phone
def at(x, y): return int((1080 - y) / 1080 * most), int(x / 2400 * most)
def send(*events):
    for kind, code, value in events: print(f'sendevent {device} {kind} {code} {value}')
def finger(slot, x, y):
    a, b = at(x, y)
    # Without pressure Android takes it for a finger above the glass
    send((3, 47, slot), (3, 53, a), (3, 54, b), (3, 48, 100), (3, 58, 512))
def show(): send((0, 0, 0))
send((3, 47, 0), (3, 57, 11)); finger(0, 1100, 640); send((1, 330, 1)); show()
for x in range(1100, 960, -20): finger(0, x, 640); show()
print('sleep 0.05')
send((3, 47, 1), (3, 57, 12)); finger(1, 1400, 640); show()
for step in range(14): finger(0, 960 - step * 25, 640); finger(1, 1400 + step * 25, 640); show()
send((3, 47, 0), (3, 57, 4294967295), (3, 47, 1), (3, 57, 4294967295), (1, 330, 0)); show()
PY
  on_phone "getevent -pl $screen" > "$OUT/fingers.txt"
  adb push "$work/pinch.sh" /data/local/tmp/pinch.sh > /dev/null
  pause
  before=$(state)
  # What of it reaches Android
  adb shell "timeout 6 getevent -l $screen > /data/local/tmp/fingers.txt & sh /data/local/tmp/pinch.sh"
  sleep 0.4
  shot 5-pinched
  sleep 1.5
  on_phone 'cat /data/local/tmp/fingers.txt | head -120' >> "$OUT/fingers.txt" || true
  after=$(state)
  echo "Before the pinch $before, after it $after" | tee -a "$OUT/positions.txt"
  if [ "${before#* }" != "${after#* }" ]; then fault "A pinch goes somewhere else in the video ($before, then $after)"; fi
  buttons
  shot 5-larger
  if reads 'Show the whole picture'; then tap 'Show the whole picture'; else fault 'A pinch does not make the picture larger'; fi
  sleep 1
  if reads 'Show the whole picture'; then fault 'The whole picture does not come back'; fi
}

# What is personal stays off the first page, and every folder can be put elsewhere
check_places() {
  put_data settings.json '{}'
  open_app
  sleep 2
  if reads '25 Dec 2026, 14:30'; then fault 'A video from the camera is on the first page'; fi
  tab 'Folders'
  if reads 'Camera'; then fault 'The folder of the camera is on the main pages'; fi
  tap 'Choose folders'
  sleep 1
  shot 30-choose
  fingers 'Choose folders'
  tap 'Camera'
  sleep 1
  shot 31-where
  tap 'Don.t show'
  sleep 1
  tap 'Series'
  sleep 1
  tap 'Under .Personal.'
  sleep 1
  shot 32-chosen
  go_back
  if reads 'Series'; then fault 'A folder that was moved to “Personal” is still on the main pages'; fi
  tab 'Personal'
  shot 33-personal
  fingers 'Personal'
  expect 'Blue Planet, episode [123]' 'A folder that was moved to “Personal” is not there'
  if reads '25 Dec 2026, 14:30'; then fault 'A folder that is not to be shown is there'; fi
  adb shell am force-stop "$PKG"
  open_app
  tab 'All'
  if reads 'Blue Planet.*'; then fault 'The shows of a personal folder are on the main pages'; fi
}

check_screens() {
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 6
  shot 1-home
  tab 'Shows'
  shot 1-shows
  tap 'Blue Planet'
  sleep 3
  shot 2-show
  tap 'Play episode 1'
  sleep 1
  plays 'An episode' 3-playing
  # The middle of the screen brings the buttons
  buttons
  shot 4-buttons
  tap 'Subtitles'
  sleep 2
  shot 5-subtitles
  # A panel lies over the video. Nothing of the video may move or change its size because of it
  tap 'Close'
  sleep 1
  adb shell input tap 1200 300
  sleep 1.5
  shot 5-without-panel
  local differs
  differs=$(ffmpeg -hide_banner -loglevel error -i "$OUT/5-subtitles.png" -i "$OUT/5-without-panel.png" -filter_complex '[0]crop=1100:900:150:90,format=gray[a];[1]crop=1100:900:150:90,format=gray[b];[a][b]blend=all_mode=difference,signalstats,metadata=print:file=-' -f null - < /dev/null | sed -n 's/.*YAVG=//p' | head -1)
  echo "With a panel the video differs by $differs" | tee -a "$OUT/positions.txt"
  if ! python3 -c "import sys; sys.exit(0 if float('${differs:-99}') < 6 else 1)"; then fault "A panel changes the video ($differs)"; fi
  check_pinch
  buttons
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
  # The last row of all has to be in reach too
  tap 'Player settings'
  sleep 2
  shot 8-player-settings
  tap 'Back'
  sleep 1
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
  go_back
  sleep 1
  tab 'Folders'
  shot 18-folders
  tap 'Movies'
  sleep 3
  shot 19-folder
  adb shell input keyevent BACK
  sleep 1
  tab 'Personal'
  shot 19-personal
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
  tab 'Shows'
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
  for try in $(seq 20); do
    sleep 1
    if on_phone 'logcat -d -s Mira:I' | has 'opened Blue.Planet.S01E02'; then break; fi
  done
  sleep 2
  shot 24-second-episode
  if ! on_phone 'logcat -d -s Mira:I' | has 'opened Blue.Planet.S01E02'; then fault 'The second episode did not follow the first'; fi
  adb shell am force-stop "$PKG"
  put_data settings.json '{"look":"LIGHT"}'
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 5
  shot 25-home-light
  adb shell am force-stop "$PKG"
  check_places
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
# <what> Whether it is in what comes through the pipe. That is read to its end: "grep -q" stops at the first one, which breaks the
# pipe, and then the whole line counts as a failure although it was found
has() {
  local all
  all=$(cat)
  grep -q "$@" <<< "$all"
}

reads() {
  adb shell rm -f /data/local/tmp/ui.xml
  look
  on_phone 'cat /data/local/tmp/ui.xml 2>/dev/null' | grep -cE "(text|content-desc)=\"$(within "$1")\"" > /dev/null
}

# <seconds> <text> whether it says that in this time
sees() {
  local until=$((SECONDS + $1))
  while true; do
    if reads "$2"; then return 0; fi
    if [ $SECONDS -ge $until ]; then return 1; fi
    sleep 0.5
  done
}

# <text> <what it means if it isn't there>
expect() {
  local try
  for try in 1 2 3 4; do
    if reads "$1"; then return 0; fi
    sleep 1
  done
  shot "missing-$(echo "$1" | tr -c 'A-Za-z0-9\n' '-')"
  on_phone 'cat /data/local/tmp/ui.xml' > "$OUT/missing-$(echo "$1" | tr -c 'A-Za-z0-9\n' '-').xml" || true
  fault "$2"
}

# <ms> waits until the video has come so far
until_at() {
  local now try
  for try in $(seq 40); do
    now=$(state)
    if [[ "$now" == *' '* ]] && [ "${now#* }" -ge "$1" ]; then return 0; fi
    sleep 1
  done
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
  local uid what="$2"
  # What fingers can do is explained once, before the first video. That is looked at in "look"
  if [ "$1" = settings.json ]; then what=$(sed 's/^{/{"guided":true,/; s/,}$/}/' <<< "$2"); fi
  uid=$(on_phone "stat -c %u /data/data/$PKG")
  echo "$what" > "$work/data.json"
  adb push "$work/data.json" /data/local/tmp/data.json > /dev/null
  on_phone "mkdir -p /data/data/$PKG/files && cp /data/local/tmp/data.json /data/data/$PKG/files/$1 && chown -R $uid:$uid /data/data/$PKG/files && restorecon -R /data/data/$PKG"
}

open_video() {
  adb shell am start -a android.intent.action.VIEW -d "'file://$1'" -t 'video/*' -n "$PLAYER" > /dev/null
}

# As a tap on the sign of the app does it
by_its_sign() { adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "$PKG/.MainActivity" > /dev/null; }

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
  if [ ! -s "$work/starts.txt" ]; then fault 'No video showed a first picture'; elif [ "$(middle < "$work/starts.txt")" -gt 12000 ]; then fault 'Videos take too long to start'; fi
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
  tab 'Shows'
  tap 'Blue Planet'
  sleep 2
  local before
  before=$(started)
  tap 'Resume episode 1'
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
  tap 'Subtitles'
  sleep 1
  tap 'Search the dialogue'
  sleep 3
  shot 3-what-was-said
  tap 'Search for a word' || true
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
  tab 'Folders'
  tap 'Clean up'
  sleep 2
  tap 'Duplicates'
  sleep 2
  tap 'Select all but one of each'
  sleep 1
  shot 8-clean-up
  expect 'Delete 1 video, .*' 'Clean up does not offer to delete the copy'
  press 'Delete 1 video, .*'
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
  if ! on_phone 'logcat -d -s Mira:I' | has 'without the black bars: 1280x5'; then fault 'The black bars were not cut off'; fi
  buttons
  tap 'Subtitles'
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
  # The graphics of a test phone without a chip for them give up on such filters now and then, and take the app with them. Then once more
  if [ -z "$(on_phone "pidof $PKG" || true)" ] || on_phone 'logcat -d -s ActivityManager:E' | has 'stuck fence'; then
    echo 'The graphics of the test phone gave up on the filters' | tee -a "$OUT/positions.txt"
    sleep 5
    adb shell am force-stop "$PKG"
    open_video "$bars"
    sleep 6
  fi
  plays 'Sharper and warmer' 7-sharper-and-warmer
  if on_phone 'logcat -d -s mpv' | grep -iE 'shader.*(error|fail)|error.*shader'; then fault 'A filter for the picture does not work'; fi
  # Android only says so a few seconds later
  sleep 6
  adb shell am force-stop "$PKG"
  hangs | grep -vxFf "$work/hangs-before" > "$work/hangs-excused" || true
  on_phone 'logcat -d -s ActivityManager:E' | grep -B 4 'stuck fence' | grep 'ANR in' >> "$work/hangs-excused" || true
  # Both languages again: larger, and then with the first one at the top
  put_data settings.json '{"subtitleLook":{"scale":1.4}}'
  open_video "$bars"
  sleep 5
  shot 7-two-larger
  adb shell am force-stop "$PKG"
  put_data settings.json '{"subtitleLook":{"position":8}}'
  open_video "$bars"
  sleep 5
  shot 7-two-changed-places
  buttons
  shot 7-two-below-the-title
  adb shell am force-stop "$PKG"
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
  if ! on_phone 'ls /sdcard/Pictures/Mira/' | has 'Blue Planet'; then fault 'The snapshot is not in the gallery'; else adb pull /sdcard/Pictures/Mira "$OUT/Mira" > /dev/null || true; fi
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
  sleep 2
  shot 12-picture-after-two-seconds
  sleep 1
  plays 'The picture is back' 12-picture-again

  # Louder than loud
  adb shell media volume --stream 3 --set 12 > /dev/null 2>&1 || true
  (adb shell input swipe 2000 950 2000 150 3000 || true) &
  sleep 2.6
  shot 13-as-loud-as-the-phone
  wait $! || true
  sleep 1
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
  tap 'Start the part here[^"]*'
  before=$(state)
  before="${before#* }"
  sleep 3
  tap 'End the part here[^"]*'
  sleep 15
  shot 14-repeat
  is_at $((before / 1000 - 4)) $((before / 1000 + 14)) 'Repeating'
  tap 'Save this part as a clip'
  sleep 6
  if ! on_phone 'ls /sdcard/Movies/Mira/' | has 'Blue Planet.*mp4'; then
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
  # The last one of a list. While that still moves, a tap meets the one beside it
  adb shell input swipe 2100 950 2100 350 500
  sleep 2
  tap 'When this video ends'
  sleep 1
  if reads 'In 45 minutes'; then fault 'The sleep timer can not be set'; fi
  buttons
  timeline 95
  sleep 1
  adb shell input keyevent MEDIA_PLAY
  sleep 16
  shot 16-asleep
  if reads 'Next in .*'; then fault 'The next episode is offered although one sleeps'; fi
  sleep 4
  if on_phone 'logcat -d -s Mira:I' | has 'opened Blue.Planet.S01E02'; then fault 'The next episode started although one sleeps'; fi
  # Whoever is awake again sees it from the beginning, and then the next one comes as always
  if [[ "$(state)" != PAUSED* ]]; then fault "The video does not stop for who sleeps ($(state))"; fi
  adb shell am force-stop "$PKG"
  check_keys
}

# As with a tablet's keyboard, or in DeX
check_keys() {
  open_video "$MOVIES/Series/Blue.Planet.S01E01.1080p.x264.mkv"
  plays 'Before the keys' 17-keys
  adb shell input keyevent KEYCODE_SPACE
  sleep 1
  if [[ "$(state)" != PAUSED* ]]; then fault 'The space bar does not pause'; fi
  adb shell input keyevent KEYCODE_5
  sleep 2
  is_at 57 63 'The key 5'
  adb shell input keyevent KEYCODE_DPAD_RIGHT
  sleep 2
  is_at 66 74 'The arrow to the right'
  shot 18-arrow
  adb shell input keyevent KEYCODE_J
  sleep 2
  is_at 57 63 'The key J'
  adb shell input keyevent KEYCODE_SPACE
  sleep 2
  if [[ "$(state)" != PLAYING* ]]; then fault 'The space bar does not play'; fi
  adb shell am force-stop "$PKG"
  # Only in a list is there a next one
  open_app
  sleep 3
  tab 'Shows'
  tap 'Blue Planet'
  sleep 2
  tap 'Play episode 1'
  plays 'From the list' 19-list
  adb shell input keyevent KEYCODE_N
  sleep 6
  if ! on_phone 'logcat -d -s Mira:I' | has 'opened Blue.Planet.S01E02'; then fault 'The key N does not go to the next episode'; fi
  adb shell input keyevent KEYCODE_ESCAPE
  sleep 2
  if on_phone 'dumpsys window' | grep mCurrentFocus | has PlayerActivity; then fault 'Esc does not leave the video'; fi
  adb shell am force-stop "$PKG"
}

# What the phone wrote down so far
lines() { on_phone "cat /data/data/$PKG/files/heard/*/lines.srt 2> /dev/null" || true; }

# <seconds> <what has to be in there>. Prints how long it took
written() {
  local begun=$SECONDS
  while [ $((SECONDS - begun)) -lt "$1" ]; do
    if lines | has -i "$2"; then
      echo "\"$2\" was written down after $((SECONDS - begun)) s" | tee -a "$OUT/heard.txt"
      return 0
    fi
    sleep 2
  done
  return 1
}

check_heard() {
  local size
  open_video "$MOVIES/Speech.mkv"
  plays 'With speech' 0-plays
  buttons
  tap 'Subtitles'
  sleep 1
  tap 'Write them from the speech'
  sleep 1.5
  shot 1-offer
  tap 'Write the subtitles'
  sleep 4
  shot 2-begins
  if ! written 240 'country'; then
    shot 3-nothing
    lines > "$OUT/lines.srt"
    fault 'The phone does not write down what is said'
    return 0
  fi
  sleep 2
  shot 3-writes
  expect 'Written until.*|All of it is written.*' 'Nobody says how far it is'
  size=$(on_phone "stat -c %s /data/data/$PKG/files/ears/ggml-base-q5_1.bin")
  if [ "$size" != 59707625 ]; then fault "What listens is not whole ($size)"; fi
  # Begun before the video was over, and left. It goes on by itself
  adb shell am force-stop "$PKG"
  sleep 1
  open_video "$MOVIES/Speech.mkv"
  sleep 3
  adb shell input keyevent KEYCODE_0
  sleep 6
  shot 4-shown
  # It writes from where one watches on. Here it is slower than the video, which would be over before
  pause
  if ! written 240 '^00:01:0.*'; then fault 'It does not go on the next time'; fi
  lines | tee "$OUT/lines.srt"
  if lines | grep -E '^00:00:(0[2-9]|1[0-3])' | has .; then :; else fault 'The lines come at another time than the words'; fi
  adb shell input keyevent KEYCODE_6
  sleep 4
  shot 5-second-time
  buttons
  tap 'Subtitles'
  sleep 1
  expect 'From the speech' 'The new subtitles are not in the list'
  shot 6-list
  adb shell am force-stop "$PKG"
  open_app
  sleep 3
  check_smaller
  adb shell am force-stop "$PKG"
  check_together
  check_kids
}

# A video that is much larger than it has to be, made smaller
check_smaller() {
  local name before after
  tab 'All'
  hold 'Too large'
  sleep 2
  shot 30-options
  convert 'Make it smaller'
  sleep 2
  shot 31-smaller
  tap 'Make it smaller'
  sleep 3
  shot 32-works
  local try
  for try in $(seq 60); do
    if reads 'Delete the large one' || reads 'Your phone can.t convert this video.'; then break; fi
    sleep 2
  done
  shot 33-done
  expect 'Delete the large one' 'The video does not get smaller'
  name=$(on_phone "ls $MOVIES/Mira/ | grep 'Too large'" | head -1)
  before=$(stat -c %s "$work/videos/Too large.mp4")
  adb pull "$MOVIES/Mira/$name" "$work/smaller.mp4" > /dev/null || true
  after=$(stat -c %s "$work/smaller.mp4" 2> /dev/null || echo 0)
  echo "$name: $after instead of $before" | tee -a "$OUT/positions.txt"
  ffprobe -hide_banner -loglevel error -show_entries stream=codec_name,width,height,duration -of csv=p=0 "$work/smaller.mp4" | tee "$OUT/smaller.txt"
  if [ "$after" = 0 ] || [ "$after" -ge "$before" ]; then fault 'The smaller video is not smaller'; fi
  if ! grep -qE '(1280,720|720,1280)' "$OUT/smaller.txt" || [ "$(grep -c . "$OUT/smaller.txt")" != 2 ]; then fault 'The smaller video is not what was asked for'; fi
}

# Children see one folder and nothing else, until the time is over
# Android's own word about a pinned app lies over everything, and the tool that reads the screen doesn't see it
got_it() {
  adb shell input tap 860 2133
  sleep 1.5
}

# Android keeps the pin for a moment after an app was ended, and opens nothing until then
unpin() {
  adb shell am task lock stop > /dev/null 2>&1 || true
  adb shell am force-stop "$PKG"
  sleep 3
}

check_kids() {
  put_data settings.json "{\"kids\":{\"on\":true,\"folders\":[\"Movies/Series\"],\"minutes\":30},\"lectures\":{\"Movies/Series\":1.5}}"
  open_app
  sleep 3
  shot 50-kids
  got_it
  shot 51-kids
  if ! on_phone 'dumpsys activity activities' | grep -E 'mLockTaskModeState' | tee -a "$OUT/kids.txt" | has PINNED; then fault 'The app is not pinned for children'; fi
  if reads 'Settings'; then fault 'Children get into the settings'; fi
  if reads 'Inception .2010.'; then fault 'Children see what was not chosen for them'; fi
  adb shell input keyevent BACK
  sleep 1
  expect 'End kids mode' 'Children get out with the back button'
  WHICH=head tap 'Blue Planet.*'
  plays 'For children' 52-kids-plays
  # Not with "buttons": what that looks for isn't there for children
  pause
  if ! reads 'Play|Pause'; then adb shell input tap 1200 300; sleep 1; fi
  shot 53-kids-buttons
  if reads 'More' || reads 'Subtitles'; then fault 'Children get at the settings of the player'; fi
  unpin
  put_data settings.json "{\"kids\":{\"on\":true,\"folders\":[\"Movies/Series\"],\"minutes\":30,\"day\":$(($(on_phone 'date +%s') / 86400)),\"usedMs\":1790000}}"
  open_app
  sleep 3
  got_it
  WHICH=head tap 'Blue Planet.*'
  sleep 30
  shot 54-kids-over
  expect "That.s it for today." 'The time is over, but it goes on'
  if [[ "$(state)" == PLAYING* ]]; then fault 'It still plays after the time is over'; fi
  unpin
  put_data settings.json '{"lectures":{"Movies/Series":1.5}}'
  open_app
  sleep 3
  tab 'Folders'
  tap 'Series'
  sleep 2
  shot 55-lectures
  expect '0 of 3 watched.*' 'Nobody says how much of the course is left'
  unpin
}

# This computer follows the phone, and then the phone follows this computer
check_together() {
  local address port told at lead
  open_video "$MOVIES/Series/Blue.Planet.S01E01.1080p.x264.mkv"
  plays 'Before others come' 40-plays
  buttons
  tap 'More'
  sleep 1.5
  tap 'Watch together'
  sleep 1.5
  shot 41-together
  tap 'Begin'
  sleep 3
  shot 42-code
  look
  address=$(on_phone 'cat /data/local/tmp/ui.xml' | grep -oE 'http://[0-9.]*:[0-9]*/[0-9a-f]*/' | head -1) || true
  port=$(sed -E 's|.*:([0-9]+)/.*|\1|' <<< "$address")
  if [ -z "$port" ]; then fault 'There is no address to watch together'; return 0; fi
  adb forward tcp:9001 "tcp:$port" > /dev/null
  address="http://127.0.0.1:9001/$(cut -d/ -f4 <<< "$address")"
  # It was paused to get at the buttons
  adb shell input keyevent MEDIA_PLAY
  sleep 2
  curl -s "$address/" > "$OUT/together.html" || true
  if ! grep -q 'Watch in Mira' "$OUT/together.html"; then fault 'The others do not get the page'; fi
  told=$(curl -s "$address/now?me=one") || true
  echo "It says $told" | tee -a "$OUT/together.txt"
  if ! grep -q '"path":"/Blue.Planet.S01E01.1080p.x264.mkv"' <<< "$told" || ! grep -q '"paused":false' <<< "$told"; then fault "The phone that leads says $told"; fi
  if [ "$(curl -s "$address/Blue.Planet.S01E01.1080p.x264.mkv?with" | cmp - "$work/videos/Blue.Planet.S01E01.1080p.x264.mkv" && echo same)" != same ]; then fault 'The others do not get the video'; fi
  curl -s "$address/now?me=one" > /dev/null
  expect 'One is watching with you' 'Nobody says that somebody is there'
  tap 'Stop'
  sleep 2
  shot 42-stopped
  if curl -s -m 5 "$address/now" | has path; then fault 'It still leads after one stopped it'; fi
  adb shell am force-stop "$PKG"

  python3 .github/scripts/lead.py "$work/videos/Blue.Planet.S01E02.1080p.x264.mkv" > "$OUT/lead.txt" 2>&1 &
  lead=$!
  sleep 1
  curl -s 'http://127.0.0.1:8900/set?at=50000&paused=0' > /dev/null
  adb shell am start -a android.intent.action.VIEW -d "'http://10.0.2.2:8900/secret/Blue.Planet.S01E02.1080p.x264.mkv?with'" -t 'video/*' -n "$PLAYER" > /dev/null
  sleep 18
  shot 43-follows
  at=$(curl -s 'http://127.0.0.1:8900/set?paused=1')
  sleep 4
  told=$(state)
  echo "The one that leads stopped at $at, the other one is at $told" | tee -a "$OUT/together.txt"
  if [[ "$told" != PAUSED* ]]; then fault "The phone does not pause with the other one ($told)"; fi
  if [ "${told#* }" -lt $((at - 400)) ] || [ "${told#* }" -gt $((at + 400)) ]; then fault "The phone is somewhere else than the one that leads ($at, but $told)"; fi
  curl -s 'http://127.0.0.1:8900/set?at=20000&paused=0' > /dev/null
  sleep 9
  at=$(curl -s 'http://127.0.0.1:8900/set?paused=1')
  sleep 4
  told=$(state)
  echo "Then it stopped at $at, the other one is at $told" | tee -a "$OUT/together.txt"
  if [ "${told#* }" -lt $((at - 400)) ] || [ "${told#* }" -gt $((at + 400)) ]; then fault "The phone does not skip with the other one ($at, but $told)"; fi
  buttons
  tap 'More'
  sleep 1.5
  tap 'Watch together'
  sleep 1
  shot 44-follows
  expect 'Go on alone' 'One can not leave the other one'
  kill "$lead" 2> /dev/null || true
  expect 'The other phone doesn.t answer any more.' 'Nobody says that the other one is gone'
  adb shell am force-stop "$PKG"
}

# This computer is a TV. Calls to everybody don't get out of an emulated phone, so its address is typed
check_tv() {
  python3 .github/scripts/tv.py "$work/on-tv.mkv" > "$OUT/tv.txt" 2>&1 &
  local tv=$!
  hold 'Inception .2010.'
  sleep 2
  tap 'On a TV'
  sleep 6
  shot 26-no-tv
  tap 'The TV.s address, such as 192.168.1.20'
  sleep 1
  adb shell input text '10.0.2.2'
  adb shell input keyevent ENTER
  expect 'Living room' 'The TV is not found'
  shot 27-tv-found
  tap 'Living room'
  sleep 6
  shot 28-remote
  fingers 'On Living room'
  if ! grep -q 'all of it' "$OUT/tv.txt"; then fault 'The TV does not get the video'; fi
  if ! cmp "$work/on-tv.mkv" "$work/videos/Inception.2010.1080p.BluRay.mkv"; then fault 'The TV does not get the same file'; fi
  if ! on_phone "dumpsys activity services $PKG" | has TvService; then fault 'Nothing keeps the TV supplied with the screen off'; fi
  tap 'Pause'
  sleep 2
  if ! grep -q Pause "$OUT/tv.txt"; then fault 'The TV does not pause'; fi
  timeline 50
  sleep 2
  if ! grep -qE 'to (29|30|31)' "$OUT/tv.txt"; then fault 'The TV does not go where the finger points'; fi
  go_back
  sleep 1
  expect 'On Living room' 'Outside of the page nobody sees what is on the TV'
  shot 29-tv-bar
  tap 'Stop'
  sleep 3
  if ! tail -1 "$OUT/tv.txt" | has Stop; then fault 'The TV does not stop'; fi
  if on_phone "dumpsys activity services $PKG" | has 'isForeground=true'; then fault 'The service for the TV stays'; fi
  kill "$tv" || true
}

# This computer is the other phone. It gets the address from the page, as a camera would, and takes the video
check_sending() {
  local address port
  hold 'Inception .2010.'
  sleep 2
  convert 'Send to another phone'
  sleep 3
  shot 24-send
  fingers 'Send to another phone'
  look
  address=$(on_phone 'cat /data/local/tmp/ui.xml' | grep -oE 'text="[^"]*http://[0-9.]*:[0-9]*/[0-9a-f]*/' | head -1 | sed 's/.*http:/http:/')
  port=$(sed -E 's|.*:([0-9]+)/.*|\1|' <<< "$address")
  echo "The other phone finds it at $address" | tee -a "$OUT/positions.txt"
  if [ -z "$port" ]; then fault 'There is no address to send from'; return 0; fi
  adb forward tcp:9000 "tcp:$port" > /dev/null
  address="http://127.0.0.1:9000/$(cut -d/ -f4 <<< "$address")"
  curl -s "$address/" > "$OUT/send.html" || true
  if ! grep -q 'Save on this device' "$OUT/send.html"; then fault 'The other phone does not get the page'; fi
  if ! grep -q '<img[^>]*base64,' "$OUT/send.html"; then fault 'The page shows no picture of the video'; fi
  curl -s -o "$work/sent.mkv" "$address/Inception.2010.1080p.BluRay.mkv?save" || true
  if ! cmp "$work/sent.mkv" "$work/videos/Inception.2010.1080p.BluRay.mkv"; then fault 'The other phone does not get the same file'; fi
  if [ "$(curl -s -o /dev/null -w '%{http_code}' "$address/Two.mkv")" = 200 ]; then fault 'The other phone gets files that were not sent'; fi
  expect 'All of it is sent.' 'Nobody says that it is sent'
  shot 25-sent
  go_back
  if curl -s -m 5 "$address/" | has 'Save'; then fault 'It still sends after one left the page'; fi
}

# The other half of it, on a phone of its own
check_learn() {
  local at before try
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 3
  adb shell am force-stop "$PKG"

  # Line by line
  put_data settings.json '{"learn":true}'
  before=$(started)
  open_video "$MOVIES/Series/Blue.Planet.S01E02.1080p.x264.mkv"
  first_picture $((before + 1))
  sleep 4
  # On a phone that is too busy, a swipe may have no way in between, and then is a tap
  for try in 1 2 3; do
    adb shell input swipe 1500 400 700 400 500
    sleep 2
    at=$(state)
    if [ "${at#* }" -ge 30000 ]; then break; fi
    sleep 4
  done
  pause
  sleep 1
  is_at 30 50 'A swipe to the next line'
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
  expect 'Unnamed bookmark' 'The bookmark is not there'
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
  search
  adb shell input text 'https://example.org/a.mp4'
  sleep 2
  expect 'Play this link' 'A link can not be played'
  adb shell am force-stop "$PKG"
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 4
  if on_phone 'dumpsys input_method' | has 'mInputShown=true'; then
    shot keyboard-by-itself
    fault 'The keyboard comes although nobody asked for it'
    adb shell input keyevent BACK
    sleep 1
  fi
  tab 'Folders'
  tap 'Movies'
  sleep 2
  hold 'Inception .2010.'
  sleep 2
  shot 19-options
  tap 'Later'
  sleep 2
  shut
  shot 20-watch-later
  tab 'Home'
  for try in 1 2 3; do
    adb shell input swipe 540 1700 540 900 400
    sleep 1
    look
    if on_phone 'cat /data/local/tmp/ui.xml' | has 'text="Watch later"'; then break; fi
  done
  expect 'Watch later' 'The video for later is not on the first page'
  tab 'Folders'
  tap 'Movies'
  sleep 2
  hold 'Inception .2010.'
  sleep 2
  tap 'Add to a collection'
  sleep 2
  tap 'New collection'
  adb shell input text 'Rainy%sdays'
  sleep 1
  shot 22-collections
  tap 'Add'
  sleep 2
  shut
  tab 'Folders'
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
  open_app
  sleep 2
  tab 'Folders'
  tap 'Movies'
  sleep 2
  check_sending
  check_tv
  adb shell am force-stop "$PKG"
  check_lock
}

# The whole app behind the lock of the phone
check_lock() {
  adb shell locksettings set-pin 1111 > /dev/null
  put_data settings.json '{"lock":true}'
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  sleep 3
  if reads 'Home'; then fault 'The app opens although it is locked'; fi
  unlock
  expect 'Home' 'The app does not open after unlocking'
  adb shell input keyevent HOME
  sleep 3
  adb shell am start -n "$PKG/.MainActivity" > /dev/null
  expect 'Home' 'The app locks although one was only away for a moment'
  adb shell input keyevent HOME
  sleep 65
  adb shell am start -n "$PKG/.MainActivity" > /dev/null
  sleep 3
  if reads 'Home'; then fault 'The app stays open however long one is away'; fi
  unlock
  expect 'Home' 'The app does not open again after unlocking'
  adb shell am force-stop "$PKG"
  # What another app hands over needs no lock
  open_video "$MOVIES/Inception.2010.1080p.BluRay.mkv"
  local at
  at=$(plays_soon)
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
  tap 'The intro starts here[^"]*'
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
  tab 'Folders'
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
  tap 'Subtitles'
  sleep 2
  shot 7-subtitles
  expect '[^"]*(SRT|srt)[^"]*' 'The subtitles next to the video on the PC are not there'
  adb shell input keyevent BACK
  sleep 1
  adb shell input keyevent BACK
  closed
  sleep 1
  tap 'Series'
  sleep 6
  shot 8-series
  tap 'Blue Planet, episode 2'
  sleep 8
  plays 'An episode from the PC' 9-episode
  adb shell input keyevent BACK
  closed
  sleep 1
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
  expect 'Home' 'The app does not open again after it was ended while the PC did not answer'
  sudo pkill -CONT smbd
  sleep 2
  tab 'Folders'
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
  tab 'Folders'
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

open_private() {
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  expect 'Home' 'The app does not come back'
  tab 'Personal'
  tap 'Private'
  sleep 3
  unlock
}

# Prints the state once something plays, or what it is after half a minute
plays_soon() {
  local try now=''
  for try in $(seq 30); do
    now=$(state)
    if [[ "$now" == PLAYING* ]] && [ "${now#* }" -gt 0 ]; then break; fi
    sleep 1
  done
  echo "$now"
}

# A page that no picture can be taken of: where everything is on it, without the code itself
plan() {
  look
  fingers "$1"
  on_phone 'cat /data/local/tmp/ui.xml' | sed -E 's/"[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}[^"]*"/"(the code)"/' > "$OUT/plan-$1.xml"
}

check_private() {
  local film
  film=$(on_phone "ls /sdcard/Movies/Series/Blue.Planet.S01E03*")
  # Android ends the app when it is allowed more than before
  adb shell appops set --uid "$PKG" MANAGE_EXTERNAL_STORAGE allow
  sleep 4
  adb shell locksettings set-pin 1111 > /dev/null
  adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
  expect 'Home' 'The app does not come back'
  sleep 2
  tab 'Folders'
  tap 'Series'
  sleep 2
  hold 'Blue Planet, episode 3'
  sleep 2
  shot 10-options
  tap 'Make it private'
  sleep 4
  if on_phone "ls '$film' 2>/dev/null" | has .; then fault 'The private video is still where everyone sees it'; fi
  if reads 'Blue Planet, episode 3'; then fault 'The private video is still in its folder'; fi
  adb shell input keyevent BACK
  sleep 1
  # Back to the top of the page
  adb shell input swipe 540 900 540 2000 300
  sleep 1
  tab 'Personal'
  tap 'Private'
  sleep 3
  if reads 'Blue Planet, episode 3'; then fault 'The private videos can be seen without unlocking'; fi
  unlock
  expect 'Blue Planet, episode 3' 'The private video does not show after unlocking'
  tap 'Blue Planet, episode 3'
  local at
  at=$(plays_soon)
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

  # Encrypted: nobody can tell from the files what they are, and it plays nevertheless
  local away='/sdcard/.Mira private' code tail
  on_phone "md5sum '$away'/*-*-*" | cut -d ' ' -f 1 > "$work/before.txt" || true
  plan 1-before
  tap 'Encrypt private videos'
  sleep 2
  plan 2-the-code
  look
  code=$(on_phone 'cat /data/local/tmp/ui.xml' | grep -oE 'text="[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}[^"]*"' | head -1 | sed 's/&#10;/-/; s/text="//; s/"//')
  if [ "${#code}" != 29 ]; then fault "There is no recovery code (${#code})"; fi
  tail=${code: -4}
  tap 'Encrypt'
  sleep 1
  if ! reads 'The last four characters'; then fault 'It encrypts although nobody has written the code down'; fi
  tap 'The last four characters'
  adb shell input text "$tail"
  sleep 1
  tap 'Encrypt'
  sleep 8
  expect 'Show the recovery code' 'The videos are not encrypted'
  plan 3-encrypted
  on_phone "ls -la '$away'" > "$OUT/encrypted.txt"
  if ! grep -q 'closed$' "$OUT/encrypted.txt" || on_phone "ls '$away'" | has -E '^[0-9a-f-]{36}$|list.json'; then fault 'Something is still not encrypted'; fi
  if on_phone "grep -rl 'Blue' '$away'" | has .; then fault 'The name can be read in the private folder'; fi
  tap 'Blue Planet, episode 3'
  at=$(plays_soon)
  if [[ "$at" != PLAYING* ]]; then fault "The encrypted video does not play (${at:-no player})"; fi
  adb shell input keyevent BACK
  sleep 2

  # The phone forgets the key, as if the app were new
  adb shell am force-stop "$PKG"
  on_phone "rm /data/data/$PKG/files/private.key"
  open_private
  expect 'Your private videos are encrypted.' 'It does not ask for the code'
  if reads 'Blue Planet, episode 3'; then fault 'The names can be read without the code'; fi
  plan 4-asks
  tap 'Recovery code'
  adb shell input text '0000-0000'
  adb shell input keyevent ENTER
  expect 'This isn.*t the right code.' 'Another code seems to be right'
  tap 'Clear'
  tap 'Recovery code'
  adb shell input text "$(tr 'A-Z' 'a-z' <<< "$code")"
  adb shell input keyevent ENTER
  sleep 3
  expect 'Blue Planet, episode 3' 'The code does not open the videos'

  # And back
  tap 'Encrypt private videos'
  sleep 1
  plan 5-stop
  tap 'Decrypt'
  sleep 8
  on_phone "md5sum '$away'/*-*-*" | cut -d ' ' -f 1 > "$work/after.txt" || true
  if [ ! -s "$work/before.txt" ] || ! cmp -s "$work/before.txt" "$work/after.txt"; then fault 'The video is not the same after it was encrypted'; fi
  if on_phone "ls '$away'" | has -E 'closed|key'; then fault 'Something is still encrypted'; fi

  hold 'Blue Planet, episode 3'
  sleep 2
  tap 'Move back to its folder'
  sleep 4
  if ! on_phone "ls '$film' 2>/dev/null" | has .; then fault 'The private video did not come back'; fi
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
    if on_phone 'ls /sdcard/Pictures/Mira/ 2>/dev/null' | has jpg; then break; fi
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
  # Without a graphics chip every picture takes a second or two here
  DEEPEST=9 tap 'About this video'
  sleep 2
  shot 6-details
  tap 'Close'
  adb shell input keyevent MEDIA_PLAY
  sleep 2
  adb shell input keyevent HOME
  sleep 12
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
  if on_phone "ls /data/data/$PKG/files/" | has posters; then fault 'Posters are looked for although nobody asked for them'; fi
  tap 'Settings'
  sleep 1
  shot 2-settings
  row 'Library and privacy'
  sleep 2
  tap 'Posters'
  sleep 1
  shot 2-turned-on
  if ! on_phone "cat /data/data/$PKG/files/settings.json" | has '"posters": *true'; then fault 'Posters can not be turned on'; fi
  go_back
  go_back
  for try in $(seq 30); do
    if [ "$(on_phone "ls /data/data/$PKG/files/posters 2>/dev/null | grep -c jpg")" -ge 3 ]; then break; fi
    sleep 1
  done
  sleep 2
  shot 3-with
  on_phone "cat /data/data/$PKG/files/posters.json" > "$OUT/posters.json" || true
  on_phone 'logcat -d -s Mira:W' | tail -20 > "$OUT/answers.txt" || true
  if ! grep -q '"at"' "$OUT/posters.json"; then fault "Nothing was found at all: $(grep -o 'no answer.*' "$OUT/answers.txt" | head -1)"; return 0; fi
  echo "Found after $try s: $(grep -o '"[a-z]*:[^"]*"' "$OUT/posters.json" | tr '\n' ' ')" | tee -a "$OUT/positions.txt"
  tab 'Shows'
  shot 3-shows
  expect 'Films' 'The films do not show'
  tab 'Films'
  shot 3-films
  expect 'Night of the Living Dead' 'A film is missing'
  if [ "$(grep -o '"file":"' "$OUT/posters.json" | wc -l)" -lt 3 ]; then fault 'Not all posters were found'; fi
  if grep -qi 'holiday' "$OUT/posters.json"; then fault 'The name of an own video was asked about'; fi
  tab 'Shows'
  tap 'Breaking Bad'
  sleep 2
  shot 4-show
  expect 'From TVmaze' 'Nobody says where the text comes from'
  tap 'Wrong poster[?]'
  sleep 1
  shot 5-not-this-one
  if reads 'From TVmaze'; then fault 'A wrong poster stays'; fi
  tap 'Back'
  sleep 1
  tab 'Films'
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
  tab 'Shows'
  shot 7-light-shows
  tab 'Films'
  shot 7-light-films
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
  local before at no="[Dd][Oo][Nn][^\"]{1,8}[Tt] [Aa][Ll][Ll][Oo][Ww][^\"]*"
  mkdir -p "$work/web"
  ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=s=640x360:r=25:d=90' -f lavfi -i 'sine=f=330:d=90' -pix_fmt yuv420p -c:v libx264 -preset veryfast -c:a aac \
    -movflags +faststart "$work/web/Open.Sea.2021.mp4" < /dev/null
  python3 "$(dirname "$0")/serve.py" "$work/web" 8000 > /dev/null 2>&1 &

  # Nothing is allowed yet, nor refused
  adb uninstall "$PKG" > /dev/null
  adb install "$apk" > /dev/null
  open_app
  shot 1-not-asked
  # A question that is closed without an answer can be asked again
  tap 'Allow'
  expect "$no" 'Android does not ask'
  shot 2-asked
  adb shell input keyevent BACK
  sleep 2
  shot 2-closed
  tap 'Allow'
  expect "$no" 'After closing the question it does not come again'
  DEEPER=3 tap "$no"
  sleep 2
  shot 2-refused-once
  tap 'Allow'
  expect "$no" 'After refusing once the question does not come again'
  DEEPER=3 tap "$no"
  sleep 2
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
  WHICH=head tap 'Play or download a link'
  sleep 2
  shot 5-link
  fingers 'Downloads, and nothing there'
  tap 'Paste any link'
  adb shell input text 'https://example.org/'
  sleep 1
  tap 'Download'
  sleep 6
  shot 6-a-page
  expect 'Close the page' 'A web page is not told from a video'
  fingers 'A page'
  tap 'Close the page'
  sleep 1
  tap 'Paste any link'
  adb shell input text 'http://10.0.2.2:8000/Open.Sea.2021.mp4'
  sleep 1
  tap 'Download'
  wait_for 20 'Rename'
  sleep 1
  shot 6-what-to-download
  fingers 'What to download'
  before=$(started)
  tap 'Play without downloading'
  first_picture $((before + 1))
  expect 'Got it' 'Nobody explains what fingers can do'
  shot 7-guide
  fingers 'The guide'
  tap 'Got it'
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
  # Nothing of it is on the phone but what was seen last
  if ! python3 -c "import sys; sys.exit(0 if float('$(colour "$OUT/14-only-links.png")' or 0) > 15 else 1)"; then fault 'A link that was played has no picture'; fi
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
  tab 'All'
  shot 20-videos
  fingers 'Videos'
  tab 'Folders'
  shot 20-folders
  fingers 'Folders'
  tab 'Personal'
  shot 20-personal
  tab 'Shows'
  shot 20-shows
  fingers 'Shows'
  tap 'Blue Planet'
  sleep 2
  shot 21-show
  fingers 'A show'
  go_back
  tab 'Home'
  adb shell input swipe 540 1700 540 700 500
  sleep 1
  shot 22-home-below
  tab 'Downloads'
  shot 22-downloads
  fingers 'Downloads'
  tap 'Settings'
  sleep 1
  shot 23-settings
  fingers 'Settings'
  tap 'Pink'
  sleep 1
  shot 24-pink
  go_back
  shot 25-home-pink
  search
  adb shell input text planet
  sleep 2
  shot 26-search
  adb shell am force-stop "$PKG"
  put_data settings.json '{"look":"LIGHT","tint":"RED"}'
  open_app
  shot 27-light-red
  tab 'All'
  shot 27-light-videos
  tab 'Folders'
  shot 27-light-folders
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
  tab 'Folders'
  shot 32-large-folders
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
  sleep 3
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

# The settings that came with "make it feature-packed"
check_packed() {
  local film="$MOVIES/Long lines.mkv" n seen part before
  # A grey picture, on which letters are easy to find, and much to say
  printf '1\n00:00:00,500 --> 00:01:58,000\nThis is a very long line that somebody wrote without thinking of small screens, and which goes on and on until there is no room left for it at all, and even then it does not end\n' > "$work/long.srt"
  printf '1\n00:00:00,500 --> 00:01:58,000\n[door creaks]\n- Привет, как дела сегодня вечером?\n' | iconv -f utf-8 -t cp1251 > "$work/old.srt"
  ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'color=0x404040:s=1920x1080:r=25:d=120' -f lavfi -i 'sine=f=330:d=120' -i "$work/long.srt" -map 0 -map 1 -map 2 -c:v libx264 -preset ultrafast -c:a aac -c:s srt \
    -metadata:s:s:0 language=eng -disposition:s:0 default "$work/long.mkv" < /dev/null
  # The same line in a style that forbids breaking it
  ffmpeg -hide_banner -loglevel error -y -i "$work/long.srt" "$work/styled.ass" < /dev/null
  sed -i 's/^PlayResY:.*/&\nWrapStyle: 2/' "$work/styled.ass"
  ffmpeg -hide_banner -loglevel error -y -i "$work/long.mkv" -i "$work/styled.ass" -map 0:v -map 0:a -map 1 -c copy -metadata:s:s:0 language=eng -disposition:s:0 default "$work/styled.mkv" < /dev/null
  adb push "$work/long.mkv" "$film" > /dev/null
  adb push "$work/styled.mkv" "$MOVIES/Styled.mkv" > /dev/null
  adb push "$work/long.mkv" "$MOVIES/Old letters.mkv" > /dev/null
  adb push "$work/old.srt" "$MOVIES/Old letters.srt" > /dev/null
  adb shell appops set "$PKG" MANAGE_EXTERNAL_STORAGE allow

  # <name> <settings> <video> shows a video with these
  with() {
    adb shell am force-stop "$PKG"
    put_data settings.json "$2"
    on_phone "rm -f /data/data/$PKG/files/seen.json"
    before=$(started)
    open_video "${3:-$film}"
    first_picture $((before + 1))
    sleep 6
    shot "$1"
  }
  # <picture> <width:height:x:y> prints the brightest thing there
  brightest() { ffmpeg -hide_banner -loglevel error -i "$OUT/$1.png" -vf "crop=$2,format=gray,signalstats,metadata=print:file=-" -f null - < /dev/null | sed -n 's/.*YMAX=//p' | head -1; }
  # <picture> <width:height:x:y> <yes or no> <what it means if not>
  letters() {
    seen=$(brightest "$1" "$2")
    echo "$1, $2: $seen" >> "$OUT/positions.txt"
    if [ "$3" = yes ] && [ "${seen%.*}" -lt 180 ]; then fault "$4 ($seen)"; fi
    if [ "$3" = no ] && [ "${seen%.*}" -gt 120 ]; then fault "$4 ($seen)"; fi
  }

  # The screen is 2400 by 1080, and the picture 1920 wide in its middle
  with 1-wrapped '{}'
  letters 1-wrapped 1200:300:600:780 yes 'There are no subtitles at the bottom'
  letters 1-wrapped 200:400:20:680 no 'A long line goes beyond the picture'
  with 2-narrow '{"subtitleLook":{"width":50}}'
  letters 2-narrow 800:500:800:580 yes 'Narrow subtitles are gone'
  letters 2-narrow 400:1080:60:0 no 'Narrow subtitles are not narrow'
  with 3-top '{"subtitleLook":{"position":10,"ink":"YELLOW","edge":"BOX","scale":1.3}}'
  letters 3-top 1200:300:600:0 yes 'Subtitles do not go to the top'
  letters 3-top 1200:300:600:780 no 'Subtitles stay at the bottom'
  with 4-middle '{"subtitleLook":{"position":55,"ink":"CYAN","edge":"SHADOW","letters":"SERIF","bold":true,"width":70}}'
  letters 4-middle 1200:200:600:860 no 'Subtitles do not go to the middle'
  with 5-written '{"subtitleLook":{"letters":"HANDWRITING","ink":"GREEN","edge":"NONE"}}'
  with 6-styled '{}' "$MOVIES/Styled.mkv"
  letters 6-styled 1200:300:600:780 yes 'There are no styled subtitles'
  letters 6-styled 60:400:0:680 no 'A styled long line goes beyond the screen'
  with 7-styled-my-way '{"subtitleLook":{"everywhere":true,"ink":"YELLOW","width":60}}' "$MOVIES/Styled.mkv"
  letters 7-styled-my-way 300:1080:60:0 no 'My width does not count for styled subtitles'

  # Letters from before there was UTF-8, and what isn't said
  with 8-old-letters '{"subtitleLook":{"onlySpeech":true},"textLanguage":"ru"}' "$MOVIES/Old letters.mkv"
  if ! on_phone 'logcat -d -s Mira:I' | has 'made readable'; then fault 'Old letters are not made readable'; fi
  buttons
  tap 'Subtitles'
  sleep 1
  shot 9-panel
  tap 'Old letters.srt'
  sleep 2
  shot 9-panel-chosen
  tap 'Subtitle timing'
  sleep 1
  shot 10-timing
  tap 'Too early'
  sleep 1
  expect '4.3%' 'One can not say how fast subtitles drift'
  tap 'Match two places'
  sleep 1
  shot 10-matching
  expect 'They fit here too' 'Two places can not be matched'
  tap 'Start over'
  tap 'Text encoding'
  sleep 1
  shot 10-letters
  DEEPEST=10 tap 'Greek.*'
  sleep 2
  tap 'Close'
  sleep 1
  shot 11-greek

  # The panels beside a video in colour
  adb shell am force-stop "$PKG"
  put_data settings.json '{"clock":true,"remaining":true,"shortcuts":["SPEED","FILL","LOCK","PICTURE"]}'
  open_video "$MOVIES/Inception.2010.1080p.BluRay.mkv"
  sleep 8
  buttons
  shot 20-buttons
  fingers 'The player with four more buttons'
  tap 'Speed'
  sleep 1
  shot 21-speed
  tap 'Close'
  sleep 1
  buttons
  tap 'More'
  sleep 1
  shot 22-more
  fingers 'More'
  tap 'Colours'
  sleep 1
  shot 23-colours
  fingers 'Colours'
  tap 'Vivid'
  sleep 1
  shot 24-vivid
  tap 'Film'
  tap 'Back'
  sleep 1
  tap 'Shape'
  sleep 1
  tap '4:3'
  sleep 1
  tap 'Mirror'
  sleep 1
  shot 25-shape
  adb shell input swipe 2100 500 2100 1000 300
  adb shell input swipe 2100 500 2100 1000 300
  sleep 1
  tap 'Stretch'
  sleep 1
  shot 26-stretched
  tap '90°'
  sleep 4
  shot 27-turned
  tap 'Close'
  sleep 2
  shot 27-turned-whole
  adb shell am force-stop "$PKG"
  put_data settings.json '{"picture":{"colour":-100}}'
  open_video "$MOVIES/Inception.2010.1080p.BluRay.mkv"
  sleep 9
  shot 28-black-and-white
  seen=$(colour "$OUT/28-black-and-white.png")
  echo "Black and white has $seen of colour" >> "$OUT/positions.txt"
  if ! python3 -c "import sys; sys.exit(0 if float('${seen:-99}') < 4 else 1)"; then fault "Black and white is still in colour ($seen)"; fi
  adb shell am force-stop "$PKG"

  # Everything that changes the sound and the picture at once, and it still plays
  put_data settings.json '{"equalizer":[7,4,0,-3,5],"mono":true,"balance":-40,"headphones":true,"voices":"CLEARER","evenVolume":true,"smooth":true,"deinterlace":true,"picture":{"brightness":10,"contrast":20,"colour":30,"gamma":15,"hue":5},"startSpeed":1.25}'
  open_video "$MOVIES/Inception.2010.1080p.BluRay.mkv"
  plays 'Everything at once' 29-everything
  if on_phone 'logcat -d' | grep -E ' (mpv|Mira) *:' | grep -iE 'lavfi.*(error|invalid)|\baf\b.*(fail|disab)' > "$OUT/filters.txt"; then fault 'A sound filter is not accepted'; fi
  buttons
  tap 'Sound'
  sleep 1
  shot 30-sound
  tap 'Equalizer'
  sleep 1
  shot 31-equalizer
  fingers 'Equalizer'
  tap 'Bass'
  sleep 1
  shot 32-bass
  adb shell am force-stop "$PKG"

  # Every page of the settings, from its beginning to its end
  put_data settings.json '{}'
  open_app
  tap 'Settings'
  sleep 1
  shot 40-settings
  fingers 'Settings'
  adb shell input swipe 540 1700 540 600 300
  sleep 1
  shot 40-settings-below
  adb shell input swipe 540 600 540 1900 300
  sleep 1
  n=41
  for part in 'Library and privacy' 'App language' 'Gestures and buttons' Subtitles Sound Picture Watching Updates Downloads Backup 'Supported formats' 'About Mira'; do
    row "$part"
    sleep 1
    shot "$n-$(echo "$part" | tr 'A-Z ' 'a-z-')"
    fingers "$part"
    case "$part" in Subtitles | Sound | Picture | Gestures* | Watching)
      adb shell input swipe 540 1900 540 500 400
      sleep 1
      shot "$n-below"
      adb shell input swipe 540 1900 540 500 400
      sleep 1
      shot "$n-far-below" ;;
    esac
    go_back
    n=$((n + 1))
  done
  for n in 1 2 3; do adb shell input swipe 540 600 540 1900 200; done
  sleep 1
  tap 'Search the settings'
  adb shell input text 'gamma'
  sleep 1
  shot 60-search
  expect 'Shadows' 'The search does not find a setting by another name'
  tap 'Shadows'
  sleep 1
  expect 'Saturation' 'The search does not lead to the page'
}

# A new version, from a server that behaves like GitHub
check_update() {
  local web="$work/web" uid before now
  mkdir -p "$web"
  cp "$apk" "$web/new.apk"
  python3 "$(dirname "$0")/serve.py" "$web" 8000 > "$OUT/server.txt" 2>&1 &
  uid=$(on_phone "stat -c %u /data/data/$PKG")
  echo '{"from":"http://10.0.2.2:8000/repos/Qdevaan/Mira"}' > "$work/updates.json"
  adb push "$work/updates.json" /data/local/tmp/updates.json > /dev/null
  on_phone "mkdir -p /data/data/$PKG/no_backup && cp /data/local/tmp/updates.json /data/data/$PKG/no_backup/updates.json && chown -R $uid:$uid /data/data/$PKG/no_backup && restorecon -R /data/data/$PKG"
  open_app
  sleep 4
  tab 'Settings'
  row 'Updates'
  sleep 1
  # It may have looked by itself already
  if ! reads 'Install Mira 9[.]9[.]99999'; then tap 'Check for updates'; fi
  sleep 0.5
  shot 1-looking
  wait_for 60 'Install Mira 9[.]9[.]99999'
  shot 4-ready
  if grep -c 'with a key' "$OUT/server.txt" > /dev/null; then fault 'It asks GitHub with a key, although none is needed'; fi
  go_back
  go_back
  sleep 1
  shot 5-first-page
  before=$(on_phone "dumpsys package $PKG" | grep lastUpdateTime | tail -n 1)
  sleep 1
  tap 'A new version is ready'
  sleep 3
  shot 6-permission
  adb shell appops set "$PKG" REQUEST_INSTALL_PACKAGES allow
  adb shell input keyevent BACK
  sleep 6
  shot 7-installing
  if [ "$(on_phone "dumpsys package $PKG" | grep lastUpdateTime | tail -n 1)" = "$before" ]; then
    # Some phones ask once more
    tap '(Update|UPDATE|Install|INSTALL)'
    sleep 8
    shot 8-asked
  fi
  now=$(on_phone "dumpsys package $PKG" | grep lastUpdateTime | tail -n 1)
  echo "$before, then $now" | tee -a "$OUT/positions.txt"
  if [ "$now" = "$before" ]; then fault 'The new version is not installed'; fi
  open_app
  shot 9-afterwards
}

# Moves the page up and down, and says how long the app needed for each picture. <what it is called> <how often>
flicks() {
  local n
  : > "$work/pace.txt"
  on_phone "dumpsys gfxinfo $PKG reset" > /dev/null
  for n in $(seq "$2"); do
    adb shell input swipe 540 1800 540 500 160
    sleep 0.7
    on_phone "dumpsys gfxinfo $PKG framestats" >> "$work/pace.txt"
    adb shell input swipe 540 700 540 1900 160
    sleep 0.7
    on_phone "dumpsys gfxinfo $PKG framestats" >> "$work/pace.txt"
  done
  python3 "$(dirname "$0")/pace.py" "$1" < "$work/pace.txt" | tee -a "$OUT/pace.txt"
}

# Works with every version of the app, so that two of them can be compared
check_pace() {
  local n one
  put_data settings.json '{"look":"DARK"}'
  again
  sleep 15
  # A phone does that at night, and newer ones at once
  on_phone "cmd package compile -m speed-profile -f $PKG" | tail -1
  echo "The app is ready with $(on_phone "dumpsys package dexopt" | grep -A 6 "\[$PKG\]" | grep -oE 'status=[a-z-]+' | head -1)" | tee -a "$OUT/pace.txt"
  : > "$work/opens.txt"
  for n in 1 2 3 4 5 6; do
    adb shell am force-stop "$PKG"
    sleep 3
    on_phone "am start -W -n $PKG/.MainActivity" | sed -n 's/^TotalTime: //p' >> "$work/opens.txt"
    sleep 4
  done
  echo "The app opens in $(tail -n 5 "$work/opens.txt" | middle) ms ($(tr '\n' ' ' < "$work/opens.txt"))" | tee -a "$OUT/pace.txt"
  shot 1-home
  # Once for everything to be there, and then it counts
  flicks 'The first page, for the first time' 2
  flicks 'The first page' 8
  tap '(Library|Videos)'
  sleep 3
  shot 2-all
  flicks 'All videos, for the first time' 2
  flicks 'All videos' 8
  # From one page to the next and back
  : > "$work/pace.txt"
  on_phone "dumpsys gfxinfo $PKG reset" > /dev/null
  for n in 1 2 3 4; do
    for one in '(Home|Watch)' '(Library|Videos)'; do
      tap "$one"
      sleep 1.5
      on_phone "dumpsys gfxinfo $PKG framestats" >> "$work/pace.txt"
    done
  done
  python3 "$(dirname "$0")/pace.py" 'From page to page' < "$work/pace.txt" | tee -a "$OUT/pace.txt"
  # How much of the phone's memory it has by now
  on_phone "dumpsys meminfo $PKG" | grep -E 'TOTAL PSS|Graphics:|Java Heap:|Native Heap:' | sed 's/  */ /g' | tee -a "$OUT/pace.txt"
  for n in 1 2 3; do
    adb shell am force-stop "$PKG"
    adb logcat -c || true
    open_video "$MOVIES/Polar.Night.2024.1080p.BluRay.mkv"
    sleep 6
    on_phone 'logcat -d -s Mira:I' | grep -o 'first picture after.*' | head -1 | tee -a "$OUT/pace.txt" || true
  done
  shot 3-player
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
  tab 'Folders'
  tap 'Many'
  sleep 3
  shot 3-folder
  on_phone "dumpsys gfxinfo $PKG reset" > /dev/null
  for n in 1 2 3 4 5 6 7 8 9 10; do
    adb shell input swipe 540 1900 540 400 300
    sleep 0.4
  done
  shot 4-the-runner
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
  # To the end at once, by its handle
  adb shell input swipe 540 400 540 1900 250
  sleep 0.3
  adb shell input swipe 540 400 540 1900 250
  sleep 0.2
  shot 6-before-the-run
  # Where the handle is, a few hundred videos from the top
  (adb shell input swipe 1060 "$(python3 - "$OUT/6-before-the-run.png" <<'PY' || echo 300
import subprocess, sys
# The brightest place at the right edge
raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', sys.argv[1], '-vf', 'crop=12:2000:1056:200,scale=1:2000,format=gray', '-f', 'rawvideo', '-'], capture_output=True).stdout
bright = [i for i, v in enumerate(raw) if v > 100]
print(200 + (bright[len(bright) // 2] if bright else 100))
PY
)" 1060 2000 2500 || true) &
  sleep 2
  shot 6-running
  wait $! || true
  sleep 2
  shot 6-at-the-end
  go_back
  search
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
  if [ -n "$(ffmpeg -v error -i "$2" -f null - 2>&1 < /dev/null | tee "$work/damage.txt" | head -3)" ]; then
    # To find out where
    ffprobe -v error -select_streams a:0 -show_entries packet=pts,dts,duration,size -of csv=p=0 "$2" 2>&1 < /dev/null | sed -n '1,40p' > "$OUT/damaged-$(echo "$1" | tr ' ' '-').csv" || true
    cp "$2" "$OUT/damaged-$(echo "$1" | tr ' ' '-').mp4" || true
    fault "$1 is damaged: $(head -c 300 "$work/damage.txt")"; fi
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

# [none]: waits until there is a network, or none. The test phone takes its time with mobile data.
online() {
  local n now
  for n in $(seq 40); do
    now=$(on_phone 'dumpsys connectivity' | grep -m 1 -oE 'Active default network: [a-z0-9]+' || true)
    case "$now" in
      *none) if [ "${1:-}" = none ]; then return 0; fi ;;
      *[0-9]) if [ -z "${1:-}" ]; then return 0; fi ;;
    esac
    sleep 1
  done
  return 1
}

# <text> is shared with the app, as another one would do it
hand() { adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'$1'" -n "$PKG/.MainActivity" > /dev/null; }

# <address, below the server's> until the app asks what of it one wants to have
look_at() {
  hand "http://10.0.2.2:8000/$1"
  wait_for 20 'Rename'
  # The sheet still comes up
  sleep 1
}

# The large button of the sheet
take_it() {
  tap 'Download( [0-9][^"]*)?'
  sleep 1
}

# <seconds> <folder> <name> until the file is there, and whole: before that it has another name
there() {
  local n
  for n in $(seq "$1"); do
    if on_phone "ls '$2' 2> /dev/null" | has -xE "$3"; then return 0; fi
    sleep 1
  done
  shot "never-$(echo "$3" | tr -c 'A-Za-z0-9\n' '-')"
  fault "$3 never arrives in $2"
}

# <what the newest one is called> and what one can do with it
open_first() {
  WHICH=head tap "$1"
  sleep 1.5
}

check_load() {
  local web="$work/web" folder=/sdcard/Movies/Mira n seen one
  bash "$(dirname "$0")/make_streams.sh" "$web"
  python3 "$(dirname "$0")/serve.py" "$web" 8000 > "$OUT/server.txt" 2>&1 &
  adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true
  adb shell am force-stop "$PKG"

  # A single file, from a server that gives little to each connection
  look_at slower/Open.Sea.2021.1080p.mkv
  shot 1-one-file
  fingers 'One file'
  take_it
  sleep 4
  shot 2-loading
  fingers 'Downloads'
  adb shell cmd statusbar expand-notifications
  sleep 2
  shot 3-notification
  adb shell cmd statusbar collapse
  sleep 1
  open_first 'Open Sea .2021.'
  shot 3-one-of-them
  fingers 'One download'
  shut
  tap 'Pause'
  sleep 2
  shot 4-paused
  expect 'Paused, .*' 'Nobody says that it is paused'
  tap 'Resume'
  sleep 4
  # The app is thrown out in the middle, and opened again
  adb shell am force-stop "$PKG"
  adb shell am start -n "$PKG/.MainActivity" --ez links true > /dev/null
  sleep 3
  shot 5-goes-on
  there 200 "$folder" 'Open.Sea.2021.1080p.mkv'
  sleep 2
  shot 6-saved
  expect 'Finished' 'Nothing says that it is finished'
  adb pull "$folder/Open.Sea.2021.1080p.mkv" "$work/one.mkv" > /dev/null || fault 'The file is not in Movies/Mira'
  if ! cmp "$work/one.mkv" "$web/Open.Sea.2021.1080p.mkv"; then fault 'The file is not the same as on the server'; fi
  n=$(grep -oE 'at once: [0-9]+' "$OUT/server.txt" | grep -oE '[0-9]+' | sort -n | tail -1)
  echo "Up to $n connections at once" | tee -a "$OUT/positions.txt"
  if [ "${n:-0}" -lt 6 ]; then fault "Only ${n:-0} connections at once"; fi

  # A stream with qualities, languages and subtitles
  look_at films/tide/master.m3u8
  shot 10-stream
  fingers 'A stream'
  expect '720p' 'The qualities are not listed'
  tap '360p'
  sleep 0.5
  tap 'Sound'
  sleep 1
  shot 11-languages
  expect 'German' 'The languages are not listed'
  tap 'German'
  take_it
  there 60 "$folder" 'tide.mp4'
  sleep 2
  shot 12-stream-saved
  expect '360p, .*' 'Nobody says which quality it is'
  adb pull "$folder/tide.mp4" "$work/tide.mp4" > /dev/null || fault 'The stream is not in Movies/Mira'
  arrived 'The stream' "$work/tide.mp4" 'audio:deu audio:eng video:und' 20
  if ! ffprobe -v error -select_streams v -show_entries stream=height -of csv=p=0 "$work/tide.mp4" | has 360; then fault 'It is another quality'; fi
  on_phone "ls -l $folder" | tee -a "$OUT/positions.txt"
  on_phone "cat '$folder/tide.en.srt'" > "$OUT/tide.en.srt"
  if ! tr -d '\r' < "$OUT/tide.en.srt" | has '^00:00:02,000 --> 00:00:04,000$'; then fault 'The subtitles are not in time'; fi
  before=$(started)
  WHICH=head tap '[Tt]ide'
  first_picture $((before + 1))
  sleep 2
  plays 'The stream from the phone' 13-stream-plays
  buttons
  tap 'Subtitles'
  sleep 2
  shot 14-its-subtitles
  adb shell am force-stop "$PKG"

  # The other kind of stream, and one whose clock begins anew in the middle
  look_at films/waves/manifest.mpd
  shot 20-dash
  take_it
  there 60 "$folder" 'waves.mp4'
  adb pull "$folder/waves.mp4" "$work/waves.mp4" > /dev/null || fault 'The DASH stream is not in Movies/Mira'
  arrived 'DASH' "$work/waves.mp4" 'audio:eng video:und' 20
  look_at films/break/index.m3u8
  shot 20-one-quality
  take_it
  there 60 "$folder" 'break.mp4'
  shot 20-put-together
  adb pull "$folder/break.mp4" "$work/break.mp4" > /dev/null || fault 'The stream with a break is not in Movies/Mira'
  arrived 'With a break' "$work/break.mp4" 'audio:und video:und' 16
  look_at films/tide/master.m3u8
  tap 'Sound only'
  sleep 1
  take_it
  there 60 /sdcard/Music/Mira 'tide.m4a'
  adb pull /sdcard/Music/Mira/tide.m4a "$work/tide.m4a" > /dev/null || fault 'The sound is not in Music/Mira'
  arrived 'Only the sound' "$work/tide.m4a" 'audio:eng' 20
  shot 21-all-saved

  # Anything else, and many at once
  hand 'http://10.0.2.2:8000/files/Guide%20to%20the%20tides.pdf http://10.0.2.2:8000/files/harbour.jpg http://10.0.2.2:8000/files/charts.zip http://10.0.2.2:8000/files/seagulls.mp3'
  wait_for 20 '4 files'
  sleep 1
  shot 21-many-links
  fingers 'Many at once'
  tap 'Download 4 files'
  there 30 /sdcard/Download/Mira 'Guide to the tides.pdf'
  there 30 /sdcard/Download/Mira 'charts.zip'
  there 30 /sdcard/Pictures/Mira 'harbour.jpg'
  there 30 /sdcard/Music/Mira 'seagulls.mp3'
  for one in 'Download/Mira/Guide to the tides.pdf' 'Download/Mira/charts.zip' 'Pictures/Mira/harbour.jpg' 'Music/Mira/seagulls.mp3'; do
    adb pull "/sdcard/$one" "$work/any" > /dev/null || true
    if ! cmp "$work/any" "$web/files/$(basename "$one")"; then fault "$one is not the same as on the server"; fi
  done
  sleep 2
  shot 21-every-kind
  fingers 'Every kind of file'

  # Later, and not faster than one wants
  adb shell am force-stop "$PKG"
  put_data settings.json '{"speedLimit":512}'
  look_at slow/Open.Sea.2021.1080p.mkv
  tap 'Start'
  sleep 1
  shot 21-when
  tap 'In an hour'
  sleep 0.5
  take_it
  expect 'Starts today.*|Starts tomorrow.*' 'It does not wait for its time'
  shot 21-waits-for-its-time
  tap 'Start now'
  sleep 12
  shot 21-not-faster
  seen=$(on_phone "du -k /sdcard/Android/data/$PKG/files/downloads 2> /dev/null" | tail -1 | grep -oE '^[0-9]+' || echo 0)
  echo "With a limit of 512 KB a second, $seen KB in twelve seconds" | tee -a "$OUT/positions.txt"
  open_first 'Open Sea .2021.'
  shot 21-limit
  tap 'Stop'
  sleep 1.5
  press 'Stop it'
  sleep 2
  adb shell am force-stop "$PKG"
  put_data settings.json '{}'

  # The network goes in the middle of it, and comes back. It waits, and goes on by itself
  look_at slow/Open.Sea.2021.1080p.mkv
  take_it
  sleep 3
  adb shell svc wifi disable
  adb shell svc data disable
  online none || fault 'The phone does not go offline'
  wait_for 40 'Waits for a connection'
  shot 22-waits-for-a-connection
  # And a new link can't be looked at now, which is said at the top, even if the list was further down
  adb shell input swipe 540 1700 540 700 300
  sleep 1
  hand 'http://10.0.2.2:8000/films/waves/manifest.mpd'
  wait_for 20 'No connection.*'
  shot 22-offline
  adb shell svc wifi enable
  online || fault 'The test phone gets no Wi-Fi'
  there 120 "$folder" 'Open.Sea.2021.1080p .1..mkv'
  adb pull "$folder/Open.Sea.2021.1080p (1).mkv" "$work/two.mkv" > /dev/null || fault 'What broke off did not go on'
  if ! cmp "$work/two.mkv" "$web/Open.Sea.2021.1080p.mkv"; then fault 'What broke off and went on is not the same as on the server'; fi
  adb shell svc wifi disable

  # Two at the same time, and not over mobile data by itself
  adb shell svc data enable
  online || { adb shell svc data disable; sleep 3; adb shell svc data enable; online || fault 'The test phone gets no mobile data'; }
  # It takes a while until something really arrives through it
  for n in $(seq 20); do
    if on_phone 'ping -c 1 -W 3 10.0.2.2 > /dev/null 2>&1 && echo yes' | has yes; then break; fi
    sleep 2
  done
  for n in 1 2; do
    look_at slower/Open.Sea.2021.1080p.mkv
    take_it
    expect 'Wait for Wi-Fi' 'It does not ask before it uses mobile data'
    shot 22-mobile-data
    tap 'Wait for Wi-Fi'
    sleep 2
  done
  expect 'Waits for Wi-Fi' 'The download does not wait for Wi-Fi'
  n=$(on_phone 'cat /data/local/tmp/ui.xml' | grep -o 'text="Waits for Wi-Fi"' | wc -l || true)
  if [ "$n" -ne 2 ]; then fault "$n downloads wait for Wi-Fi instead of two. What has arrived needs none any more"; fi
  shot 23-waits
  adb shell svc wifi enable
  for n in $(seq 40); do
    look
    seen=$(on_phone 'cat /data/local/tmp/ui.xml' | grep -oE 'text="[^"]*/s[,"]' | wc -l || true)
    if [ "$seen" -ge 2 ]; then break; fi
    sleep 1
  done
  shot 24-two-at-once
  fingers 'Two at once'
  if [ "${seen:-0}" -lt 2 ]; then fault "Only ${seen:-0} downloads at the same time"; fi
  tap 'Pause all'
  sleep 2
  shot 24-all-paused
  for n in 1 2; do
    open_first 'Open Sea .2021.'
    tap 'Stop'
    sleep 1.5
    if [ $n = 1 ]; then shot 24-stop; fi
    press 'Stop it'
    sleep 2
  done
  WHICH=head tap 'Options'
  sleep 1.5
  shot 25-options
  tap 'Remove'
  sleep 1.5
  shot 25-clear
  expect 'Only clear the list' 'Nobody says what happens to the file'
  tap 'Clear'
  sleep 1

  # What can't be had
  for n in films/live.m3u8 films/locked.m3u8 page.html nothing.mp4; do
    hand "http://10.0.2.2:8000/$n"
    sleep 4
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
  wait_for 20 'Rename'
  sleep 1
  shot 41-from-the-player
  tap 'Subtitles from OpenSubtitles.com'
  sleep 1.5
  shot 42-key
}

# Opens a page in the app, waits until it sees the video, and saves it. <address> <name of the picture>
from_page() {
  hand "$1"
  wait_for 30 'found on this page'
  shot "$2-page"
  tap 'Download'
  wait_for 20 'Rename'
  sleep 1
  shot "$2-choose"
}

check_pages() {
  local web="$work/web" folder=/sdcard/Movies/Mira name address n
  bash "$(dirname "$0")/make_streams.sh" "$web"
  bash "$(dirname "$0")/make_pages.sh" "$web"
  python3 "$(dirname "$0")/serve.py" "$web" 8000 > "$OUT/server.txt" 2>&1 &
  adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true
  adb shell am force-stop "$PKG"

  # The section on its own
  open_app
  tab 'Downloads'
  shot 1-nothing-yet
  fingers 'Downloads'
  expect 'Nothing downloaded yet' 'Nobody says that nothing was downloaded yet'

  # One that puts its video together from a stream with qualities
  from_page http://10.0.2.2:8000/tide.html 2-stream
  fingers 'What to download'
  expect '360p' 'The qualities of a stream on a page are not there'
  take_it
  there 60 "$folder" 'someone, The tide.*mp4'
  shot 3-saved
  name=$(on_phone "ls $folder" | grep '^someone, The tide' | grep mp4 | head -1 || true)
  if [ -z "$name" ]; then fault "It is not named after who made it: $(on_phone "ls $folder" | tr '\n' ' ')"; fi
  adb pull "$folder/$name" "$work/page-stream.mp4" > /dev/null || fault 'The video of the page is not in Movies/Mira'
  arrived 'A stream on a page' "$work/page-stream.mp4" 'audio:eng video:und' 20

  # One with the picture and the sound in files of their own, of which it only gets pieces
  from_page http://10.0.2.2:8000/reel.html 4-pieces
  expect '720p' 'The quality of a video in pieces is not there'
  take_it
  for n in $(seq 40); do
    if on_phone "ls $folder" | has 'A reel'; then break; fi
    sleep 1
  done
  sleep 2
  shot 5-saved
  name=$(on_phone "ls $folder" | grep 'A reel' | head -1 || true)
  adb pull "$folder/$name" "$work/page-reel.mp4" > /dev/null || fault 'The video in pieces is not in Movies/Mira'
  arrived 'A video in pieces' "$work/page-reel.mp4" 'audio:und video:und' 12

  # One whose server only gives it to who was on its page
  from_page http://10.0.2.2:8000/cat.html 6-guarded
  take_it
  sleep 8
  shot 7-saved
  name=$(on_phone "ls $folder" | grep 'A cat' | head -1 || true)
  adb pull "$folder/$name" "$work/page-cat.mp4" > /dev/null || fault 'The guarded video is not in Movies/Mira'
  if ! cmp "$work/page-cat.mp4" "$web/guarded/cat.mp4"; then fault 'The guarded video is not the same as on the server'; fi

  # Only its sound
  from_page http://10.0.2.2:8000/cat.html 7-sound
  tap 'Sound only'
  sleep 1
  take_it
  for n in $(seq 40); do
    if on_phone 'ls /sdcard/Music/Mira 2> /dev/null' | has 'A cat'; then break; fi
    sleep 1
  done
  adb pull '/sdcard/Music/Mira/A cat.m4a' "$work/page-cat.m4a" > /dev/null || fault 'The sound of the video is not in Music/Mira'
  arrived 'The sound of a video' "$work/page-cat.m4a" 'audio:und' 10

  # Everything a page shows or leads to
  hand http://10.0.2.2:8000/files.html
  wait_for 30 'found on this page'
  sleep 2
  shot 7-files-page
  tap 'Download'
  wait_for 20 'Found on .*'
  sleep 1
  shot 7-files-list
  fingers 'The files of a page'
  expect 'Select none|Select all' 'One can not take all files of a page at once'
  if ! reads 'Select none'; then tap 'Select all'; sleep 1; fi
  tap 'Download [0-9]+ files?'
  there 30 /sdcard/Download/Mira 'Guide to the tides.pdf'
  there 30 /sdcard/Download/Mira 'charts.zip'
  there 30 /sdcard/Music/Mira 'seagulls.mp3'
  sleep 2
  shot 7-files-saved

  # What came before stays there, also after the app was closed, and after a file is gone
  adb shell am force-stop "$PKG"
  open_app
  tab 'Downloads'
  expect 'Finished' 'There is no history'
  sleep 2
  shot 8-history
  fingers 'The history'
  WHICH=head tap 'Options'
  sleep 1.5
  shot 9-options
  expect 'Open the page' 'The way back to the page is missing'
  shut
  on_phone "content delete --uri content://media/external/video/media --where \"_display_name='$name'\"" > /dev/null || true
  on_phone "rm -f '$folder/$name'" || true
  adb shell am force-stop "$PKG"
  open_app
  tab 'Downloads'
  sleep 2
  expect 'No longer on your phone' 'Nobody says that a file is gone'
  shot 10-gone
  # A page is forgotten with all it kept
  hand https://youtu.be/abc
  sleep 3
  expect 'YouTube keeps its videos to itself.*' 'Nobody says why YouTube is left out'
  shot 11-closed

  # Real ones. They may keep a computer in a data centre out, so this is only written down
  n=20
  while read -r name address; do
    adb shell am force-stop "$PKG"
    hand "$address"
    sleep 25
    shot "$n-$name"
    if reads 'Continue on web'; then
      tap 'Continue on web'
      sleep 15
      shot "$n-$name-on"
    fi
    WHICH=tail tap 'Download'
    sleep 2
    if reads 'This video'; then tap 'This video'; fi
    sleep 12
    shot "$n-$name-choose"
    if ! reads 'Rename|Found on .*'; then
      echo "$name: the page shows no video here" | tee -a "$OUT/positions.txt"
    else
      if reads 'Rename'; then
        take_it
        sleep 15
        shot "$n-$name-saved"
        echo "$name: $(on_phone "ls -lt $folder | sed -n 2p")" | tee -a "$OUT/positions.txt"
      else
        echo "$name: it can't be asked for from here" | tee -a "$OUT/positions.txt"
      fi
    fi
    n=$((n + 1))
  done <<'L'
tiktok https://www.tiktok.com/@scout2015/video/6718335390845095173
x https://x.com/oshtru/status/1577855540407197696
instagram https://www.instagram.com/reel/Chunk8-jurw/
L
}

# <name of the file> Whether it is among the films
among() { on_phone "ls '$MOVIES'" | has -xF "$1"; }

# What is out of sight for Android, another name, the bin, and the sound of a video for itself
# What Mira calls the picture that it made of a video: <its file's name> <how large it is>
picture_of() { printf '%s|%s' "$1" "$2" | sha1sum | cut -c 1-20; }

check_files() {
  local film='Inception.2010.1080p.BluRay.mkv' hidden="$MOVIES/.secret" quiet=/sdcard/Download/Stuff try name
  # Three that Android doesn't tell about: two in folders that are out of sight, and one of a kind that it doesn't know
  adb shell mkdir -p "$hidden" "$quiet"
  adb shell touch "$quiet/.nomedia"
  make 'rare.vob' 20 -c:v mpeg2video -b:v 2M -c:a ac3
  adb push "$work/videos/$film" "$hidden/Hidden.One.2019.mkv" > /dev/null
  adb push "$work/videos/$film" "$quiet/Behind.a.Wall.2018.mkv" > /dev/null
  adb push "$work/videos/rare.vob" "$MOVIES/Rare.Bird.2017.vob" > /dev/null
  adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null 2>&1 || true
  sleep 3

  # First without being allowed to see them. Then Android asks before anything is thrown away
  open_app
  sleep 3
  tab 'All'
  if reads 'Hidden One .2019.'; then fault 'It sees a hidden folder although nobody has allowed it'; fi
  tab 'Folders'
  tap 'Choose folders'
  sleep 1.5
  shot 1-choose-folders
  fingers 'Choose folders'
  expect 'Hidden folders and rare types' 'Nobody says how to see hidden folders'
  go_back
  tab 'All'
  hold 'Inception .2010.'
  sleep 1.5
  tap 'Delete'
  sleep 3
  shot 2-android-asks
  tap '[Aa][Ll][Ll][Oo][Ww]'
  sleep 3
  if among "$film"; then fault 'What was thrown away is still there'; fi
  tab 'Folders'
  tap 'Bin'
  sleep 2
  shot 2-bin
  fingers 'Bin'
  expect '(29|30) days left.*' 'Nobody says how long it stays in the bin'
  tap 'Put all back'
  sleep 3
  tap '[Aa][Ll][Ll][Oo][Ww]'
  sleep 3
  if ! among "$film"; then fault 'It does not come back out of the bin'; fi
  adb shell am force-stop "$PKG"

  # Now it may see everything. Android ends the app when that changes
  adb shell appops set --uid "$PKG" MANAGE_EXTERNAL_STORAGE allow
  sleep 4
  open_app
  for try in $(seq 20); do
    if [ "$(on_phone "cat /data/data/$PKG/files/loose.json 2> /dev/null" | grep -oE 'Hidden.One|Behind.a.Wall|Rare.Bird' | sort -u | wc -l)" = 3 ]; then break; fi
    sleep 1
  done
  echo "It found them after $try s" | tee -a "$OUT/positions.txt"
  tab 'All'
  calm 3-all
  # A rare kind shows by itself. What somebody put out of sight stays there until somebody wants it
  expect 'Rare Bird .2017.' 'It does not find a video of a kind that Android does not know'
  # Android can't give a picture of it, nor say how long it is. What plays it can
  name=$(picture_of Rare.Bird.2017.vob "$(stat -c %s "$work/videos/rare.vob")")-small.jpg
  for try in $(seq 15); do
    if on_phone "ls /data/data/$PKG/cache/pictures 2> /dev/null" | has "$name"; then break; fi
    sleep 1
  done
  if adb pull "/data/data/$PKG/cache/pictures/$name" "$OUT/3-rare-picture.jpg" > /dev/null 2>&1; then
    echo "The picture of a rare kind was there after $try s, its colour is $(CROP=iw:ih colour "$OUT/3-rare-picture.jpg")" | tee -a "$OUT/positions.txt"
  else
    fault 'A video of a rare kind has no picture'
  fi
  sleep 2
  shot 3-all-with-pictures
  if ! on_phone "cat /data/data/$PKG/files/learnt.json 2> /dev/null" | has 'Rare.Bird.2017.vob'; then fault 'Nobody knows how long a video of a rare kind is'; fi
  if reads 'Hidden One .2019.'; then fault 'A hidden folder shows although nobody has asked for it'; fi
  tab 'Folders'
  tap 'Choose folders'
  sleep 1.5
  shot 3-not-shown
  expect 'Not shown' 'Nobody says that some folders are not shown'
  tap 'Hidden folders'
  sleep 1.5
  shot 3-shown
  go_back
  tab 'All'
  calm 3-all-of-them
  for name in 'Hidden One .2019.' 'Behind a Wall .2018.' 'Rare Bird .2017.'; do
    if ! reads "$name"; then
      adb shell input swipe 540 1700 540 1000 400
      sleep 1
      expect "$name" "It does not find \"$name\""
    fi
  done
  tab 'Folders'
  shot 3-folders
  expect 'Stuff' 'A folder that is out of sight does not show'
  tap 'Choose folders'
  sleep 1.5
  tap 'Look through every folder again'
  sleep 0.3
  shot 3-looks-again
  sleep 3
  expect '[0-9]+ videos in [0-9]+ folders' 'Nobody says how many videos there are'
  shot 3-looked
  go_back
  tab 'All'
  WHICH=head tap 'Rare Bird .2017.'
  sleep 2
  plays 'A kind that Android does not know' 4-rare
  adb shell input keyevent BACK
  closed
  sleep 1

  # Another name, first one that is taken
  hold 'Inception .2010.'
  sleep 1.5
  tap 'Rename'
  sleep 1.5
  shot 5-rename
  fingers 'Rename'
  adb shell input text 'Inception'
  sleep 0.5
  tap 'Rename'
  there 10 "$MOVIES" 'Inception.mkv'
  sleep 1
  shot 5-renamed
  expect 'Inception' 'The new name does not show'
  hold 'Rare Bird .2017.'
  sleep 1.5
  tap 'Rename'
  sleep 1.5
  adb shell input text 'Another%sbird'
  sleep 0.5
  tap 'Rename'
  there 10 "$MOVIES" 'Another bird.vob'
  film=Inception.mkv

  # Away with it, and back at once
  hold 'Inception'
  sleep 1.5
  tap 'Delete'
  sleep 0.8
  shot 6-undo
  tap 'Undo'
  for try in 1 2 3 4 5; do if among "$film"; then break; fi; sleep 1; done
  if ! among "$film"; then fault 'What was thrown away does not come back with “Undo”'; fi
  sleep 1
  expect 'Inception' 'What came back does not show'
  hold 'Inception'
  sleep 1.5
  tap 'Delete'
  sleep 2
  if among "$film"; then fault 'What was thrown away is still there'; fi
  tab 'Folders'
  tap 'Bin'
  sleep 2
  expect 'Inception' 'It is not in the bin'
  press 'Empty the bin'
  sleep 2
  shot 6-empty
  expect 'The bin is empty.' 'The bin does not get empty'
  if on_phone "ls -a '$MOVIES'" | has Inception; then fault 'It is still there after the bin was emptied'; fi
  go_back

  # Only its sound
  tab 'All'
  hold 'Blue Planet, episode 1'
  sleep 1.5
  convert 'Save only the sound'
  sleep 1.5
  shot 7-sound
  wait_for 90 'Listen'
  shot 7-sound-saved
  name=$(on_phone 'ls /sdcard/Music/Mira 2> /dev/null' | head -1)
  adb pull "/sdcard/Music/Mira/$name" "$work/sound.m4a" > /dev/null || fault 'The sound is not in Music/Mira'
  if [ -s "$work/sound.m4a" ]; then
    ffprobe -hide_banner -loglevel error -show_entries stream=codec_type,codec_name,duration -of csv=p=0 "$work/sound.m4a" | sed "s/^/$name has /" | tee -a "$OUT/positions.txt"
    if ! ffprobe -v error -show_entries stream=codec_type -of csv=p=0 "$work/sound.m4a" | tr '\n' ' ' | has -x 'audio '; then fault 'There is something else than sound in it'; fi
    if ! python3 -c "import sys; sys.exit(abs($(ffprobe -v error -show_entries format=duration -of csv=p=0 "$work/sound.m4a") - 120) > 1)"; then fault 'The sound is not as long as its video'; fi
  fi
  shut

  # What comes up when one holds the sign of the app. A video has begun once ten seconds of it were seen
  open_video "$MOVIES/Series/Blue.Planet.S01E02.1080p.x264.mkv"
  until_at 12000
  adb shell input keyevent BACK
  closed
  sleep 1
  adb shell input keyevent HOME
  for try in $(seq 15); do
    sleep 1
    on_phone 'dumpsys shortcut' | sed -n "/Package: $PKG/,/Package: [^c]/p" > "$OUT/shortcuts.txt"
    if grep -qF 'Blue Planet, episode 2' "$OUT/shortcuts.txt"; then break; fi
  done
  for name in 'Search' 'Download a link' 'Blue Planet, episode 2'; do
    if ! grep -qF "$name" "$OUT/shortcuts.txt"; then fault "Holding the sign of the app does not offer \"$name\""; fi
  done
  adb shell am start -n "$PKG/.MainActivity" --ez search true > /dev/null
  sleep 2
  adb shell input text 'bird'
  sleep 2
  shot 8-search
  expect 'Another bird' 'The way to the search does not lead there'
  adb shell am force-stop "$PKG"
}

# Whether the screen lies or stands
lies() { [[ "$(on_phone 'dumpsys window displays' | grep -m 1 -o 'cur=[0-9]*x[0-9]*')" == cur=2* ]]; }

# <when> Whether the screen is as the video that plays now
fits() {
  local title try as
  for try in $(seq 12); do
    title=$(on_phone 'dumpsys media_session' | grep -A 14 "package=$PKG" | grep -oE 'description=(wide|tall)[^,]*' | head -1)
    if lies; then as=lies; else as=stands; fi
    case "$title/$as" in *wide*/lies | *tall*/stands)
      echo "$1: ${title#description=} $as" | tee -a "$OUT/positions.txt"
      return 0 ;;
    esac
    sleep 1
  done
  shot "turned-$(echo "$1" | tr -c 'A-Za-z0-9\n' '-')"
  fault "$1: ${title:-nothing} plays, and the screen $as"
}

pictures() { on_phone "dumpsys gfxinfo $PKG" | sed -n 's/^Total frames rendered: //p' | head -1; }

# Whether the app draws something although nobody touches it
draws() {
  local before
  before=$(pictures)
  sleep 3
  [ $(($(pictures) - before)) -gt 3 ]
}

# <what for> What the app needs while nobody looks: time of the processor, connections, and what keeps the phone awake
at_rest() {
  local pid uid before after seconds=40 sockets services locks
  sleep 15
  pid=$(on_phone "pidof $PKG" || true)
  uid=$(on_phone "stat -c %u /data/data/$PKG")
  # That one is no service, but the process in which Android keeps a web page apart from the app. It ends with the page
  services=$(on_phone "dumpsys activity services $PKG" | grep 'ServiceRecord{' | grep -vc SandboxedProcessService || true)
  locks=$(on_phone 'dumpsys power' | sed -n '/^Wake Locks/,/^$/p' | grep -c 'Mira' || true)
  if [ -z "$pid" ]; then
    echo "| $1 | not even running | 0 | $services | $locks |" | tee -a "$OUT/rest.md"
    return 0
  fi
  before=$(on_phone "cut -d ' ' -f 14,15 /proc/$pid/stat" | tr ' ' '+')
  sleep $seconds
  after=$(on_phone "cut -d ' ' -f 14,15 /proc/$pid/stat" | tr ' ' '+')
  # State 0A only listens
  sockets=$(on_phone "cat /proc/net/tcp /proc/net/tcp6 /proc/net/udp /proc/net/udp6" | awk -v u="$uid" '$8 == u' | wc -l)
  echo "| $1 | $(((after) - (before)))0 ms in $seconds s | $sockets | $services | $locks |" | tee -a "$OUT/rest.md"
  if [ $(((after) - (before))) -gt $((seconds * 2)) ]; then
    fault "$1, the app works although nobody uses it: $(((after) - (before)))0 ms in $seconds s"
    on_phone "top -H -b -n 1 -p $pid | head -20" > "$OUT/busy-$(echo "$1" | tr -c 'A-Za-z0-9\n' '-').txt" || true
    # And what it does
    on_phone "simpleperf record -e cpu-clock -f 2000 -g -p $pid --duration 20 -o /data/local/tmp/perf.data" > /dev/null 2>&1 || true
    on_phone 'simpleperf report -i /data/local/tmp/perf.data --children --percent-limit 2 2>/dev/null' | cut -c1-400 | head -150 > "$OUT/what-it-does.txt" || true
  fi
  if [ "$sockets" -gt "${OPEN:-0}" ]; then fault "$1, $sockets connections are open"; fi
  if [ "$services" != 0 ]; then fault "$1, a service is running"; fi
  if [ "$locks" != 0 ]; then fault "$1, the app keeps the phone awake"; fi
}

check_rest() {
  local n
  adb shell mkdir -p "$MOVIES/Shapes"
  for n in 1 2 3 4; do
    if [ $((n % 2)) = 1 ]; then make_shape "wide $n" 1280x720; else make_shape "tall $n" 720x1280; fi
  done
  # As a phone makes them: lying in the file, with a note that it was held upright
  ffmpeg -hide_banner -loglevel error -y -display_rotation 90 -i "$work/wide 1.mp4" -c copy "$work/tall 5.mp4" < /dev/null
  adb push "$work/tall 5.mp4" "$MOVIES/Shapes/" > /dev/null
  adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null 2>&1 || true
  sleep 3
  adb shell am force-stop "$PKG"
  open_app
  tab 'Folders'
  tap 'Shapes'
  sleep 2
  WHICH=head tap 'wide 1'
  sleep 6
  fits 'A video that lies'
  shot 1-wide
  for n in 1 2 3 4 5; do
    adb shell input keyevent MEDIA_NEXT
    sleep 4
    fits "The next one, $n"
    if [ $n = 2 ]; then
      # By the button. It stays for this video, and the next one is as it was made again
      if lies; then before=lies; else before=stands; fi
      if lies; then buttons; else buttons 540 500; fi
      tap 'Rotate'
      sleep 3
      shot 2-by-the-button
      if lies; then as=lies; else as=stands; fi
      if [ "$as" = "$before" ]; then fault 'The button does not turn the video'; fi
      adb shell input keyevent MEDIA_PLAY
      sleep 4
      if lies; then as=lies; else as=stands; fi
      if [ "$as" = "$before" ]; then fault 'What was turned with the button turns back by itself'; fi
      echo "By the button: from $before to $as" | tee -a "$OUT/positions.txt"
    fi
  done
  adb shell am force-stop "$PKG"
  for n in 'tall 5' 'wide 3' 'tall 2'; do
    open_video "$MOVIES/Shapes/$n.mp4"
    sleep 6
    fits "From another app, $n"
    adb shell am force-stop "$PKG"
  done
  shot 3-tall

  # A list that is pulled again and again comes back, however quickly the next finger comes, and is then not drawn any more
  open_app
  sleep 12
  for n in 1 2 3 4 5; do
    for _ in 1 2 3 4 5; do adb shell input swipe 540 900 540 1700 200; done
    sleep 3
    if draws && draws; then
      shot "4-pulled-$n"
      fault "After five quick pulls, round $n, the page goes on being drawn"
    fi
  done

  # Nothing of it is running while nobody uses it
  printf '| When | Processor | Connections | Services | Keeps awake |\n|---|---|---|---|---|\n' > "$OUT/rest.md"
  open_app
  sleep 5
  adb shell input keyevent HOME
  at_rest 'The app was opened and left'
  open_video "$MOVIES/Inception.2010.1080p.BluRay.mkv"
  sleep 10
  pause
  adb shell input keyevent HOME
  at_rest 'A video was paused and left'
  # And from the app, whose own page then lies hidden below the player
  adb shell am force-stop "$PKG"
  open_app
  sleep 3
  tab 'All'
  WHICH=head tap 'wide 1'
  sleep 10
  pause
  adb shell input keyevent HOME
  at_rest 'A video was opened in the app, paused and left'
  adb shell am force-stop "$PKG"
  open_video "$MOVIES/Inception.2010.1080p.BluRay.mkv"
  sleep 8
  adb shell input keyevent BACK
  closed
  adb shell input keyevent HOME
  at_rest 'A video was closed and the app left'
  open_app
  adb shell input keyevent POWER
  at_rest 'The screen went off'
  adb shell input keyevent WAKEUP
  adb shell wm dismiss-keyguard || true
  sleep 2
  # A page that plays something stops with the app
  bash "$(dirname "$0")/make_streams.sh" "$work/web"
  bash "$(dirname "$0")/make_pages.sh" "$work/web"
  python3 "$(dirname "$0")/serve.py" "$work/web" 8000 > "$OUT/server.txt" 2>&1 &
  adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'http://10.0.2.2:8000/cat.html'" -n "$PKG/.MainActivity" > /dev/null
  sleep 10
  adb shell input keyevent HOME
  sleep 5
  before=$(wc -l < "$OUT/server.txt")
  # The page's connections stay open for when one comes back, but nothing goes through them
  OPEN=6 at_rest 'A web page was open and the app left'
  after=$(wc -l < "$OUT/server.txt")
  if [ "$after" != "$before" ]; then fault "A page goes on loading behind other apps: $((after - before)) requests"; fi
  walks
  # It has nothing planned for later either
  if on_phone 'dumpsys alarm' | grep -E "^ *(ELAPSED|RTC).*$PKG"; then fault 'An alarm is set'; fi
  if on_phone "dumpsys jobscheduler" | grep -E "JOB #.*$PKG"; then fault 'A job is planned'; fi
  cat "$OUT/rest.md"
}

# Until the player is like this. <seconds> <PLAYING or PAUSED>
gets() {
  local n
  for n in $(seq "$1"); do
    if [[ "$(state)" == "$2"* ]]; then return 0; fi
    sleep 1
  done
  return 1
}

# What the phone itself says of the video that plays, such as "Blue Planet, Episode 1, null"
told() { on_phone 'dumpsys media_session' | grep -A 14 "package=$PKG" | sed -n 's/.*description=//p' | head -1; }

# How it behaves towards the rest of the phone: a call, headphones that are pulled out, the lock screen, those who need more time to reach a
# button, and what other apps delete
check_manners() {
  local before at id
  open_video "$MOVIES/Series/Blue.Planet.S01E01.1080p.x264.mkv"
  plays 'Before the call' 0-plays

  # Somebody calls. Android says so to every app that can be heard, and says it again once the call is over
  adb emu gsm call 5550100 > /dev/null
  if ! gets 12 PAUSED; then fault "The video goes on during a call ($(state))"; fi
  shot 1-call
  adb emu gsm cancel 5550100 > /dev/null
  if ! gets 12 PLAYING; then fault "The video does not go on after the call ($(state))"; fi
  plays 'After the call' 2-after-the-call
  # And goes somewhere else meanwhile
  adb emu gsm call 5550101 > /dev/null
  if ! gets 12 PAUSED; then fault "The video goes on during the second call ($(state))"; fi
  adb shell input keyevent HOME
  sleep 2
  adb emu gsm cancel 5550101 > /dev/null
  sleep 9
  at=$(state)
  echo "Left during a call, and after it: $at" | tee -a "$OUT/positions.txt"
  if [[ "$at" == PLAYING* ]]; then fault 'After a call the video is heard although nobody sees it'; fi
  shot 2-left-during-a-call

  # The headphones are pulled out
  adb shell am start -n "$PLAYER" > /dev/null
  sleep 2
  adb shell input keyevent MEDIA_PLAY
  plays 'Back again' 3-back
  adb shell am broadcast -a android.media.AUDIO_BECOMING_NOISY > /dev/null
  if ! gets 5 PAUSED; then fault "Without the headphones it goes on aloud ($(state))"; fi

  # Only heard, with the screen off. The phone shows what it is, with its picture
  buttons
  tap 'More'
  sleep 1
  tap 'Sound only'
  sleep 1
  tap 'Close'
  sleep 1
  adb shell input keyevent MEDIA_PLAY
  if ! gets 5 PLAYING; then fault "Without its picture it does not play ($(state))"; fi
  echo "The phone calls it: $(told)" | tee -a "$OUT/positions.txt"
  if [[ "$(told)" != 'Blue Planet, Episode 1'* ]]; then fault "The phone does not know what plays: $(told)"; fi
  adb shell input keyevent SLEEP
  sleep 3
  before=$(state)
  sleep 6
  at=$(state)
  echo "With the screen off: $before, then $at" | tee -a "$OUT/positions.txt"
  if [[ "$at" != PLAYING* ]] || [ "${at#* }" -le "$((${before#* } + 3000))" ]; then fault 'With the screen off nothing is heard any more'; fi
  adb shell input keyevent WAKEUP
  sleep 2
  shot 4-lock-screen
  adb shell wm dismiss-keyguard
  sleep 1
  adb shell input keyevent HOME
  sleep 1
  adb shell cmd statusbar expand-notifications
  sleep 2
  shot 5-at-the-top
  at=$(CROP=900:260:90:500 colour "$OUT/5-at-the-top.png")
  echo "Colour of its picture at the top: ${at:-none}" | tee -a "$OUT/positions.txt"
  if ! python3 -c "import sys; sys.exit(0 if float('${at:-0}') > 8 else 1)"; then fault "There is no picture of the video at the top (colour ${at:-none})"; fi
  no_shade

  # A finger rests on it until the end, so that it goes faster. The next time it is as fast as before
  ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=s=1280x720:r=25:d=20' -f lavfi -i 'sine=f=330:d=20' -pix_fmt yuv420p -c:v libx264 -preset veryfast -c:a aac "$work/Short.mp4" < /dev/null
  adb push "$work/Short.mp4" "$MOVIES/" > /dev/null
  adb shell am force-stop "$PKG"
  open_video "$MOVIES/Short.mp4"
  gets 15 PLAYING || true
  sleep 1
  (adb shell input swipe 700 250 700 250 13000 || true) &
  sleep 4
  shot 6-held
  wait $! || true
  sleep 3
  shot 6-at-the-end
  adb shell am force-stop "$PKG"
  on_phone "cat /data/data/$PKG/files/seen.json" > "$OUT/seen.json"
  if ! has 'Short.mp4' < "$OUT/seen.json"; then fault 'Nothing was remembered of the short video'; fi
  if has '"speed":2' < "$OUT/seen.json"; then fault 'What was only faster while a finger rested on it stays as fast'; fi

  # Who needs more time to reach a button has said so to the phone
  adb shell settings put secure accessibility_interactive_ui_timeout_ms 60000
  open_video "$MOVIES/Inception.2010.1080p.BluRay.mkv"
  plays 'With more time' 7-plays
  # The buttons are there, or come now
  adb shell input tap 700 250
  sleep 1
  pause
  if ! reads 'Play'; then adb shell input tap 700 250; fi
  sleep 1
  adb shell input keyevent MEDIA_PLAY
  sleep 8
  pause
  shot 7-after-eight-seconds
  expect 'Play' 'The buttons go although the phone was told to leave them longer'
  adb shell settings delete secure accessibility_interactive_ui_timeout_ms > /dev/null
  adb shell am force-stop "$PKG"

  # Another app has deleted it
  on_phone "cp '$MOVIES/Short.mp4' '$MOVIES/Gone.mp4'"
  adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null 2>&1 || true
  sleep 3
  id=$(on_phone "content query --uri content://media/external/video/media --projection _id --where \"_display_name='Gone.mp4'\"" | sed -n 's/.*_id=\([0-9]*\).*/\1/p' | head -1)
  on_phone "rm -f '$MOVIES/Gone.mp4'"
  adb shell am start -a android.intent.action.VIEW -d "content://media/external/video/media/${id:-0}" -t 'video/*' -n "$PLAYER" > /dev/null
  sees 10 'This video is no longer on your phone.' || fault 'Nobody says that the video is gone'
  shot 8-gone
}

# Somebody listens, pauses, puts the phone away and forgets about it. After ten minutes nothing of the app is left running
check_forgotten() {
  local services
  open_video "$MOVIES/Series/Blue.Planet.S01E02.1080p.x264.mkv"
  plays 'Before it is forgotten' 9-plays
  buttons
  tap 'More'
  sleep 1
  tap 'Sound only'
  sleep 1
  tap 'Close'
  adb shell input keyevent HOME
  sleep 2
  services=$(on_phone "dumpsys activity services $PKG" | grep -c 'ServiceRecord{' || true)
  echo "Paused and left: $services services" | tee -a "$OUT/positions.txt"
  sleep 300
  adb shell true
  sleep 310
  printf '| When | Processor | Connections | Services | Keeps awake |\n|---|---|---|---|---|\n' > "$OUT/rest.md"
  at_rest 'The sound was paused, and nobody came back for ten minutes'
  if on_phone 'dumpsys notification --noredact' | has "pkg=$PKG"; then fault 'Its card is still there after ten minutes'; fi
  by_its_sign
  sleep 4
  shot 9-ten-minutes-later
  expect 'Resume' 'What one listened to is not offered any more'
}

# With a keyboard: the Tab key goes from one thing to the next, and one sees where it is
walks() {
  local n places
  adb shell am force-stop "$PKG"
  open_app
  sleep 2
  places=''
  for n in 1 2 3 4 5; do
    adb shell input keyevent TAB
    sleep 1
    look
    places+=$(on_phone 'cat /data/local/tmp/ui.xml' | grep -oE '<node[^>]*focused="true"[^>]*>' | tail -1 | grep -oE 'bounds="[^"]*"')$'\n'
    if [ "$n" = 1 ] || [ "$n" = 3 ]; then shot "4-keyboard-$n"; fi
  done
  echo "The keyboard goes to: $(tr '\n' ' ' <<< "$places")" | tee -a "$OUT/positions.txt"
  if [ "$(sort -u <<< "$places" | grep -c bounds)" -lt 3 ]; then fault 'The Tab key does not go through the page'; fi
}

# <name> <size>
make_shape() {
  ffmpeg -hide_banner -loglevel error -y -f lavfi -i "testsrc2=s=$2:r=25:d=40" -f lavfi -i 'sine=f=330:d=40' -pix_fmt yuv420p -c:v libx264 -preset veryfast -c:a aac "$work/$1.mp4" < /dev/null
  adb push "$work/$1.mp4" "$MOVIES/Shapes/" > /dev/null
}

# <when> How much memory, how many threads and open files the app has
weighs() {
  local pid
  pid=$(on_phone "pidof $PKG" || true)
  if [ -z "$pid" ]; then
    echo "| $1 | not running | | |" | tee -a "$OUT/weight.md"
    return 0
  fi
  # What is no longer needed goes when Android finds the time for it. That time is now
  on_phone "kill -10 $pid" || true
  sleep 2
  WEIGHT=$(on_phone "dumpsys meminfo $PKG" | grep -m 1 -oE 'TOTAL PSS: +[0-9]+' | grep -oE '[0-9]+')
  THREADS=$(on_phone "ls /proc/$pid/task | wc -l")
  FILES=$(on_phone "ls /proc/$pid/fd | wc -l")
  echo "| $1 | $((WEIGHT / 1024)) MB | $THREADS | $FILES |" | tee -a "$OUT/weight.md"
  on_phone "cat /proc/$pid/task/*/comm" | sed -E 's/[0-9]+$//' | sort | uniq -c | sort -rn > "$OUT/threads-$(echo "$1" | tr -c 'A-Za-z0-9\n' '-').txt" || true
}

# Android has finished its own animations. On a slow computer the way into the floating window alone may take six seconds
settled() {
  local n
  for n in $(seq 20); do
    if on_phone 'logcat -d -s WindowManagerShell:V' | grep -oE 'Transition requested|All active transition animations finished' | tail -n 1 | grep -q All; then return 0; fi
    sleep 1
  done
  echo "Android's own animations take more than 20 seconds" | tee -a "$OUT/positions.txt"
}

# Sent away and called back while it plays, short of memory, and with letters of another size each time. <seconds until it is called back>
away_and_back() {
  local n
  for n in 1 2 3 4 5 6; do
    adb shell input keyevent HOME
    sleep "$1"
    if [ "${2:-}" = calmly ]; then settled; fi
    adb shell am start -n "$PLAYER" > /dev/null
    sleep "$1"
    if [ "${2:-}" = calmly ]; then settled; fi
    sleep 0.3
    adb shell settings put system font_scale "$([ $((n % 2)) = 1 ] && echo 1.3 || echo 1.0)"
    adb shell "am send-trim-memory $PKG RUNNING_CRITICAL" > /dev/null 2>&1 || true
    adb shell cmd uimode night "$([ $((n % 2)) = 1 ] && echo no || echo yes)" > /dev/null
    sleep 1
  done
}

# Whether the picture fills its place. In a corner, or sideways, one of its sides is missing. <name for the picture>
shows() {
  settled
  shot "$1"
  SEEN="$(CROP='iw/12:ih/2:iw*0.12:ih/4' colour "$OUT/$1.png") $(CROP='iw/12:ih/2:iw*0.8:ih/4' colour "$OUT/$1.png")"
  python3 -c "import sys; sides = '$SEEN'.split(); sys.exit(0 if len(sides) == 2 and all(float(side) > 25 for side in sides) else 1)"
}

# Whoever opens the video anew always gets it right. <file>
anew() {
  adb shell input keyevent BACK
  sleep 1
  adb shell input keyevent BACK
  sleep 1
  adb shell input keyevent HOME
  sleep 2
  settled
  another "$1"
  sleep 1
}

# <file> opens it and waits for its first picture, however slow the test phone is
another() {
  local before n
  before=$(started)
  open_video "$1"
  for n in $(seq 50); do
    if [ "$(started)" -gt "$before" ]; then return 0; fi
    sleep 0.5
  done
}

# As one does it who has pressed the wrong button: away, and calmly back
once_more() {
  adb shell input keyevent HOME
  sleep 3
  settled
  adb shell am start -n "$PLAYER" > /dev/null
  sleep 3
  adb shell input keyevent MEDIA_PLAY
  sleep 3
}

# The same many times over, for what only goes wrong now and then. Whether a picture is there after each round
check_back() {
  local round pid
  for round in 1 2 3 4 5 6; do
    adb shell am force-stop "$PKG"
    adb shell input keyevent HOME
    sleep 2
    open_video "$MOVIES/Inception.2010.1080p.BluRay.mkv"
    sleep 5
    if [ $((round % 2)) = 1 ]; then
      away_and_back 2.5 calmly
      adb shell input keyevent MEDIA_PLAY
      sleep 4
      if shows "round-$round"; then echo "Round $round, calmly: a picture" | tee -a "$OUT/positions.txt"; continue; fi
      fault "Round $round, calmly: no picture (colour ${SEEN:-none})"
    else
      # Android itself can lose track of the floating window when one is quicker than its animations. But nobody may be stuck then
      away_and_back 0.7
      adb shell input keyevent MEDIA_PLAY
      sleep 4
      if shows "round-$round"; then echo "Round $round, in a hurry: a picture" | tee -a "$OUT/positions.txt"; continue; fi
      once_more
      if shows "round-$round-again"; then echo "Round $round, in a hurry: a picture after calling it once more" | tee -a "$OUT/positions.txt"; continue; fi
      anew "$MOVIES/Inception.2010.1080p.BluRay.mkv"
      if shows "round-$round-anew"; then echo "Round $round, in a hurry: a picture after opening the video anew" | tee -a "$OUT/positions.txt"; continue; fi
      fault "Round $round, in a hurry: no picture, not even after opening the video anew (colour ${SEEN:-none})"
    fi
    pid=$(on_phone "pidof $PKG" || true)
    on_phone "debuggerd -b $pid" > "$OUT/what-waits.txt" 2>&1 || true
    on_phone "debuggerd -j $pid" > "$OUT/what-waits-above.txt" 2>&1 || true
    adb shell dumpsys activity top > "$OUT/on-top.txt" 2>&1 || true
    adb shell dumpsys window windows > "$OUT/windows.txt" 2>&1 || true
    adb shell dumpsys SurfaceFlinger --list > "$OUT/surfaces.txt" 2>&1 || true
    break
  done
}

# <file> <where to> with 4000 wrong bytes somewhere in it
damage() {
  python3 - "$1" "$2" <<'PY'
import random, sys
random.seed(5)
all = bytearray(open(sys.argv[1], "rb").read())
for _ in range(4000):
    all[random.randrange(2000, len(all))] = random.randrange(256)
open(sys.argv[2], "wb").write(all)
PY
}

check_stress() {
  local n first threads files bad="$work/bad" name seed
  printf '| When | Memory | Threads | Open files |\n|---|---|---|---|\n' > "$OUT/weight.md"

  # Files that are none, or only a part of one
  mkdir -p "$bad"
  adb shell mkdir -p "$MOVIES/Broken"
  name="$work/videos/Inception.2010.1080p.BluRay.mkv"
  : > "$bad/empty.mp4"
  head -c 300000 /dev/urandom > "$bad/noise.mkv"
  echo 'This is no video' > "$bad/text.mp4"
  head -c 200000 "$name" > "$bad/cut off.mkv"
  damage "$name" "$bad/damaged.mkv"
  python3 - "$name" "$bad/no beginning.mkv" <<'PY'
import sys
open(sys.argv[2], "wb").write(open(sys.argv[1], "rb").read()[500000:])
PY
  for name in "$bad"/*; do adb push "$name" "$MOVIES/Broken/" > /dev/null; done
  # Otherwise Android keeps them from the app, and none of them would be opened
  adb shell appops set --uid "$PKG" MANAGE_EXTERNAL_STORAGE allow
  for name in "$bad"/*; do
    name=$(basename "$name")
    open_video "$MOVIES/Broken/$name"
    sleep 8
    shot "1-broken-$(echo "${name%.*}" | tr ' ' '-')"
    if [ -z "$(on_phone "pidof $PKG")" ]; then fault "The app is gone after \"$name\""; fi
    if reads 'Android hides this file from Mira.'; then fault "\"$name\" was not even opened"; fi
    adb shell input keyevent BACK
    sleep 1
    adb shell input keyevent BACK
    sleep 1
  done

  # The same video again and again. Whatever isn't given back adds up
  for n in $(seq 16); do
    open_video "$MOVIES/Inception.2010.1080p.BluRay.mkv"
    sleep 5
    adb shell input keyevent BACK
    sleep 1.5
    if [ $n = 6 ]; then
      weighs 'After 6 videos'
      first=${WEIGHT:-0} threads=${THREADS:-0} files=${FILES:-0}
    fi
  done
  weighs 'After 16 videos'
  if [ "${WEIGHT:-0}" -gt $((first + 80000)) ]; then fault "Ten videos leave $(((WEIGHT - first) / 1024)) MB behind"; fi
  if [ "${THREADS:-0}" -gt $((threads + 12)) ]; then fault "Ten videos leave $((THREADS - threads)) threads behind"; fi
  if [ "${FILES:-0}" -gt $((files + 40)) ]; then fault "Ten videos leave $((FILES - files)) files open"; fi

  # Turned, sent away and called back while it plays, and short of memory. A minute wouldn't be enough for all of it
  ffmpeg -hide_banner -loglevel error -y -stream_loop 4 -i "$work/videos/Inception.2010.1080p.BluRay.mkv" -c copy "$work/long.mkv" < /dev/null
  adb push "$work/long.mkv" "$MOVIES/Broken/long.mkv" > /dev/null
  open_video "$MOVIES/Broken/long.mkv"
  sleep 5
  away_and_back 0.7
  once_more
  shows 2-before-anew || echo 'After the hurry the picture is not in its place' | tee -a "$OUT/positions.txt"
  anew "$MOVIES/Broken/long.mkv"
  adb shell input keyevent MEDIA_PLAY
  shows 2-anew || fault 'After the hurry the picture is not in its place, not even after opening the video anew'
  plays 'After being turned, sent away and called back' 2-after-all-that
  adb shell am force-stop "$PKG"

  # First opened by what installed it, and later by its sign while a video is open. That leads back to the video, and lays nothing on top of it
  adb shell am start -n "$PKG/.MainActivity" > /dev/null
  sleep 3
  another "$MOVIES/Broken/long.mkv"
  # While it plays it would float, and then the pages are what one wants to see
  adb shell input keyevent MEDIA_PAUSE
  sleep 1
  adb shell input keyevent HOME
  sleep 2
  by_its_sign
  sleep 3
  shot 2-by-its-sign
  on_phone 'dumpsys activity activities' | grep -E 'ResumedActivity|Hist ' | tee -a "$OUT/positions.txt" || true
  if [ "$(on_phone 'dumpsys activity activities' | grep -cE "Hist .*$PKG/\.MainActivity")" -gt 1 ]; then fault 'The app lies on the video a second time'; fi
  if ! on_phone 'dumpsys activity activities' | grep -E 'ResumedActivity' | has 'PlayerActivity'; then fault 'The sign of the app does not lead back to the video'; fi
  adb shell input keyevent MEDIA_PLAY
  sleep 1
  adb shell input keyevent HOME
  settled
  by_its_sign
  settled
  shot 2-floats-over-the-app
  if ! on_phone 'dumpsys activity activities' | grep -E 'ResumedActivity' | has 'MainActivity'; then fault 'While the video floats, the sign of the app does not lead to its pages'; fi
  if reads 'Stop'; then fault 'The video floats, and the app shows it a second time above the dock'; fi
  adb shell am force-stop "$PKG"

  # Without any plan: thousands of taps, swipes, pinches and keys, always the same ones, so that a crash can be found again
  for seed in 7 21 42; do
    by_its_sign
    sleep 3
    timeout 240 adb shell "monkey -p $PKG -s $seed --throttle 35 --pct-touch 45 --pct-motion 25 --pct-pinchzoom 8 --pct-nav 6 --pct-majornav 6 --pct-syskeys 0 --pct-appswitch 4 --pct-anyevent 0 --pct-trackball 0 --pct-rotation 6 2500" > "$OUT/monkey-$seed.txt" 2>&1 || true
    shot "3-monkey-$seed"
    if grep -E "CRASH: $PKG|NOT RESPONDING: $PKG" "$OUT/monkey-$seed.txt"; then
      adb pull /data/anr "$OUT/anr" > /dev/null 2>&1 || true
      fault "Without a plan (seed $seed), the app breaks: $(grep -m 1 -E '// (Short|Long) Msg' "$OUT/monkey-$seed.txt")"
      sed -n '/CRASH/,/^$/p' "$OUT/monkey-$seed.txt" | head -40
    fi
    echo "Without a plan, seed $seed: $(grep -E 'Events injected|Monkey finished|monkey aborted' "$OUT/monkey-$seed.txt" | tr '\n' ' ')" | tee -a "$OUT/positions.txt"
    adb shell settings put system user_rotation 0
    adb shell am unstick > /dev/null 2>&1 || true
    unpin
    adb shell am force-stop "$PKG"
    no_shade
  done
  weighs 'At the end'

  # And it still works
  adb shell am force-stop "$PKG"
  put_data settings.json '{}'
  open_video "$MOVIES/Inception.2010.1080p.BluRay.mkv"
  plays 'After all of it' 4-after-all
  cat "$OUT/weight.md"
}

# Lets the engine hang as it does when a video chip gets stuck for good: the place where it hands something to the decoder goes round and
# round for ever. Only in the memory of this one process, so whatever begins anew is whole again
hang() {
  local pid start place there
  pid=$(on_phone "pidof $PKG" || true)
  if [ ! -s "$work/libavcodec.so" ]; then unzip -p "$apk" lib/x86_64/libavcodec.so > "$work/libavcodec.so"; fi
  start=$(on_phone "grep -m 1 libavcodec.so /proc/$pid/maps" | cut -d- -f1 || true)
  place=$(nm -D --defined-only "$work/libavcodec.so" | awk '$3 ~ /^avcodec_send_packet(@|$)/ && !found { print $1; found = 1 }')
  if [ -z "$start" ] || [ -z "$place" ]; then
    fault "The engine can not be made to hang (${start:-no library}, ${place:-no place})"
    return 0
  fi
  place=$((16#$start + 16#$place))
  # A jump to itself. Both bytes at once, and while nothing runs: the engine must not come along between them
  on_phone "kill -STOP $pid; printf '\\353\\376' | dd of=/proc/$pid/mem bs=2 seek=$((place / 2)) conv=notrunc; kill -CONT $pid" > "$OUT/hang.txt" 2>&1 || true
  there=$(on_phone "dd if=/proc/$pid/mem bs=1 skip=$place count=2 2> /dev/null | od -An -tx1" | tr -d ' ')
  if [ "$there" != ebfe ]; then fault "The engine can not be made to hang (${there:-nothing})"; fi
  sleep 2
}

# <seconds> <regex> until the app has written that down
writes() {
  local n
  for n in $(seq "$1"); do
    if on_phone 'logcat -d -s Mira:I' | has "$2"; then return 0; fi
    sleep 1
  done
  return 1
}

# <file> opens it from the pages of the app and lets it hang
hang_with() {
  on_phone "rm -f /data/data/$PKG/files/seen.json"
  again
  adb logcat -d >> "$OUT/app.log"
  adb logcat -c || true
  another "$1"
  until_at 12000
  PID=$(on_phone "pidof $PKG" || true)
  hang
}

# <name> <text> Whether something stands at the top of a picture that was taken. For what is gone before the phone has answered what it shows
stands_in() {
  local words
  ffmpeg -hide_banner -loglevel error -y -i "$OUT/$1.png" -vf 'crop=iw*0.6:ih*0.24:iw*0.18:0,format=gray,negate,scale=iw*2:-2' "$work/top.png" < /dev/null
  words=$(tesseract "$work/top.png" - --psm 6 2> /dev/null | tr '\n' ' ' || true)
  echo "$1: $words" >> "$OUT/read.txt"
  grep -iE "$2" <<< "$words" > /dev/null
}

check_rescue() {
  local film="$MOVIES/Inception.2010.1080p.BluRay.mkv" name size at n hung=0
  if ! command -v tesseract > /dev/null; then sudo apt-get install -y -qq tesseract-ocr > /dev/null; fi

  # While one looks at it. All of the app begins anew, and the video goes on where it was, without the chip
  hang_with "$film"
  at=$(state)
  echo "Hangs at $at" | tee -a "$OUT/positions.txt"
  adb shell input keyevent MEDIA_PAUSE
  writes 30 'begins anew with Inception' || fault 'The engine hangs, and the app does not find its way out'
  for n in $(seq 40); do
    if [ "$(started)" -ge 2 ]; then break; fi
    sleep 0.5
  done
  shot 1-goes-on
  for n in 1 2 3; do
    if stands_in 1-goes-on 'got stuck with this video'; then break; fi
    shot 1-goes-on
  done
  if ! stands_in 1-goes-on 'got stuck with this video'; then fault 'Nobody says why the video goes on without the chip'; fi
  if [ "$(on_phone "pidof $PKG" || true)" = "$PID" ]; then fault 'The app did not begin anew'; fi
  sleep 2
  if ! on_phone 'logcat -d -s Mira:I' | grep 'decoded by' | tail -1 | has 'by no$'; then fault 'The video goes on with the chip that got stuck'; fi
  is_at 9 40 'After the app began anew'
  plays 'After the app began anew' 1-plays
  on_phone 'dumpsys activity activities' | grep -E 'ResumedActivity|Hist ' | tee -a "$OUT/positions.txt" || true
  # And back from there are the pages
  adb shell input keyevent BACK
  sleep 1
  if on_phone 'dumpsys activity activities' | grep 'ResumedActivity' | has PlayerActivity; then adb shell input keyevent BACK; sleep 1; fi
  sleep 2
  shot 1-back
  if ! on_phone 'dumpsys activity activities' | grep 'ResumedActivity' | has "$PKG/.MainActivity"; then fault 'Back from the video are not the pages of the app'; fi

  # One has gone back to the pages already. Nothing happens to them, and the next video opens all the same
  hang_with "$film"
  adb shell input keyevent BACK
  sleep 1
  if on_phone 'dumpsys activity activities' | grep 'ResumedActivity' | has PlayerActivity; then adb shell input keyevent BACK; sleep 1; fi
  writes 30 'the engine hangs with Inception' || fault 'Nobody notices that the engine hangs after one has left the video'
  sleep 3
  shot 2-pages
  if [ "$(on_phone "pidof $PKG" || true)" != "$PID" ]; then fault 'The pages did not stay as they were'; fi
  open_video "$MOVIES/Series/Blue.Planet.S01E01.1080p.x264.mkv"
  writes 10 'begins anew with Blue.Planet' || fault 'While the engine hangs no other video opens'
  for n in $(seq 40); do
    if [ "$(started)" -ge 2 ]; then break; fi
    sleep 0.5
  done
  plays 'Another one, while the engine hangs' 2-another
  if on_phone 'logcat -d -s Mira:I' | grep 'decoded by' | tail -1 | has 'by no$'; then fault 'The chip is left out for a video that it never got stuck with'; fi

  # One leaves the app. It would keep the phone busy for nothing
  hang_with "$film"
  adb shell input keyevent BACK
  sleep 1
  if on_phone 'dumpsys activity activities' | grep 'ResumedActivity' | has PlayerActivity; then adb shell input keyevent BACK; sleep 1; fi
  writes 30 'the engine hangs with Inception' || fault 'Nobody notices that the engine hangs'
  adb shell input keyevent HOME
  sleep 6
  if [ -n "$(on_phone "pidof $PKG" || true)" ]; then fault 'The app goes on with an engine that hangs, though nobody looks'; fi
  by_its_sign
  sleep 4
  shot 3-opened-again
  if ! reads 'Library'; then fault 'The app does not open again after it ended'; fi

  # In the small window it ends as well, and doesn't come up over what one does
  hang_with "$film"
  adb shell input keyevent HOME
  settled
  shot 4-floats
  adb shell input keyevent MEDIA_PAUSE
  for n in $(seq 30); do
    if [ -z "$(on_phone "pidof $PKG" || true)" ]; then break; fi
    sleep 1
  done
  shot 4-gone
  if [ -n "$(on_phone "pidof $PKG" || true)" ]; then fault 'The small window goes on with an engine that hangs'; fi
  if on_phone 'dumpsys activity activities' | grep 'ResumedActivity' | has "$PKG"; then fault 'The app comes up over another one'; fi

  # And the real thing: a damaged file, which the chip gets stuck with now and then on the way to a place in it
  name="$work/videos/Inception.2010.1080p.BluRay.mkv"
  damage "$name" "$work/damaged.mkv"
  adb push "$work/damaged.mkv" "$MOVIES/damaged.mkv" > /dev/null
  adb shell appops set --uid "$PKG" MANAGE_EXTERNAL_STORAGE allow
  size=$(stat -c %s "$work/damaged.mkv")
  for at in 11000 17000 23000 29000 35000 41000 47000 53000; do
    adb shell am force-stop "$PKG"
    put_data seen.json "{\"damaged.mkv|$size\":{\"positionMs\":$at,\"durationMs\":60000,\"at\":$(($(date +%s) * 1000))}}"
    adb logcat -d >> "$OUT/app.log"
    adb logcat -c || true
    open_video "$MOVIES/damaged.mkv"
    for n in $(seq 60); do
      if [ "$(started)" -ge 1 ]; then break; fi
      sleep 1
    done
    echo "Damaged, from $at ms: $(on_phone 'logcat -d -v brief -s Mira:W' | grep -oE 'the engine hangs|got stuck with|begins anew' | tr '\n' ',') $(on_phone 'logcat -d -s Mira:I' | grep -oE 'first picture after [0-9]+ ms' | tail -1)" | tee -a "$OUT/positions.txt"
    if on_phone 'logcat -d -s Mira:E' | has 'the engine hangs'; then hung=$((hung + 1)); shot "5-hung-$at"; fi
    if [ "$(started)" -lt 1 ]; then shot "5-nothing-$at"; fault "The damaged video shows nothing from $at ms on, for a minute"; fi
  done
  echo "The chip got stuck for good $hung times" | tee -a "$OUT/positions.txt"
  adb shell am force-stop "$PKG"
  open_video "$film"
  plays 'After all of it' 6-after-all
}

# The words of the app in the language that is tried
say() { python3 -c 'import json, sys; print(json.load(open(sys.argv[1], encoding="utf-8"))[sys.argv[2]])' "app/src/main/assets/words/$language.json" "$1"; }

# <picture> keeps what is on the screen, and what of it is still English
page() {
  sleep 1
  shot "$1"
  on_phone 'cat /data/local/tmp/ui.xml' > "$work/page.xml"
  python3 - "$work/page.xml" "app/src/main/assets/words/$language.json" "$1" >> "$OUT/english.txt" <<'PY'
import html, json, re, sys
words = set(json.load(open(sys.argv[2], encoding='utf-8')))
for one in re.findall(r'(?:text|content-desc)="([^"]+)"', open(sys.argv[1], encoding='utf-8').read()):
    one = html.unescape(one)
    if one in words and json.load(open(sys.argv[2], encoding='utf-8'))[one] != one: print(sys.argv[3], 'ENGLISH', one, sep=': ')
    elif re.search(r'[A-Za-z]{3}', one): print(sys.argv[3], one, sep=': ')
PY
}

check_words() {
  local language try
  # Whether the phone has bold letters of these scripts at all
  on_phone 'ls /system/fonts' | grep -iE 'arab|naskh|nastaliq|devanagari' > "$OUT/fonts.txt" || true
  for language in ur ar de hi es fr; do
    adb shell am force-stop "$PKG"
    on_phone "rm -f /data/data/$PKG/files/seen.json"
    put_data settings.json "{\"language\":\"$language\"}"
    open_app
    look
    expect "$(say 'Home')" "The first page is not in $language"
    page "$language-1-home"
    tap "$(say 'Library')"
    sleep 1.5
    look
    page "$language-1-library"
    WHICH=page tap "$(say 'Folders')"
    sleep 1.5
    look
    page "$language-1-folders"
    tap 'Movies'
    sleep 1
    hold 'With intro'
    sleep 1
    tap "$(say 'Convert and send')"
    sleep 1
    look
    page "$language-2-options"
    tap "$(say 'Rename')"
    sleep 1.5
    look
    page "$language-2-rename"
    shut
    if reads "$(say 'Name')"; then shut; fi
    go_back
    tap "$(say 'Personal')"
    sleep 1.5
    look
    page "$language-2-personal"
    tap "$(say 'Settings')"
    sleep 1
    look
    page "$language-3-settings"
    for try in 'Subtitles:5-subtitles' 'Watching:4-watching' 'Gestures and buttons:4-gestures' 'Downloads:6-downloads' 'About Mira:6-about'; do
      row "$(say "${try%%:*}")"
      sleep 1
      look
      page "$language-${try##*:}"
      go_back
    done
    go_back
    tap "$(say 'Downloads')"
    sleep 1
    look
    page "$language-7-downloads"
    adb shell am force-stop "$PKG"
    open_video "$MOVIES/With intro.mkv"
    # Whoever pauses before it begins pauses nothing
    for try in $(seq 15); do
      if [[ "$(state)" == PLAYING* ]]; then break; fi
      sleep 1
    done
    sleep 1
    pause
    for try in 1 2 3; do
      if reads "$(say 'More')"; then break; fi
      adb shell input tap 1200 300
      sleep 1
    done
    page "$language-8-player"
    tap "$(say 'More')"
    sleep 1
    look
    page "$language-9-more"
    tap "$(say 'Close')"
    sleep 1
    tap "$(say 'Speed')"
    sleep 1
    look
    page "$language-10-speed"
    adb shell am force-stop "$PKG"
  done
  if grep -q ENGLISH "$OUT/english.txt"; then fault "Some words stay English: $(grep -c ENGLISH "$OUT/english.txt")"; fi
}

if ! command -v ffmpeg > /dev/null; then sudo apt-get update -qq && sudo apt-get install -y -qq ffmpeg > /dev/null; fi
case "$PART" in formats) make_formats & ;; codecs) make_codecs & ;; show | pace) make_gallery & ;; update) : & ;; *) make_story & ;; esac
making=$!
start_phone
wait "$making"
if [ "$PART" = pc ]; then share_videos; fi
case "$PART" in look | update | show | pace) : ;; *) put_videos ;; esac
adb install -r "$apk" > /dev/null
ready
# Otherwise mobile data takes over as soon as the Wi-Fi takes its time, and then it asks before each download
if [ "$PART" = load ]; then adb shell svc data disable; fi
reaches
adb shell pm grant "$PKG" android.permission.READ_MEDIA_VIDEO
adb shell cmd uimode night yes > /dev/null
# Nobody holds this phone. Without this it stays as the player turned it
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb logcat -G 8M || true
# Where it is meant to hang, that is known, and looking would take time
if [ "$PART" != rescue ]; then stuck_where & fi
put_data settings.json '{}'
case "$PART" in show | pace) put_gallery ;; esac
: > "$work/hangs-excused"
case "$PART" in formats) check_formats ;; packed) check_packed ;; update) check_update ;; codecs) check_codecs ;; show) check_show ;; more) check_more ;; learn) check_learn ;; heard) check_heard ;; pc) check_pc ;; screens) check_screens ;; extras) check_extras ;; hdr) check_hdr ;; posters) check_posters ;; look) check_look ;; many) check_many ;; load) check_load ;; words) check_words ;; pages) check_pages ;; rest) check_rest ;; manners) check_manners ;; forgotten) check_forgotten ;; files) check_files ;; pace) check_pace ;; stress) check_stress ;; rescue) check_rescue ;; back*) check_back ;; esac
adb logcat -d > "$OUT/log.txt"
# A chip may get stuck with a damaged file, as long as the app finds its way out. With any other it may not
case "$PART" in stress) grep 'the engine hangs with damaged.mkv' "$OUT/log.txt" >> "$work/hangs-excused" || true ;; rescue) grep 'the engine hangs with' "$OUT/log.txt" "$OUT/app.log" -h >> "$work/hangs-excused" 2> /dev/null || true ;; esac
# Where every thread stood, if the app froze
adb pull /data/anr "$OUT/anr" > /dev/null 2>&1 || true
cat "$OUT/log.txt" "$OUT/app.log" 2> /dev/null > "$work/all.log" || true
# Only what is about this app: the phone's own ones have their troubles too
(grep -E "Mira *: the engine (hangs|refuses)|ANR in $PKG|$PKG.*refused to die|E AndroidRuntime: Process: $PKG|Fatal signal.*(mira|Mira)" "$work/all.log" || true) | sort -u | (grep -vxFf "$work/hangs-excused" || true) | while read -r line; do fault "$line"; done
if [ -s "$wrong" ]; then
  echo '::error::The app does not work as it should:'
  cat "$wrong"
  exit 1
fi
echo 'Everything works.'
