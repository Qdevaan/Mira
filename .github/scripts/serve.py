"""A small server to download from. It gives parts of files, and little at a time below /slow/ and /slower/."""
import hashlib
import json
import os
import sys
import threading
import time
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import unquote

root, port = sys.argv[1], int(sys.argv[2])
lock, now = threading.Lock(), [0]
TYPES = {".m3u8": "application/vnd.apple.mpegurl", ".mpd": "application/dash+xml", ".mkv": "video/x-matroska", ".mp4": "video/mp4", ".ts": "video/mp2t", ".m4s": "video/iso.segment",
         ".vtt": "text/vtt", ".html": "text/html", ".pdf": "application/pdf", ".jpg": "image/jpeg", ".zip": "application/zip", ".mp3": "audio/mpeg"}


class Handler(SimpleHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def do_HEAD(self):
        self.do_GET()

    def do_GET(self):
        path = unquote(self.path.split("?")[0])
        if path.startswith("/repos/"):
            return self.github(path)
        if self.headers.get("Authorization"):
            print("with a key", flush=True)
        # As some do it: only for who was on the page before
        if path.startswith("/guarded/") and ("pass=yes" not in self.headers.get("Cookie", "") or not self.headers.get("Referer")):
            self.send_response(403)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        slow = 0
        for name, rate in ("/slow/", 400_000), ("/slower/", 130_000):
            if path.startswith(name):
                slow, path = rate, path[len(name) - 1:]
        file = os.path.join(root, path.lstrip("/"))
        if not os.path.isfile(file):
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        size = os.path.getsize(file)
        first, last, part = 0, size - 1, self.headers.get("Range")
        if part:
            a, b = part.removeprefix("bytes=").split("-")
            first, last = int(a), min(int(b), size - 1) if b else size - 1
        with lock:
            now[0] += 1
            print("at once:", now[0], path, part, flush=True)
        try:
            self.send_response(206 if part else 200)
            if part:
                self.send_header("Content-Range", f"bytes {first}-{last}/{size}")
            self.send_header("Content-Length", str(last - first + 1))
            self.send_header("Content-Type", TYPES.get(os.path.splitext(file)[1], "application/octet-stream"))
            self.send_header("ETag", f'"{size}"')
            if path.endswith("cat.html"):
                self.send_header("Set-Cookie", "pass=yes; HttpOnly; Path=/")
            self.end_headers()
            if self.command == "HEAD":
                return
            with open(file, "rb") as source:
                source.seek(first)
                left = last - first + 1
                while left:
                    some = source.read(min(65536, left))
                    self.wfile.write(some)
                    left -= len(some)
                    if slow:
                        time.sleep(len(some) / slow)
        except (BrokenPipeError, ConnectionResetError):
            self.close_connection = True
        finally:
            with lock:
                now[0] -= 1

    def github(self, path):
        """The part of GitHub that tells of new versions, and sends them from another place."""
        port = self.server.server_address[1]
        status, body, more = 200, b"", {}
        if path.endswith("/releases"):
            file = os.path.join(root, "new.apk")
            with open(file, "rb") as source:
                digest = hashlib.sha256(source.read()).hexdigest()
            asset = {"name": "Mira-x86_64.apk", "url": f"http://10.0.2.2:{port}/repos/asset", "size": os.path.getsize(file), "digest": f"sha256:{digest}"}
            told = os.path.join(root, "tag.txt")
            tag = open(told).read().strip() if os.path.exists(told) else "v9.9.99999"
            body = json.dumps([{"tag_name": "v1.0.1", "assets": [asset]}, {"tag_name": tag, "body": "Everything is better.", "assets": [asset]}]).encode()
        elif path == "/repos/asset" and self.headers.get("Accept") == "application/octet-stream":
            status, more = 302, {"Location": f"http://10.0.2.2:{port}/new.apk"}
        else:
            status = 404
        self.send_response(status)
        for name, value in more.items():
            self.send_header(name, value)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *_):
        pass


ThreadingHTTPServer(("", port), Handler).serve_forever()
