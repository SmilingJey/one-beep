# One Beep

Простое Android-приложение: пользователь задаёт время ожидания, а по его истечении приложение издаёт звуковой сигнал, который заканчивается сам. Выключать сигнал вручную не требуется.

Репозиторий: [SmilingJey/one-beep](https://github.com/SmilingJey/one-beep).

## Статус

Реализованы одноразовые и периодические таймеры, сохраняемый список, удаление и короткий системный сигнал с настройкой громкости и вибрации. При запуске открывается форма с интервалом `000:00:00` (от пяти секунд), выбором звука и необязательным комментарием. Сработавшие таймеры остаются бледными; у периодического показаны ближайшее и последнее состоявшееся срабатывания.

Поведение, фон и восстановление после перезагрузки — в [требованиях таймеров](docs/requirements/timers.md). Для точных сигналов на Android 12+ приложение предлагает выдать доступ «Будильники и напоминания». Новые таймеры используют последний выбранный системный звук; свои аудиофайлы не включаются.

## Технологический стек

Android 8.0+ (API 26), Kotlin, Jetpack Compose и Material 3. Среда сборки — JDK 21, compileSdk/targetSdk — 36. Версии библиотек и плагинов закреплены в [каталоге](gradle/libs.versions.toml), Gradle — в Wrapper. Основа — [ADR 0001](docs/architecture/decisions/0001-native-android.md), SQLite и системные alarms — [ADR 0002](docs/architecture/decisions/0002-persistent-system-timers.md).

## Быстрый старт

Откройте корень проекта в Android Studio, выберите JDK 21 для Gradle и установите Android SDK Platform 36 и Build Tools 35.0.0. Дождитесь синхронизации и запустите `app` на эмуляторе или выделенном тестовом устройстве.

В PowerShell с установленными JDK/SDK:

```powershell
# JAVA_HOME указывает на JDK 21, ANDROID_HOME — на Android SDK.
.\scripts\android-env.ps1
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`. Подробная настройка, явное указание путей и сценарии проверки — в [руководстве разработчика](docs/guides/development.md).

## Ведение проекта

- [AGENTS.md](AGENTS.md) — правила разработки, документации, проверок и Git.
- [CLAUDE.md](CLAUDE.md) — импорт общих инструкций агента.
- [docs/README.md](docs/README.md) — карта документации и точка входа.
- [backlog/README.md](backlog/README.md) — очередь работ и порядок приёмки.
- [TOOLS.md](TOOLS.md) — проверенные особенности инструментов.
- [Руководство разработчика](docs/guides/development.md) — работа с текущей обвязкой и границы доступных проверок.
