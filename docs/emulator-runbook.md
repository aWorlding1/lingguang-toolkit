# Emulator runbook — 灵光打包 on-device verification on this VM

Status (2026-11-30 00:00): **TCG boot did NOT complete in 30 minutes — not viable
as configured.** Everything below is installed and preserved; the AVD keeps its
partial first-boot state (`userdata-qemu.img.qcow2`, 432 MB), so a retry resumes
first boot instead of starting over. See "What happened" at the bottom.

## Environment (verified 2026-11-29)

- VM: 4 vCPUs (1.5 shared CPUs for this cell), 7.7 GiB RAM, 94 GiB free disk.
- **No `/dev/kvm`, no `vmx`/`svm` CPU flags** — no hardware virtualization.
  The emulator only runs under TCG (software emulation) via
  `ANDROID_I_WANT_MY_TCG=yes` + `-accel off`.
- Memory is the binding constraint: `MemAvailable` was 300 MB–1.3 GB during the
  attempt (a Gradle daemon from another agent's test run held 1.1 GB for a
  while; the DLC `mod_compat` lua tests run 4 processes at ~28% CPU each).
- The emulator bumps guest RAM to **2560 MB** even when `-memory 1024` is
  passed; its RSS reached ~2.07 GB. Host swap (1 GiB) was in use.

## Installed (all under ~/workspace/tools/android-emulator-sdk/, 5.2 GB)

- Android Emulator **37.3.10** (`emulator/`)
- Platform-Tools **37.0.3** (`platform-tools/`, adb 37.0.3)
- System image `system-images;android-34;google_apis;x86_64` **rev 14**
  (API 34 = the app's targetSdk 34)
- `cmdline-tools/latest` (copied from the offline toolchain so avdmanager can
  resolve the SDK root; the offline toolchain dir itself was NOT modified)

The offline toolchain (`~/workspace/tools/AndroidToolchainOffline/`) is untouched.
Its `cmdline-tools/latest/bin/sdkmanager` + `payload/jdk-21` were used for the
install. The MITM CA truststore `~/workspace/tools/hatch-cacerts.jks` was
**stale and had to be rebuilt** (egress CA rotated 2026-11-29 22:33; rebuild
with `tools/rebuild-truststore.java` — see `build.sh`); after the rebuild, JVM
HTTPS through the proxy works. Proxy password is read live from `$https_proxy`
every time (it rotates) — never hardcoded.

Helper: `~/workspace/tools/emu-env.sh` exports `JAVA_HOME`, `NEWSDK`,
`SDKMAN`, `EMU`, `ADB` and the proxy `JAVA_TOOL_OPTIONS` (parsed live).
Checklist driver: `~/workspace/tools/emu-test.sh` (`boot|install|perms|main|
selfcheck-open|selfcheck-run|selfcheck-report|night|day|net|share-intent|
logcat-app`). Screenshots go to `lingguang-service-app/emu-shots/`.

## AVD

- Name: `lingguang-test`, in `~/.android/avd/` (config written by hand —
  `avdmanager create avd` fails here: it cannot load `devices.xml` for this
  SDK layout, with and without `--device`).
- 720x1280, 320 dpi (= 360 dp wide, matching the checklist's clipping concern),
  skin `WXGA720` copied from the toolchain's `platforms/android-36/skins/`.
- `hw.ramSize=1024`, `vm.heapSize=256`, 2 vCPUs, no audio/camera/GPS/sensors,
  `hw.gpu.mode=swiftshader_indirect`, `tag.id=google_apis`.

## Boot (the exact command)

```bash
export ANDROID_SDK_ROOT=$HOME/workspace/tools/android-emulator-sdk
export ANDROID_AVD_HOME=$HOME/.android/avd
export ANDROID_I_WANT_MY_TCG=yes
$ANDROID_SDK_ROOT/emulator/emulator -avd lingguang-test -accel off \
  -no-window -no-snapshot-save -no-audio -gpu swiftshader_indirect \
  -no-boot-anim -cores 2 -memory 1024
```

Notes: `-no-window` is required (no X display; the Qt `xcb` plugin cannot
load headless). Without `ANDROID_I_WANT_MY_TCG=yes` the emulator refuses TCG
outright. First boot does one-time dexopt and is the slow part.

Wait for boot with:

```bash
$ANDROID_SDK_ROOT/platform-tools/adb wait-for-device shell getprop sys.boot_completed
# or poll: adb shell getprop sys.boot_completed  (want "1")
```

Stop cleanly via the emulator console (`python3` socket to 127.0.0.1:5554,
`auth <~/.emulator_console_auth_token>`, then `kill`).

## Checklist driver (once booted)

```bash
~/workspace/tools/emu-test.sh boot            # wait for sys.boot_completed
~/workspace/tools/emu-test.sh install         # install dist/lingguang-toolkit-1.10.0-debug.apk
~/workspace/tools/emu-test.sh perms           # POST_NOTIFICATIONS grant; MANAGE_EXTERNAL_STORAGE via appops (may not stick)
~/workspace/tools/emu-test.sh main            # launch home, screenshot 01-main-simple
~/workspace/tools/emu-test.sh selfcheck-open  # open 自检, screenshot 02
~/workspace/tools/emu-test.sh selfcheck-run   # tap 开始自检, dump verdict + 8 steps, screenshot 03
~/workspace/tools/emu-test.sh selfcheck-report# tap 分享报告, pull cache/selfcheck-report.txt via run-as
~/workspace/tools/emu-test.sh night|day       # dark/light screenshots 04/05
~/workspace/tools/emu-test.sh net             # guest network: ping + curl to cognihome.lingguang.com
~/workspace/tools/emu-test.sh share-intent    # send the exact 墨痕武道 share text via ACTION_SEND
```

Known limits: CJK typing via `adb shell input text` does not work reliably,
so the paste flow is driven via ACTION_SEND (same LinkCleaner path).
All-files access cannot be granted by `pm grant` on API 30+; `appops set
--uid … MANAGE_EXTERNAL_STORAGE allow` is attempted but may not stick — if the
app's output-folder flow needs it, grant it in the UI. Drive sync (checklist
item 9) needs a configured OAuth client + account and cannot be tested here.

## What happened on 2026-11-29 (first attempt)

- 23:06–23:23: sdkmanager install (emulator + image + platform-tools).
  Truststore rebuild required first (see above).
- 23:26–23:28: three failed boot attempts (bad `_no_skin` skin; x86_64
  requires acceleration; TCG needs `ANDROID_I_WANT_MY_TCG=yes`).
- 23:28:43: TCG boot started (`-no-window`, headless qemu).
- 23:28–23:49: guest alive — `userdata-qemu.img.qcow2` grew to 432 MB
  (first-boot writes), vCPU thread accumulating time.
- 23:49–23:58: **no userdata writes for 9 minutes**; `adb devices` stayed
  `emulator-5554 offline`; `sys.boot_completed` never set. vCPU kept
  executing at ~17% of one core (cell CPU-starved by the concurrent DLC
  `mod_compat` run); emulator RSS ~2.07 GB.
- 23:58:43: **30-minute limit reached — stopped.** Emulator killed cleanly
  via console; AVD state preserved.

## Verdict + what would be needed

TCG on this VM is **not viable for version-by-version phone testing as
configured**: a single cold boot did not reach adbd in 30 minutes, and even
if it eventually boots, every checklist step would run at ~17% CPU speed
(hours per version). What would change it:

1. **KVM** (a VM/host with `vmx`/`svm` + `/dev/kvm`) — the single biggest
   factor; with KVM this same AVD boots in 1–2 minutes.
2. More idle CPU/RAM on this VM (the concurrent DLC test run starved the
   emulator; a quiet window with 2+ free cores and 2 GB+ free RAM would help
   TCG noticeably, but it would still be slow).
3. Retry from the preserved AVD: first-boot dexopt state persists, so a
   second boot may complete faster — worth one retry when the VM is quiet,
   but do not sink more than one more 30-minute attempt into it.
4. Alternative without an emulator: a real device over adb (USB / wifi adb)
   or a cloud device farm — the checklist driver (`emu-test.sh`) works
   unchanged against any `adb` device.
