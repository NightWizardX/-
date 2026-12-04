#!/usr/bin/env python3
"""Checks a built APK before anyone installs it.

- It asks for no permission outside ALLOWED_PERMISSIONS. Above all no INTERNET: the app works
  offline, and a new library must not quietly add network access.
- It is not debuggable or test-only.
- Only the components in ALLOWED_EXPORTED can be started by other apps, each guarded by the
  permission listed there.

Usage: scripts/check-apk.py app.apk
Uses aapt2 from $AAPT2, else the newest one in $ANDROID_HOME/build-tools.
"""
import glob
import os
import re
import subprocess
import sys

# Besides these, <package>.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION (see check()).
ALLOWED_PERMISSIONS = {
    # Fingerprint or face unlock for the app lock (androidx.biometric). Granted at install without
    # asking, and unlocks nothing but the system's own prompt. USE_FINGERPRINT is the Android 8 name.
    "android.permission.USE_BIOMETRIC",
    "android.permission.USE_FINGERPRINT",
}

# Components other apps may start, and the permission the caller must hold (None: anyone).
ALLOWED_EXPORTED = {
    # The launcher icon, and sharing a slip image into the app.
    "com.nwx.expensetracker.MainActivity": None,
    # Installs the baseline profile when asked from adb; only the shell holds DUMP.
    "androidx.profileinstaller.ProfileInstallReceiver": "android.permission.DUMP",
}

COMPONENT_TAGS = {"activity", "activity-alias", "service", "receiver", "provider"}


def find_aapt2():
    if os.environ.get("AAPT2"):
        return os.environ["AAPT2"]
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if not sdk:
        sys.exit("Set ANDROID_HOME (or AAPT2 to the aapt2 binary)")
    found = glob.glob(os.path.join(sdk, "build-tools", "*", "aapt2"))
    if not found:
        sys.exit(f"No aapt2 in {sdk}/build-tools")

    def version(path):
        parts = re.split(r"[.-]", os.path.basename(os.path.dirname(path)))
        return [int(p) if p.isdigit() else -1 for p in parts]

    return max(found, key=version)


def aapt2(tool, *args):
    return subprocess.run([tool, *args], check=True, capture_output=True, text=True).stdout


class Element:
    def __init__(self, tag, indent):
        self.tag = tag
        self.indent = indent
        self.attrs = {}
        self.children = []

    def walk(self):
        yield self
        for child in self.children:
            yield from child.walk()


def parse_xmltree(text):
    """Reads `aapt2 dump xmltree` output: E: lines are elements, A: lines their attributes,
    nesting shown by indentation. Attribute names lose their namespace (android:name -> name)."""
    roots, stack = [], []
    for line in text.splitlines():
        m = re.match(r"^( *)([EA]): (.*)$", line)
        if not m:
            continue
        indent, kind, rest = len(m.group(1)), m.group(2), m.group(3)
        while stack and stack[-1].indent >= indent:
            stack.pop()
        if kind == "E":
            element = Element(rest.split(" ", 1)[0], indent)
            (stack[-1].children if stack else roots).append(element)
            stack.append(element)
        elif stack:
            a = re.match(r"^(.+?)(?:\(0x[0-9a-fA-F]+\))?=(.*)$", rest)
            if a:
                name = a.group(1).rsplit(":", 1)[-1]
                value = a.group(2)
                quoted = re.match(r'^"((?:[^"\\]|\\.)*)"', value)
                stack[-1].attrs[name] = quoted.group(1) if quoted else value
    return roots


def flag(value):
    """An attribute as true/false, or None when it isn't set. aapt2 prints booleans as true/false,
    older versions as (type 0x12)0xffffffff / 0x0."""
    if value is None:
        return None
    if value == "true" or value.endswith("0xffffffff"):
        return True
    if value == "false" or value.endswith("0x0"):
        return False
    return None


def check(apk, tool):
    problems = []
    badging = aapt2(tool, "dump", "badging", apk)
    package = re.search(r"^package: name='([^']+)'", badging, re.M).group(1)

    # androidx.core declares this one to guard receivers registered as not exported on Android
    # versions before 13. It is the app's own permission, named after its package (which differs
    # for the trial build), not one that unlocks anything.
    allowed = ALLOWED_PERMISSIONS | {f"{package}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"}
    permissions = aapt2(tool, "dump", "permissions", apk)
    requested = set(re.findall(r"^uses-permission(?:-sdk-23)?: name='([^']+)'", permissions, re.M))
    for permission in sorted(requested - allowed):
        if permission == "android.permission.INTERNET":
            problems.append("asks for INTERNET; the app must work offline (a library may have added it: "
                            'strip it in AndroidManifest.xml with tools:node="remove")')
        else:
            problems.append(f"asks for a permission that isn't allowed: {permission}")

    roots = parse_xmltree(aapt2(tool, "dump", "xmltree", "--file", "AndroidManifest.xml", apk))
    elements = [e for root in roots for e in root.walk()]
    apps = [e for e in elements if e.tag == "application"]
    if "application-debuggable" in badging or any(flag(a.attrs.get("debuggable")) for a in apps):
        problems.append("is debuggable")
    if any(flag(a.attrs.get("testOnly")) for a in apps):
        problems.append("is a test-only build")

    exported = []
    for e in elements:
        if e.tag not in COMPONENT_TAGS:
            continue
        name = e.attrs.get("name", "?")
        is_exported = flag(e.attrs.get("exported"))
        if is_exported is None:
            # Not set: exported when it has an intent filter (Android 12 and later require the
            # attribute on those, so this only covers old manifests).
            is_exported = any(c.tag == "intent-filter" for c in e.children)
        if not is_exported:
            continue
        exported.append(name)
        if name not in ALLOWED_EXPORTED:
            problems.append(f"lets other apps start {e.tag} {name}")
            continue
        needed = ALLOWED_EXPORTED[name]
        if needed is not None and e.attrs.get("permission") != needed:
            problems.append(f"exports {e.tag} {name} without {needed} (has {e.attrs.get('permission') or 'no permission'})")

    print(f"Checked {apk} with {tool}")
    print(f"  package:     {package}")
    print(f"  permissions: {', '.join(sorted(requested)) or 'none'}")
    print(f"  exported:    {', '.join(exported) or 'none'}")
    return problems


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    problems = check(sys.argv[1], find_aapt2())
    for problem in problems:
        # Shown as an error annotation on the run in GitHub Actions.
        print(f"::error::The APK {problem}")
    if problems:
        sys.exit(1)
    print("APK OK")


if __name__ == "__main__":
    main()
