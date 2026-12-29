# musicode · Полная переработка

Новая версия разрабатывается отдельно в [rewrite](rewrite). [Тестовый APK 0.9.1](musicode-0.9.1-dev.apk) · [Снимки 0.9.1](design/v091/) · [APK 0.9.0](musicode-0.9.0-dev.apk) · [Снимки 0.9.0](design/v090/) · [APK 0.8.2](musicode-0.8.2-dev.apk) · [Сравнение с макетом](design/v082/compare.html) · [APK 0.8.1](musicode-0.8.1-dev.apk) · [APK 0.8](musicode-0.8-dev.apk) · [APK 0.7](musicode-0.7-dev.apk) · [APK 0.6](musicode-0.6-dev.apk) · [APK 0.5](musicode-0.5-dev.apk) · [APK 0.4](musicode-0.4-dev.apk) · [APK 0.3](musicode-0.3-dev.apk) · [APK 0.2](musicode-0.2-dev.apk). Сборка из папки Codex после подключения env.ps1 — gradle.bat -p musicplayer/rewrite :core:verifyModel :app:assembleDebug. Утверждён [интерактивный макет](design/v2/index.html). Это демонстрация без звука. Каждый экран обзора независим, для сквозной навигации пользуйся кнопками внутри одного телефона.

[ТЗ](docs/SPEC.md) · [Архитектура](docs/ARCHITECTURE.md) · [Этапы](docs/ROADMAP.md)

Старый проект в корне и APK относятся к v0.1. Ниже сохранена инструкция для неё.
# musicode 0.1

Локальный аудиоплеер для Android 8 и выше. Плеер ищет записи, отмеченные Android как музыка. Файлы не изменяются. Настройки и избранное сохраняются на устройстве.

## Сборка на этом компьютере

Из папки Codex в PowerShell

```powershell
. .\musicode-tools\env.ps1
gradle.bat -p musicplayer assembleDebug --max-workers=3
```

На другом компьютере нужны JDK 17 и Android SDK 35. В каталоге проекта запусти gradlew.bat assembleDebug.

## Проверка на телефоне

1. Разрешить доступ к музыке. Проверить список, обложки и поиск по исполнителю и альбому.
2. Запустить трек, перемотать и сменить трек в очереди. Добавить в избранное.
3. Заблокировать экран и проверить управление. Проверить паузу при отключении наушников.
4. Сменить тему и язык во время воспроизведения. Проверить сохранение после повторного открытия.
5. В настройках открыть канал @musicodeplayer. Для просмотра канала нужен Telegram или браузер с интернетом.
6. В режиме полёта проверить воспроизведение локальных файлов.

Эквалайзер, виджеты и умное перемешивание запланированы на следующие версии.













## Сборка из GitHub

APK из ссылок выше хранятся локально. Установите JDK 17 и Android SDK, задайте ANDROID_HOME. Из корня проекта в Windows выполните `.\gradlew.bat -p rewrite :core:verifyModel :app:assembleDebug`.
