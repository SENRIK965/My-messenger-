#!/bin/bash
set -e

echo "== Устанавливаю JDK 17 и утилиты =="
sudo apt-get update -y
sudo apt-get install -y openjdk-17-jdk unzip wget

echo "== Скачиваю Android SDK command-line tools =="
export ANDROID_HOME="$HOME/android-sdk"
mkdir -p "$ANDROID_HOME/cmdline-tools"
cd "$ANDROID_HOME/cmdline-tools"

if [ ! -d "latest" ]; then
  wget -q https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip -O cmdline-tools.zip
  unzip -q cmdline-tools.zip
  rm cmdline-tools.zip
  mv cmdline-tools latest
fi

export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"

echo "== Принимаю лицензии и ставлю платформу/build-tools =="
yes | sdkmanager --sdk_root="$ANDROID_HOME" --licenses > /dev/null || true
sdkmanager --sdk_root="$ANDROID_HOME" "platform-tools" "platforms;android-34" "build-tools;34.0.0"

echo "sdk.dir=$ANDROID_HOME" > local.properties 2>/dev/null || true

# Возвращаемся в корень проекта (скрипт должен запускаться из корня проекта)
cd - > /dev/null 2>&1 || true
PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$PROJECT_ROOT"
echo "sdk.dir=$ANDROID_HOME" > local.properties

echo "== Ставлю Gradle и генерирую wrapper =="
if ! command -v gradle &> /dev/null; then
  wget -q https://services.gradle.org/distributions/gradle-8.7-bin.zip -O /tmp/gradle.zip
  sudo unzip -q /tmp/gradle.zip -d /opt
  export PATH="/opt/gradle-8.7/bin:$PATH"
fi

gradle wrapper --gradle-version 8.7

echo "== Собираю debug APK =="
./gradlew assembleDebug

echo ""
echo "================================================="
echo "Готово! APK находится здесь:"
echo "$PROJECT_ROOT/app/build/outputs/apk/debug/app-debug.apk"
echo "================================================="
