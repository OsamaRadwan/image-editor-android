# Dependencies and artwork

## App assets

The Stillframe launcher mark, single-stroke controls and dusk illustration are defined in this project. The editor uses Android system fonts. It bundles no font files or third-party photographs. The landscape, test screen, color chart and alpha shapes are synthetic assets created for this project. The checked-in fixtures can be regenerated with [MakeFixtures.java](../tools/MakeFixtures.java). The example edits and screenshots in this folder show generated test images. The phone examples were captured from the Stillframe app window on an HMD Skyline. They use the two landscape fixtures and editable annotations from the [phone test recipe](../tools/devicecheck/prepare.py). The app window captures exclude the phone's status and navigation bars.

The EXIF fixtures add orientation metadata to a four-color chart. Negative cases include a two-frame pixel GIF and small constructed container headers. The instrumented tests write artificial camera fields and coordinates into a test image so metadata removal can be checked without using personal images.

## Runtime inventory

[Components.txt](../app/src/main/assets/notices/Components.txt) records the 105 resolved module coordinates from the preview runtime classpath. This list includes version platforms and common or Android-specific variants that Gradle can resolve together. R8 may remove unused code. Each entry represents a resolved module.

The review used the resolved module POM files in the local Gradle cache, including the parent POM for Guava ListenableFuture. The AndroidX AARs with license files provided a matching copy of the Apache 2.0 terms. The app ships the inventory and both license texts under **Settings → Open-source licenses**.

| Components | Declared license and provenance |
| --- | --- |
| AndroidX Activity, Core, Lifecycle, Compose, Material 3, ExifInterface, DataStore and supporting AndroidX components | [Apache License 2.0](../app/src/main/assets/notices/Apache-2.0.txt), with the protobuf exception below |
| Kotlin standard libraries, coroutines, serialization, annotations, JSpecify, Guava ListenableFuture and Okio | [Apache License 2.0](../app/src/main/assets/notices/Apache-2.0.txt) |
| `androidx.datastore:datastore-preferences-external-protobuf:1.1.4` | [BSD 3-Clause notice](../app/src/main/assets/notices/Protobuf-BSD-3-Clause.txt). AndroidX [repackages protobuf-lite](https://android.googlesource.com/platform/frameworks/support/+/androidx-main/datastore/datastore-preferences-external-protobuf/build.gradle). The notice is from the [upstream protobuf license](https://github.com/protocolbuffers/protobuf/blob/v25.3/LICENSE). |

The [version catalog](../gradle/libs.versions.toml) pins the direct dependencies and build tools. For a fresh dependency report after changes, run the following from the project root.

```powershell
.\gradlew.bat :app:dependencies --configuration previewRuntimeClasspath
.\gradlew.bat :app:dependencies --configuration releaseRuntimeClasspath
```

Compare the resolved versions to the inventory. Check the new module metadata and packaged notices before distributing an updated build. This inventory covers the preview app. Complete a final review of the signed production package and any distribution-specific requirements before publication.

## Build and test tools

The wrapper scripts and JAR come from Gradle 8.11.1. The distribution checksum is pinned in [gradle-wrapper.properties](../gradle/wrapper/gradle-wrapper.properties). The wrapper JAR SHA-256 is `2db75c40782f5e8ba1fc278a5574bab070adccb2d21ca5a6e5ed840888448046`. See the [Gradle checksum registry](https://gradle.org/release-checksums/) and [Gradle license](https://github.com/gradle/gradle/blob/v8.11.1/LICENSE).

Android SDK tools, the Android Gradle plugin, the Kotlin compiler, JUnit and AndroidX test libraries are build or test dependencies. The test fixture provider and instrumentation APK are separate from the preview app. The project archive excludes SDK binaries, emulator storage, Gradle caches, credentials and machine-specific paths.
