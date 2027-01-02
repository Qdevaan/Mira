"""How long the app itself works on each picture while something moves, from what Android writes down about them (gfxinfo framestats).

Drawing them is left out: the phone here has no graphics chip, and draws them with the computer's processor. A screen with 120 pictures a
second leaves 8.3 ms for each.

Usage: pace.py <what moved> < framestats
"""
import sys

frames = {}
names, inside = [], False
for line in sys.stdin:
    line = line.strip()
    if line == '---PROFILEDATA---':
        inside = not inside
        names = []
    elif inside and not names:
        names = [name for name in line.split(',') if name]
    elif inside:
        part = line.split(',')
        if len(part) < len(names):
            continue
        one = dict(zip(names, (int(value) for value in part[:len(names)])))
        # Windows that came or changed are no movement
        if one['Flags'] == 0 and one.get('SyncQueued', 0) > one.get('HandleInputStart', 0) > 0:
            frames[one['IntendedVsync']] = one


def at(all, part):
    return all[min(len(all) - 1, int(len(all) * part))] if all else 0


own = sorted((one['SyncQueued'] - one['HandleInputStart']) / 1e6 for one in frames.values())
late = sum(1 for one in own if one > 8.3)
told = sorted((one['SwapBuffers'] - one['IssueDrawCommandsStart']) / 1e6 for one in frames.values())
chip = sorted((one['GpuCompleted'] - one['SwapBuffers']) / 1e6 for one in frames.values() if one.get('GpuCompleted', 0) > one['SwapBuffers'])
print(f'{sys.argv[1]}: {len(own)} pictures, the app needs {at(own, .5):.1f} ms for one in the middle, {at(own, .9):.1f} ms at 90 %, {at(own, .99):.1f} ms at 99 %, '
      f'{100 * late / max(1, len(own)):.1f} % more than 8.3 ms. Then telling the graphics {at(told, .5):.1f} ({at(told, .9):.1f}), and they draw {at(chip, .5):.1f} ({at(chip, .9):.1f})')
