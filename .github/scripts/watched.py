"""What somebody has watched of the films in gallery.txt, as the app keeps it. Usage: watched.py <folder with the films> <gallery.txt>"""
import json
import os
import sys
import time

folder, gallery = sys.argv[1:3]
# How far somebody is, and how many hours ago that was
WATCHED = {
    "Stargazer": (0.38, 0.2), "Polar.Night": (0.423, 1), "Blue.Hour": (0.71, 20), "World.S01E04": (0.74, 26), "Across.the.Lake": (0.52, 44),
    "World.S01E03": (1, 50), "World.S01E02": (1, 70), "World.S01E01": (1, 90), "Base.Camp.S01E01": (1, 100), "Skyline": (1, 120),
}
long = {}
for line in open(gallery, encoding="utf-8"):
    if "|" in line and not line.startswith("#"):
        file, _, seconds = line.split("|")[:3]
        long[os.path.basename(file)] = int(seconds) * 1000
now, seen = int(time.time() * 1000), {}
for place, _, files in os.walk(folder):
    for file in files:
        for name, (part, ago) in WATCHED.items():
            if name in file:
                size = os.path.getsize(os.path.join(place, file))
                seen[f"{file}|{size}"] = {"positionMs": 0 if part == 1 else int(long[file] * part), "durationMs": long[file], "at": now - int(ago * 3600000), "done": part == 1}
print(json.dumps(seen))
