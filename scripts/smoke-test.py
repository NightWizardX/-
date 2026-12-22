#!/usr/bin/env python3
"""Uses the app on an emulator as a person would: the very APK that people install.

All other tests run debug builds. Only this one uses what R8 leaves of the app, its libraries for ARM
phones, and all its parts together:

- An expense is recorded, and is still there after the app was closed.
- The shortcut on the app's icon opens a new expense. What is typed there is not lost when Android
  closes the app in the background.
- A slip that another app shares is read.
- After the third expense, and not before, the app asks whether it should be locked.
- Once a PIN is set the app opens locked, shows nothing, and takes no other PIN.
- Neither what was typed nor the PIN can be read in the app's files or its log.
- After an update from a version that didn't encrypt its data, what was recorded there is still there,
  and no file is left that it can be read in.

Usage: scripts/smoke-test.py app.apk [old.apk]
old.apk is version 1.0.16, signed with the same key as app.apk. Without it, the update is left out.
Needs one running emulator that can run ARM apps (the "google_apis" images of Android 12 and later
can, except that of 13) and adb, from $ANDROID_HOME/platform-tools or the PATH. Real phones are
refused: the app is removed first, and its data with it.
"""
import io
import os
import re
import subprocess
import sys
import tarfile
import time
import xml.etree.ElementTree as ElementTree
from collections import namedtuple

PACKAGE = "com.nwx.expensetracker"
HOME = f"/data/data/{PACKAGE}"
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


def app_log():
    """What the app has written into the phone's log since it was installed."""
    uid = re.search(r"uid:(\d+)", shell(f"pm list packages -U {PACKAGE}"))
    log = adb("logcat", "-d", "-v", "threadtime", "-v", "uid")
    return [line for line in log.splitlines() if uid and re.match(rf"\S+ \S+ +{uid[1]} ", line)]


def warnings():
    """What the rest of the phone has complained about: the app, or what one app refused another (DatabaseUtils)."""
    log = adb("logcat", "-d", "-v", "threadtime", "*:W", must_work=False)
    return [line for line in log.splitlines() if PACKAGE in line or " DatabaseUtils: " in line]


def wait_for(wanted, timeout=60, kind=""):
    """The item that says [wanted], and is of this [kind], once it is on the screen."""
    end = time.monotonic() + timeout
    while True:
        for item in screen():
            if wanted in item.texts and item.kind.endswith(kind):
                return item
        if crashes():
            raise Failure("the app crashed")
        if time.monotonic() > end:
            raise Failure(f'"{wanted}" is not on the screen after {timeout} s')


def tap(wanted, timeout=60):
    item = wait_for(wanted, timeout)
    shell(f"input tap {item.x} {item.y}")


def scroll_to(wanted):
    """Moves the screen up until it shows [wanted], which the keyboard may cover."""
    for _ in range(5):
        if any(wanted in item.texts for item in screen()):
            return
        shell("input swipe 540 1200 540 800 400")


def fill_in(label, text):
    """Types into the field with this [label]."""
    scroll_to(label)
    tap(label)
    shell(f"input text {text}")
    wait_for(text, kind="EditText")


def enter_pin(pin):
    def pad():
        keys = {text: item for item in screen() for text in item.texts if re.fullmatch(r"\d", text)}
        return keys if len(keys) == 10 else None

    keys = retry("No number pad on the screen", pad)
    shell("; ".join(f"input tap {keys[digit].x} {keys[digit].y}" for digit in pin))


def open_form():
    tap("บันทึกรายจ่าย")


def open_old_form():
    """In version 1.0.16 the button for it has no name to find it by. It is below the one for slips."""
    slips = wait_for("บันทึกจากรูปสลิป")
    shell(f"input tap {slips.x} {slips.y + 165}")


def record(amount, open_form=open_form):
    """Records an expense, from the first screen, which comes back and shows what has been spent this month."""
    open_form()
    fill_in("จำนวนเงิน (บาท)", amount)
    fill_in("บันทึกช่วยจำ (ไม่บังคับ)", NOTE)
    tap("บันทึก")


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
    name = f"slip-{int(time.time())}.png"

    def address():
        row = re.search(r"_id=(\d+)", shell(f"content query --uri {IMAGES} --projection _id --where \"_display_name='{name}'\""))
        return row and f"{IMAGES}/{row[1]}"

    def added():
        shell(f"content insert --uri {IMAGES} --bind _display_name:s:{name} --bind mime_type:s:image/png")
        return address()

    retry("The picture of the slip cannot be added", added)
    adb("push", SLIP, f"/sdcard/Pictures/{name}")
    return retry("The picture of the slip is gone", address)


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
    adb("logcat", "-G", "16M", must_work=False)
    adb("logcat", "-b", "all", "-c", must_work=False)


def check_log():
    """Other apps can't read the log, but it is part of every bug report."""
    lines = app_log()
    if not lines:
        raise Failure("the app's log can't be read")
    found = [line for line in lines if NOTE in line or PIN in line or "฿" in line]
    if found:
        raise Failure(f"the app writes what was typed into the log: {found[0]}")


def become_root():
    """Emulators allow it. Not before the slip is shared: root can't let another app read a picture."""
    def root():
        adb("root", must_work=False)  # ends the connection, sometimes before it has answered
        return shell("id -u").strip() == "0"

    retry("adb doesn't come back as root", root)


def app_files():
    """The app's files by name. They are searched here, as grep on Android 12 finds nothing in an open database."""
    command = f"tar -c {HOME} /data/user_de/0/{PACKAGE} 2>/dev/null; echo END"
    try:
        archive = subprocess.run([ADB, "exec-out", command], stdout=subprocess.PIPE, timeout=120).stdout
        if not archive.endswith(b"END\n"):
            raise Failure("the app's files didn't all arrive")
        with tarfile.open(fileobj=io.BytesIO(archive)) as tar:
            return {file.name: tar.extractfile(file).read() for file in tar if file.isfile()}
    except (subprocess.TimeoutExpired, tarfile.TarError) as e:
        raise Failure(f"the app's files can't be read: {e}") from None


def files_that_tell():
    """Those of the app's files that hold what was typed for all to read. An open database is always one of them."""
    files = app_files()
    if not any(name.endswith("/databases/expenses.db") for name in files):
        raise Failure(f"the database is not among the app's files: {', '.join(sorted(files))}")
    typed = [text.encode(encoding) for text in (NOTE, PIN) for encoding in ("utf-8", "utf-16-le")]
    return sorted(
        name for name, content in files.items()
        if content.startswith(b"SQLite format 3") or any(text in content for text in typed)
    )


def check_files():
    """Whoever gets hold of the app's files must learn nothing."""
    found = files_that_tell()
    if found:
        raise Failure(f"not encrypted: {', '.join(found)}")


def update(old_apk, apk):
    """From version 1.0.16, which is still open with a half-typed expense: as people find an update."""
    adb("uninstall", PACKAGE)
    adb("install", old_apk, timeout=300)
    start(FROM_ICON)
    record("20", open_old_form)
    wait_for("฿20")
    if not files_that_tell():
        raise Failure("the old version's files tell nothing, so looking into those of the new one proves nothing")
    open_old_form()
    fill_in("จำนวนเงิน (บาท)", "45")
    shell("input keyevent KEYCODE_HOME")
    adb("logcat", "-b", "all", "-c", must_work=False)
    adb("install", "-r", apk, timeout=300)
    start(FROM_ICON)
    wait_for("฿20", timeout=120)
    check_log()
    check_files()
    close()
    start(FROM_ICON)
    wait_for("฿20")


def use(apk, old_apk=None):
    began = time.monotonic()

    def step(title):
        print(f"[{time.monotonic() - began:4.0f} s] {title}", flush=True)

    step("Installing")
    prepare(apk)

    step("First start")
    start(FROM_ICON)
    wait_for("บันทึกรายจ่าย", timeout=120)

    step("Recording an expense")
    record("90")
    wait_for("฿90")

    step("Closing and opening the app: the expense is still there")
    close()
    start(FROM_ICON)
    wait_for("฿90")

    step("New expense from the shortcut, half typed when Android closes the app")
    shortcuts = shell("dumpsys shortcut")
    if not all(re.search(rf"id={name},[^{{}}]*packageName={re.escape(PACKAGE)}\b", shortcuts) for name in ("add", "slip")):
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

    step("Recording two more: now the app offers the lock")
    close()
    start(FROM_ICON)
    record("7")
    wait_for("฿97")
    record("3")
    tap("ไว้ทีหลัง")
    wait_for("฿100")

    step("Setting a PIN")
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
    wait_for("฿100")

    step("Looking into the app's log and files")
    check_log()
    become_root()
    check_files()

    if old_apk:
        step("Updating from an old version")
        update(old_apk, apk)

    if crashes():
        raise Failure("the app crashed")
    step("All of it works")


def report(problem):
    """What there is to know about a failure, in the output: it can be read there without downloading anything."""
    print(f"::error::{problem}")
    print("On the screen:")
    for item in screen():
        print(f"  {item.kind.rsplit('.', 1)[-1]} at {item.x},{item.y}: {' | '.join(item.texts)}")
    print("Crashes:", crashes() or "none", sep="\n")
    print("The last warnings:", *(line[:400] for line in warnings()[-60:]), sep="\n  ")
    try:
        print("The end of the app's log:", *app_log()[-150:], sep="\n  ")
    except Failure as e:
        print(f"No log: {e}")
    os.makedirs(FAILURE_DIR, exist_ok=True)
    with open(os.path.join(FAILURE_DIR, "logcat.txt"), "w", encoding="utf-8") as f:
        f.write(adb("logcat", "-d", must_work=False))
    with open(os.path.join(FAILURE_DIR, "screen.png"), "wb") as f:
        subprocess.run([ADB, "exec-out", "screencap", "-p"], stdout=f, timeout=60, check=False)


def main():
    if len(sys.argv) not in (2, 3):
        sys.exit(__doc__)
    try:
        use(*sys.argv[1:])
    except Failure as e:
        report(e)
        sys.exit(1)


if __name__ == "__main__":
    main()
