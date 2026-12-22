#!/usr/bin/env python3
"""Uses the app on an emulator as a person would: the very APK that people install.

All other tests run debug builds. Only this one uses what R8 leaves of the app, its libraries for ARM
phones, and all its parts together:

- An expense is recorded, and is still there after the app was closed.
- The shortcut on the app's icon opens a new expense. What is typed there is not lost when Android
  closes the app in the background.
- A slip that another app shares is read.
- Once a PIN is set the app opens locked, shows nothing, and takes no other PIN.
- The app's files show neither what was typed nor the PIN.

Usage: scripts/smoke-test.py app.apk
Needs one running emulator that can run ARM apps (the "google_apis" images of Android 11 and later
can) and adb, from $ANDROID_HOME/platform-tools or the PATH. Real phones are refused: the app is
removed first, and its data with it.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ElementTree
from collections import namedtuple

PACKAGE = "com.nwx.expensetracker"
ACTIVITY = f"{PACKAGE}/.MainActivity"
ICON = "-a android.intent.action.MAIN -c android.intent.category.LAUNCHER"
FROM_ICON = f"{ICON} -f 0x10200000"  # new task, reset task if needed: as launchers do it
FROM_SHORTCUT = f"{ICON} -f 0x34000000 --es {PACKAGE}.SHORTCUT add"  # see Shortcuts.kt
SLIP = os.path.join(os.path.dirname(os.path.abspath(__file__)), "smoke-test-slip.png")  # made up: 35 baht
IMAGES = "content://media/external/images/media"
DUMP = "/data/local/tmp/smoke-test.xml"
NOTE = "smoketestnote"
PIN = "271930"
WRONG_PIN = "271931"
FAILURE_DIR = "smoke-test-failure"

SDK = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
ADB = os.path.join(SDK, "platform-tools", "adb") if SDK else "adb"

# Something on the screen: its text and its description for screen readers, what it is, and its middle.
Item = namedtuple("Item", "texts kind x y")


class Failure(Exception):
    pass


def adb(*args, timeout=60, must_work=True):
    try:
        done = subprocess.run([ADB, *args], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=timeout)
    except subprocess.TimeoutExpired:
        if must_work:
            raise Failure(f"adb {' '.join(args)}: no answer within {timeout} s") from None
        return ""
    output = done.stdout.decode("utf-8", "replace")
    if must_work and done.returncode != 0:
        raise Failure(f"adb {' '.join(args)}: {output.strip()}")
    return output


def shell(command, timeout=60, must_work=True):
    return adb("shell", command, timeout=timeout, must_work=must_work)


def retry(what, attempt, timeout=60):
    """What [attempt] returns once it is something, for what isn't ready yet right after the emulator has started."""
    end = time.monotonic() + timeout
    while True:
        try:
            result = attempt()
            if result:
                return result
            problem = "nothing found"
        except Failure as e:
            problem = e
        if time.monotonic() > end:
            raise Failure(f"{what}: {problem}")
        time.sleep(2)


def screen():
    """What is on the screen, as screen readers get it. Empty while something moves."""
    xml = shell(f"rm -f {DUMP}; uiautomator dump {DUMP} >/dev/null 2>&1; cat {DUMP} 2>/dev/null", must_work=False)
    # Some versions write an emoji as two halves, which XML doesn't allow.
    xml = re.sub(r"&#(\d+);", lambda m: "" if 0xD800 <= int(m[1]) <= 0xDFFF else m[0], xml)
    try:
        nodes = ElementTree.fromstring(xml.strip()).iter("node")
    except ElementTree.ParseError:
        return []
    items = []
    for node in nodes:
        texts = [t for t in (node.get("text"), node.get("content-desc")) if t]
        left, top, right, bottom = map(int, re.findall(r"-?\d+", node.get("bounds", "")) or [0] * 4)
        if texts and right > left and bottom > top:
            items.append(Item(texts, node.get("class", ""), (left + right) // 2, (top + bottom) // 2))
    return items


def crashes():
    log = adb("logcat", "-b", "crash", "-d", must_work=False)
    return log if PACKAGE in log else ""


def wait_for(wanted, timeout=60, kind=""):
    """The first item with the text [wanted] (or one that matches it, if it is a pattern), of this [kind]."""
    fits = wanted.search if isinstance(wanted, re.Pattern) else wanted.__eq__
    end = time.monotonic() + timeout
    while True:
        for item in screen():
            if item.kind.endswith(kind) and any(fits(text) for text in item.texts):
                return item
        if crashes():
            raise Failure("the app crashed")
        if time.monotonic() > end:
            name = wanted.pattern if isinstance(wanted, re.Pattern) else wanted
            raise Failure(f'"{name}" is not on the screen after {timeout} s')


def tap(wanted, timeout=60):
    item = wait_for(wanted, timeout)
    shell(f"input tap {item.x} {item.y}")


def fill_in(label, text):
    """Types into the field with this [label]."""
    tap(label)
    shell(f"input text {text}")
    wait_for(text, kind="EditText")


def enter_pin(pin):
    keys = {text: item for item in screen() for text in item.texts if re.fullmatch(r"\d", text)}
    missing = set(pin) - set(keys)
    if missing:
        raise Failure(f"no keys for {', '.join(sorted(missing))} on the number pad")
    shell("; ".join(f"input tap {keys[digit].x} {keys[digit].y}" for digit in pin))


def start(intent):
    output = shell(f"am start -W {intent} -n {ACTIVITY}", timeout=120)
    if "Error" in output:
        raise Failure(f"the app doesn't start: {output.strip()}")
    took = re.search(r"TotalTime: (\d+)", output)
    if took:
        print(f"         started in {took[1]} ms", flush=True)


def close():
    """Stops the app at once, as if the phone had run out of power."""
    shell(f"am force-stop {PACKAGE}")


def close_in_background():
    """Leaves the app and ends its process, as Android does when it needs the memory. The app's task stays."""
    shell("input keyevent KEYCODE_HOME")

    def ended():
        shell(f"am kill {PACKAGE}")
        return not shell(f"pidof {PACKAGE}", must_work=False).strip()

    retry("Android doesn't close the app in the background", ended)


def add_slip():
    """Puts the picture of the slip among the pictures on the phone, and returns its address."""
    adb("push", SLIP, "/data/local/tmp/slip.png")
    name = f"slip-{int(time.time())}.png"

    def added():
        shell(f"content insert --uri {IMAGES} --bind _display_name:s:{name} --bind mime_type:s:image/png")
        return re.search(r"_id=(\d+)", shell(f"content query --uri {IMAGES} --projection _id --where \"_display_name='{name}'\""))

    uri = f"{IMAGES}/{retry('The picture of the slip cannot be added', added)[1]}"
    shell(f"content write --uri {uri} < /data/local/tmp/slip.png")
    return uri


def prepare(apk):
    adb("wait-for-device", timeout=120)
    if shell("getprop ro.kernel.qemu").strip() != "1" and shell("getprop ro.boot.qemu").strip() != "1":
        sys.exit("This is not an emulator. On a phone, this would delete the app's data.")
    version = shell("getprop ro.build.version.release").strip()
    print(f"Android {version}, runs {shell('getprop ro.product.cpu.abilist').strip()}", flush=True)
    retry("the emulator doesn't get ready", lambda: "package:" in shell("pm path android"), timeout=120)
    shell("settings put global hide_error_dialogs 1")  # no "System UI isn't responding" in the way
    shell("svc power stayon true")
    shell("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
    adb("uninstall", PACKAGE, must_work=False)
    adb("install", apk, timeout=300)
    adb("logcat", "-b", "all", "-c", must_work=False)


def check_files():
    """Reads the app's files as root, which emulators allow: whoever gets hold of them must learn nothing."""
    adb("root")
    retry("adb doesn't come back as root", lambda: shell("id -u").strip() == "0")
    home = f"/data/data/{PACKAGE}"
    head = shell(f"head -c 16 {home}/databases/expenses.db | xxd -p").strip()
    if len(head) != 32:
        raise Failure(f"the database can't be read: {head}")
    if bytes.fromhex(head).startswith(b"SQLite format 3"):
        raise Failure("the database is not encrypted")
    found = shell(f"grep -rlF -e {NOTE} -e {PIN} {home} /data/user_de/0/{PACKAGE} 2>/dev/null", must_work=False).split()
    if found:
        raise Failure(f"what was typed can be read in {', '.join(found)}")


def use(apk):
    began = time.monotonic()

    def step(title):
        print(f"[{time.monotonic() - began:4.0f} s] {title}", flush=True)

    step("Installing")
    prepare(apk)

    step("First start: offers the lock")
    start(FROM_ICON)
    tap("ไว้ทีหลัง", timeout=120)

    step("Recording an expense")
    tap("บันทึกรายจ่าย")
    fill_in("จำนวนเงิน (บาท)", "90")
    fill_in("บันทึกช่วยจำ (ไม่บังคับ)", NOTE)
    tap("บันทึก")
    wait_for("฿90")

    step("Closing and opening the app: the expense is still there")
    close()
    start(FROM_ICON)
    wait_for("฿90")

    step("New expense from the shortcut, half typed when Android closes the app")
    shortcuts = shell("dumpsys shortcut")
    if not all(re.search(rf"ShortcutInfo {{id={name}, .*{re.escape(PACKAGE)}", shortcuts) for name in ("add", "slip")):
        raise Failure("the shortcuts are missing")
    start(FROM_SHORTCUT)
    fill_in("จำนวนเงิน (บาท)", "45")
    close_in_background()
    start(FROM_ICON)
    wait_for("45", kind="EditText")
    open_ones = re.findall(rf"Hist +#\d+: ActivityRecord{{.*{re.escape(ACTIVITY)}", shell("dumpsys activity activities"))
    if len(open_ones) != 1:
        raise Failure(f"the app should be open once, not {len(open_ones)} times")
    tap("กลับ")
    wait_for("฿90")

    step("Reading a slip that another app shares")
    slip = add_slip()
    close()
    # The address twice: Android lets the app read only what is in the place for data.
    start(f"-a android.intent.action.SEND -t image/png -d {slip} --eu android.intent.extra.STREAM {slip} --grant-read-uri-permission")
    wait_for("35", timeout=240, kind="EditText")
    wait_for("กสิกรไทย")

    step("Setting a PIN")
    close()
    start(FROM_ICON)
    tap("ตั้งค่า")
    tap("ล็อกแอปและความปลอดภัย")
    tap("ตั้ง PIN และเปิดล็อก")
    wait_for("ตั้ง PIN สำหรับเปิดแอป")
    enter_pin(PIN)
    wait_for("ใส่ PIN เดิมอีกครั้ง")
    enter_pin(PIN)
    wait_for("ล็อกแอปเปิดอยู่")

    step("Opening the locked app: only the PIN opens it")
    close()
    start(FROM_ICON)
    wait_for("ใส่ PIN เพื่อเปิดบันทึกรายจ่าย")
    enter_pin(WRONG_PIN)
    wait_for("PIN ไม่ถูกต้อง")
    shown = [text for item in screen() for text in item.texts if "฿" in text]
    if shown:
        raise Failure(f"the locked app shows {', '.join(shown)}")
    enter_pin(PIN)
    wait_for("฿90")

    step("Looking into the app's files")
    check_files()

    if crashes():
        raise Failure("the app crashed")
    step("All of it works")


def report(problem):
    """Everything there is to know about a failure, in the log: it can be read without downloading anything."""
    print(f"::error::{problem}")
    print("On the screen:")
    for item in screen():
        print(f"  {item.kind.rsplit('.', 1)[-1]} at {item.x},{item.y}: {' | '.join(item.texts)}")
    print(f"Crash log:\n{crashes() or '  (nothing)'}")
    log = adb("logcat", "-d", "-v", "time", must_work=False)
    lines = [line for line in log.splitlines() if re.search(rf"{re.escape(PACKAGE)}|AndroidRuntime|ANR in|Tesseract|sqlcipher|SQLite", line)]
    print("Log:", *lines[-150:], sep="\n  ")
    os.makedirs(FAILURE_DIR, exist_ok=True)
    with open(os.path.join(FAILURE_DIR, "logcat.txt"), "w", encoding="utf-8") as f:
        f.write(log)
    with open(os.path.join(FAILURE_DIR, "screen.png"), "wb") as f:
        subprocess.run([ADB, "exec-out", "screencap", "-p"], stdout=f, timeout=60, check=False)


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    try:
        use(sys.argv[1])
    except Failure as e:
        report(e)
        sys.exit(1)


if __name__ == "__main__":
    main()
