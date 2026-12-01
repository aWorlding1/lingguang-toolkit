#!/usr/bin/env python3
"""Build the per-target template variants embedded in the app.

RETIRED in v1.12.0: the player shell is now built from source
(shell/, one module built with -PshellTargetSdk=28|34|35|36; see
docs/shell-spec.md and ./build.sh build-shell-templates). This script
is kept only to rebuild the legacy binary variants for reference
(their outputs live in shell/legacy-templates/). Do not use it to
produce live templates.

The Kotlin on-device packager (core/.../apk/ApkPackager.kt) does zip-level
surgery on ONE template APK: it renames the package in AXML + arsc, strips
permissions, swaps the icon and the webapp, then signs. It cannot do the
targetSdk work on-device (that needs smali/dex edits and manifest
`android:exported` flags), so the targetSdk variants are pre-built HERE,
on this VM, with the already-verified desktop flow
(~/workspace/custom-skills/lingguang_flash_extract/scripts/build_apk.py)
and embedded as app assets:

  template-sq.apk   targetSdk 28 (the original template, NOT rebuilt —
                    the default path keeps the exact bytes v1.0.0/v1.1.0
                    shipped)
  template-34.apk  targetSdk 34 (FLAG_IMMUTABLE, exported flags,
                    registerReceiver 3-arg guarded rewrite)
  template-35.apk  targetSdk 35 (same patches as 34)
  template-36.apk  targetSdk 36 (same patches as 34/35 + the
                    OnBackInvokedCallback back-button migration)

Per variant the script does exactly what build_apk.py --target-sdk=N
does, minus the per-app parts (no package rename, no version/label,
no bundle swap — the Kotlin packager does those on-device):
  1. apktool decode of template-sq.apk (fresh decode each run)
  2. apktool.yml sdkInfo.targetSdkVersion -> N
  3. decoded AndroidManifest.xml: android:exported="true" on the
     launcher activity (mt.webapp.setwebapp) and the DOWNLOAD_COMPLETE
     receiver (mt.webapp.document) — mandatory at targetSdk >= 31
  4. apply_target_sdk_smali() from build_apk.py (PendingIntent
     FLAG_IMMUTABLE, registerReceiver guarded rewrite, and for 36 the
     back-callback migration — all with exact-count anchors, refusing
     to half-patch)
  5. delete res/values/mipmaps.xml + add a placeholder
     res/mipmap-xxxhdpi/icon.png (aapt2 rejects the template's dummy
     <item type="mipmap" name="icon">false</item>; the Kotlin packager
     replaces this icon with the bundle cover whenever one exists)
  6. apktool rebuild -> app/src/main/assets/template-<N>.apk

Verification (printed at the end, and re-checked by
core MultiTargetTest on every build):
  * aapt2 dump badging: package still com.template.lingguang,
    targetSdkVersion == N, minSdkVersion 21
  * apktool decode round-trip of the rebuilt variant: the smali
    markers are present (const 0xc000000, 3-arg registerReceiver,
    BackCallback + handleBack for 36)
  * resources.arsc package chunk is still
    com.template.lingguang.atrbfac (apktool's renameManifestPackage
    handling preserves it) so ApkPackager's arsc patch still applies

Deliberately NOT fixed here (same as the desktop flow):
POST_NOTIFICATIONS (33+) and scoped storage — see README.md.

Usage: python3 tools/build_template_variants.py [--targets 34,35,36]
Requires: apktool 2.11.1 jar at ~/workspace/tools/android/apktool.jar
(or ~/workspace/tools/dl/apktool_2.11.1.jar), JDK 21, aapt2 from the
offline toolchain build-tools 36.0.0. No network is used.
"""
import re
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
ASSETS = PROJECT / "app" / "src" / "main" / "assets"
TEMPLATE = ASSETS / "template-sq.apk"
WORK = PROJECT / "work" / "template-variants"
SKILL_SCRIPTS = Path.home() / "workspace" / "custom-skills" / \
    "lingguang_flash_extract" / "scripts"
ANDROID_NS = "http://schemas.android.com/apk/res/android"
BT = Path.home() / "workspace" / "tools" / "AndroidToolchainOffline" / \
    "payload" / "Android" / "Sdk" / "build-tools" / "36.0.0"

sys.path.insert(0, str(SKILL_SCRIPTS))
from build_apk import apply_target_sdk_smali  # noqa: E402


def run(cmd, **kw):
    print("+", " ".join(str(c) for c in cmd))
    r = subprocess.run(cmd, capture_output=True, text=True, **kw)
    if r.returncode != 0:
        print(r.stdout[-3000:])
        print(r.stderr[-3000:])
        raise RuntimeError(f"command failed: {cmd[0]}")
    return r


def find_apktool_jar():
    for cand in (Path.home() / "workspace" / "tools" / "android" / "apktool.jar",
                 Path.home() / "workspace" / "tools" / "dl" / "apktool_2.11.1.jar"):
        if cand.is_file():
            return cand
    raise SystemExit("apktool jar not found under ~/workspace/tools/")


def arsc_package_name(apk_path):
    """Package-chunk name from resources.arsc (same layout as Arsc.kt)."""
    import zipfile
    with zipfile.ZipFile(apk_path) as z:
        arsc = z.read("resources.arsc")
    import struct
    off = struct.unpack_from("<H", arsc, 2)[0]
    names = []
    while off < len(arsc):
        ctype = struct.unpack_from("<H", arsc, off)[0]
        size = struct.unpack_from("<I", arsc, off + 4)[0]
        if ctype == 0x0200:
            raw = arsc[off + 12: off + 12 + 256]
            names.append(raw.decode("utf-16-le").split("\x00")[0])
        off += size
    return names


def build_variant(apktool_jar, java, decode_base, target, prefix):
    decode_dir = WORK / f"{prefix}decode-{target}"
    if decode_dir.exists():
        shutil.rmtree(decode_dir)
    shutil.copytree(decode_base, decode_dir)

    # 2. apktool.yml targetSdkVersion
    yml = decode_dir / "apktool.yml"
    text = yml.read_text(encoding="utf-8")
    new, n = re.subn(r"(sdkInfo:\n  minSdkVersion: \d+\n  targetSdkVersion: )\d+",
                     rf"\g<1>{target}", text)
    assert n == 1, f"apktool.yml sdkInfo anchor not found (target {target})"
    yml.write_text(new, encoding="utf-8")

    # 3. android:exported on launcher activity + receiver
    manifest = decode_dir / "AndroidManifest.xml"
    tree = ET.parse(manifest)
    root = tree.getroot()
    exported = 0
    for activity in root.findall(".//activity"):
        if activity.get(f"{{{ANDROID_NS}}}name") == "mt.webapp.setwebapp":
            activity.set(f"{{{ANDROID_NS}}}exported", "true")
            exported += 1
    for receiver in root.findall(".//receiver"):
        if receiver.get(f"{{{ANDROID_NS}}}name") == "mt.webapp.document":
            receiver.set(f"{{{ANDROID_NS}}}exported", "true")
            exported += 1
    assert exported == 2, f"expected 2 exported edits, got {exported}"
    tree.write(manifest, encoding="utf-8", xml_declaration=True)

    # 5. dummy mipmap item -> real placeholder icon (aapt2 rejects the dummy)
    bogus = decode_dir / "res" / "values" / "mipmaps.xml"
    if bogus.exists():
        bogus.unlink()
    from PIL import Image
    icon_dir = decode_dir / "res" / "mipmap-xxxhdpi"
    icon_dir.mkdir(parents=True, exist_ok=True)
    Image.new("RGB", (512, 512), (24, 4, 70)).save(icon_dir / "icon.png")

    # 4. smali patches (order matters inside: back-callback first for 36)
    apply_target_sdk_smali(decode_dir, target)

    # 6. rebuild
    out = ASSETS / f"{prefix}{target}.apk"
    run([str(java), "-jar", str(apktool_jar), "b", str(decode_dir),
         "-o", str(out), "--force"])
    return out


def verify_variant(apktool_jar, java, apk_path, target, prefix):
    aapt2 = BT / "aapt2"
    r = run([str(aapt2), "dump", "badging", str(apk_path)])
    badging = r.stdout + r.stderr
    assert f"targetSdkVersion:'{target}'" in badging, \
        f"{apk_path}: badging lacks targetSdk {target}:\n{badging[:2000]}"
    assert "name='com.template.lingguang'" in badging, \
        f"{apk_path}: package changed:\n{badging[:500]}"
    assert "minSdkVersion:'21'" in badging
    names = arsc_package_name(apk_path)
    assert names == ["com.template.lingguang.atrbfac"], \
        f"{apk_path}: arsc package changed: {names}"
    # smali round-trip: decode the rebuilt variant and grep the markers
    rt = WORK / f"{prefix}roundtrip-{target}"
    if rt.exists():
        shutil.rmtree(rt)
    run([str(java), "-jar", str(apktool_jar), "d", str(apk_path),
         "-o", str(rt), "--force"])
    smali = (rt / "smali" / "mt" / "webapp" / "setwebapp.smali").read_text()
    assert "const/high16 v2, 0xc000000" in smali, "FLAG_IMMUTABLE missing"
    assert "const/high16 v2, 0x8000000" not in smali, "old PendingIntent const survived"
    assert smali.count("registerReceiver(Landroid/content/BroadcastReceiver;"
                       "Landroid/content/IntentFilter;I)") == 2, \
        "registerReceiver 3-arg rewrite missing"
    if target >= 36:
        assert (rt / "smali" / "mt" / "webapp" / "setwebapp$BackCallback.smali").is_file(), \
            "BackCallback class missing"
        assert "handleBack()V" in smali, "handleBack missing"
    print(f"verified {apk_path.name}: targetSdk {target}, "
          f"arsc {names[0]}, smali markers OK "
          f"({'BackCallback OK' if target >= 36 else 'no back-callback needed'})")


def main():
    targets = [34, 35, 36]
    # --template <apk> --prefix <asset prefix>: SQ defaults to
    # template-sq.apk / "template-"; H (landscape) uses H.apk / "template-h-".
    # The 28 variant is never rebuilt: the original template APK ships as-is
    # (template-sq.apk / template-h.apk) and the Kotlin packager adds the
    # screenOrientation attribute at package time.
    template_arg = TEMPLATE
    prefix = "template-"
    if "--template" in sys.argv:
        template_arg = Path(sys.argv[sys.argv.index("--template") + 1])
    if "--prefix" in sys.argv:
        prefix = sys.argv[sys.argv.index("--prefix") + 1]
    if "--targets" in sys.argv:
        targets = [int(t) for t in
                   sys.argv[sys.argv.index("--targets") + 1].split(",")]
    java = Path.home() / "workspace" / "tools" / "AndroidToolchainOffline" / \
        "payload" / "jdk-21" / "bin" / "java"
    apktool_jar = find_apktool_jar()
    (WORK / "tmp").mkdir(parents=True, exist_ok=True)
    env = dict(**{k: v for k, v in __import__("os").environ.items()})
    env["TMPDIR"] = str(WORK / "tmp")
    env["JAVA_TOOL_OPTIONS"] = ""

    decode_base = WORK / f"{prefix}decode-base"
    if decode_base.exists():
        shutil.rmtree(decode_base)
    run([str(java), "-jar", str(apktool_jar), "d", str(template_arg),
         "-o", str(decode_base), "--force"], env=env)
    # sanity: the desktop flow's anchors must be present in this template
    smali = (decode_base / "smali" / "mt" / "webapp" / "setwebapp.smali").read_text()
    assert smali.count("const/high16 v2, 0x8000000") == 1
    assert smali.count("registerReceiver(Landroid/content/BroadcastReceiver;"
                       "Landroid/content/IntentFilter;)") == 2

    for target in targets:
        out = build_variant(apktool_jar, java, decode_base, target, prefix)
        print(f"built {out} ({out.stat().st_size} bytes)")
        verify_variant(apktool_jar, java, out, target, prefix)
    print("ALL VARIANTS OK")


if __name__ == "__main__":
    main()
