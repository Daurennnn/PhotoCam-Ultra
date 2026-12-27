#!/usr/bin/env python3
"""Finds Android calls newer than minSdk that are not behind an SDK_INT check, and manifest / package problems
that would stop PhotoCam Ultra on other phones. Usage: check_compat.py [min_sdk]   (run after build.sh; exit 1 = problem)"""
import re, subprocess, sys, zipfile, os
import xml.etree.ElementTree as ET
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SDK = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or "/opt/android-sdk"
JAR = os.path.join(ROOT, "build/classes.jar"); APK = os.path.join(ROOT, "build/PhotoCamUltra.apk")
problems, notes = [], []

build = open(os.path.join(ROOT, "build.sh")).read()
MIN = int(sys.argv[1]) if len(sys.argv) > 1 else int(re.search(r"--min-sdk-version (\d+)", build).group(1))
if MIN > 29: problems.append(f"minSdk is {MIN}: Android 10 phones can't install this any more")

api = {}
for c in ET.parse(f"{SDK}/platforms/android-35/data/api-versions.xml").getroot().iter("class"):
    members = {m.get("name"): int(float(m.get("since", c.get("since", "1")))) for m in c if m.tag in ("method", "field")}
    parents = [m.get("name") for m in c if m.tag in ("extends", "implements")]
    api[c.get("name")] = (int(float(c.get("since", "1"))), members, parents)
def since(cls, member, seen=()):
    if cls not in api or cls in seen: return None
    s, members, parents = api[cls]
    if member in members: return max(s, members[member])
    found = [x for x in (since(p, member, seen + (cls,)) for p in parents) if x]
    return max(s, min(found)) if found else s

names = [n[:-6].replace("/", ".") for n in zipfile.ZipFile(JAR).namelist() if n.endswith(".class")]
out = subprocess.run(["javap", "-c", "-p", "-cp", JAR, *names], capture_output=True, text=True).stdout
cls = method = ""; body = []; calls = 0
def flush():
    global calls
    guarded = any("SDK_INT" in l for l in body)
    for l in body:
        m = re.search(r"// (?:Interface)?(Method|Field) ([\w/$]+)\.(\"?<?[\w$]+>?\"?):(\S+)", l)
        if not m or not m.group(2).startswith("android/"): continue
        calls += 1
        name = m.group(3).strip('"'); key = name + m.group(4) if m.group(1) == "Method" else name
        s = since(m.group(2), key)
        if s and s > MIN:
            t = f"API {s}: {m.group(2)}.{name}  in {cls} {method}"
            (notes if guarded else problems).append(t)
for line in out.splitlines():
    if re.match(r"^\S.*(class|interface) ", line): flush(); body = []; cls = re.search(r"(?:class|interface) (\S+)", line).group(1); method = ""
    elif re.match(r"^  \S.*;$", line): flush(); body = []; method = line.strip()
    else: body.append(line)
flush()

man = open(os.path.join(ROOT, "app/src/main/AndroidManifest.xml")).read()
A = "{http://schemas.android.com/apk/res/android}"
for f in ET.fromstring(man).iter("uses-feature"):
    if f.get(A + "required", "true") == "true" and f.get(A + "name") != "android.hardware.camera.any":
        problems.append("manifest requires " + str(f.get(A + "name")))
libs = [n for n in zipfile.ZipFile(APK).namelist() if n.startswith("lib/")]
if libs and not {"arm64-v8a", "armeabi-v7a"} <= {n.split("/")[1] for n in libs}: problems.append("native code missing for some processors")

print(f"Android {MIN}+ check: {calls} Android calls, {len(set(notes))} newer ones behind a version check")
for p in sorted(set(problems)): print("  PROBLEM", p)
print("FAIL" if problems else "OK"); sys.exit(1 if problems else 0)
