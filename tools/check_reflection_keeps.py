#!/usr/bin/env python3
"""
Checks that the shrunk release build still has every constructor a library creates by name.

ML Kit (and any Firebase-components library) lists its registrars in the merged manifest as
`<meta-data android:name="com.google.firebase.components:<class>"
android:value="com.google.firebase.components.ComponentRegistrar"/>` and creates each one through
reflection with its no-argument constructor. R8 full mode can remove that constructor: nothing in our
code calls it. The app then closes the first time the library is used, and only in the release
build, which no test runs. That happened to text recognition on 2026-12-08 ("Text on the video"
crashed on the owner's phone; app/proguard-rules.pro now keeps every registrar's constructor).

Fails with the list of registrars whose no-argument constructor is missing from the APK's dex files.

Usage: check_reflection_keeps.py <merged release AndroidManifest.xml> <release APK or folder of classes*.dex> [--dexdump PATH]
"""

import argparse
import os
import re
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ElementTree
import zipfile

ANDROID = "{http://schemas.android.com/apk/res/android}"
REGISTRAR_VALUE = "com.google.firebase.components.ComponentRegistrar"
REGISTRAR_PREFIX = "com.google.firebase.components:"
DEX_NAME = re.compile(r"classes\d*\.dex")


def manifest_registrars(manifest_path):
    """The registrar classes the manifest names, sorted."""
    root = ElementTree.parse(manifest_path).getroot()
    found = set()
    for meta in root.iter("meta-data"):
        name = meta.get(ANDROID + "name", "")
        if meta.get(ANDROID + "value") == REGISTRAR_VALUE and name.startswith(REGISTRAR_PREFIX):
            found.add(name[len(REGISTRAR_PREFIX):])
    return sorted(found)


def no_argument_constructors(dexdump_text):
    """Classes (dotted names) that dexdump shows with a `<init>()V` method."""
    found = set()
    current = None
    method = None
    for line in dexdump_text.splitlines():
        stripped = line.strip()
        if stripped.startswith("Class descriptor"):
            match = re.search(r"'L([^;]+);'", stripped)
            current = match.group(1).replace("/", ".") if match else None
            method = None
        elif stripped.startswith("name"):
            match = re.search(r"'([^']*)'", stripped)
            method = match.group(1) if match else None
        elif stripped.startswith("type") and method == "<init>" and current:
            if "'()V'" in stripped:
                found.add(current)
            method = None
    return found


def dex_files(apk_or_folder, scratch):
    """Paths of the dex files in an APK (extracted into [scratch]) or in a build folder."""
    if os.path.isdir(apk_or_folder):
        return [os.path.join(apk_or_folder, name) for name in sorted(os.listdir(apk_or_folder)) if DEX_NAME.fullmatch(name)]
    with zipfile.ZipFile(apk_or_folder) as apk:
        return [apk.extract(name, scratch) for name in sorted(apk.namelist()) if DEX_NAME.fullmatch(name)]


def default_dexdump():
    home = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or ""
    tools = os.path.join(home, "build-tools")
    if os.path.isdir(tools):
        for version in sorted(os.listdir(tools), reverse=True):
            candidate = os.path.join(tools, version, "dexdump")
            if os.path.exists(candidate):
                return candidate
    return "dexdump"


def missing_constructors(registrars, constructors):
    return [name for name in registrars if name not in constructors]


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("manifest")
    parser.add_argument("apk")
    parser.add_argument("--dexdump", default=None)
    args = parser.parse_args(argv)

    registrars = manifest_registrars(args.manifest)
    if not registrars:
        print("No ComponentRegistrar in the manifest; nothing to check.")
        return 0
    dexdump = args.dexdump or default_dexdump()
    constructors = set()
    with tempfile.TemporaryDirectory() as scratch:
        files = dex_files(args.apk, scratch)
        if not files:
            print(f"No classes*.dex in {args.apk}", file=sys.stderr)
            return 1
        for path in files:
            output = subprocess.run([dexdump, path], capture_output=True, text=True, errors="replace", check=True).stdout
            constructors |= no_argument_constructors(output)
    missing = missing_constructors(registrars, constructors)
    for name in registrars:
        print(("MISSING  " if name in missing else "ok       ") + name)
    if missing:
        print(
            "\nR8 removed the no-argument constructor of these registrars, so their library crashes the release build "
            "when it is first used. Keep them in app/proguard-rules.pro.",
            file=sys.stderr,
        )
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
