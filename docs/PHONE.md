# Stillframe 1.0.1 on HMD Skyline

**Physical phone check · 20 December 2026 local time**  
The 1.0.1 preview was installed as an update to 1.0.0. Two generated drafts survived the updates. The optimized APK installed on the phone matched the copy supplied with this report.

<p>
  <img src="images/phone-home.png" width="222" alt="Two generated test drafts on the HMD Skyline">
  <img src="images/phone-editor.png" width="222" alt="Editing the 12 MP test landscape with seven visible tool labels">
  <img src="images/phone-objects.png" width="222" alt="Objects panel with 13 items">
</p>

## What changed

| Phone observation | Change and verification |
| --- | --- |
| Canceling a crop dropped a panned 274% view back to 100% | Tool sessions retain their opening view. A test now cancels a rotated crop after activity recreation. The [window comparison](results/phone/zoom.txt) also matched the panned region at every pixel after Cancel and Compare. |
| An old pan returned after zooming back in from Fit | Zoom controls use the visible offset, center the image at Fit and keep the center point stable when possible. The 140% view matched its starting pixels after the round trip. |
| The keyboard could cover the navigation and save controls after a dimension preset | Choosing a size, format or destination clears focus. Width and height changes work in both directions. Oversized input cannot enlarge the source. The automated test returns to the editor using Back after choosing the 50% preset. |
| Short, interrupted and two-finger gestures need different behavior | Pointer-up contributes the final position. Cancellation and pinching while drawing leave existing strokes and undo history intact. The [held gesture check](results/phone/hold.txt) verifies the moving image and label before lift, then checks Fit. |
| Cropped tool labels and similar long draft names were hard to distinguish | Seven labeled tools fit side by side at this phone's normal size. Smaller windows and larger fonts retain scrolling. Recent drafts show both ends of the name, pixel dimensions and a relative time. |
| Redrawing every annotation on each gesture frame was expensive | A disposable bitmap is prepared off the main thread after a quiet period. During navigation, the canvas and changing percentage redraw independently. The detailed preview returns on release. The export path renders the private source and the full recipe. |

## Build and device

- **Phone** — HMD Skyline, SM7435, arm64-v8a, Android 15 (API 35), 1,080 × 2,400 physical pixels, 400 dpi. The app reported 60 Hz for the gesture runs. Portrait, English UI and default text scale.
- **Memory** — 11,705,700 KiB system MemTotal, 388 MiB process heap, 160 MiB decoded bitmap budget. The 12 MP plan was admitted at native resolution. Decoded editor previews used 15 MiB before the optional 3 MiB navigation bitmap. The export screen retained a 768 KiB preview.
- **Conditions** — USB powered. Battery started at 67%, 25.0 °C, Android thermal status 0. At the final device and package checks the battery was at 75%, 25.0 °C, thermal status 0. System display, connectivity and power settings were left unchanged.
- **Build** — [15 JVM tests](results/phone/jvm.txt), [24 Android tests](results/phone/android-1.0.1.txt) and Android lint passed. [Debug diagnostics](results/phone/debug-metrics.txt) cover a 12 MP and a 48 MP landscape, a 15,000 × 900 panorama and a screenshot. The original build passed its [19 tests](results/phone/android-1.0.0.txt). The added tests [reproduced two viewport bugs and a keyboard issue](results/phone/regressions.txt) during development.
- **APK** — `com.osama.stillframe.preview`, version code 2, minimum API 26, target API 35, R8 and resource shrinking enabled. The [signature, manifest, alignment and installed digest](results/phone/apk-checks.txt) were checked. No Android network, storage or library permission is requested. The app contains no test fixtures. The separate [phone test package](../tools/devicecheck/README.md) has the same local development signer.
- **Size** — 1,622,591 bytes in the supplied APK, 1,595 KiB allocated for the installed package directory at the time of the check. This excludes user data, caches and separately compiled code. A Play-distributed release download is still unmeasured.
- **APK SHA-256** — `65ea36b0392e04d4b2492d79f117ee7bbf2af0ac3fa8a8965ddb48541de82f62`

## Phone measurements

All measurements below use the optimized preview. The regular Android test suites run against the separate debug build. Times are elapsed milliseconds. The p95 is the nearest-rank observation, number 19 of 20 or 29 of 30. Measurements include test overhead and describe this particular phone.

| Check | Runs | Minimum | Median | p95 | Maximum | Goal at p95 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| [Cold launch to fully drawn Home](results/phone/launch-final.csv) | 30 | 245 ms | 294.5 ms | 330 ms | 366 ms | ≤ 2,500 ms |
| [Share request to visible preview](results/phone/cycles.csv) | 20 | 220 ms | 258 ms | 302 ms | 397 ms | ≤ 2,000 ms |
| [Private project visible to first verified pixels](results/phone/cycles.csv) | 20 | 42 ms | 71.5 ms | 104 ms | 131 ms | — |
| [First slider response](results/phone/sliders-final.csv) | 20 | 41 ms | 77.5 ms | 87 ms | 88 ms | ≤ 100 ms |
| [Settled slider preview](results/phone/sliders-final.csv) | 20 | 200 ms | 238 ms | 256 ms | 256 ms | ≤ 350 ms |
| [Reopen draft through matching pixels](results/phone/reopen.csv) | 10 | 248 ms | 269 ms | 301 ms | 301 ms | — |
| [Full 12 MP JPEG to gallery](results/phone/exports-final.csv) | 20 | 393 ms | 419 ms | 468 ms | 483 ms | ≤ 5,000 ms |

All of the timing targets in this table were met. The launch measurement was slightly slower than the original two-draft run. Gallery export improved from 503 ms to 468 ms at p95. See the [gesture results](#pan-and-zoom) for a remaining two-finger performance gap.

### What the timings include

- **Launch** — Android reported a cold start on every run with two test projects. Displayed times matched the launch command. Fully drawn uses the activity's signal after startup work has finished. This does not guarantee that every thumbnail has loaded. For 1.0.0 the p95 was [323 ms with no drafts](results/phone/launch-baseline.csv) and [316 ms with two drafts](results/phone/launch-two-drafts-before.csv).
- **Import and durability** — A generated 12 MP JPEG arrived through an explicit Android share intent using an app-owned pending media row. Canceling left the open draft unchanged. For each accepted share the test checked the new project's identity, source hash and a nonuniform patch of the actual window. The first run starts with the Open confirmation, subsequent runs with the incoming intent on Home. The private manifest appears **after** decoding, so request to visible is the more conservative latency. Each run applied a square crop, saved and decoded a 3,000 × 3,000 JPEG and removed its test files. All 20 crop digests matched. For the last cycle, the external test source was removed before editing. The cropped draft reopened successfully from its private copy.
- **Slider** — The test alternated brightness between +40 and −40 at Fit. The timer starts at the accessibility progress request, excluding control lookup. PixelCopy samples a 256 × 144 window patch until the first change and then the exact settled reference. Both the 1,024-pixel interaction preview and the final 2,048-pixel preview were observed on 20 of 20 runs. The [original preview](results/phone/sliders-baseline.csv) measured 88 ms and 257 ms at p95.
- **Reopen** — Each of ten in-process trips from Home back to the 12 MP draft ended with matching pixels in a 240 × 140 window patch. This is separate from cold startup.
- **Export** — The 4,000 × 3,000 JPEG fixture had five adjustments, Soft at 70%, mixed English and Arabic text, ten strokes, an arrow and an ellipse. Each request saved a quality-90 JPEG to local MediaStore. Timing starts just before activating Save to gallery and ends when Image saved appears. The test verified ownership, publication, MIME type, byte count, dimensions and SHA-256 against the staged receipt before removing each output. All 20 JPEGs were 452,177 bytes and matched the [1.0.0 outputs](results/phone/exports-baseline.csv) byte for byte.
- **Memory** — The test sampled process PSS using Android's Debug API, pausing 35 ms between queries. The highest observed sample was 235.2 MiB. An unsampled peak may be higher. At the end of the 20 import, crop and export cycles, the post-cleanup samples ranged from 111.3 to 178.3 MiB. These finite runs cannot establish a long-term upper bound.

## Pan and zoom

The same loaded composition started at 274%. The test dispatched synthetic movement within the app using 240 display callbacks. Two-finger runs finish at 309%. One-finger runs keep 274%. A separate thread recorded the window's frame metrics, including GPU work, Android deadlines and relative display timestamps. Capture includes setup and lift frames. The test uses total frame duration for the strict 16.7 ms goal. Gaps longer than 25 ms between intended display timestamps are counted separately. Smooth delivery alone cannot establish the processing-time target.

| Gesture and build | Frames | Within 16.7 ms | Median | p95 | Gaps over 25 ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| [1.0.0 pinch, one run](results/phone/frames-before.csv) | 241 | 78 (32.4%) | 18.16 ms | 23.00 ms | 1 |
| [Cached image, three runs](results/phone/frames-cache.csv) | 723 | 607 (84.0%) | 12.25 ms | 22.56 ms | 2 |
| [Intermediate readout, three runs](results/phone/frames-label-experiment.csv) | 363 | 200 (55.1%) | 16.35 ms | 20.03 ms | 360 |
| [Repaint timing, three runs](results/phone/frames-repaint.csv) | 726 | 563 (77.5%) | 15.28 ms | 18.17 ms | 0 |
| [Repaint timing, pan, three runs](results/phone/frames-pan-repaint.csv) | 720 | 526 (73.1%) | 15.96 ms | 17.65 ms | 0 |
| [Independent layers, pinch, three runs](results/phone/frames-fast-label.csv) | 726 | 653 (89.9%) | 14.74 ms | 17.16 ms | 0 |
| [Independent layers, pan, three runs](results/phone/frames-fast-label-pan.csv) | 720 | 705 (97.9%) | 14.72 ms | 16.17 ms | 0 |
| [1.0.1 pinch, three runs](results/phone/frames-pinch.csv) | 726 | 669 (92.1%) | 14.10 ms | 17.21 ms | 0 |
| [1.0.1 pan, three runs](results/phone/frames-pan.csv) | 720 | 705 (97.9%) | 14.74 ms | 16.21 ms | 0 |

Across the six final runs, 1,374 of 1,446 frames (95.02%) took at most 16.7 ms. Single-finger pan passed the 95% target. Pinch and pan together in the two-finger gesture still fell short at 92.1% (669 of 726), up from 32.4% in the initial single pinch trial. There were no missing frame metrics callbacks or gaps over 25 ms in the final six traces. Android’s own variable frame deadline was met on 1,437 of 1,446 frames. It can exceed 16.7 ms, so it is reported separately. A real touch sensor, background work and temperature could change the results.

The intermediate readout experiment rendered roughly half the expected frames and was rejected. Directly redrawing the moving image restored the cadence. The final implementation avoids unnecessary background painting, combines updates to the numeric readout over 85 ms and sets the exact percentage on release. The photo receives every move. These measurements cover synthetic input in the foreground app. They do not measure physical touch-to-display latency.

## Image fidelity and remaining checks

The [on-screen comparison](results/phone/comparison.txt) used PixelCopy on the 1,020 × 765 photo area and a bilinear reduction of the decoded full-size JPEG. The mean absolute channel difference was 0.837 on the 0–255 scale. The 95th percentile of the largest channel difference per pixel was 3. The cyan ellipse occupied x = 175–334, y = 94–181 in both images. This measures the app window and avoids the system bars. It does not measure panel calibration or guarantee exact font rendering on other devices.

The 8,000 × 6,000 source opened with a bounded 2,048 × 1,536 preview. Full-size export exceeds the configured memory plan. The [first run](results/phone/large-original.txt) explicitly accepted a reduction to 5,241 × 3,931. The [updated build](results/phone/large.txt) retained the size and saved the same JPEG digest. That larger export took 958 ms and reached a sampled PSS of 308.1 MiB. It is tracked separately because the 300 MiB target applies to the standard 12 MP render.

No Stillframe crash or application-not-responding event was found in the available Android event log. The two marked test drafts and all three temporary testing packages were removed. MediaStore returned no rows owned by either the debug or preview app. Only the preview remained installed. A fresh launch confirmed **Open image**, **Open file** and **No drafts yet** on Home.

For broader qualification, test a second physical phone with less memory, the remaining Android versions, TalkBack and hardware keyboard use, additional fonts, real camera variants and storage-provider failures during publication. See the [prior emulator coverage](VERIFICATION.md) for the rest of the acceptance matrix. This evaluation package uses a development certificate. Production distribution and signing remain separate.
