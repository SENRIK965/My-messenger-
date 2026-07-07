#!/bin/bash
# Заходим в папку с проектом
cd MyMessenger

# Автоматом меняем древнюю версию 25.0.2 на рабочую 34.0.0 во всех файлах настроек
find . -name "build.gradle*" -exec sed -i 's/25.0.2/34.0.0/g' {} +

# Даем права и собираем
chmod +x gradlew
./gradlew assembleDebug
