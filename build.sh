#!/usr/bin/env bash
# Build the lingguang-service-app with the offline toolchain.
#
# Usage: ./build.sh :core:test
#        ./build.sh assembleDebug assembleRelease
#
# Why this wrapper exists (2026-11-29, all verified on this VM):
#  1. The VM intercepts loopback TCP to dual-stack Java listeners, so the
#     Gradle daemon needs -Djava.net.preferIPv4Stack=true.
#  2. The egress proxy stalls Java's TLS 1.3 ClientHello, so the JVM needs
#     -Djdk.tls.client.protocols=TLSv1.2.
#  3. The egress proxy MITMs TLS with the "Hatch Sandbox Egress CA", so the
#     JVM needs a truststore that includes it (~/workspace/tools/
#     hatch-cacerts.jks = JDK cacerts + that CA).
#  4. The egress-proxy password ROTATES, so it is read live from
#     $https_proxy on every run and never written to any file. Do NOT put
#     proxy credentials in gradle.properties (a stale password there
#     overrides the live one and breaks downloads).
#  5. Gradle is invoked via JAVA_TOOL_OPTIONS so every JVM in the build
#     (launcher, daemon, workers) gets the same flags — gradle.properties
#     systemProp/org.gradle.jvmargs alone did not reliably reach the daemon.
set -euo pipefail
cd "$(dirname "$0")"

export JAVA_HOME=/home/hatch/workspace/tools/AndroidToolchainOffline/payload/jdk-21
export ANDROID_HOME=/home/hatch/workspace/tools/AndroidToolchainOffline/payload/Android/Sdk
export PATH="$JAVA_HOME/bin:$PATH"
# The test fixture bundle contains a Chinese-named file (提取报告.md).
# Under the POSIX locale the JVM's filename encoding (sun.jnu.encoding)
# is ASCII, so Gradle cannot even stat it. Force a UTF-8 locale.
export LC_ALL=C.UTF-8
export LANG=C.UTF-8

# The egress proxy's MITM CA ROTATES (like its password): a stale
# hatch-cacerts.jks fails PKIX with "Signature does not match" (hit
# 2026-11-29 when material:1.12.0 was first fetched — the truststore
# held the old CA cert under the same DN). Rebuild it from the system
# bundle whenever the system CA file is newer than the truststore.
# (tools/rebuild-truststore.java; the stale file is kept as
# hatch-cacerts.jks.v1-stale for reference.)
if [ -f /etc/ssl/certs/hatch-egress-ca.pem ] && [ /etc/ssl/certs/hatch-egress-ca.pem -nt /home/hatch/workspace/tools/hatch-cacerts.jks ]; then
  echo "build.sh: egress CA rotated — rebuilding hatch-cacerts.jks from the system bundle"
  "$JAVA_HOME/bin/java" "$PWD/tools/rebuild-truststore.java" "$JAVA_HOME/lib/security/cacerts" /etc/ssl/certs/hatch-egress-ca.pem /home/hatch/workspace/tools/hatch-cacerts.jks
fi

PW=$(python3 -c "import os,urllib.parse;print(urllib.parse.urlparse(os.environ['https_proxy']).password)")
export JAVA_TOOL_OPTIONS="-Djava.net.preferIPv4Stack=true -Djdk.tls.client.protocols=TLSv1.2 -Dfile.encoding=UTF-8 -Djavax.net.ssl.trustStore=/home/hatch/workspace/tools/hatch-cacerts.jks -Djavax.net.ssl.trustStorePassword=changeit -Dhttps.proxyHost=hatch-egress-proxy -Dhttps.proxyPort=3128 -Dhttps.proxyUser=hatch-runtime -Dhttps.proxyPassword=$PW -Dhttp.proxyHost=hatch-egress-proxy -Dhttp.proxyPort=3128 -Dhttp.proxyUser=hatch-runtime -Dhttp.proxyPassword=$PW -Dhttp.nonProxyHosts=localhost|127.0.0.1 -Dhttps.nonProxyHosts=localhost|127.0.0.1"
export GRADLE_OPTS="-Djava.net.preferIPv4Stack=true -Djdk.tls.client.protocols=TLSv1.2"

GRADLE_BIN=/home/hatch/workspace/tools/AndroidToolchainOffline/payload/gradle/gradle-8.14.6/bin/gradle
GRADLE_HOME_ARG=(--gradle-user-home="/home/hatch/workspace/lingguang-service-app/.gradle-home")

# v1.12.0: build the source-built player shell (shell/) for all four
# targetSdks and copy the APKs into app/src/main/assets/ as the
# packaging templates (template-sq.apk for 28, template-<N>.apk
# otherwise). A single Gradle invocation cannot build one module with
# four different targetSdks, so this loops over four invocations.
# Full from-source flow: ./build.sh build-shell-templates, then the
# normal app build (./build.sh :app:assembleDebug). Run this after
# any shell/ change, before building the app or running :core:test
# (the tests package against the assets copies).
if [ "${1:-}" = "build-shell-templates" ]; then
  for T in 28 34 35 36; do
    "$GRADLE_BIN" "${GRADLE_HOME_ARG[@]}" :shell:assembleDebug "-PshellTargetSdk=$T"
    if [ "$T" = "28" ]; then DEST="app/src/main/assets/template-sq.apk"
    else DEST="app/src/main/assets/template-$T.apk"; fi
    cp shell/build/outputs/apk/debug/shell-debug.apk "$DEST"
    echo "build-shell-templates: targetSdk $T -> $DEST ($(stat -c%s "$DEST") bytes)"
  done
  exit 0
fi

exec "$GRADLE_BIN" "${GRADLE_HOME_ARG[@]}" "$@"
