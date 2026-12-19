# Stillframe 1.0.0 emulator verification

These results describe the initial preview. See the [1.0.1 physical phone report](PHONE.md) for the current APK, new tests and measured performance.

**Evaluation build · 19 December 2026.** The editor, local draft storage and export workflow are implemented. Production qualification remains open. Test images are generated and the test environments are isolated Android emulators.

## Build and package checks

| Check | Observed result |
| --- | --- |
| Build | JDK 21, Gradle 8.11.1, Android Gradle plugin 8.9.1, Kotlin 2.1.20, Android SDK 35 |
| JVM | [13 passed](results/jvm-junit.txt) with zero skipped |
| Device tests | [19 passed on Android 10](results/api-29-junit.txt) and [19 passed on Android 15](results/api-35-junit.txt) with the same debug and instrumentation APKs |
| Static analysis | Android lint found no issues. Optimized build checks passed |
| Evaluation APK | `com.osama.stillframe.preview` 1.0.0-preview, minimum API 26 and target API 35. 1,622,199 bytes |
| Signature and alignment | [apksigner and zipalign checks](results/apk-checks.txt) passed, one APK Signature Scheme v2 signer |
| Manifest | No network, camera, broad media, all-files or storage permission. AndroidX declares a package-scoped receiver permission. Automatic backup and cleartext traffic disabled |
| Packaged files | Debug fixture provider, test assets and local configuration excluded. The archive includes offline dependency notices |
| APK SHA-256 | `c5c8c27393e54c5f167de723bd5d019f95d4cb496a9fd218833104d79e812780` |

The APK uses the local Android development certificate. Preview, debug and production packages use different identities. An update signed with the same preview certificate was installed with the saved draft intact. APK size is the size of the multi-ABI package. Download and installed sizes for the production distribution have yet to be measured.

## Hands-on checks

### Android 15

1. Canceled the system Photo Picker. Home still had no drafts. Reopened the picker and selected the 4,000 × 3,000 test landscape.
2. Applied a centered 16:9 crop and horizontal flip. Checked that the external source hash matched the fixture. Force-stopped the preview, removed the external copy, rebooted the emulator and replaced the preview APK with the next build.
3. Reopened the private draft in airplane mode. The 4,000 × 2,250 crop and mirrored composition were preserved. Undo and Redo began empty. Saved **Lake-wide.jpg** to Pictures/ImageEditor and reopened it in an external image viewer. An independent decode verified its dimensions. This was a **9 MP** native crop.
4. Shared only the flattened JPEG through the Android chooser into the separately installed debug app. The imported private copy had the same SHA-256 as the gallery JPEG. The test used no external recipient or network service.
5. Used an Arabic (Jordan) app locale, 200% text scale and landscape orientation. Entered **مرحبا** with the Arabic keyboard, applied it and rotated to portrait. Saved a WebP in lossless mode. The file contained a VP8L payload at 4,000 × 2,250. Testing exposed a reversed dimension label, a keyboard overlap and a misplaced file extension. These received UI fixes. The [final keyboard check](images/arabic-keyboard.png) shows the text, preview and Apply control together on the 200% landscape screen. The interface strings are in English.

[Restored crop](images/restored35.png) · [Export controls](images/gallery35.png) · [Saved JPEG](images/Lake-wide.jpg) · [Opened in viewer](images/viewer.png) · [RTL landscape](images/arabic-landscape.png) · [Large text](images/rtl-export.png) · [Lossless WebP](images/Lake-wide_edited.webp) · [Save confirmation](images/webp-saved.png)

### Android 10

Used the system file picker to import the generated landscape. Tested a square crop, rotation and Undo. Added a warm filter, text, a freehand underline and a moved arrow. Confirmed the draft, accepted a specific reduced size and saved a JPEG to the gallery. Opened the export, inspected the share sheet, force-stopped the process and reopened the annotated draft. Rotated during an unapplied adjustment and checked the large-text layout. Saved a PNG with the real document creator. Both reduced files measured 1,044 × 783.

In the final preview on a fresh emulator, switched from dark to light, selected PNG, opened the bundled licenses offline and force-stopped the preview. Both [preferences persisted](images/settings.png) across relaunch. Imported the 12 MP sample with the system document picker and returned to a [Home screen with one saved draft](images/recent-draft.png).

Using emulated keys alone, navigated from Home into the saved draft and opened Crop. Selected the [1:1 preset and Apply](images/keyboard-crop.png), entered Export and pressed Save to gallery. The [save confirmation](images/keyboard-export.png) and the published MediaStore row both showed a 3,000 × 3,000 JPEG. The original fixture still matched its checksum.

[Home](images/home.png) · [Restored annotations](images/reloaded.png) · [Landscape](images/landscape.png) · [Saved PNG](images/Lakeside_edited.png)

Screenshots and manual observations come from successive builds during development. The test files and app images contain no user photos. The automated runs below identify the final suites separately.

## Measurements

The final Android 10 x86 and Android 15 x86_64 emulator profiles used 840 × 1,680, 340 dpi, two virtual cores and software graphics. The runtime heap was read inside the app. Emulation, host load and first boot introduce substantial timing variation. The tests ran with airplane mode enabled and local storage. The Android 15 event log recorded system UI and messaging process startup ANRs around a reboot. These were separate processes. No Stillframe crash or application-not-responding event was found in the inspected emulator event logs.

### Annotated JPEGs in the debug tests

| Android and heap | Source | Settled preview | Import | Output pixels | Export | Encoded bytes | Max sampled PSS |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [10, 512 MiB](results/api-29-diagnostics.txt) | 12 MP | 2,048 × 1,536 | 280 ms | 4,000 × 3,000 | 463 ms | 451,551 | 127,388 KiB |
| 10, 512 MiB | 48 MP | 2,048 × 1,536 | 336 ms | 2,000 × 1,500 | 241 ms | 215,139 | 129,262 KiB |
| [15, 192 MiB](results/api-35-diagnostics.txt) | 12 MP | 1,835 × 1,376 | 251 ms | 4,000 × 3,000 | 604 ms | 452,177 | 134,292 KiB |
| 15, 192 MiB | 48 MP | 1,835 × 1,376 | 152 ms | 2,000 × 1,500 | 302 ms | 215,455 | 144,771 KiB |

The composition test uses the 13 annotations described in [the test plan](TESTING.md). Import includes the private copy, validation, preview and initial manifest. Export time includes decode through publication of JPEG quality 90. The PSS figures are the largest samples at stage transitions within each run. They can miss the actual peak. These debug diagnostics are **single runs**, separate from release performance targets.

The size suggested by the interactive-preview test includes the full editing preview in memory. The export screen drops that preview and retains a thumbnail. On Android 15, the 12 MP fixture used 13,245,568 bytes of editing previews and 786,432 bytes on the export screen. This allowed native output under a 96 MiB bitmap budget. The 48 MP fixture had a predicted maximum of 4,036 × 3,027 there. Its test deliberately requested 2,000 × 1,500. On Android 10 the final test runtime reported a 512 MiB heap with a 160 MiB bitmap cap. The 48 MP source had a predicted maximum of 5,241 × 3,931. An [earlier Android 10 session](results/api-29-low-heap.txt) reported only 16 MiB and limited both landscapes to 1,044 × 783. The hands-on reduced exports above came from that earlier session.

### Repeated cold starts in the optimized preview

Each emulator had one saved draft and default text scaling. Each cold run force-stopped the preview process, preserved app data, waited 250 ms and started the launcher activity using `am start -W`. The app reported fully drawn after its initial busy state ended. A host-side check also looked for the **Open image** button and included the delay of ADB and screenshot transfer. The device times were matched against the launch log for each run. The 95th percentile is the 29th sorted observation out of 30.

| Measurement | Minimum | Median | p95 | Maximum |
| --- | ---: | ---: | ---: | ---: |
| Android 10 initial display | 1,054 ms | 1,569 ms | 2,238 ms | 3,394 ms |
| Android 10 fully drawn | 1,065 ms | 1,590.5 ms | 2,400 ms | 3,506 ms |
| Android 10 host confirmation | 1,485 ms | 2,201 ms | 3,233 ms | 4,365 ms |
| Android 15 initial display | 1,537 ms | 1,964.5 ms | 3,744 ms | 4,086 ms |
| Android 15 fully drawn | 1,537 ms | 1,964.5 ms | 3,779 ms | 4,197 ms |
| Android 15 host confirmation | 2,560 ms | 4,320 ms | 5,000 ms | 5,456 ms |

**Android 15 exceeded the 2.5 s p95 cold-start target.** Android 10 reported fully drawn within that budget at p95. The host probe supplies a conservative upper bound and exceeded 2.5 s at p95 for both profiles. No performance target is considered qualified on physical hardware. Investigate the long launches on the reference devices before release. [Android 10 timings](results/api-29-startup.csv) · [Android 15 timings](results/api-35-startup.csv)

### Repeated 12 MP saves in the optimized preview

The Android 15 run used an uncropped 4,000 × 3,000 image imported through the system picker. The test draft had manual brightness, contrast, saturation and warmth edits, one “Lake study” title, ten strokes, an ellipse and an arrow. This hand-edited draft differs from the automated composition fixture. Each run deliberately returned to the editor and then requested a new gallery save with the same base name.

| Measurement | Minimum | Median | p95 | Maximum |
| --- | ---: | ---: | ---: | ---: |
| Save tap to visible 12 MP JPEG, 20 runs | 810 ms | 1,270 ms | 2,240 ms | 2,270 ms |
| PSS sampled after save | 79,484 KiB | 88,484 KiB | 88,816 KiB | 89,008 KiB |

The timer reads Android uptime immediately before injecting the tap and polls for a nonempty file at the final path at 50 ms intervals. It includes input dispatch and polling delay. The 95th percentile is the 19th sorted observation. File visibility can precede the confirmation screen. The observed p95 fits the provisional 5 s budget on this emulator. The after-save PSS samples cannot establish peak memory.

All 20 quality-90 JPEGs had the same SHA-256 digest and size of 346,233 bytes. MediaStore showed 20 distinct names from `StudyPerf.jpg` through `StudyPerf (19).jpg`, each with `image/jpeg`, dimensions 4,000 × 3,000 and `is_pending=0`. An independent decode confirmed the dimensions of the first image. The source still matched the original fixture after the run.

[Editor](images/lake-study.png) · [13 objects](images/objects.png) · [Export settings](images/export-study.png) · [Final confirmation](images/repeated-save.png) · [Full-size JPEG](images/lake-study.jpg) · [All 20 timings and digests](results/api-35-exports.csv)

## Acceptance coverage

The references below point to tests in [the JVM suite](../app/src/test/java/com/osama/stillframe/) and [the Android suites](../app/src/androidTest/java/com/osama/stillframe/). A passing test covers the particular cases listed. Rows marked **Partial** still have an open check in addition to the full device matrix.

| ID | Evidence | Result in the tested scope |
| --- | --- | --- |
| AT-01 | Unchanged PNG round trip, exact dimensions, alpha, checksum of private and external bytes | Passed |
| AT-02 | Four asymmetric corners for each of eight JPEG EXIF orientations on both platform and explicit-matrix decoding paths | Passed |
| AT-03 | Visible axes, rotated crop, numeric edge rounding, Compose Apply, Undo and Redo | Passed |
| AT-04 | Eighty adjustment updates collapse to one entry. Compose Cancel after activity recreation restores zero | Passed |
| AT-05 | Preset matrix checks, zero strength, independent manual reset and a single preset per recipe | Passed |
| AT-06 | View and object coordinate inversions, panned insertion area, Compare and restored working state | Passed |
| AT-07 | Crop through a text box and re-expand. The restored render matches the original render | Passed |
| AT-08 | English, Arabic, numbers, mixed lines, three alignments and visible glyphs at two scales | **Partial**. Additional fonts, fallback and visual shaping need device review |
| AT-09 | Shape overlap, opacity, stroke width and rotation pixel checks. Hand-edited export with no selection decorations | Passed |
| AT-10 | Source and crop limits, linked dimensions, exact reduced file sizes and explicit confirmation on a constrained heap | Passed |
| AT-11 | Transparent and translucent PNG and WebP, JPEG matte and antialiased edge samples, WebP reimport | Passed |
| AT-12 | Force-stop after the save indicator, cold start and reopen the annotated draft. Undo history is empty | Passed |
| AT-13 | Private source survives removal of the external fixture. See the reboot check above | Passed |
| AT-14 | Activity recreation with an unapplied brightness edit, Apply and Cancel, landscape and return | Passed |
| AT-15 | Cancellation before publication, pending-row removal, acknowledged output retention, simulated low space and a provider without deletion support | **Partial**. Still test a volume filling mid-stream and a real vendor provider failure |
| AT-16 | Repeated requests, journal replay from Publishing after successful publication, unreadable journal requires confirmation, missing or changed bytes reported as unknown | **Partial**. The precise crash window was replayed through persisted state |
| AT-17 | 48 MP and panoramic sources, bounded previews, safe-size planning and actual reduced 48 MP export | Passed |
| AT-18 | GIF, animated flags, truncated image, incompatible metadata and empty invalid import cleanup | Passed for the fixture set |
| AT-19 | Viewer, Android share chooser, correct MIME, read grant, checksum verified by the separate receiving app, synthetic GPS and camera fields removed on export | Passed |
| AT-20 | Accessible object list, labeled controls, 200% text, RTL UI, Arabic keyboard, landscape and a keyboard-only draft-to-export flow | **Partial**. Complete TalkBack and physical keyboard checks on real devices |
| AT-21 | Local picker, edit, save, reopen and export with airplane mode enabled | Passed |
| AT-22 | Thumbnail removal and regeneration, scoped draft deletion, independent exports remain readable | Passed |
| AT-23 | Malformed current manifest restored from backup, v1 migration and refusal to rewrite a newer schema | Passed |
| AT-24 | An annotated reference scene matched a reduced export under four transforms using a uniform source. Preview state uses the current recipe. A stale preview restoration cannot replace a switched project | **Partial**. Compare actual hardware display output and resampled photo edges on a reference phone |

## Before a production release

- Run the remaining Android versions and the physical-device measurements in [the test plan](TESTING.md). Validate memory peaks, color, glyph fallback, accessible navigation and performance on the selected hardware.
- Exercise additional camera and encoder variants, genuine HDR and animation examples, provider-specific errors and removal during publication. Some document providers can leave an incomplete file. The app warns when it cannot confirm cleanup.
- The full-output bitmap renderer has a finite limit. A 48 MP draft is editable with a sampled preview. The app may offer a smaller output and requires confirmation. Small crops can still require a large source decode.
- In-flight gestures and changes that have not reached **Draft saved** can be lost after a process kill. Background completion is not guaranteed. Clearing app data or uninstalling removes the local draft library.
- Complete the production package identity, distribution signing, dependency review, release download size and installed-size checks. Use [the build guide](../README.md) for the signing inputs. A developer-signed preview is intended for evaluation.
