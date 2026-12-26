import type { AndroidProjectFile } from '../types/gsm';

export const CONFIG_AND_RESOURCE_FILES: AndroidProjectFile[] = [
  {
    path: 'settings.gradle.kts',
    language: 'gradle',
    group: 'Gradle и сборка',
    description: 'Конфигурация репозиториев и модулей Android Studio проекта Garage Controller',
    content: `pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\\\.android.*")
                includeGroupByRegex("com\\\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "GarageController"
include(":app")
`,
  },
  {
    path: 'build.gradle.kts',
    language: 'gradle',
    group: 'Gradle и сборка',
    description: 'Корневой файл сборки Gradle с плагинами Android, Kotlin и Compose',
    content: `plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
`,
  },
  {
    path: 'gradle.properties',
    language: 'properties',
    group: 'Gradle и сборка',
    description: 'Параметры JVM, AndroidX и оптимизации Kotlin',
    content: `org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
android.useAndroidX=true
kotlin.code.style=official
android.nonTransitiveRClass=true
`,
  },
  {
    path: 'gradle/wrapper/gradle-wrapper.properties',
    language: 'properties',
    group: 'Gradle и сборка',
    description: 'Версия Gradle Wrapper (совместима с Android Studio Ladybug / Meerkat)',
    content: `distributionBase=GRADLE_USER_HOME
distributionPath=wrapper/dists
distributionUrl=https\\://services.gradle.org/distributions/gradle-8.10.2-bin.zip
networkTimeout=10000
validateDistributionUrl=true
zipStoreBase=GRADLE_USER_HOME
zipStorePath=wrapper/dists
`,
  },
  {
    path: 'gradle/libs.versions.toml',
    language: 'toml',
    group: 'Gradle и сборка',
    description: 'Каталог версий зависимостей (AGP 8.7, Kotlin 2.0.21, Compose BOM)',
    content: `[versions]
agp = "8.7.3"
kotlin = "2.0.21"
coreKtx = "1.15.0"
lifecycleRuntimeKtx = "2.8.7"
activityCompose = "1.9.3"
composeBom = "2024.12.01"
datastorePreferences = "1.1.1"
coroutinesAndroid = "1.9.0"
materialIconsExtended = "1.7.6"

[libraries]
androidx-core-ktx = { group = "androidx.core", name = "core-ktx", version.ref = "coreKtx" }
androidx-lifecycle-runtime-ktx = { group = "androidx.lifecycle", name = "lifecycle-runtime-ktx", version.ref = "lifecycleRuntimeKtx" }
androidx-lifecycle-viewmodel-compose = { group = "androidx.lifecycle", name = "lifecycle-viewmodel-compose", version.ref = "lifecycleRuntimeKtx" }
androidx-lifecycle-runtime-compose = { group = "androidx.lifecycle", name = "lifecycle-runtime-compose", version.ref = "lifecycleRuntimeKtx" }
androidx-activity-compose = { group = "androidx.activity", name = "activity-compose", version.ref = "activityCompose" }
androidx-compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "composeBom" }
androidx-ui = { group = "androidx.compose.ui", name = "ui" }
androidx-ui-graphics = { group = "androidx.compose.ui", name = "ui-graphics" }
androidx-ui-tooling = { group = "androidx.compose.ui", name = "ui-tooling" }
androidx-ui-tooling-preview = { group = "androidx.compose.ui", name = "ui-tooling-preview" }
androidx-material3 = { group = "androidx.compose.material3", name = "material3" }
androidx-material-icons-extended = { group = "androidx.compose.material", name = "material-icons-extended", version.ref = "materialIconsExtended" }
androidx-datastore-preferences = { group = "androidx.datastore", name = "datastore-preferences", version.ref = "datastorePreferences" }
kotlinx-coroutines-android = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-android", version.ref = "coroutinesAndroid" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
`,
  },
  {
    path: 'app/build.gradle.kts',
    language: 'gradle',
    group: 'Gradle и сборка',
    description: 'Конфигурация модуля :app (minSdk 26, targetSdk 35, Compose, DataStore)',
    content: `plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "ru.garagecontroller.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "ru.garagecontroller.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.1.0-dtmf1250"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    debugImplementation(libs.androidx.ui.tooling)
}
`,
  },
  {
    path: 'app/proguard-rules.pro',
    language: 'pro',
    group: 'Gradle и сборка',
    description: 'Правила R8 / ProGuard для сохранения Telecom-служб и моделей',
    content: `-keep class ru.garagecontroller.app.telecom.GarageInCallService { *; }
-keep class ru.garagecontroller.app.model.** { *; }
`,
  },
  {
    path: 'app/src/main/AndroidManifest.xml',
    language: 'xml',
    group: 'Манифест и ресурсы',
    description: 'Разрешения GSM, Telecom intent-фильтры для роли звонилки по умолчанию и GarageInCallService',
    content: `<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-feature
        android:name="android.hardware.telephony"
        android:required="true" />

    <!-- Обычные GSM-вызовы и чтение состояния телефонного соединения -->
    <uses-permission android:name="android.permission.CALL_PHONE" />
    <uses-permission android:name="android.permission.READ_PHONE_STATE" />
    <uses-permission android:name="android.permission.ANSWER_PHONE_CALLS" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_PHONE_CALL" />

    <application
        android:name=".GarageControllerApp"
        android:allowBackup="false"
        android:dataExtractionRules="@xml/data_extraction_rules"
        android:fullBackupContent="@xml/backup_rules"
        android:icon="@mipmap/ic_launcher"
        android:label="@string/app_name"
        android:roundIcon="@mipmap/ic_launcher"
        android:supportsRtl="true"
        android:theme="@style/Theme.GarageController">

        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:launchMode="singleTop"
            android:showWhenLocked="true"
            android:turnScreenOn="true"
            android:screenOrientation="portrait"
            android:theme="@style/Theme.GarageController">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>

            <!-- Необходимые фильтры для роли приложения телефона по умолчанию (ROLE_DIALER) -->
            <intent-filter>
                <action android:name="android.intent.action.DIAL" />
                <category android:name="android.intent.category.DEFAULT" />
            </intent-filter>
            <intent-filter>
                <action android:name="android.intent.action.DIAL" />
                <category android:name="android.intent.category.DEFAULT" />
                <data android:scheme="tel" />
            </intent-filter>
            <intent-filter>
                <action android:name="android.intent.action.VIEW" />
                <action android:name="android.intent.action.DIAL" />
                <category android:name="android.intent.category.DEFAULT" />
                <category android:name="android.intent.category.BROWSABLE" />
                <data android:scheme="tel" />
            </intent-filter>
        </activity>

        <!-- Telecom InCallService: предоставляет доступ к Call.playDtmfTone() и stopDtmfTone() -->
        <service
            android:name=".telecom.GarageInCallService"
            android:exported="true"
            android:permission="android.permission.BIND_INCALL_SERVICE">
            <meta-data
                android:name="android.telecom.IN_CALL_SERVICE_UI"
                android:value="true" />
            <intent-filter>
                <action android:name="android.telecom.InCallService" />
            </intent-filter>
        </service>
    </application>
</manifest>
`,
  },
  {
    path: 'app/src/main/res/values/strings.xml',
    language: 'xml',
    group: 'Манифест и ресурсы',
    description: 'Строковые ресурсы приложения',
    content: `<resources>
    <string name="app_name">Garage Controller</string>
</resources>
`,
  },
  {
    path: 'app/src/main/res/values/colors.xml',
    language: 'xml',
    group: 'Манифест и ресурсы',
    description: 'Базовые цвета темы',
    content: `<resources>
    <color name="gsm_surface">#F4F6F8</color>
    <color name="gsm_primary">#1D4ED8</color>
    <color name="gsm_danger">#B91C1C</color>
    <color name="gsm_active">#15803D</color>
</resources>
`,
  },
  {
    path: 'app/src/main/res/values/themes.xml',
    language: 'xml',
    group: 'Манифест и ресурсы',
    description: 'Стартовая тема Android до инициализации Compose',
    content: `<resources>
    <style name="Theme.GarageController" parent="android:Theme.Material.Light.NoActionBar">
        <item name="android:statusBarColor">@color/gsm_surface</item>
        <item name="android:windowLightStatusBar">true</item>
    </style>
</resources>
`,
  },
  {
    path: 'app/src/main/res/xml/backup_rules.xml',
    language: 'xml',
    group: 'Манифест и ресурсы',
    description: 'Запрет облачного резервного копирования настроек',
    content: `<?xml version="1.0" encoding="utf-8"?>
<full-backup-content>
    <exclude domain="file" path="datastore/" />
</full-backup-content>
`,
  },
  {
    path: 'app/src/main/res/xml/data_extraction_rules.xml',
    language: 'xml',
    group: 'Манифест и ресурсы',
    description: 'Правила переноса данных Android 12+',
    content: `<?xml version="1.0" encoding="utf-8"?>
<data-extraction-rules>
    <cloud-backup>
        <exclude domain="file" path="datastore/" />
    </cloud-backup>
    <device-transfer>
        <exclude domain="file" path="datastore/" />
    </device-transfer>
</data-extraction-rules>
`,
  },
  {
    path: 'app/src/main/res/drawable/ic_launcher_background.xml',
    language: 'xml',
    group: 'Манифест и ресурсы',
    description: 'Фон иконки приложения',
    content: `<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#0F172A"
        android:pathData="M0,0h108v108h-108z" />
</vector>
`,
  },
  {
    path: 'app/src/main/res/drawable/ic_launcher_foreground.xml',
    language: 'xml',
    group: 'Манифест и ресурсы',
    description: 'Векторный символ Garage Controller для иконки запуска',
    content: `<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#FFFFFF"
        android:pathData="M34,36h10v10h-10zM49,36h10v10h-10zM64,36h10v10h-10zM34,51h10v10h-10zM49,51h10v10h-10zM64,51h10v10h-10zM49,66h10v10h-10z" />
    <path
        android:fillColor="#3B82F6"
        android:pathData="M34,66h10v10h-10zM64,66h10v10h-10z" />
</vector>
`,
  },
  {
    path: 'app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml',
    language: 'xml',
    group: 'Манифест и ресурсы',
    description: 'Адаптивная иконка Android 8.0+',
    content: `<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
</adaptive-icon>
`,
  },
  {
    path: '.github/workflows/build-apk.yml',
    language: 'yaml',
    group: 'CI и документация',
    description: 'Автоматическая облачная сборка Debug APK через GitHub Actions',
    content: `name: Build Garage Controller APK

on:
  workflow_dispatch:
  push:
    branches: [ main ]

jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - name: Checkout repository
        uses: actions/checkout@v6

      - name: Setup JDK 17
        uses: actions/setup-java@v5
        with:
          distribution: temurin
          java-version: '17'

      - name: Setup Android SDK
        uses: android-actions/setup-android@v4

      - name: Setup Gradle
        uses: gradle/actions/setup-gradle@v6
        with:
          gradle-version: 8.10.2

      - name: Build Debug APK
        run: gradle assembleDebug --no-daemon

      - name: Upload Debug APK
        uses: actions/upload-artifact@v7
        with:
          name: garage-controller-debug-apk
          path: app/build/outputs/apk/debug/app-debug.apk
`,
  },
  {
    path: 'README.md',
    language: 'markdown',
    group: 'CI и документация',
    description: 'Полная инструкция по сборке, настройке роли телефона и проверке Garage Controller на смартфоне',
    content: `# Garage Controller (ОВЕН ПМ01 / SIM800)

Android-приложение для дистанционного управления оборудованием гаража через обычный сотовый GSM-вызов и тональные сигналы DTMF.
Существующая программа ПМ01, логика ПЛК и голосовое меню не изменяются.

## Возможности

- Обычный голосовой GSM-вызов без VoIP, SIP и интернета.
- Интеграция с Android Telecom API (\`InCallService\`, \`Call.playDtmfTone()\`, \`Call.stopDtmfTone()\`).
- Один номер телефона контроллера в настройках (DataStore).
- **Ввод PIN-кода доступен до официального ответа контроллера** (во время набора/ожидания ответа и в активном вызове) — момент ввода отслеживается пользователем по голосовому ответу в динамике.
- Защита от случайного двойного нажатия при отправке DTMF (Mutex + длительность тона 1250 мс и пауза 200 мс).
- Основное меню: \`1\`, \`2\`, \`3\`, \`4\`, \`5\`, \`6\`, \`7\`, \`9\` (выделенная кнопка «Выключить всё»), \`0\`, \`*\`, \`#\`.
- Маскированный ввод PIN без автоматического \`#\`, без локальной проверки и без сохранения.
- Меню после авторизации: \`1\` (дверь), \`2\` (ворота), \`3\` (полное открытие ворот), \`*\` (смена PIN), \`0\` (отмена).

## Важное ограничение Android

Для доступа к \`InCallService\` и методам \`Call.playDtmfTone()\` / \`Call.stopDtmfTone()\` приложению необходима роль **«Приложение телефона по умолчанию» (\`ROLE_DIALER\`)**.

## Сборка APK через GitHub Actions

В репозитории добавлен workflow \`.github/workflows/build-apk.yml\`. После отправки кода в ветку \`main\` GitHub автоматически соберёт и сохранит артефакт \`garage-controller-debug-apk\`.

## Локальная сборка в Android Studio

1. Откройте папку проекта в Android Studio Ladybug (2024.2+) с JDK 17 и Android SDK 35.
2. Выполните:
   \`\`\`bash
   ./gradlew assembleDebug
   \`\`\`
3. Готовый APK: \`app/build/outputs/apk/debug/app-debug.apk\`
`,
  },
];
