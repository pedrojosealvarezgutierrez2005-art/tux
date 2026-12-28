#!/usr/bin/env bash
# Rebuild the toolchain in /tmp: JDK 17, Android command line tools, SDK 37 and Gradle 8.13.
set -euo pipefail
export DEBIAN_FRONTEND=noninteractive

echo "== JDK =="
if [ ! -d /tmp/jdk ]; then
  mkdir -p /tmp/jdk
  curl -fsSL -o /tmp/jdk.tar.gz "https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse"
  tar -xzf /tmp/jdk.tar.gz -C /tmp/jdk --strip-components=1
  rm /tmp/jdk.tar.gz
fi
export JAVA_HOME=/tmp/jdk
export PATH=/tmp/jdk/bin:$PATH
java -version

echo "== Android tools =="
if [ ! -d /tmp/android-sdk/cmdline-tools/latest ]; then
  mkdir -p /tmp/android-sdk/cmdline-tools
  curl -fsSL -o /tmp/clt.zip "https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"
  unzip -q /tmp/clt.zip -d /tmp/android-sdk/cmdline-tools
  mv /tmp/android-sdk/cmdline-tools/cmdline-tools /tmp/android-sdk/cmdline-tools/latest
  rm /tmp/clt.zip
fi
export ANDROID_HOME=/tmp/android-sdk
export PATH=/tmp/android-sdk/cmdline-tools/latest/bin:$PATH
yes | sdkmanager --sdk_root=/tmp/android-sdk --licenses > /dev/null || true
sdkmanager --sdk_root=/tmp/android-sdk "platform-tools" "platforms;android-37.2" "build-tools;37.0.0"

echo "== Gradle =="
if [ ! -d /tmp/gradle-dist/gradle-8.13 ]; then
  mkdir -p /tmp/gradle-dist
  curl -fsSL -o /tmp/gradle.zip "https://services.gradle.org/distributions/gradle-8.13-bin.zip"
  unzip -q /tmp/gradle.zip -d /tmp/gradle-dist
  rm /tmp/gradle.zip
fi
echo "== LISTO =="
