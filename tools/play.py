"""Plays the game by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The moves made are read back from the app's own save, so a touch that only looks right does not pass.
Where the beads lie and which are tied to which is read from what the game tells a screen reader; which cords cross, and where to drag a bead so that fewer do, is worked out here.
"""
import math, re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.maedeup.debug"; D = 2.625
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def steps(): m = re.search(r'name="log">([^<]*)<', save()); return [s for s in (m[1] if m else "").split(",") if s]
def number(): m = re.search(r'name="knot" value="(\d+)"', save()); return int(m[1]) if m else 1
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the game: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def drag(a, b, ms=260): sh(f"input swipe {int(a[0])} {int(a[1])} {int(b[0])} {int(b[1])} {ms}"); time.sleep(.5)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.7)
def check(ok, what, seconds=6):
    """ok may be a function: it is then asked again for a few seconds. The game writes its save a moment after the screen shows the change,
    and on a slow emulator that moment can outlast the pause after a tap."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok: shot("failed"); raise SystemExit(what)
def wait(f, seconds=4):
    """What f gives, asked again for a few seconds while it gives nothing: the save and the screen reader's tree both lag a little behind a touch."""
    end = time.time() + seconds; v = f()
    while not v and time.time() < end: time.sleep(.5); v = f()
    return v
def press(p, done, what, seconds=8):
    """Taps p and waits for done. The emulator now and then loses a tap while the game is still warming up: it is then tapped once more, and that is said."""
    tap(p)
    if not wait(done, seconds): print("a second tap for:", what, flush=True); tap(p)
    check(done, what, seconds)
BULB = "구슬 하나 풀어 주기"; W = 1080; bar, gap = 60 * D, 20 * D; top, low = 128, 63
def measure(xml):
    """Where things are is taken from the game's own screen: the bars of the emulator are not always there, and then everything lies a little lower."""
    global top, low, H, bulb, again
    b = re.search(rf'content-desc="{BULB}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml); t = re.search(r'text="\d+번째 [^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if b and t and abs((int(b[1]) + int(b[3])) / 2 - (W - 40 * D)) < 4:
        low = round(2400 - 30 * D - (int(b[2]) + int(b[4])) / 2); top = round((int(t[2]) + int(t[4])) / 2 - 30 * D)
    H = 2400 - top - low; bulb = (W - 16 * D - 24 * D, 2400 - low - 30 * D); again = (bulb[0] - 48 * D, bulb[1])
    print("bars", top, low, flush=True)
def start(n=None):
    sh(f"am force-stop {PKG}")
    if n:
        xml = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="knot" value="{n}" /></map>'
        subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.maedeup.ui.MainActivity"); began = time.time()
    while "번째 매듭" not in screen():
        if time.time() - began > 40: check(False, "the game came up")
    time.sleep(1); measure(screen())

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the game
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
def settle(limit=90):
    """For a minute or so after the emulator says it is up it is still busy starting its own apps, and a touch or a save can then come seconds late.
    The game is started once the processors are mostly idle; after `limit` seconds it is started anyway. How idle they were is said either way."""
    def idle():
        try: a = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]; time.sleep(2); b = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]
        except (ValueError, subprocess.CalledProcessError): return None
        d = [y - x for x, y in zip(a, b)]; return d[3] / max(1, sum(d))
    began = time.time(); share = idle()
    while share is not None and share < .6 and time.time() - began < limit: time.sleep(3); share = idle()
    print("how busy the emulator is could not be read" if share is None else f"the emulator was {share:.0%} idle after {time.time() - began:.0f} s", flush=True)
def find(words, xml=None):
    """The middle of the thing on the screen that says exactly these words, or None."""
    m = re.search(rf'(?:text|content-desc)="{re.escape(words)}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen())
    return ((int(m[1]) + int(m[3])) / 2, (int(m[2]) + int(m[4])) / 2) if m else None
_start = start
def start(n=None):
    """Starts the game and finds its two buttons where the screen says they are."""
    global bulb, again
    _start(n); xml = screen(); bulb = find(BULB, xml) or bulb; again = find("하나 되돌리기", xml) or again
EDGE, NEAR = 70, 90  # no bead lies nearer to the rim of the board than EDGE of its thousandths, and two beads nearer than NEAR crowd each other
def knot(xml=None):
    """The knot as the screen tells it: where the board is, how many tangles the game counts, and for every bead its middle on the screen,
    the beads it is tied to, how many of its cords the game calls tangled and whether it crowds another. None once the knot is undone, or while the screen is not all there."""
    xml = xml or screen()
    m = re.search(r'content-desc="\d+번째 매듭, 구슬 (\d+)개, 줄 (\d+)개, 엉킨 곳 (\d+)군데"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m: return None
    at, tied, snag, crowd = {}, {}, {}, {}
    for k in re.finditer(r'content-desc="(\d+)번 구슬, ([\d·]+)번 구슬과 이어짐, 엉킨 줄 (\d+)개(, 다른 구슬과 너무 가까움)?"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
        b = int(k[1]) - 1; at[b] = ((int(k[5]) + int(k[7])) / 2, (int(k[6]) + int(k[8])) / 2); tied[b] = [int(t) - 1 for t in k[2].split("·")]; snag[b] = int(k[3]); crowd[b] = bool(k[4])
    n = int(m[1]); links = sorted({(min(b, t), max(b, t)) for b in tied for t in tied[b]})
    if sorted(at) != list(range(n)) or len(links) != int(m[2]) or any(b not in tied[t] for b in tied for t in tied[b]): return None
    board = tuple(int(m[i]) for i in (4, 5, 6, 7)); scale = (board[2] - board[0]) / 1000
    return {"board": board, "scale": scale, "tangles": int(m[3]), "at": [at[b] for b in range(n)], "links": links, "snag": [snag[b] for b in range(n)], "crowd": [crowd[b] for b in range(n)],
            "lay": [((at[b][0] - board[0]) / scale, (at[b][1] - board[1]) / scale) for b in range(n)]}
def pix(k, place): return (k["board"][0] + place[0] * k["scale"], k["board"][1] + place[1] * k["scale"])

def side(a, b, c): return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])
def cross(lay, one, other):
    """Whether two cords with no bead in common cross. Lays made here keep clear of cords that only touch or lie on each other, so those are not looked for."""
    if set(one) & set(other): return False
    p, q, r, s = lay[one[0]], lay[one[1]], lay[other[0]], lay[other[1]]
    return side(p, q, r) * side(p, q, s) < 0 and side(r, s, p) * side(r, s, q) < 0
def tangled(lay, links): return sum(cross(lay, links[i], links[j]) for i in range(len(links)) for j in range(i + 1, len(links)))
def off(p, a, b):
    """How far the place p is from the cord between a and b."""
    dx, dy = b[0] - a[0], b[1] - a[1]; t = max(0, min(1, ((p[0] - a[0]) * dx + (p[1] - a[1]) * dy) / max(1e-9, dx * dx + dy * dy)))
    return math.hypot(a[0] + t * dx - p[0], a[1] + t * dy - p[1])
def plain(lay, links, room=6):
    """Whether no bead lies on or right beside a cord it is not tied to. Only then can the cords be counted from places read off the screen, which are a pixel off."""
    return all(off(lay[o], lay[a], lay[b]) >= room for a, b in links for o in range(len(lay)) if o not in (a, b))
def clear(b, c, lay, links):
    """Whether bead b may be put on the place c: well away from every other bead and from every cord it is not tied to, with no other bead close to one of its own cords."""
    if any(o != b and math.dist(c, q) < 130 for o, q in enumerate(lay)): return False
    for i, j in links:
        if b in (i, j):
            t = j if i == b else i
            if any(o not in (b, t) and off(lay[o], c, lay[t]) < 50 for o in range(len(lay))): return False
        elif off(c, lay[i], lay[j]) < 50: return False
    return True
def better(lay, links):
    """The one bead and the place for it that leave the fewest cords crossing, of all places on a grid over the board: (bead, place, crossings left). None when no bead can be put anywhere to leave fewer than now."""
    now = tangled(lay, links); found = None
    for b in range(len(lay)):
        for x in range(100, 901, 50):
            for y in range(100, 1101, 50):
                if not clear(b, (x, y), lay, links): continue
                n = tangled(lay[:b] + [(x, y)] + lay[b + 1:], links)
                if n < now and (found is None or n < found[2]): found = (b, (x, y), n)
    return found
def read(what, beads=None, cords=None):
    """Reads the knot and checks what the game says of it against what is worked out here from where its beads lie."""
    k = wait(knot, 10); check(k is not None, f"{what}: the game tells a screen reader where the beads lie and which are tied")
    if beads: check((len(k["at"]), len(k["links"])) == (beads, cords), f"{what} has {beads} beads and {cords} cords")
    check(abs((k["board"][3] - k["board"][1]) / 1200 - k["scale"]) < .01 and all(EDGE - 3 <= x <= 1000 - EDGE + 3 and EDGE - 3 <= y <= 1200 - EDGE + 3 for x, y in k["lay"]), f"{what}: the board is five wide to six tall, and every bead lies inside its rim")
    if plain(k["lay"], k["links"]):
        own = tangled(k["lay"], k["links"]); mine = [sum(1 for l in k["links"] if b in l and any(cross(k["lay"], l, m) for m in k["links"])) for b in range(len(k["at"]))]
        check(own == k["tangles"] and mine == k["snag"], f"{what}: {own} pairs of cords cross as counted here, which is what the game says, bead by bead too")
    else: print(f"{what}: a bead lies right beside a cord, so the cords are not counted from the screen here", flush=True)
    check(k["crowd"] == [any(o != b and math.dist(p, q) < NEAR - 3 for o, q in enumerate(k["lay"])) or (c and any(o != b and math.dist(p, q) < NEAR + 3 for o, q in enumerate(k["lay"]))) for b, (p, c) in enumerate(zip(k["lay"], k["crowd"]))], f"{what}: the beads the game calls crowded are those within {NEAR} of another")
    return k
def entry(i=-1): b, x, y = steps()[i].split(":"); return int(b), int(x), int(y)
def move(k, b, place, what, room=6):
    """Drags bead b to a place of the board and checks that the move was written down there."""
    n = len(steps()); drag(k["at"][b], pix(k, place), 420)
    check(lambda: len(steps()) == n + 1, f"{what}: the drag of bead {b + 1} was written down", 10)
    e = entry(); check(e[0] == b and abs(e[1] - place[0]) <= room and abs(e[2] - place[1]) <= room, f"{what}: bead {b + 1} lies at {e[1]}:{e[2]}, where it was dragged to ({place[0]}:{place[1]})")
def done(): return "다음 매듭으로" in screen()
def undo_by_hand(what, most=40):
    """Undoes the knot on the screen bead by bead: each time the one drag that leaves the fewest cords crossing, as worked out here. Where no drag helps, the bulb is pressed once. Gives (drags, presses)."""
    drags = presses = 0
    while drags + presses < most:
        k = knot()
        if k is None: break
        step = better(k["lay"], k["links"]) if plain(k["lay"], k["links"]) else None
        if step:
            move(k, step[0], step[1], what); drags += 1; k = wait(knot, 4)
            if k and plain(k["lay"], k["links"]): check(tangled(k["lay"], k["links"]) == step[2] == k["tangles"], f"{what}: {step[2]} crossings are left, as worked out before the drag, and the game says so")
        else:
            n = len(steps()); press(bulb, lambda: len(steps()) > n or done(), f"{what}: no drag found here leaves fewer crossings, so the bulb put a bead back", 10); presses += 1
    check(done, f"{what}: the knot was undone with {drags} drags worked out here and {presses} presses of the bulb", 12)
    return drags, presses

settle(); start()
shot("1-start")
k = read("knot 1", 4, 4); lay0 = k["lay"]
check(k["tangles"] == 1, "the first knot is tangled in one place only")
ring = [(500 + 370 * math.cos(2 * math.pi * j / 4 + .3), 600 + 450 * math.sin(2 * math.pi * j / 4 + .3)) for j in range(4)]
check(sorted(min(range(4), key=lambda j: math.dist(p, ring[j])) for p in lay0) == [0, 1, 2, 3] and all(min(math.dist(p, r) for r in ring) < 5 for p in lay0), "its beads lie round a ring, one on each of its four places")
# A tap on a bead moves nothing, and neither does a stroke that starts on the bare mat.
tap(k["at"][0]); drag(pix(k, (500, 600)), pix(k, (300, 900))); time.sleep(.8); check(steps() == [], "a tap on a bead and a stroke over the bare mat moved nothing")
# A bead goes where it is dragged, and no further than the rim.
free = next(p for p in ((x, y) for y in range(200, 1001, 100) for x in range(200, 801, 100)) if clear(0, p, lay0, k["links"]))
move(k, 0, free, "a drag"); shot("2-dragged")
k = read("knot 1 after a drag"); check(math.dist(k["lay"][0], free) < 6 and all(math.dist(k["lay"][b], lay0[b]) < 3 for b in range(1, 4)), "the bead is told at its new place, the other three where they were")
drag(k["at"][0], (k["board"][0] - 30, pix(k, (0, 300))[1]), 420); check(lambda: len(steps()) == 2, "a drag out over the left rim was written down", 10)
e = entry(); check(e[0] == 0 and e[1] == EDGE and abs(e[2] - 300) <= 6, f"the bead stopped at the rim: {e[1]}:{e[2]}")
press(again, lambda: len(steps()) == 1, "the button took the last move back"); k = read("knot 1 after undo"); check(math.dist(k["lay"][0], free) < 6, "and the bead is back where the first drag left it")
# Two beads right beside each other crowd, and the game says so of both.
other = k["links"][0][1] if k["links"][0][0] == 0 else k["links"][0][0]; beside = (min(max(k["lay"][other][0] + 60, EDGE), 1000 - EDGE), k["lay"][other][1])
if beside[0] - k["lay"][other][0] < 40: beside = (k["lay"][other][0] - 60, k["lay"][other][1])
move(k, 0, beside, "a drag right beside another bead"); k = read("knot 1 with two beads together")
check(k["crowd"][0] and k["crowd"][other] and sum(k["crowd"]) == 2, f"beads 1 and {other + 1} are told as too close to each other, the other two not"); shot("crowded")
press(again, lambda: len(steps()) == 1, "taken back"); press(again, lambda: steps() == [], "and the first drag too")
k = read("knot 1 again"); check(all(math.dist(k["lay"][b], lay0[b]) < 3 for b in range(4)), "every bead is back on the ring")
move(k, 0, free, "the first drag again"); kept = steps()
start(); check(lambda: steps() == kept, "the move is still there after a restart", 10); k = read("knot 1 after a restart"); check(math.dist(k["lay"][0], free) < 6, "and the bead lies where it was left")
press(again, lambda: steps() == [], "taken back once more")
drags, presses = undo_by_hand("knot 1")
xml = screen(); check("모두 풀렸어요" in xml and len(steps()) == drags + presses, f"the game says the cords are all free, after the {drags + presses} moves written down")
time.sleep(2.5); shot("3-done")
tap(find("다음 매듭으로")); time.sleep(1.5); check(lambda: number() == 2 and steps() == [], "the next knot came")

def helped(times, what):
    """Presses the bulb so many times, each press waiting to be written down. Stops when the knot is undone."""
    for i in range(times):
        if done(): return i
        n = len(steps()); press(bulb, lambda: len(steps()) > n or done(), f"{what}: the bulb put bead {i + 1} back", 10)
    return times
for number_, beads, cords in ((3, 5, 7), (9, 7, 10), (21, 11, 19)):
    start(number_); k = read(f"knot {number_}", beads, cords); check(k["tangles"] >= 2, f"knot {number_} is tangled in {k['tangles']} places"); shot(f"knot-{number_:02d}")
    drags, presses = undo_by_hand(f"knot {number_}"); time.sleep(2.5); shot(f"knot-{number_:02d}-done")
for number_, beads, cords in ((14, 9, 13), (40, 14, 25)):
    start(number_); k = read(f"knot {number_}", beads, cords); before = k["tangles"]
    made = helped(2, f"knot {number_}"); time.sleep(1)
    check(made == 2 and len(steps()) == 2 and len({entry(0)[0], entry(1)[0]}) == 2, f"knot {number_}: the bulb put two different beads back, and both moves were written down")
    k = read(f"knot {number_} after two presses of the bulb"); check(k["tangles"] < before, f"which left {k['tangles']} tangles of {before}")
    shot(f"knot-{number_:02d}")
# The bulb alone undoes a knot, in no more presses than it has beads.
start(2); k = read("knot 2", 4, 4); made = helped(9, "knot 2")
check(lambda: done() and "모두 풀렸어요" in screen(), f"the bulb alone undid knot 2 in {made} presses", 12); check(1 <= made <= 4 and len(steps()) == made, "as many moves were written down, no more than it has beads")
start(14); tap(find("풀어낸 매듭 보기")); time.sleep(6); shot("4-album")
for size in ("2400x1080", "1080x420", "420x1080"):  # a phone on its side, and a sliver of a split screen both ways
    sh(f"wm size {size}"); time.sleep(3); start(27); shot(f"size-{size}")
    if size == "2400x1080":
        # On its side the board is smaller and stands to the left: a bead still goes where it is dragged.
        k = read("knot 27 on a phone on its side", 13, 23); spot = next(p for p in ((x, y) for y in range(150, 1051, 50) for x in range(150, 851, 50)) if all(math.dist(p, q) > 140 for q in k["lay"]))
        move(k, 0, spot, "on its side", 9); shot("size-2400x1080-dragged")
    sw, shh = map(int, size.split("x"))
    for x, y in ((.3, .6), (.7, .8), (.5, .5), (.2, .5)): tap((x * sw, y * shh))
sh("wm size reset"); time.sleep(3); start(23)
print(sh(f"monkey -p {PKG} -s 7 --throttle 15 --pct-touch 40 --pct-motion 50 --pct-rotation 5 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions 3000 2>&1 | tail -3"))
sh("cmd statusbar collapse"); sh("input keyevent 4")  # the monkey sometimes leaves the shade of the system, or a dialog opened from it, over the game
# Other apps on the emulator crash too, so keep every trace but judge only by this game's.
crashes = adb("logcat", "-b", "crash", "-d"); (OUT / "crashes.txt").write_text(crashes, "utf-8")
check(f"Process: {PKG}" not in crashes and f">>> {PKG} <<<" not in crashes, "the game never crashed"); print(adb("logcat", "-d", "-s", "Maedeup:W")[-300:])
sh("input keyevent 3"); time.sleep(1)  # home first: what the monkey left open is not in the way of the next start
adb("install", "-r", RELEASE); sh("am start -n com.jeiel85.maedeup/.ui.MainActivity")
check(lambda: "com.jeiel85.maedeup/" in sh("dumpsys activity activities | grep topResumed || true"), "the shrunk release build runs", 30); time.sleep(6); shot("5-release")
