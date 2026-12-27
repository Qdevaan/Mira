"""A television that isn't there: it answers in the network, does what it is told, and fetches the video from the phone."""
import re
import socket
import subprocess
import sys
import threading
import time
import urllib.request
from html import unescape
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

# How the emulated phone sees this computer
ME, PORT = "10.0.2.2", 8201
got = sys.argv[1]
state, place, since, volume, length = "NO_MEDIA_PRESENT", 0.0, 0.0, 20, 60

ABOUT = """<?xml version="1.0"?><root xmlns="urn:schemas-upnp-org:device-1-0"><device><friendlyName>Living room</friendlyName><UDN>uuid:mira-test</UDN><serviceList>
<service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><controlURL>/play</controlURL></service>
<service><serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><controlURL>/sound</controlURL></service></serviceList></device></root>"""


def clock(s):
    return f"{int(s) // 3600}:{int(s) // 60 % 60:02}:{int(s) % 60:02}"


def now():
    return place + (time.time() - since if state == "PLAYING" else 0)


def fetch(address):
    port = re.search(r":(\d+)/", address).group(1)
    subprocess.run(["adb", "forward", "tcp:9001", f"tcp:{port}"], check=True, stdout=subprocess.DEVNULL)
    with urllib.request.urlopen(re.sub(r"//[^/]*/", "//127.0.0.1:9001/", address)) as video, open(got, "wb") as file:
        print("fetched", video.headers["Content-Type"], video.headers["contentFeatures.dlna.org"], flush=True)
        while part := video.read(1 << 20):
            file.write(part)
    print("all of it", flush=True)


class Handler(BaseHTTPRequestHandler):
    def say(self, text):
        self.send_response(200)
        self.send_header("Content-Length", str(len(text.encode())))
        self.end_headers()
        self.wfile.write(text.encode())

    def do_GET(self):
        self.say(ABOUT)

    def do_POST(self):
        global state, place, since, volume
        what = self.headers["SOAPACTION"].split("#")[1].strip('"')
        body = self.rfile.read(int(self.headers["Content-Length"])).decode()
        value = lambda name: unescape(re.search(f"<{name}>(.*?)</{name}>", body, re.S).group(1))
        if not what.startswith("Get"):
            print(what, end=" ", flush=True)
        inside = ""
        if what == "SetAVTransportURI":
            print(value("CurrentURI"), flush=True)
            threading.Thread(target=fetch, args=(value("CurrentURI"),), daemon=True).start()
            state, place = "STOPPED", 0.0
        elif what == "Play":
            state, since = "PLAYING", time.time()
        elif what == "Pause":
            place, state = now(), "PAUSED_PLAYBACK"
        elif what == "Stop":
            state = "STOPPED"
        elif what == "Seek":
            hours, minutes, seconds = value("Target").split(":")
            place, since = int(hours) * 3600 + int(minutes) * 60 + int(seconds), time.time()
            print("to", place, flush=True)
        elif what == "SetVolume":
            volume = int(value("DesiredVolume"))
        elif what == "GetVolume":
            inside = f"<CurrentVolume>{volume}</CurrentVolume>"
        elif what == "GetTransportInfo":
            inside = f"<CurrentTransportState>{state}</CurrentTransportState>"
        elif what == "GetPositionInfo":
            inside = f"<TrackDuration>{clock(length)}</TrackDuration><RelTime>{clock(now())}</RelTime>"
        self.say(f'<?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:{what}Response xmlns:u="x">{inside}</u:{what}Response></s:Body></s:Envelope>')

    def log_message(self, *_):
        pass


def answer():
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as door:
        door.bind(("", 1900))
        while True:
            question, whom = door.recvfrom(4096)
            if b"MediaRenderer" in question:
                door.sendto(f"HTTP/1.1 200 OK\r\nLOCATION: http://{ME}:{PORT}/about.xml\r\nST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n".encode(), whom)


threading.Thread(target=answer, daemon=True).start()
ThreadingHTTPServer(("", PORT), Handler).serve_forever()
