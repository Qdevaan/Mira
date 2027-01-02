"""Compares what the app kept before and after an update. Usage: kept.py <before> <after>"""
import json
import pathlib
import sys

before, after = map(pathlib.Path, sys.argv[1:3])


def read(file):
    text = file.read_text("utf-8").strip()
    return json.loads(text) if text else None


def compare(path, old, new):
    """Everything that was there has to be there, and the same."""
    if isinstance(old, dict):
        if not isinstance(new, dict):
            yield f"LOST {path}: {json.dumps(old, ensure_ascii=False)[:160]} became {json.dumps(new, ensure_ascii=False)[:160]}"
            return
        for key, value in old.items():
            if key not in new:
                yield f"LOST {path}/{key}: {json.dumps(value, ensure_ascii=False)[:160]}"
            else:
                yield from compare(f"{path}/{key}", value, new[key])
    elif isinstance(old, list) and old and isinstance(old[0], dict) and "id" in old[0]:
        by = {one.get("id"): one for one in new or []}
        for one in old:
            if one["id"] not in by:
                yield f"LOST {path}/{one['id']}: {one.get('name')}"
            else:
                yield from compare(f"{path}/{one['id']}", one, by[one["id"]])
    elif old != new:
        yield f"LOST {path}: {json.dumps(old, ensure_ascii=False)[:160]} became {json.dumps(new, ensure_ascii=False)[:160]}"


for file in sorted(before.glob("*.json")):
    old = read(file)
    other = after / file.name
    if not other.exists():
        print(f"LOST {file.name}")
        continue
    new = read(other)
    if file.stem == "tones":
        # The hue of a film is worked out anew, and every film keeps one
        gone = [key for key in old if key not in new]
        print(f"{file.name}: {len(old)} things")
        for one in gone:
            print(f"LOST tones/{one}")
        continue
    size = len(old) if isinstance(old, (dict, list)) else 1
    found = list(compare(file.stem, old, new))
    print(f"{file.name}: {size} things, {len(found)} differ")
    for one in found:
        print(one)
print("new files:", ", ".join(sorted({f.name for f in after.glob('*.json')} - {f.name for f in before.glob('*.json')})) or "none")
