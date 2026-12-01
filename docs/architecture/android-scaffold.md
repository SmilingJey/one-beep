# Устройство Android-каркаса

Общая Android-основа One Beep. Начальный этап описан в [требованиях каркаса](../requirements/android-scaffold.md), текущая логика — в [архитектуре таймеров](timers.md), выбор стека — в [ADR 0001](decisions/0001-native-android.md).

```mermaid
flowchart LR
    launcher[Android Launcher] --> activity[MainActivity]
    activity --> app[OneBeepApp]
    app --> theme[OneBeepTheme]
    theme --> screens[Форма и список таймеров]
```

| Путь | Назначение |
| --- | --- |
| `app/src/main/AndroidManifest.xml` | Стартовая Activity, receivers таймеров и восстановления, разрешения и отключённое резервное копирование |
| `app/src/main/java/io/github/smilingjey/onebeep/MainActivity.kt` | Вход Android и подключение Compose |
| `app/src/main/java/io/github/smilingjey/onebeep/ui/TimerScreens.kt` | Корневой composable, форма и список |
| `app/src/main/java/io/github/smilingjey/onebeep/ui/DurationWheel.kt` | Циклический барабан длительности с инерцией и фиксацией по центру |
| `app/src/main/java/io/github/smilingjey/onebeep/ui/theme/Theme.kt` | Светлая и тёмная цветовые схемы |
| `app/src/main/res/` | Имя приложения, платформенная тема и адаптивный значок |
| `gradle/` | Каталог версий и Wrapper |
| `scripts/android-env.ps1` | Проверка и настройка JDK/SDK в текущем PowerShell |

Итоговый манифест также содержит стандартные компоненты AndroidX (инициализация, установка профиля производительности и внутреннее signature-разрешение). Собственные данные, модель и системные границы описаны в архитектуре таймеров.

Инструкции сборки и проверки — в [руководстве разработчика](../guides/development.md).
