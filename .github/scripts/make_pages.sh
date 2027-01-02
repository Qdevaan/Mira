#!/usr/bin/env bash
# Makes web pages with videos, each in one of the ways that large pages use. After make_streams.sh. Usage: make_pages.sh <folder>
set -euo pipefail
to=$1
mkdir -p "$to/guarded" "$to/reel"
make() { ffmpeg -hide_banner -loglevel error -y "$@" < /dev/null; }
X="-c:v libx264 -preset veryfast -pix_fmt yuv420p -g 50"

make -f lavfi -i 'testsrc2=s=720x1280:r=25:d=10' -f lavfi -i 'sine=f=330:d=10' $X -c:a aac -movflags +faststart "$to/guarded/cat.mp4"
make -f lavfi -i 'testsrc2=s=720x1280:r=25:d=12' $X -movflags +frag_keyframe+empty_moov+default_base_moof "$to/reel/picture.mp4"
make -f lavfi -i 'testsrc2=s=360x640:r=25:d=12' $X -movflags +frag_keyframe+empty_moov+default_base_moof "$to/reel/small.mp4"
make -f lavfi -i 'sine=f=330:d=12' -c:a aac -movflags +frag_keyframe+empty_moov+default_base_moof "$to/reel/sound.mp4"
make -f lavfi -i 'testsrc2=s=320x180:r=25:d=20' $X "$to/reel/screen.mp4"
make -f lavfi -i 'testsrc2=s=320x568:r=25:d=12' $X "$to/reel/tall.mp4"

# The video on such a page has no address of its own
own='function show(address) { fetch(address).then(r => r.blob()).then(b => { var v = document.querySelector("video"); v.src = URL.createObjectURL(b); v.play(); }); }'
page() { printf '<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>%s</title>%s</head><body style="margin:0;background:#222;color:#eee;font-family:sans-serif"><p>%s</p><video muted autoplay loop playsinline style="width:100%%;max-height:60vh"%s></video><script>%s</script></body></html>' "$1" "$2" "$1" "$3" "$4"; }
page 'someone on Pages: "The tide is coming in https://example.org/abc #sea" / X' '<meta property="og:site_name" content="X">' '' "$own
  show('reel/screen.mp4?x=1'.replace('.mp4', '.bin'));
  fetch('films/tide/master.m3u8').then(() => fetch('films/tide/v720.m3u8')).then(() => fetch('films/tide/en.m3u8'));" > "$to/tide.html"
cp "$to/reel/screen.mp4" "$to/reel/screen.bin"
cp "$to/reel/tall.mp4" "$to/reel/tall.bin"
about=$(printf '{"vencode_tag":"dash","video_id":null,"xpv_asset_id":77,"duration_s":12}' | base64 -w0 | tr '+/' '-_' | tr -d '=')
page 'A reel' '' '' "$own
  show('reel/tall.bin');
  ['picture', 'small', 'sound'].forEach(n => fetch('reel/' + n + '.mp4?efg=$about&bytestart=0&byteend=999&oh=1', { headers: { Range: 'bytes=0-999' } }));" > "$to/reel.html"
page 'A cat' '' ' src="guarded/cat.mp4"' '' > "$to/cat.html"
# No video at all, but files
cat > "$to/files.html" <<'H'
<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>The harbour</title></head>
<body style="margin:16px;font-family:sans-serif"><h1>The harbour</h1><img src="files/harbour.jpg" width="320" height="213">
<p><a href="files/Guide%20to%20the%20tides.pdf">Guide to the tides</a></p><p><a href="files/charts.zip">Charts</a></p><p><a href="files/seagulls.mp3">Seagulls</a></p>
<p><a href="page.html">Another page</a></p></body></html>
H
# Whose post it is stands in the address or in what is written below it
sed -i 's#</title>#</title><meta property="og:description" content="1K likes, 2 comments - someone on August 26, 2026: tide">#' "$to/tide.html"
