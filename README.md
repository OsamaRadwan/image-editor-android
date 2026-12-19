# Stillframe

Stillframe is a local photo and screenshot editor for Android 8.0 and later. The Android Studio project lives in this folder. It edits one still image at a time.

<p>
  <img src="docs/images/phone-home.png" width="220" alt="Stillframe Home on an HMD Skyline with two generated test drafts">
  <img src="docs/images/phone-editor.png" width="220" alt="12 MP landscape with mixed Arabic and English text, an arrow, strokes and an ellipse">
  <img src="docs/images/gallery35.png" width="220" alt="JPEG export settings for a native 16 by 9 crop">
</p>

[Objects](docs/images/objects.png) · [Landscape](docs/images/landscape.png) · [Arabic text](docs/images/arabic-keyboard.png) · [12 MP export](docs/images/lake-study.jpg) · [Example PNG](docs/images/Lakeside_edited.png) · [Cropped JPEG](docs/images/Lake-wide.jpg) · [Lossless WebP](docs/images/Lake-wide_edited.webp)

## Changes in 1.0.1

Canceling a crop now restores the previous zoom and position. Zooming out to fit clears any earlier pan. Pinching keeps drawing and undo history separate. Selecting an export size, format or destination dismisses the numeric keyboard. The toolbar fits all seven tools on the [reference phone](docs/PHONE.md), and draft names keep their ending visible.

## Try the app

The `dist` folder in the workspace contains `Stillframe-1.0.1-preview.apk`, `Stillframe-1.0.1-source.zip` and `SHA256SUMS.txt`. The versioned source ZIP contains the Android Studio project, physical phone test harness and verification reports. To try the app, install the preview APK on a compatible Android device, or build it using the instructions below. The preview uses the application ID `com.osama.stillframe.preview` and is signed with the local Android development certificate. Only install builds from a source you trust. The production application ID is separate. Each variant has its own private drafts.

1. Choose **Open image** or **Open file**. You can also share one JPEG, PNG or still WebP from another app.
2. Drag to pan after zooming. Pinch or use the minus and plus controls. **Fit** returns to the starting view. **Compare** shows the uncropped original.
3. Select **Objects** in the tool row. Swipe the row if your screen is narrow or the text is large. Use **Apply** for Crop, Adjust, Filters and Text. The close button cancels the session. Draw and Shapes commit individual changes directly.
4. Drag crop corners or edit the numeric edges. The original image and objects beyond the crop stay in the draft. Cropping can be expanded later.
5. In **Objects**, select an item from the list. Move it with the arrows, enter dimensions and angles, or change its stacking order. Whole strokes can be removed. The top-right menu includes **Reset all**.
6. Wait for **Draft saved** before terminating the app. Ordinary Back keeps a draft. In **Recent drafts** use the three-dot menu to rename or delete one.
7. **Export** saves a flattened copy. Select the format, name and dimensions. If a smaller size is suggested, review and accept the new dimensions before saving. **Save as** opens the system file creator. **Save to gallery** uses Pictures/ImageEditor on Android 10 and later.

Open **Settings** to switch between dark, light and system appearance, choose default output settings or read the offline licenses.

The app does not request network, all-files or photo-library permissions. A cloud-based picker may still need a connection to retrieve a source. Drafts live in private storage. Clearing app data or uninstalling discards them. Export a copy of anything you need to keep.

## Build locally

Use JDK 21, Android SDK platform 35 and Build Tools 35.0.0. Install the SDK through Android Studio or `sdkmanager`. Point `ANDROID_HOME` at the SDK or use an untracked `local.properties` containing `sdk.dir`. Open this directory in Android Studio, or run the pinned Gradle wrapper.

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug
.\gradlew.bat assemblePreview
```

On macOS or Linux use `sh ./gradlew` with the same tasks. The first build downloads dependencies from the configured Gradle and Maven repositories. Build and dependency versions are pinned in [the version catalog](gradle/libs.versions.toml) and [wrapper configuration](gradle/wrapper/gradle-wrapper.properties). Kotlin and Java bytecode target Java 17. A local SDK metadata-version warning can occur with newer command-line tools.

Generated artifacts normally appear under `app/build/outputs/apk/<variant>/`. To place intermediates and APKs on a different drive, pass `"-PstillframeBuildRoot=C:/BuildScratch"` to every Gradle invocation. The project uses a dedicated `stillframe-app-build` subdirectory there.

- **debug** enables the local fixture provider for instrumentation. Its ID ends in `.debug`.
- **preview** runs R8 and resource shrinking with debugging disabled. It is signed locally for evaluation.
- **release** runs R8 and resource shrinking. To sign with the intended release identity, set `STILLFRAME_STORE`, `STILLFRAME_STORE_PASSWORD`, `STILLFRAME_ALIAS` and `STILLFRAME_KEY_PASSWORD` in the build environment and run `assembleRelease` or `bundleRelease`. Without these variables the release variant is unsigned. Keep production secrets outside the repository.

Build variants do not share data. A new preview built with a different Android development key cannot update the existing installation in place. Preserve the signing identity for any build that must update an installed app.

## Project guide

- [Design and persisted recipe](docs/ARCHITECTURE.md)
- [Test instructions](docs/TESTING.md)
- [1.0.1 phone tests, screenshots and performance measurements](docs/PHONE.md)
- [1.0.0 emulator tests and acceptance coverage](docs/VERIFICATION.md)
- [Dependencies and asset provenance](docs/NOTICES.md)

The initial feature set excludes animated and high-bit-depth editing, RAW, HEIF, AI tools, layers of imported photos and arbitrary-angle image straightening. Text and shapes can rotate freely. The export renderer uses a bounded full output buffer. Maximum export size depends on the device, source, orientation and crop.
