#!/bin/sh
# VM-only low-RAM build. Standard build elsewhere: ./gradlew assembleDebug
# Why direct java: JVM TCP (incl. Gradle daemon localhost) is blocked by the
# VM other_tcp policy, so the build must run IN-PROCESS. That only happens
# when client JVM args exactly match org.gradle.jvmargs and --no-daemon is
# set; the gradle launcher script adds -Xmx64m/-Xms64m and breaks the match.
# Deps come first from the local file Maven repo (scripts/fetch_deps.py).
set -e
cd "$(dirname "$0")/.."
. scripts/env.sh
echo "sdk.dir=$ANDROID_HOME" > local.properties
G="$HOME/workspace/superteam/android-toolchain/gradle-9.7.1"
exec java -Xmx1400m \
  -javaagent:"$G/lib/agents/gradle-instrumentation-agent-9.7.1.jar" \
  -cp "$G/lib/gradle-launcher-9.7.1.jar" org.gradle.launcher.GradleMain \
  --no-daemon --init-script scripts/offline-init.gradle \
  -Dorg.gradle.jvmargs="-Xmx1400m" \
  -Dkotlin.daemon.jvmargs="-Xmx800m" -Dkotlin.compiler.execution.strategy=in-process \
  --no-configuration-cache --max-workers=2 --console=plain "$@"
