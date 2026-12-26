#!/usr/bin/env bash
# Makes small videos with subtitles inside, for the tests. Usage: make_samples.sh <folder>
set -euo pipefail
mkdir -p "$1"
cd "$1"
printf '1\n00:00:01,000 --> 00:00:02,500\nThe first line\n\n2\n00:00:04,000 --> 00:00:05,000\n<i>Café</i>, für dich\nand me\n\n3\n00:00:19,000 --> 00:00:21,000\nThe last one\n' > words.srt
video=(-hide_banner -loglevel error -y -f lavfi -i "testsrc2=s=320x180:r=25:d=24" -f lavfi -i "sine=d=24" -i words.srt)
ffmpeg "${video[@]}" -map 0 -map 1 -map 2 -map 2 -c:v libx264 -preset ultrafast -c:a aac -c:s:0 srt -c:s:1 ass ffmpeg.mkv
ffmpeg "${video[@]}" -map 0 -map 1 -map 2 -c:v libx264 -preset ultrafast -c:a aac -c:s srt -live 1 -f matroska pipe:1 > live.mkv
ffmpeg "${video[@]}" -map 0 -map 1 -map 2 -c:v libx264 -preset ultrafast -c:a aac -c:s mov_text ffmpeg.mp4
ffmpeg "${video[@]}" -map 0 -map 1 -c:v mpeg4 -c:a libmp3lame other.avi
ffmpeg "${video[@]}" -map 0 -c:v libx264 -preset ultrafast picture.mp4
# mkvmerge numbers the tracks anew: the video is 1 and the subtitles, packed, are 2
mkvmerge -q -o mkvmerge.mkv picture.mp4 --compression 0:zlib words.srt
ls -l
