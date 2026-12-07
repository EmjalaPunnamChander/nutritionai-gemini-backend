# Original file index

Every file from the supplied archive is listed below. Generated wrappers, data and binaries are documented here rather than altered.

| File | Purpose | Documentation |
|---|---|---|
| `.gitignore` | Git exclusions for local build and IDE files. | Inline documentation added. |
| `app/.gitignore` | Git exclusions for the app module. | Inline documentation added. |
| `app/build.gradle.kts` | App build configuration, SDK, dependencies and endpoint setting. | Inline documentation added. |
| `app/src/androidTest/java/com/example/myapplication/ExampleInstrumentedTest.kt` | Generated Android instrumentation test for the application package. | Inline documentation added. |
| `app/src/main/AndroidManifest.xml` | Application metadata, Internet permission, network security, backup configuration and launcher activity. | Inline documentation added. |
| `app/src/main/assets/food_labels.csv` | Class IDs and food names consumed by FoodClassifier; unchanged to preserve parsing. | Index only; original retained. |
| `app/src/main/assets/food_model.tflite` | Original binary TensorFlow Lite food classification model; retained unchanged. | Index only; original retained. |
| `app/src/main/java/com/example/myapplication/FoodClassifier.kt` | Local TensorFlow Lite inference, image preprocessing, label mapping and heuristic ranking. | Inline documentation added. |
| `app/src/main/java/com/example/myapplication/MainActivity.kt` | Main Compose application: scanner, diary, insights, profile, local history and cloud meal analysis. | Inline documentation added. |
| `app/src/main/java/com/example/myapplication/TelegramBotWorker.kt` | Earlier Android worker: polls a localhost Mac bridge for Telegram jobs and sends replies. | Inline documentation added. |
| `app/src/main/java/com/example/myapplication/macConnection.kt` | Earlier manual result sharing via the local Mac bridge; not the deployed cloud webhook. | Inline documentation added. |
| `app/src/main/java/com/example/myapplication/ui/theme/Color.kt` | Compose theme colour definitions. | Inline documentation added. |
| `app/src/main/java/com/example/myapplication/ui/theme/Theme.kt` | Compose colour scheme, dynamic theme selection and Material theme. | Inline documentation added. |
| `app/src/main/java/com/example/myapplication/ui/theme/Type.kt` | Compose typography configuration. | Inline documentation added. |
| `app/src/main/keepRules/rules.keep` | R8 keep-rule template for release optimisation. | Inline documentation added. |
| `app/src/main/res/drawable/ic_launcher_background.xml` | Vector background artwork for launcher icon. | Inline documentation added. |
| `app/src/main/res/drawable/ic_launcher_foreground.xml` | Vector foreground artwork for launcher icon. | Inline documentation added. |
| `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` | Adaptive launcher icon configuration. | Inline documentation added. |
| `app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml` | Adaptive round launcher icon configuration. | Inline documentation added. |
| `app/src/main/res/mipmap-hdpi/ic_launcher.webp` | Launcher icon bitmap for mipmap-hdpi density; retained unchanged. | Index only; original retained. |
| `app/src/main/res/mipmap-hdpi/ic_launcher_round.webp` | Launcher icon bitmap for mipmap-hdpi density; retained unchanged. | Index only; original retained. |
| `app/src/main/res/mipmap-mdpi/ic_launcher.webp` | Launcher icon bitmap for mipmap-mdpi density; retained unchanged. | Index only; original retained. |
| `app/src/main/res/mipmap-mdpi/ic_launcher_round.webp` | Launcher icon bitmap for mipmap-mdpi density; retained unchanged. | Index only; original retained. |
| `app/src/main/res/mipmap-xhdpi/ic_launcher.webp` | Launcher icon bitmap for mipmap-xhdpi density; retained unchanged. | Index only; original retained. |
| `app/src/main/res/mipmap-xhdpi/ic_launcher_round.webp` | Launcher icon bitmap for mipmap-xhdpi density; retained unchanged. | Index only; original retained. |
| `app/src/main/res/mipmap-xxhdpi/ic_launcher.webp` | Launcher icon bitmap for mipmap-xxhdpi density; retained unchanged. | Index only; original retained. |
| `app/src/main/res/mipmap-xxhdpi/ic_launcher_round.webp` | Launcher icon bitmap for mipmap-xxhdpi density; retained unchanged. | Index only; original retained. |
| `app/src/main/res/mipmap-xxxhdpi/ic_launcher.webp` | Launcher icon bitmap for mipmap-xxxhdpi density; retained unchanged. | Index only; original retained. |
| `app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.webp` | Launcher icon bitmap for mipmap-xxxhdpi density; retained unchanged. | Index only; original retained. |
| `app/src/main/res/values/colors.xml` | XML colour resources. | Inline documentation added. |
| `app/src/main/res/values/strings.xml` | Application string resources. | Inline documentation added. |
| `app/src/main/res/values/themes.xml` | XML application theme resources. | Inline documentation added. |
| `app/src/main/res/xml/backup_rules.xml` | Android backup rule template. | Inline documentation added. |
| `app/src/main/res/xml/data_extraction_rules.xml` | Android data extraction and transfer rule template. | Inline documentation added. |
| `app/src/main/res/xml/network_security_config.xml` | Disallows cleartext generally; permits localhost and emulator host for the legacy bridge. | Inline documentation added. |
| `app/src/test/java/com/example/myapplication/ExampleUnitTest.kt` | Generated example JVM arithmetic test; not a nutrition accuracy test. | Inline documentation added. |
| `build.gradle.kts` | Root project plugin declarations. | Inline documentation added. |
| `gradle/gradle-daemon-jvm.properties` | Generated Gradle JVM toolchain configuration. | Index only; original retained. |
| `gradle/libs.versions.toml` | Central dependency and plugin version catalogue. | Inline documentation added. |
| `gradle/wrapper/gradle-wrapper.jar` | Generated binary Gradle wrapper launcher; retained unmodified. | Index only; original retained. |
| `gradle/wrapper/gradle-wrapper.properties` | Gradle wrapper distribution and download settings. | Index only; original retained. |
| `gradle.properties` | Project-wide Gradle and Kotlin build settings. | Inline documentation added. |
| `gradlew` | Generated Unix/macOS Gradle wrapper script; retained unmodified. | Index only; original retained. |
| `gradlew.bat` | Generated Windows Gradle wrapper script; retained unmodified. | Index only; original retained. |
| `settings.gradle.kts` | Gradle project settings, repositories and included app module. | Inline documentation added. |
