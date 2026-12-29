#!/usr/bin/env python3
"""Tries the app on an Android emulator, with a pretend box, and mobile data on.

    ./gradlew assembleDebug -PwifiName=AndroidWifi
    python3 tests/emulator.py app/build/outputs/apk/debug/app-debug.apk pictures/

The emulator has Wi-Fi and mobile data. This makes its Wi-Fi like a box's: no internet, and its own answer for
faya.spot. It then keeps mobile data away from the pretend box, so a page can only open if it went over the Wi-Fi.
The emulator's Wi-Fi can't be called "Faya Spot", so the build has its name instead, for the Connect button.
Needs one running emulator with a "google_apis" image (it needs `adb root`), Linux, and sudo for port 80.
"""

import hashlib
import http.server
import json
import re
import socket
import struct
import subprocess
import sys
import threading
import time
import xml.etree.ElementTree as ET
from pathlib import Path

HOST = "10.0.2.2"  # the computer, as the emulator sees it
DNS_PORT = 5399  # any that's free: 5353 is taken on GitHub's computers
APP = "spot.faya.app.test"
MADE = b"Made in the page. " * 40000
KEPT = b"Kept on the box. " * 60000

HOME = """<!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><title>Pretend box</title>
<meta name="viewport" content="width=device-width, initial-scale=1"><style>
body{font:20px sans-serif;margin:24px}button,a{display:block;font:inherit;padding:14px;margin:14px 0}</style></head><body>
<h1>Pretend box home</h1>
<a href="/kept">Get the kept file</a>
<button onclick="make()">Make a file</button>
<a href="/other/">Another page</a>
<a href="intent://named.example/#http://faya.spot/fdroid/repo?fingerprint=AB#Intent;scheme=https;package=com.android.chrome;end">Named app</a>
<a href="intent://missing.example/#Intent;scheme=https;package=org.example.missing;end">Missing app</a>
<script>
// Like Kolibri, which keeps talking to the box while a page is open.
setInterval(function () { fetch("/ping").catch(function () {}); }, 1000);
function make() {
  var a = document.createElement("a");
  a.href = URL.createObjectURL(new Blob([new Array(40001).join("Made in the page. ")]));
  a.download = "made file.txt"; a.click(); URL.revokeObjectURL(a.href);
}
</script></body></html>"""


class Box(http.server.BaseHTTPRequestHandler):
    seen = []
    here = True  # when not, another Wi-Fi that happens to answer for faya.spot, like one with internet

    def do_GET(self):
        path = self.path.split("?")[0]
        Box.seen.append((path, self.headers.get("User-Agent", "")))
        if not Box.here:
            self.send_error(404)
        elif path == "/ping":
            self.answer(b"", "text/plain")
        elif path == "/home/menu.json":
            self.answer(json.dumps({"menu_items_1": ["en-kolibri"]}).encode(), "application/json")
        elif path == "/home/":
            self.answer(HOME.encode(), "text/html; charset=utf-8", {"Set-Cookie": "who=ada; Path=/"})
        elif path == "/other/":
            self.answer(b"<h1>Another page here</h1>", "text/html")
        elif path == "/kept" and "who=ada" in self.headers.get("Cookie", ""):
            self.answer(KEPT, "text/plain", {"Content-Disposition": 'attachment; filename="kept file.txt"'})
        else:
            self.send_error(404)

    def answer(self, body, kind, more=None):
        self.send_response(200)
        for name, value in {"Content-Type": kind, "Content-Length": len(body), **(more or {})}.items():
            self.send_header(name, str(value))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):
        if self.path != "/ping" or not Box.here:
            print("  box:", self.path, args[1] if len(args) > 1 else "")


def names():
    """The box's DNS: faya.spot is here, and nothing else exists."""
    server = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    server.bind(("0.0.0.0", DNS_PORT))
    while True:
        ask, back = server.recvfrom(2048)
        at, parts = 12, []
        while ask[at]:
            parts.append(ask[at + 1:at + 1 + ask[at]].decode("latin-1"))
            at += ask[at] + 1
        question = ask[12:at + 5]
        kind = struct.unpack(">H", ask[at + 1:at + 3])[0]
        name = ".".join(parts).lower()
        ours, address = name == "faya.spot", b""
        if ours and kind == 1:
            address = b"\xc0\x0c" + struct.pack(">HHIH", 1, 1, 60, 4) + socket.inet_aton(HOST)
        flags = 0x8580 if ours else 0x8583
        server.sendto(ask[:2] + struct.pack(">HHHHH", flags, 1, 1 if address else 0, 0, 0) + question + address, back)


def adb(*words, check=True, timeout=60):
    done = subprocess.run(["adb", *words], capture_output=True, text=True, timeout=timeout)
    if check and done.returncode:
        raise RuntimeError(f"adb {' '.join(words)}: {done.stdout}{done.stderr}")
    return done.stdout


def shell(command, check=True):
    return adb("shell", command, check=check)


def until(what, test, seconds=60):
    end = time.time() + seconds
    while time.time() < end:
        try:
            found = test()
        except (RuntimeError, subprocess.TimeoutExpired, ET.ParseError):
            found = None
        if found:
            print("ok:", what)
            return found
        time.sleep(1)
    raise AssertionError(f"Not within {seconds} seconds: {what}")


def screen():
    """Everything written on the screen, with where it is."""
    shell("uiautomator dump /sdcard/screen.xml")
    items = []
    for node in ET.fromstring(shell("cat /sdcard/screen.xml")).iter("node"):
        words = node.get("text") or node.get("content-desc")
        if words:
            left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
            items.append((words, (left + right) // 2, (top + bottom) // 2))
    return items


def find(words):
    """The item with just these words, such as a button, or else the first that has them in it."""
    items = [item for item in screen() if words.lower() in item[0].lower()]
    return next((item for item in items if item[0].lower() == words.lower()), items[0] if items else None)


def tap(words, seconds=40):
    _, x, y = until(f"“{words}” is on the screen", lambda: find(words), seconds)
    shell(f"input tap {x} {y}")


class Pictures:
    def __init__(self, folder):
        self.folder = Path(folder)
        self.folder.mkdir(parents=True, exist_ok=True)

    def take(self, name):
        with open(self.folder / f"{name}.png", "wb") as file:
            subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=file, check=True, timeout=60)


def networks():
    return shell("dumpsys connectivity")


def default_network():
    """What Android says about the network it uses for everything, or nothing."""
    text = networks()
    active = re.search(r"Active default network: (\d+)", text)
    number = active.group(1) if active else "none"
    lines = (line for line in text.splitlines() if "NetworkAgentInfo" in line)
    return next((line for line in lines if re.search(rf"network\{{{number}\}}|- {number}\]", line)), "")


def wifi_is_up():
    connected = re.search(r"NetworkAgentInfo.*(WIFI\S* CONNECTED|type: WIFI\[.*?state: CONNECTED)", networks())
    return connected and "inet " in shell("ip -4 addr show wlan0")


def mobile_is_default():
    return re.search(r"MOBILE|CELLULAR", default_network().split("lp{")[0]) is not None


def as_root():
    if shell("id -u").strip() == "0":
        return True
    adb("root")
    return False


def set_up_networks():
    # Just after it starts, a phone can drop its connection to the computer for a moment. "adb root" does too.
    until("the phone takes commands as root", as_root, 60)
    shell("svc data enable")
    shell("svc wifi disable")
    until("mobile data works", mobile_is_default, 120)
    mobile = re.search(r"InterfaceName: (\S+)", default_network()).group(1)
    print("Mobile data is", mobile)
    for rule in (
        # The box's Wi-Fi: only the box, and its own DNS whatever the server asked.
        f"iptables -t nat -I OUTPUT -o wlan+ -p udp --dport 53 -j DNAT --to-destination {HOST}:{DNS_PORT}",
        "iptables -I OUTPUT -o wlan+ -j REJECT",
        "iptables -I OUTPUT -o wlan+ -p udp --dport 67 -j ACCEPT",
        f"iptables -I OUTPUT -o wlan+ -d {HOST} -j ACCEPT",
        "ip6tables -I OUTPUT -o wlan+ -j DROP",
        # Mobile data: everything but the box.
        f"iptables -I OUTPUT -o {mobile} -d {HOST} -p tcp --dport 80 -j REJECT",
    ):
        shell(rule)
    shell("svc wifi enable")
    until("the Wi-Fi is on", wifi_is_up, 120)
    until("the phone uses mobile data, not the Wi-Fi", mobile_is_default, 90)


def version():
    return int(shell("getprop ro.build.version.sdk"))


def join_wifi():
    """As someone does in the settings. Newer Androids don't go back by themselves to a Wi-Fi that had no internet."""
    shell("svc wifi enable")
    if version() >= 30:
        time.sleep(3)
        shell("cmd wifi connect-network AndroidWifi open")


def save(button, name, whole):
    """Presses a button that saves a file, chooses the place Android offers, and checks what was saved."""
    shell("rm -f /sdcard/Download/*file*", check=False)
    tap(button)
    until("Android asks where to save it", lambda: find("save"), 60)

    def saved():
        """Its button can miss a tap while its list still loads, so tap for as long as it's there."""
        for words, x, y in screen():
            if f"{name} is saved" in words:
                return True
            if words.lower() == "save":
                shell(f"input tap {x} {y}")
        return False

    until(f"{name} is saved", saved, 60)
    sums = shell("sha256sum /sdcard/Download/*file*")
    assert hashlib.sha256(whole).hexdigest() in sums, f"{name} isn't the same as on the box: {sums}"
    assert name in sums, f"The file has another name: {sums}"
    tap("close")


def in_front():
    """The app that's on the screen."""
    found = re.search(r"(?:mResumedActivity|topResumedActivity|ResumedActivity).*? ([\w.]+)/", shell("dumpsys activity activities"))
    return found.group(1) if found else ""


def handed_over():
    """The addresses that apps gave to the phone to open. Newer Androids shorten them to the site's name."""
    log = adb("logcat", "-d", "-s", "ActivityTaskManager:I", "ActivityManager:I")
    return re.findall(r"START u0 .*android\.intent\.action\.VIEW.* dat=(\S+)", log)


def open_app():
    shell(f"monkey -p {APP} -c android.intent.category.LAUNCHER 1")


def on_a_wifi():
    return re.search(r"NetworkAgentInfo.*(WIFI\S* CONNECTED|type: WIFI\[.*?state: CONNECTED)", networks()) is not None


def connect_button(pictures):
    """The app joins the Wi-Fi itself, from Android 10. It starts and ends without Wi-Fi, on the app's first screen."""
    # The app never asks for the phone's location, so joining has to work with location off too.
    shell("settings put secure location_mode 0")
    time.sleep(3)
    if find("No location access"):  # newer Androids say what location is for when it goes off
        tap("Close")
    tap("Connect to Faya Spot")
    until("with Wi-Fi off, it opens the phone's Wi-Fi settings", lambda: in_front() != APP, 20)
    shell("input keyevent HOME")
    open_app()
    until("the app is back", lambda: in_front() == APP, 20)

    # Nobody has joined this Wi-Fi in the settings, so the phone can't join it by itself.
    for line in shell("cmd wifi list-networks").splitlines()[1:]:
        if line.split() and line.split()[0].isdigit():
            shell(f"cmd wifi forget-network {line.split()[0]}")
    shell("svc wifi enable")
    time.sleep(10)
    assert not on_a_wifi(), "The phone joined a Wi-Fi by itself, so this can't show that the app does"

    tap("Connect to Faya Spot")
    until("Android asks about it", lambda: in_front() != APP and find("cancel"), 60)
    pictures.take("5-android-asks")
    print("Android's question:", " | ".join(words for words, _, _ in screen())[:400])
    tap("cancel")
    until("after a no, the app says that the phone didn't connect", lambda: find("t connect"), 30)
    assert find("another name") and find("Open Wi"), "It should say how to join a Wi-Fi with another name"
    pictures.take("6-not-connected")

    tap("Connect to Faya Spot")

    def agreed():
        if in_front() == APP:
            return find("Pretend box home")
        for words, x, y in screen():
            if words.lower() == "connect":
                shell(f"input tap {x} {y}")
        return None

    until("the page opens over the Wi-Fi that the app joined", agreed, 120)
    assert mobile_is_default(), "The phone should still use mobile data for everything else"
    pictures.take("7-connected")
    save("Get the kept file", "kept file.txt", KEPT)

    # With the screen off and on again, and with another app in front, the Wi-Fi stays.
    shell("input keyevent HOME; input keyevent SLEEP")
    time.sleep(20)
    shell("input keyevent WAKEUP; wm dismiss-keyguard")
    open_app()
    since = len(Box.seen)
    until("after sleep, the page still talks to the box", lambda: any(path == "/ping" for path, _ in Box.seen[since:]), 20)

    shell(f"am force-stop {APP}")
    until("the phone leaves the Wi-Fi when the app closes", lambda: not on_a_wifi(), 40)
    open_app()
    tap("Connect to Faya Spot")
    time.sleep(6)
    print("The second time, Android", "asks again" if in_front() != APP else "doesn't ask")
    until("the page opens the second time too", agreed, 120)
    shell("svc wifi disable")
    until("it says when this Wi-Fi is gone", lambda: find("You left the Faya Spot"))
    shell("svc wifi enable")
    time.sleep(20)
    assert not on_a_wifi() and in_front() == APP, "The app may only join when someone presses the button"
    shell(f"am force-stop {APP}; svc wifi disable")
    time.sleep(3)
    open_app()


def in_french(pictures):
    """From Android 13, each app can have its own language."""
    shell(f"cmd locale set-app-locales {APP} --user 0 --locales fr-FR")
    until("the app speaks French", lambda: find("Se connecter au Faya Spot"), 30)
    pictures.take("8-french")
    shell(f"cmd locale set-app-locales {APP} --user 0 --locales en-US")
    until("the app speaks English again", lambda: find("Connect to Faya Spot"), 30)


def what_happened(pictures):
    """For a failure: the screen's words and the networks in the log, and a picture and the phone's own log in the artifacts."""
    for what, look in (
        ("On the screen", lambda: "\n".join(words for words, _, _ in screen())),
        ("Networks", lambda: "\n".join(line[:400] for line in networks().splitlines()
                                       if re.search(r"NetworkAgentInfo|Active default", line))),
        ("Wi-Fi", lambda: shell("ip addr show wlan0; ip route show table all | grep -E 'wlan0|default'", check=False)),
        ("Rules", lambda: shell("iptables -nvL OUTPUT; iptables -t nat -nvL OUTPUT", check=False)),
        ("The app's log", lambda: "\n".join(line[:300] for line in adb("logcat", "-d", "-t", "4000").splitlines()
                                            if re.search(r"spot\.faya|chromium|AndroidRuntime|cr_", line))[-6000:]),
    ):
        try:
            print(f"--- {what}\n{look()}")
        except Exception as error:  # the next one may still work
            print(f"--- {what}: {error}")
    try:
        pictures.take("failed")
        Path(pictures.folder, "log.txt").write_text(adb("logcat", "-d", "-t", "4000"))
    except Exception as error:
        print(error)


def main():
    app, pictures = sys.argv[1], Pictures(sys.argv[2])
    server = http.server.ThreadingHTTPServer(("0.0.0.0", 80), Box)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    threading.Thread(target=names, daemon=True).start()
    try:
        set_up_networks()
        # Chrome's welcome screens would be in the way of the pages it opens.
        shell("settings put global debug_app com.android.chrome; "
              "echo 'chrome --disable-fre --no-first-run' > /data/local/tmp/chrome-command-line")
        adb("install", "-r", app, timeout=180)
        open_app()
        until("the home page is asked for by the app's web view",
              lambda: any(path == "/home/" and "; wv" in agent for path, agent in Box.seen), 90)
        until("the home page shows", lambda: find("Pretend box home"))
        assert mobile_is_default(), "The phone should still use mobile data"
        pictures.take("1-page")

        save("Get the kept file", "kept file.txt", KEPT)
        save("Make a file", "made file.txt", MADE)
        pictures.take("2-after-saving")

        tap("Another page")
        until("the next page shows", lambda: find("Another page here"))
        shell("input keyevent BACK")
        until("Back goes to the page before", lambda: find("Pretend box home"))

        tap("Missing app")
        time.sleep(4)
        assert in_front() == APP, "A link for an app that isn't there should leave the page open"
        tap("Named app")
        until("a link that names an app opens in that app",
              lambda: in_front() == "com.android.chrome" and any(link.startswith("https://named.example/") for link in handed_over()), 40)
        shell("am force-stop com.android.chrome")
        open_app()
        until("the page is still there", lambda: find("Pretend box home"))

        shell("svc wifi disable")
        until("it says when the Wi-Fi is gone", lambda: find("You left the Faya Spot"))
        pictures.take("3-left-the-wifi")
        join_wifi()
        until("the page comes back with the Wi-Fi", lambda: find("Pretend box home"), 120)
        since = len(Box.seen)
        until("the page talks to the box again", lambda: any(path == "/ping" for path, _ in Box.seen[since:]), 20)

        shell("svc wifi disable")
        until("the Wi-Fi is gone again", lambda: find("You left the Faya Spot"))
        Box.here, since = False, len(Box.seen)
        join_wifi()
        until("another Wi-Fi isn't taken for a box's", lambda: find("t a Faya Spot"), 120)
        time.sleep(5)
        others = {path for path, _ in Box.seen[since:]} - {"/home/menu.json"}
        assert not others, f"The open page sent these to a Wi-Fi that isn't a box's: {others}"
        Box.here = True
        tap("Try again")
        until("the page is back once there's a box", lambda: find("Pretend box home"))

        shell(f"am force-stop {APP}")
        shell("svc wifi disable")
        time.sleep(3)
        open_app()
        until("without Wi-Fi, it says which one to join", lambda: find("Join the Faya Spot"))
        pictures.take("4-no-wifi")
        if version() >= 29:
            connect_button(pictures)
        else:
            assert not find("Connect to Faya Spot"), "Before Android 10, only the phone's settings can join a Wi-Fi"
        if version() >= 33:
            in_french(pictures)

        tap("Privacy policy")
        until("the privacy policy is handed to the browser",
              lambda: in_front() != APP and any(link.startswith("http://faya.spot/") for link in handed_over()), 40)
        # Not a check: the page is on the internet, so it can be away while the app is fine.
        time.sleep(15)
        print("In front:", in_front(), "- handed over:", handed_over()[-1])
        print("The browser shows:", " | ".join(words for words, _, _ in screen())[:600])
        pictures.take("9-privacy-policy")
        shell("svc data disable")
        open_app()
        until("the phone has no network", lambda: not default_network(), 40)
        tap("Privacy policy")
        time.sleep(4)
        assert in_front() == APP, "Without a network, the policy's page can't open, so the app should say so and stay"
        shell("svc data enable")
        shell("cmd uimode night yes", check=False)
        time.sleep(2)
        pictures.take("10-no-wifi-dark")
    except Exception:
        what_happened(pictures)
        raise
    print("Everything worked.")


if __name__ == "__main__":
    main()
