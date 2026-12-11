# ExitBell / seeker-app local toolchain (no secrets). Source: . scripts/env.sh
export JAVA_HOME="$HOME/workspace/superteam/android-toolchain/jdk"
export ANDROID_HOME="$HOME/workspace/superteam/android-toolchain/sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="$HOME/workspace/superteam/android-toolchain/gradle-home"
export ANDROID_USER_HOME="$HOME/workspace/superteam/android-toolchain/android-user"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
# Low-RAM VM defaults; pass also on gradlew CLI (see BUILD_NOTES.md) because
# template gradle.properties sets org.gradle.jvmargs=-Xmx4g
export GRADLE_OPTS="-Xmx512m"
