#!/usr/bin/env bash
# Tries the app's sound filters with FFmpeg: they have to be understood, and to do what they promise.
# Usage: check_sound.sh <file with the filters: clearer voices, much clearer voices, even volume>
set -euo pipefail
mapfile -t filters < "$1"
work=$(mktemp -d)
cd "$work"

# Prints how loud a tone is, in dB: <file> <frequency>
loudness() {
  ffmpeg -hide_banner -nostats -i "$1" -af "bandpass=f=$2:width_type=q:w=8,volumedetect" -f null - 2>&1 | sed -n 's/.*mean_volume: \([-0-9.]*\) dB/\1/p'
}

# "Speech" in the middle at 1000 Hz; "music" at 400 Hz that differs between left and right
ffmpeg -hide_banner -loglevel error -f lavfi -i 'aevalsrc=0.1*sin(2*PI*1000*t)+0.2*sin(2*PI*400*t)|0.1*sin(2*PI*1000*t)-0.2*sin(2*PI*400*t):s=48000:d=10' mix.wav
for channels in 1 2 6; do ffmpeg -hide_banner -loglevel error -i mix.wav -ac $channels in$channels.wav; done
for i in 0 1 2; do
  for channels in 1 2 6; do ffmpeg -hide_banner -loglevel error -i in$channels.wav -af "${filters[$i]}" out$i-$channels.wav; done
  echo "Filter $i is understood"
done

before=$(python3 -c "print($(loudness mix.wav 1000) - $(loudness mix.wav 400))")
for i in 0 1; do
  after=$(python3 -c "print($(loudness out$i-2.wav 1000) - $(loudness out$i-2.wav 400))")
  echo "Speech over music: $before dB before, $after dB with filter $i"
  python3 -c "import sys; sys.exit(0 if $after > $before + 2 else 1)" || { echo '::error::Voices do not get clearer'; exit 1; }
done

# The equalizer: bass goes up, and the rest stays
for channels in 1 2 6; do for i in 3 4; do ffmpeg -hide_banner -loglevel error -y -i in$channels.wav -af "${filters[$i]}" out$i-$channels.wav; done; done
ffmpeg -hide_banner -loglevel error -f lavfi -i 'aevalsrc=0.05*sin(2*PI*60*t)+0.05*sin(2*PI*2000*t)|0.05*sin(2*PI*60*t)+0.05*sin(2*PI*2000*t):s=22050:d=10' low.wav
ffmpeg -hide_banner -loglevel error -i low.wav -af "${filters[3]}" bass.wav
up=$(python3 -c "print($(loudness bass.wav 60) - $(loudness low.wav 60))"); same=$(python3 -c "print($(loudness bass.wav 2000) - $(loudness low.wav 2000))")
echo "With more bass: 60 Hz by $up dB, 2000 Hz by $same dB"
python3 -c "import sys; sys.exit(0 if $up > 5 and abs($same) < 1.5 else 1)" || { echo '::error::The equalizer does not do what it says'; exit 1; }

# Quiet for 15 s, then loud for 15 s
ffmpeg -hide_banner -loglevel error -f lavfi -i 'aevalsrc=if(lt(t\,15)\,0.03\,0.6)*sin(2*PI*500*t):s=48000:d=30' steps.wav
ffmpeg -hide_banner -loglevel error -i steps.wav -af "${filters[2]}" even.wav
gap() { ffmpeg -hide_banner -loglevel error -y -ss 3 -t 6 -i "$1" a.wav; ffmpeg -hide_banner -loglevel error -y -ss 22 -t 6 -i "$1" b.wav; python3 -c "print($(loudness b.wav 500) - $(loudness a.wav 500))"; }
first=$(gap steps.wav); second=$(gap even.wav)
echo "Between quiet and loud: $first dB before, $second dB evened out"
python3 -c "import sys; sys.exit(0 if $second < $first - 6 else 1)" || { echo '::error::The volume does not get more even'; exit 1; }
