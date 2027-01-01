"""Prova dell'app su un emulatore o un telefono collegato con adb.

Apre l'esempio, percorre i passi e controlla la superficie netta. Le schermate finiscono in schermate/.
Si ferma con un errore se manca un testo o se l'app si chiude.
Con MINIATURE=1 usa l'italiano e il formato 9:16 del Play Store, e scrive le schermate anche nel registro.
"""
import base64
import glob
import html
import io
import json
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


def find(*texts, wait=40, must=True):
    """Centro del primo elemento il cui testo o descrizione contiene una delle varianti (italiano o inglese)."""
    end = time.time() + wait
    while True:
        crashed()
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        xml = adb("shell", "cat", "/sdcard/ui.xml")
        for n in re.findall(r"<node [^>]*>", xml):
            labels = [html.unescape(v) for v in re.findall(r'(?:text|content-desc)="([^"]*)"', n)]
            # «=» davanti chiede il testo esatto.
            if any(t[1:] in labels if t[0] == "=" else any(t in v for v in labels) for t in texts):
                x0, y0, x1, y1 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups())
                return (x0 + x1) // 2, (y0 + y1) // 2
        if time.time() >= end:
            break
        time.sleep(1)
    if not must:
        return None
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
    if os.path.exists("schermate/prova.pdf"):
        t = base64.b64encode(open("schermate/prova.pdf", "rb").read()).decode()
        for i in range(0, len(t), 8000):
            print("PDF", t[i:i + 8000])


import atexit

atexit.register(miniatures)
adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
find("Prova con un esempio", "Try an example")
time.sleep(1)
shot("1-inizio")
tap("=Menu")
shot("2-menu")
tap("Autore e informazioni", "Author and information")
find("info@marcosbox.com")
find("www.marcosbox.com")
shot("3-autore")
adb("shell", "input", "keyevent", "4")
time.sleep(1)
tap("Prova con un esempio", "Try an example")
find("=Elementi", "=Elements")
time.sleep(3)
shot("4-elementi")
tap("=Piano", "=Plane")
shot("5-piano")
tap("=Misure", "=Lengths")
shot("6-misure")
tap("=Elementi", "=Elements")
tap("Foto raddrizzata", "Straightened photo")
time.sleep(6)
shot("7-raddrizzata")
# Tocca il centro della foto: sceglie un elemento.
x, y = find("Foto della facciata", "Facade photo")
adb("shell", "input", "tap", str(x), str(y))
time.sleep(1)
shot("8-elemento")
# Trascina: l'app non deve chiudersi, e «Annulla» deve riportare tutto com'era.
adb("shell", "input", "swipe", str(x), str(y), str(x + 60), str(y + 30), "600")
time.sleep(1)
crashed()
tap("=Annulla", "=Undo")
tap("=Risultati", "=Results")
find("83,7", "83.7")
shot("9-risultati")
tap("Condividi o salva", "Share or save")
find("DXF")
shot("10-condividi")
adb("shell", "input", "keyevent", "4")
adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
adb("shell", "settings", "put", "system", "user_rotation", "1")
time.sleep(3)
shot("11-orizzontale")
adb("shell", "settings", "put", "system", "user_rotation", "0")
time.sleep(3)
crashed()
# Riconoscimento: toglie le finestre e controlla che l'app le ritrovi.
tap("=Elementi", "=Elements")
w, h = map(int, re.findall(r"(\d+)x(\d+)", adb("shell", "wm", "size"))[-1])


def scroll_to(*texts):
    """Scorre il pannello finché il testo compare: prima in alto, poi un po' alla volta verso il basso."""
    x = str(w // 2)
    for _ in range(4):
        adb("shell", "input", "swipe", x, str(int(h * .68)), x, str(int(h * .82)), "200")
    for _ in range(14):
        time.sleep(1)
        if find(*texts, wait=0, must=False):
            return
        adb("shell", "input", "swipe", x, str(int(h * .80)), x, str(int(h * .70)), "500")
    find(*texts, wait=1)


for n in range(1, 8):
    scroll_to(f"=Finestra {n}")
    tap(f"=Finestra {n}")
    scroll_to("=Elimina", "=Delete")
    tap("=Elimina", "=Delete")
scroll_to("Trova altri elementi", "Find more elements")
tap("Trova altri elementi", "Find more elements")
start = time.time()
find("Aggiungi 7", "Add 7", wait=90)
print("Riconoscimento: al massimo", round(time.time() - start + 2), "secondi")
shot("16-proposte")
tap("Aggiungi 7", "Add 7")
find("=Vedi i risultati", "=See the results")
shot("17-aggiunti")
crashed()
# Copie in fila: l'anteprima compare e si può annullare.
scroll_to("=Finestra 7", "=Window 7")
tap("=Finestra 7", "=Window 7")
scroll_to("=In fila", "=In rows")
tap("=In fila", "=In rows")
find("Copie di fianco", "Copies alongside")
shot("18-ripeti")
adb("shell", "input", "keyevent", "4")
# Computo: una voce con il suo prezzo.
tap("=Vedi i risultati", "=See the results")
scroll_to("Aggiungi una voce", "Add an item")
tap("Aggiungi una voce", "Add an item")
tap("=Ponteggio", "=Scaffolding")
adb("shell", "input", "text", "10")
tap("=OK")
find("1.080,00", "1,080.00")
shot("19-computo")
crashed()
# Due prospetti e PDF: il secondo si aggiunge al file del progetto, perché la galleria dell'emulatore è vuota.
adb("shell", "am", "force-stop", PKG)
adb("root")
time.sleep(5)
adb("wait-for-device")
DIR = f"/data/data/{PKG}"
project = adb("shell", "ls", f"{DIR}/files/progetti").split()[0]
here = f"{DIR}/files/progetti/{project}"
j = json.loads(adb("shell", "cat", f"{here}/project.json"))
extra = {k: v for k, v in j.items() if k not in ("more", "costs", "sheet", "client", "address")}
second = j["photo"].replace("photo", "photo-2")
j.update(format=2, client="Condominio Girasole", address="via Roma 1, Foggia", reveal=0.25, more=[dict(extra, name="Cortile", photo=second, format=2)])
with open("/tmp/project.json", "w") as f:
    json.dump(j, f)
adb("push", "/tmp/project.json", "/data/local/tmp/project.json")
adb("shell", f"cp {here}/{j['photo']} {here}/{second}; cat /data/local/tmp/project.json > {here}/project.json; chown $(stat -c %u:%g {here}) {here}/{second}; restorecon -R {here}")
adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
find("2 prospetti", "2 elevations")
shot("20-due-prospetti")
tap("Facciata di esempio")
tap("scegli o aggiungi un prospetto", "choose or add an elevation")
find("=Cortile")
shot("21-prospetti")
tap("=Cortile")
find("Cortile (2/2)")
time.sleep(3)
tap("=Risultati", "=Results")
scroll_to("Superficie netta totale", "Total net area")
shot("22-edificio")
tap("Condividi o salva", "Share or save")
tap("=PDF")
tap("=Condividi", "=Share")
pdf = f"{DIR}/cache/condivisi/Facciata di esempio.pdf"
for _ in range(40):
    time.sleep(1)
    size = adb("shell", f"stat -c %s '{pdf}' 2>/dev/null").strip()
    if size and size == adb("shell", f"sleep 1; stat -c %s '{pdf}' 2>/dev/null").strip() and int(size) > 20000:
        break
else:
    shot("errore")
    sys.exit("Il PDF non è stato creato")
with open("schermate/prova.pdf", "wb") as f:
    f.write(adb("exec-out", f"cat '{pdf}'", binary=True))
crashed()
adb("shell", "input", "keyevent", "4")
# Una foto nuova: dai quattro angoli in poi, come la userebbe chi apre l'app per la prima volta.
adb("shell", "am", "force-stop", PKG)
adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
find("Facciata di esempio")
shot("12-progetti")
tap("=Menu")
tap("=Tema", "=Theme")
tap("=Chiaro", "=Light")
time.sleep(2)
shot("13-chiaro")
tap("Facciata di esempio")
tap("=Risultati", "=Results")
shot("14-chiaro-risultati")
tap("=Piano", "=Plane")
tap("Ricomincia", "Start over")
x, y = find("Foto della facciata", "Facade photo")
for dx, dy in ((-150, -100), (150, -100), (150, 100), (-150, 100)):
    adb("shell", "input", "tap", str(x + dx), str(y + dy))
    time.sleep(1)
find("Continua", "Continue")
shot("15-quattro-angoli")
crashed()
print("Prova superata")
