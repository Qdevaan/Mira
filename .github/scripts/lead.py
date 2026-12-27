"""Behaves like a phone with Mira that leads when several watch together. Usage: lead.py <video>

/set?at=30000&paused=0 says where it is. /now tells it, as Mira does.
"""
import http.server, json, os, sys, time, urllib.parse

film = sys.argv[1]
name = '/' + urllib.parse.quote(os.path.basename(film))
lead = {'at': 0.0, 'since': time.time(), 'paused': True}


def now():
    return lead['at'] + (0 if lead['paused'] else (time.time() - lead['since']) * 1000)


class Phone(http.server.BaseHTTPRequestHandler):
    def log_message(self, *_): pass

    def say(self, text):
        self.send_response(200)
        self.send_header('Content-Type', 'application/json')
        self.send_header('Content-Length', str(len(text)))
        self.end_headers()
        self.wfile.write(text)

    def do_GET(self):
        place = urllib.parse.urlsplit(self.path)
        asked = dict(urllib.parse.parse_qsl(place.query))
        path = place.path.removeprefix('/secret')
        if path == '/set':
            at = float(asked['at']) if 'at' in asked else now()
            lead.update(at=at, since=time.time(), paused=asked.get('paused') == '1')
            return self.say(str(int(at)).encode())
        if path == '/now':
            print('asked by', asked.get('me'), flush=True)
            return self.say(json.dumps({'path': name, 'atMs': int(now()), 'paused': lead['paused'], 'speed': 1.0}).encode())
        if path != name: return self.send_error(404)
        size = os.path.getsize(film)
        start, end = 0, size
        if 'Range' in self.headers:
            first, last = self.headers['Range'].removeprefix('bytes=').split('-')
            start, end = int(first), int(last) + 1 if last else size
        self.send_response(206 if 'Range' in self.headers else 200)
        self.send_header('Accept-Ranges', 'bytes')
        self.send_header('Content-Range', f'bytes {start}-{end - 1}/{size}')
        self.send_header('Content-Length', str(end - start))
        self.end_headers()
        with open(film, 'rb') as file:
            file.seek(start)
            try:
                while start < end:
                    part = file.read(min(1 << 16, end - start))
                    self.wfile.write(part)
                    start += len(part)
            except OSError:
                pass


http.server.ThreadingHTTPServer(('', 8900), Phone).serve_forever()
