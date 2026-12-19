# Design and data formats

## Boundaries

- `MainActivity` owns system picker, document destination, incoming share and external viewer intents. A single task carries incoming shares to the existing editor. The main manifest declares only image share filters and the launcher. The separate debug manifest limits the fixture provider to one test cache directory.
- `EditorViewModel` exposes `StateFlow<UiState>`. Tool opening state, preview values, working viewport and history remain in memory across configuration changes. Saved instance state contains the project ID. The photo and the edit log are never put in a Bundle.
- The geometry, recipe, color and history types in `editor/` are independent of Android. `EditorState` connects them to Android preview and URI types. `Recipe` is immutable. `HistoryController` stores before/after headers and a single splice over the ordered annotation list. Unchanged points are shared. It retains up to 50 actions within an estimated 8 MiB, with conservative cost estimates for retained objects. Tool applications and pointer-up events define undo boundaries.
- `data/` owns private imports, validation, draft files and settings. `render/` supplies one image pipeline. `export/` owns staging, the request journal, MediaStore publication and document output. A common mutex serializes expensive bitmap work.
- `ui/` draws the viewport, selection decoration and user controls. Photo edits use Android Canvas and Paint. The image data stays on the device. There is no service account, telemetry or backend.

## Project layout

Each project uses `noBackupFilesDir/projects/<uuid>/`.

| File | Purpose |
| --- | --- |
| `source.bin` | Exact bytes supplied by the picker or share provider after validation |
| `project.json` | Committed project, UTF-8, schema 2 |
| `previous.json` | Previous known-good serialized revision after the first change |
| `cacheDir/thumbnails/<uuid>.png` | Rebuildable flattened preview, outside the project |
| `noBackupFilesDir/exports/<uuid>.json` | Last unacknowledged publication status for that project |
| `noBackupFilesDir/exports/<request-id>.stage` | Temporary encoded output during export |

Imports stream into a temporary project on the same filesystem. Fingerprints use SHA-256. A source is limited to 100 MiB encoded, 100 million pixels and 32,768 px per edge. The detected format and header dimensions must agree with the platform decoder. PNG chunk checksums, JPEG scan termination, WebP chunk bounds and animation markers are checked. HDR markers, unsupported high bit depth and GIF are refused. These checks cover supported variants and do not constitute a comprehensive validator for every possible container extension.

The writer coalesces waiting saves. It checks the current revision inside a mutex, writes and syncs a sibling file and uses an atomic move. It preserves a valid prior revision if the active file is damaged. Newer unknown schema versions are rejected before attempting a write. The project list is reconstructed from directories. Deletion is scoped to a confirmed UUID in the private root.

## Recipe schema

See `editor/Model.kt`, `Geometry.kt` and `data/ProjectRepository.kt` for the exact serializable types and validation.

| Field | Meaning |
| --- | --- |
| `schema`, `migrations` | Current version 2 and applied version migrations |
| `id`, `name`, `created`, `modified` | Project UUID, display name and UTC epoch milliseconds |
| `source` | Fixed relative file, supplied name, actual MIME, byte count, SHA-256 fingerprint, raw and upright dimensions, orientation, transparency, gamut and decoder policy |
| `revision`, `savedRevision` | Monotonic committed and durable revision markers. Files on disk contain the same value in both fields |
| `recipe.axes` | Orthogonal signed permutation matrix, using the order a, b, c, d. Translation is derived from image bounds |
| `recipe.crop` | Normalized left, top, right and bottom edges on the full upright source |
| `recipe.adjustments` | Five signed controls on the interval −100 to +100 |
| `recipe.filter`, `strength` | One preset and a 0 to 100 blend |
| `recipe.objects` | Back-to-front array of stable IDs, kinds, document centers, local dimensions, basis, rotation, scale, color, opacity, thickness, fill, text, font style, alignment and local stroke points |
| `recipe.filterVersion`, `rendererVersion` | Both 1. Unknown definitions fail validation |
| `output` | Optional per-draft export name, pixel dimensions, format, quality, lossless flag, JPEG matte and destination |

Version 1 uses the same content with optional saved-revision and migration fields. On open, the migration sets the durable revision equal to the on-disk revision and appends the version 1 migration marker. A later successful write upgrades the manifest and preserves the earlier file as a backup. Undo history is session-local.

## Coordinates and pixels

Document coordinates refer to the upright uncropped source. API 28 and higher use software ImageDecoder with target sRGB. API 26 and 27 use BitmapFactory with power-of-two sampling and one explicit orientation transform. The exporter reads the private source again for the chosen dimensions and verifies the decoded allocation before allocating the output.

Crop coordinates snap to integer source boundaries at half-up rounding. Quarter turns and flips are composed on the visible axes. Canvas gestures invert the viewport, then invert the image axes. A new shape or text uses the inverse insertion basis so it is upright in the active view. The insertion area is the intersection of the crop and the visible viewport. Later transforms act on the entire composition. Stroke widths are converted from display distance to source units at pointer-down.

Preset and manual color transformations are composed as a single affine matrix using the numerical constants from the implementation brief. Alpha is retained. The renderer draws the photo, then overlays shaped paragraphs, smoothed strokes and shapes. StaticLayout uses platform font fallback, first-strong paragraph direction and the [default simple line-breaking strategy](https://developer.android.com/reference/android/text/StaticLayout.Builder#setBreakStrategy(int)). Checkerboards, crop guides and handles are drawn exclusively by the editor. The JPEG destination is prefilled with the chosen opaque matte.

Viewport zoom, pan and Compare are independent of the recipe. Each tool session retains its opening viewport for Cancel. Zoom buttons use the offset currently visible on the measured canvas, scale around its center and discard the offset at Fit. The two draw nodes for the canvas and zoom readout are attached only while visible. The canvas repaints on every viewport change. The number combines updates over 85 ms and stops its pending work on release or detachment. Normal text semantics expose the final zoom after release. A completed gesture publishes its viewport once. A canceled stroke never becomes an object. The position on pointer release can complete a short stroke.

The editor keeps a decoded preview up to 2,048 pixels and a smaller interaction image up to 1,024 pixels. At Fit, sliders use the smaller image until input has paused for 140 ms. When the editor has committed annotations and no active tool, a worker may flatten an extra motion image after a 500 ms delay. It must fit in the remaining decoded bitmap budget, measures at most 1,024 pixels on its long edge and is used only while panning or pinching. The project ID, revision, tool and preview identity determine the cache lifetime. A stale job can only write its own obsolete state. If the cache is absent, the normal renderer draws the current recipe. Lifting the fingers returns to the detailed preview. Export always reads the private source. Memory pressure can drop the larger preview and invalidate the motion image.

## Publication and interruption

The renderer admits allocations below the smaller of 160 MiB and half the runtime heap. Entering Export drops the settled preview and scales the interaction preview to at most 512 pixels on the long edge. The planner uses the bytes actually retained. Returning to the editor re-decodes the larger preview under the same mutex and checks the current project and preview identity before installing it.

The preview planner reserves up to 6 MiB for scratch. The export planner counts simultaneous input and output allocations, larger color conversion buffers where required, the retained preview, and up to 2 MiB of additional scratch. It releases the input before encoding and the output before sampled verification. The other half of the heap is outside the bitmap budget for application and codec overhead. For a full source that is too large, the planner searches for a smaller safe output and requests confirmation. Retaining source detail after a narrow crop can require decoding most of the original. Dimension and memory checks are estimates. Allocation failures are caught and reported.

A request stores the project ID and revision, immutable output parameters, request ID, phase, staged byte count, digest and destination URI. The stage is encoded and checked by dimension, MIME, size and sampled decoding. Save As opens the document picker after staging. Gallery output reserves a pending row in Pictures/ImageEditor. The URI is journaled before image bytes are copied. Publication commits when MediaStore clears its pending flag or the final document stream closes successfully. A cancellation signal is checked between stages and copied blocks.

If the process stops, reopening the project checks the recorded URI. A matching visible image can be recovered as successful. An owned unpublished MediaStore row is cleaned up. If the provider is unavailable or the result differs, the editor shows an ambiguous outcome with the recorded URI and asks for confirmation before another export. If the journal itself is unreadable, a new export requires explicit confirmation and the invalid file is left in place until the user chooses how to proceed. No automatic retries are made. The app checks that a provider exposes a document with the deletion flag before using the [document deletion contract](https://developer.android.com/reference/android/provider/DocumentsContract#deleteDocument(android.content.ContentResolver,%20android.net.Uri)). A third-party provider may leave a partial document if cleanup fails. An abrupt termination in the window between creation and logging a URI can leave an untracked empty document or pending row. The app never guesses what to delete from the filename.

App settings, names, annotations and recipes are app-private. The application disables automatic backup, keeps project directories under the no-backup root and supplies explicit [backup and transfer exclusions](https://developer.android.com/identity/data/autobackup) for newer Android releases. Only flattened destination URIs are shared. Android read grants for outgoing intents are temporary. Persistent read access to a selected document is released when the result is dismissed or superseded.
