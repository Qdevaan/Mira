#!/usr/bin/env bash
# Makes a file and a few streams to download. Usage: make_streams.sh <folder>
set -euo pipefail
to=$1
mkdir -p "$to/films/tide" "$to/films/waves" "$to/films/break"
make() { ffmpeg -hide_banner -loglevel error -y "$@" < /dev/null; }
X="-c:v libx264 -preset veryfast -pix_fmt yuv420p -g 50 -bf 2"

# About 60 MB, because it is only noise
make -f lavfi -i 'testsrc2=s=1920x1080:r=25:d=40,noise=alls=40:allf=t' -f lavfi -i 'sine=f=330:d=40' $X -b:v 12M -maxrate 12M -bufsize 12M -c:a aac "$to/Open.Sea.2021.1080p.mkv"

# As most make it: qualities, languages and subtitles each for themselves
list() { make "$@"; }
for high in 360 720; do
  list -f lavfi -i "testsrc2=s=$((high * 16 / 9))x$high:r=25:d=20" $X -f hls -hls_time 4 -hls_playlist_type vod -hls_segment_filename "$to/films/tide/v$high-%d.ts" "$to/films/tide/v$high.m3u8"
done
for sound in en:330 de:440; do
  list -f lavfi -i "sine=f=${sound#*:}:d=20" -c:a aac -f hls -hls_time 4 -hls_playlist_type vod -hls_segment_filename "$to/films/tide/${sound%:*}-%d.ts" "$to/films/tide/${sound%:*}.m3u8"
done
# The sound begins first, by the time that one picture needs to be put in order
start=$(ffprobe -v error -show_entries format=start_time -of csv=p=0 "$to/films/tide/en-0.ts")
clock=$(python3 -c "print(round($start * 90000))")
printf 'WEBVTT\nX-TIMESTAMP-MAP=MPEGTS:%s,LOCAL:00:00:00.000\n\n00:00:02.000 --> 00:00:04.000\nThe tide is coming in.\n' "$clock" > "$to/films/tide/sub-0.vtt"
printf 'WEBVTT\nX-TIMESTAMP-MAP=MPEGTS:%s,LOCAL:00:00:00.000\n\n00:00:12.000 --> 00:00:15.000\nAnd going out again.\n' "$clock" > "$to/films/tide/sub-1.vtt"
printf '#EXTM3U\n#EXT-X-TARGETDURATION:10\n#EXTINF:10,\nsub-0.vtt\n#EXTINF:10,\nsub-1.vtt\n#EXT-X-ENDLIST\n' > "$to/films/tide/sub.m3u8"
cat > "$to/films/tide/master.m3u8" <<'M'
#EXTM3U
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="English",LANGUAGE="en",DEFAULT=YES,URI="en.m3u8"
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Deutsch",LANGUAGE="de",URI="de.m3u8"
#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="s",NAME="English",LANGUAGE="en",URI="sub.m3u8"
#EXT-X-STREAM-INF:BANDWIDTH=1500000,RESOLUTION=1280x720,CODECS="avc1.64001f,mp4a.40.2",AUDIO="a",SUBTITLES="s"
v720.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=600000,RESOLUTION=640x360,CODECS="avc1.64001e,mp4a.40.2",AUDIO="a",SUBTITLES="s"
v360.m3u8
M

# DASH, in pieces of MP4
make -f lavfi -i 'testsrc2=s=1280x720:r=25:d=20' -f lavfi -i 'sine=f=330:d=20' $X -c:a aac -metadata:s:a:0 language=eng -f dash -seg_duration 4 -adaptation_sets 'id=0,streams=v id=1,streams=a' "$to/films/waves/manifest.mpd"

# Two parts whose clocks both begin at the same time, as with an advertisement
for part in a b; do
  make -f lavfi -i 'testsrc2=s=640x360:r=25:d=8' -f lavfi -i 'sine=f=330:d=8' $X -c:a aac -f hls -hls_time 4 -hls_playlist_type vod -hls_segment_filename "$to/films/break/$part-%d.ts" "$to/films/break/$part.m3u8"
done
{
  printf '#EXTM3U\n#EXT-X-TARGETDURATION:4\n'
  grep -A1 EXTINF "$to/films/break/a.m3u8" | grep -v -- --
  echo '#EXT-X-DISCONTINUITY'
  grep -A1 EXTINF "$to/films/break/b.m3u8" | grep -v -- --
  echo '#EXT-X-ENDLIST'
} > "$to/films/break/index.m3u8"

# One of each other kind
mkdir -p "$to/files"
make -f lavfi -i 'sine=f=330:d=12' -c:a libmp3lame "$to/files/seagulls.mp3"
make -f lavfi -i 'testsrc2=s=1200x800' -frames:v 1 "$to/files/harbour.jpg"
python3 - "$to/files" <<'PY'
import sys, zipfile
folder = sys.argv[1]
with zipfile.ZipFile(folder + '/charts.zip', 'w') as zip:
    for month in ('May', 'June'): zip.writestr(month + '.txt', 'High water at noon\n' * 400)
# A PDF with one page, and words on it
words = b'BT /F1 48 Tf 60 700 Td (Guide to the tides) Tj 0 -60 Td /F1 24 Tf (High water, low water, and why) Tj ET'
parts = [b'<< /Type /Catalog /Pages 2 0 R >>', b'<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
         b'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>',
         b'<< /Length %d >>\nstream\n%s\nendstream' % (len(words), words), b'<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>']
out, places = bytearray(b'%PDF-1.4\n'), []
for n, part in enumerate(parts, 1):
    places.append(len(out))
    out += b'%d 0 obj\n%s\nendobj\n' % (n, part)
start = len(out)
out += b'xref\n0 %d\n0000000000 65535 f \n' % (len(parts) + 1) + b''.join(b'%010d 00000 n \n' % at for at in places)
out += b'trailer\n<< /Size %d /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n' % (len(parts) + 1, start)
open(folder + '/Guide to the tides.pdf', 'wb').write(out)
PY

printf '#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXTINF:4,\nbreak/a-0.ts\n' > "$to/films/live.m3u8"
printf '#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI="key"\n#EXTINF:4,\nbreak/a-0.ts\n#EXT-X-ENDLIST\n' > "$to/films/locked.m3u8"
echo '<html><body>A page</body></html>' > "$to/page.html"
