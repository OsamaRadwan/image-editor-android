# Physical phone checks

The test-only Android instrumentation in this directory targets the locally signed, optimized Stillframe preview. It runs in the preview process. The app has no test hooks in its preview manifest. The instrumentation APK needs the same development certificate as the preview. Never sign the instrumentation with a production key.

Use a disposable Android 12 or later test profile with English labels, portrait orientation, default text size and no personal projects in Stillframe. These checks stop and restart the target app. Do not start them with unsaved edits. They use temporary media records and delete their own verified test exports. They do not set the display rate, device language or system animation scales.

## Build

From the project root on Windows, set ANDROID_HOME and put JDK 21, Python 3 and the Android SDK platform tools on PATH. Use SDK 35 and Build Tools 35.0.0. The build script signs the test APK with the default local Android debug identity and performs no device operations.

```powershell
.\gradlew.bat assemblePreview
.\tools\devicecheck\Build.ps1
adb devices
```

Select the approved test device by serial. Install the preview built on the same computer, followed by the small test APK. The commands below assume Gradle's default output directory.

```powershell
$serial = Read-Host 'Test device serial'
adb -s $serial install --user 0 -r app/build/outputs/apk/preview/app-preview.apk
adb -s $serial install --user 0 -r -t qa-local/devicecheck/probe.apk

function Invoke-StillframeTest([string]$Mode,[int]$Image=12,[int]$Count=1) {
    $report = adb -s $serial shell am instrument -w --user 0 -e mode $Mode -e image $Image -e n $Count com.osama.stillframe.devicecheck/.Check
    $report
    if ($LASTEXITCODE -or !($report -match "^OK $Mode")) { throw "Incomplete $Mode check" }
}
Invoke-StillframeTest seed 12
Invoke-StillframeTest seed 48
```

The seeds use the generated JPEG files in the Android test assets and matching editable recipes. Seeding refuses an existing test ID. A seed is a prebuilt draft, so no import timing is inferred from opening it.

## Exercise the app

Run one check at a time. Use the 12 MP fixture unless another size is specified. Keep the screen unlocked and the app in front.

| Command | Measurement |
| --- | --- |
| `Invoke-StillframeTest zoom` | Compare, canceled crop and recentering using actual window pixels |
| `Invoke-StillframeTest hold` | Check the image and percentage while fingers remain down, pan and restore Fit |
| `Invoke-StillframeTest motion` | 240 two-finger moves on display callbacks, ending at 309% zoom |
| `Invoke-StillframeTest pan` | Single-finger movement at 274% zoom |
| `Invoke-StillframeTest slider 12 20` | Alternating brightness and pixel feedback |
| `Invoke-StillframeTest reopen 12 10` | Draft reopening through a matching preview patch |
| `Invoke-StillframeTest compare` | JPEG and on-screen crop comparison with annotation bounds |
| `Invoke-StillframeTest export 12 20` | Repeated JPEG publication, identity, dimensions, digest and PSS sampling |
| `Invoke-StillframeTest export 48` | Accept the offered reduction for the large image, if present |
| `Invoke-StillframeTest share 12 20` | Incoming shares, cancel protection, private source copy and final cropped draft recovery |
| `Invoke-StillframeTest cycle 12 20` | Import, apply square crop, save and validate a 3,000 × 3,000 JPEG, return to Home and delete the temporary draft in each iteration |
| `Invoke-StillframeTest screens` | Base64 PNG chunks prefixed CAPTURE_home, CAPTURE_editor and CAPTURE_objects from the app window excluding system bars |

The timing limits in [the test plan](../../docs/TESTING.md) are evaluated separately from functional assertions. Record full frame counts, timing percentiles and gaps between intended frame timestamps. The frame listener runs on a worker thread. PixelCopy and accessibility polling introduce overhead. Peak PSS can fall between samples. See the [phone report](../../docs/PHONE.md) for the measured setup and limitations.

## Finish

Wait for the last check to finish. Review errors and resolve any outstanding test export first. The clean command verifies the marker, project identity, source fingerprint, known files and absence of an outstanding receipt before removing a test draft.

```powershell
Invoke-StillframeTest clean 48
Invoke-StillframeTest clean 12
adb -s $serial uninstall --user 0 com.osama.stillframe.devicecheck
```

An interrupted check can leave its synthetic draft or image behind. Inspect the exact generated project or image before any manual cleanup. Avoid clearing app data because it discards the complete draft library.
