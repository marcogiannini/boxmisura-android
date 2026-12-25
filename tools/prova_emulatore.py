"""Prova dell'app su un emulatore o un telefono collegato con adb.

Apre l'esempio, percorre i passi e controlla la superficie netta. Le schermate finiscono in schermate/.
Si ferma con un errore se manca un testo o se l'app si chiude.
Con MINIATURE=1 usa l'italiano e il formato 9:16 del Play Store, e scrive le schermate anche nel registro.
"""
import base64
import glob
import io
import os
import re
import subprocess
import sys
import time

PKG = "com.marcosbox.boxmisura"
APK = "app/build/outputs/apk/github/release/app-github-release.apk"


def adb(*a, binary=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=120)
    return r.stdout if binary else r.stdout.decode(errors="replace")


def shot(name):
    os.makedirs("schermate", exist_ok=True)
    with open(f"schermate/{name}.png", "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", binary=True))


def crashed():
    log = adb("logcat", "-d", "-b", "crash")
    if PKG in log:
        shot("errore")
        sys.exit(log)


def find(*texts, wait=40):
    """Centro del primo elemento il cui testo o descrizione contiene una delle varianti (italiano o inglese)."""
    end = time.time() + wait
    while time.time() < end:
        crashed()
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        xml = adb("shell", "cat", "/sdcard/ui.xml")
        for n in re.findall(r"<node [^>]*>", xml):
            label = " ".join(re.findall(r'(?:text|content-desc)="([^"]*)"', n))
            if any(t in label for t in texts):
                x0, y0, x1, y1 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups())
                return (x0 + x1) // 2, (y0 + y1) // 2
        time.sleep(1)
    shot("errore")
    sys.exit(f"Non trovo: {texts}")


def tap(*texts):
    x, y = find(*texts)
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(2)


out = adb("install", "-r", APK)
assert "Success" in out, out
adb("logcat", "-c")
STORE = os.environ.get("MINIATURE") == "1"
if STORE:
    adb("shell", "wm", "size", "1080x1920")
    adb("shell", "wm", "density", "420")
    adb("shell", "cmd", "locale", "set-app-locales", PKG, "--locales", "it-IT")
    adb("shell", "settings", "put", "global", "sysui_demo_allowed", "1")
    for c in ("enter", "clock -e hhmm 1000", "battery -e level 100 -e plugged false", "network -e wifi show -e level 4", "notifications -e visible false"):
        adb("shell", "am broadcast -a com.android.systemui.demo -e command " + c)
    time.sleep(3)


def miniatures():
    if not STORE:
        return
    from PIL import Image

    for f in sorted(glob.glob("schermate/*.png")):
        b = io.BytesIO()
        Image.open(f).convert("RGB").save(b, "JPEG", quality=88)
        t = base64.b64encode(b.getvalue()).decode()
        for i in range(0, len(t), 8000):
            print("MINI", os.path.basename(f)[:-4], t[i:i + 8000])


import atexit

atexit.register(miniatures)
adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
find("Prova con un esempio", "Try an example")
shot("1-inizio")
tap("Prova con un esempio", "Try an example")
find("3 Elementi", "3 Elements")
time.sleep(3)
shot("2-elementi")
tap("1 Piano", "1 Plane")
shot("3-piano")
tap("2 Misure", "2 Lengths")
shot("4-misure")
tap("3 Elementi", "3 Elements")
tap("Foto raddrizzata", "Straightened photo")
time.sleep(6)
shot("5-raddrizzata")
# Tocca il centro della foto: sceglie un elemento.
x, y = find("Foto della facciata", "Facade photo")
adb("shell", "input", "tap", str(x), str(y))
time.sleep(1)
shot("6-elemento")
# Trascina: l'app non deve chiudersi, e «Annulla» deve riportare tutto com'era.
adb("shell", "input", "swipe", str(x), str(y), str(x + 60), str(y + 30), "600")
time.sleep(1)
crashed()
tap("Annulla", "Undo")
tap("4 Risultati", "4 Results")
find("83,7", "83.7")
shot("8-risultati")
adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
adb("shell", "settings", "put", "system", "user_rotation", "1")
time.sleep(3)
shot("7-orizzontale")
adb("shell", "settings", "put", "system", "user_rotation", "0")
time.sleep(3)
crashed()
# Una foto nuova: dai quattro angoli in poi, come la userebbe chi apre l'app per la prima volta.
adb("shell", "am", "force-stop", PKG)
adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
find("I tuoi progetti", "Your projects")
shot("9-progetti")
tap("Facciata di esempio")
tap("1 Piano", "1 Plane")
tap("Ricomincia", "Start over")
x, y = find("Foto della facciata", "Facade photo")
for dx, dy in ((-150, -100), (150, -100), (150, 100), (-150, 100)):
    adb("shell", "input", "tap", str(x + dx), str(y + dy))
    time.sleep(1)
find("Continua", "Continue")
shot("10-quattro-angoli")
crashed()
print("Prova superata")
