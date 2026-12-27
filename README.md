# Maet Player

Maet Player is an Android viewer, PNG converter, and editor for Samsung `.spi` image assets backed by the MAET codec. It can preview static images, play animation frames, split sprite sheets, edit artwork, and encode the result back to SPI using Samsung's native encoder.

**SPI decoding and encoding work only on Samsung devices whose firmware contains a compatible, accessible `libmaet.so` library.** Installing the APK alone does not provide the codec. A Samsung device running firmware without the library, a generic Android emulator, or a non-Samsung device is not a supported decoding environment.

On devices running **above Android 9 (Android 10 and later)**, the library must be exposed to apps through the system's public native library configuration. This can be configured directly in the firmware or through a **Magisk / KernelSU module**. The relevant file is normally **`/system/etc/public.libraries.txt`** See [device setup](#device-setup-and-native-library-access) for details and additional requirements on newer Android versions.

## Features

- On Android 9 and newer, a One UI 8 interface using [tribalfs/oneui-design](https://github.com/tribalfs/oneui-design), SESL buttons and toolbar search, a compact toolbar, and floating Library / Editor / Tools navigation. Library keeps the artwork preview fixed above an independently scrolling RecyclerView thumbnail grid. In landscape, the preview sits beside the grid. The Editor tab opens the full editor with the selection. Colors and widget styles inherit directly from the library's `OneUITheme`.
- On Android 5–8, the device's native `Theme.DeviceDefault` and platform controls, with the same player, conversion, and editor functionality.
- Search the SPI library, remember a custom source folder, or return to system media.
- Follow the device theme or choose light/dark mode. `theming-meta` identifies the XML containing the SESL palette include. Samsung supplies palette colors when its theme service registers and enables the app's resource overlay; the metadata alone does not guarantee registration. No Material 3 color overlay or app-defined palette is applied. The modern editor uses `SeslSeekBar`, SESL tabs, dialogs, and switches; the older-device path keeps DeviceDefault controls.

- Discover SPI files in common Samsung system media locations or select a custom folder.
- Preview decoded images and inspect resolution, chunk count, and the codec's color scheme value.
- Step through frames or play them in a loop.
- Recognize known Samsung charging-animation sprite layouts and estimate grids for other sheets.
- Override the grid manually when automatic detection is incorrect.
- Convert an image, the current frame, or all detected frames to PNG; batch-convert the listed files.
- Open SPI files or ordinary images in the editor, or create a blank canvas.
- Draw, erase, flood-fill, sample colors, and add built-in icons, imported artwork, or text overlays.
- Adjust colors, replace colors, resize, flip, rotate, and undo/redo edits.
- Edit individual frames or a complete sheet and apply an overlay across frames.
- Export edited artwork as PNG or encode it as SPI with configurable quality, header mode, entropy coding, and complexity.

## Requirements

### Building with the One UI library

The design library and its SESL dependencies are hosted on GitHub Packages. As described in the [upstream setup instructions](https://github.com/tribalfs/oneui-design#usage), package downloads require authentication, including for public packages.

Create a GitHub personal access token (classic) with **read:packages** permission. Put the credentials in your user Gradle properties file (`~/.gradle/gradle.properties`, or `C:\Users\<username>\.gradle\gradle.properties` on Windows):

```properties
gpr.user=YOUR_GITHUB_USERNAME
gpr.key=YOUR_GITHUB_TOKEN
```

Alternatively, set `GITHUB_ACTOR` and `GITHUB_TOKEN` before starting Android Studio or Gradle. Never commit tokens. The build also accepts `gpr.user` / `gpr.key` in the ignored `local.properties` file.

Then sync Gradle and run:

```sh
./gradlew :app:assembleDebug :app:lintDebug
```

The pinned library is `io.github.tribalfs:oneui-design:0.9.4+oneui8`, compatible with this project's API 36 build tools and Kotlin compiler. Its SESL dependencies replace the corresponding upstream AndroidX and Material modules to avoid duplicate classes. A GitHub Packages HTTP 401 error means Gradle is missing valid package credentials.

Release builds enable R8 code optimization and resource shrinking. Run `./gradlew :app:assembleRelease` for APK size testing; debug builds deliberately keep shrinking disabled. Gradle automatically removes unreachable classes and resources, including unused SESL features, while preserving resources referenced by the retained widgets and themes. The optional QR/barcode SDKs (CameraX, ML Kit barcode scanning, and ZXing) are excluded from the One UI dependency because the app does not use them.

R8 writes its removed-class/member report to `app/build/outputs/mapping/release/usage.txt`, resource analysis to `resources.txt`, and the obfuscation map to `mapping.txt` in the same directory. Keep the mapping with each published release for crash diagnosis. Do not add blanket SESL keep rules or delete library resources by filename: widgets load some of their layouts, icons, strings, and styles indirectly.

The release workflow attaches `debug.7z` (7z/LZMA2) alongside the APKs. It preserves the complete mapping folder, native debug symbols, APK metadata and SHA-256 checksums, build identifiers, and the [crash-reporting guide](issue.md). Download the archive from the same release as your APK when decoding an unreadable crash log.

SESL retains the `androidx.appcompat` and `com.google.android.material` class packages. Imports such as `TabLayout` therefore keep those names while resolving to the SESL fork. The editor's Switch/Apply actions sit outside the scrolling tool settings, so they remain reachable when a panel is taller than the available space.

UI icons use the [OneUI Project icon library](https://github.com/OneUIProject/oneui-icons) (`io.github.oneuiproject:icons:1.1.0`) and SESL drawables instead of symbol strings. Icon controls have spoken action labels, and playback updates both its drawable and accessibility label. Release resource shrinking removes unused icons from the collection.

The application minimum remains **API 21**. Resource flags enable DeviceDefault activities below API 28 and OneUI activities on API 28+. `MainActivity` and `SpiEditorActivity` inflate their own view bindings and own their SESL toolbars, menus, search, and navigation. The shared controllers attach playback/editing behavior to the screen; they do not inflate activities or choose toolbar implementations. `EditorChrome` and `PlayerChrome` pass document state and actions between these layers.

The modern `activity_main.xml` composes `content_library`, `content_preview`, and `content_tools`. The modern `activity_spi_editor.xml` composes `editor_canvas`, `editor_frames`, and one layout per tool. Legacy screens are explicitly named `activity_device_player.xml` and `activity_device_editor.xml`; they use framework chrome, with `content_device_library` and `content_device_preview` sharing the API 21 compatible RecyclerView grid. `SpiThumbnailLoader` decodes thumbnails off the UI thread with a bounded cache and cancels queued work when cells are recycled; files that cannot be decoded retain an image placeholder. The main preview shows a checkerboard behind transparent pixels; transparent thumbnail areas blend into their grid cards. In **Settings → Library thumbnails**, enable **Treat black as transparent** to remove black backgrounds and connected near-black compression noise while preserving enclosed black details. Without a black border, only pure black pixels are hidden. This setting defaults to off, persists across launches, and affects only thumbnails; the main preview, editor, and exports retain the original pixels. `styles.xml` defines spacing, typography, and SESL widget variants, with colors inherited from `OneUITheme`. Keep the manifest activity gates: the OneUI design library has a minimum above API 21 and is used only by the API 28+ hosts.

`android.uniquePackageNames=false` accommodates SESL's picker modules, which share `androidx.picker`. AGP 9 otherwise rejects their manifests.

To verify native palette registration on a Samsung device with Colour palette enabled, install the app and instrumentation APKs, then run:

```sh
adb shell am instrument -w -e class org.crazyromteam.maetplayer.SamsungPaletteTest -e verifySamsungPalette true org.crazyromteam.maetplayer.test/androidx.test.runner.AndroidJUnitRunner
```

This opt-in check requires an enabled `android:SemWT_org.crazyromteam.maetplayer` overlay and compares the app's resolved SESL primary color with the overlay manager's result. The ordinary startup test checks widget styles and layout behavior; it does not prove wallpaper palette support. On the diagnosed Android 16 firmware, Samsung skipped metadata refresh during APK updates while older overlays remained active. Applying a fresh palette ran validation, accepted the existing SESL include, and created Maet Player's overlay. Both the app and SESL sample then resolved to the same new accent, and the palette and startup tests passed. No additional color resources or theme overlays in app code were needed.

### Device requirements

| Component | Requirement |
| --- | --- |
| Device | Samsung device with compatible Samsung MAET libraries |
| Android | Project minimum: Android 5.0 / API 21; native device theme below Android 9, OneUI interface on Android 9+; actual codec compatibility depends on firmware |
| Native codec | `libmaet.so` with the decoder symbols used by the JNI bridge |
| Supporting libraries | The bridge also attempts to load `libsxqk.so` and `libsxqk_skia.so`; dependency requirements vary by firmware |
| Library access | Libraries must be visible to the app's native linker namespace |
| CPU | APK builds include `armeabi-v7a` and `arm64-v8a`; the loaded firmware libraries must match the app process ABI |
| Storage | Read access to source files and write access for exports; the app requests broad storage access on Android 11+ |
| SPI encoding | Compatible `maete_*` encoder exports in addition to the decoder exports |

The configured minimum SDK is an installation/build setting, not a guarantee that every Samsung firmware from that Android version is compatible. The native bridge uses reconstructed Samsung ABI structures, so compatibility must also be checked against the device's library version and architecture.

## Device setup and native library access

### 1. Check the firmware libraries

Typical locations are `/system/lib64/` for 64-bit libraries and `/system/lib/` for 32-bit libraries. Their presence can be inspected with ADB, for example:

```sh
adb shell ls /system/lib64/libmaet.so /system/lib64/libsxqk.so /system/lib64/libsxqk_skia.so
adb shell ls /system/lib/libmaet.so /system/lib/libsxqk.so /system/lib/libsxqk_skia.so
```

Missing paths indicate that those particular files are absent; partition layouts can differ between firmware versions. The app loads libraries by name using `dlopen()`, rather than searching arbitrary filesystem locations.

### 2. Expose the libraries through the public library list

For Android versions above 9, configure public library access before expecting SPI operations to work. A library existing on disk does not mean that an installed app can load it.

The usual system list is `/system/etc/public.libraries.txt`. Preserve its existing contents and add the needed library names, one per line, if they are not already present:

```text
libmaet.so
libsxqk.so
libsxqk_skia.so
```

These are the three names explicitly loaded by this project's bridge. A particular firmware may require further dependency or namespace configuration.

Android introduced native linker namespaces in Android 7.0. Public library configuration and partition-specific rules differ across releases; Android 9 also introduced an OEM extension mechanism. Consequently, older firmware can impose restrictions too. See [AOSP's native library namespace documentation](https://source.android.com/docs/core/permissions/namespaces_libraries) and the [ART native loader implementation notes](https://android.googlesource.com/platform/art/+/refs/heads/main/libnativeloader).

Two setup approaches are possible:

- **Direct firmware modification:** merge the entries into the appropriate public library list in a writable system image or ROM, retain the file's permissions and ownership, and reboot. Protected stock partitions generally cannot be edited like ordinary storage.
- **Magisk or KernelSU module:** use a module to overlay the modified list at boot. Build the overlay from the device's existing list and append the required entries. Reboot after enabling the module.

For a conventional module using a system overlay, the relevant layout is:

```text
maet-library-access/
├── module.prop
└── system/
    └── etc/
        └── public.libraries.txt   # Existing device list + MAET entries
```

This illustrates the file placement, not a ready-to-flash module. Module metadata and mounting support depend on the installed root solution; KernelSU setups may require a compatible module mounting implementation. This repository does not include an installer or a tested universal module. Keep a recoverable copy of the original list, because it affects other apps as well.

### 3. Account for Android 12+ manifest requirements

Apps targeting API 31 or later must also request non-NDK vendor native libraries through `<uses-native-library>` entries inside `<application>`. This project targets API 36, but **the current manifest does not contain these declarations**. A public-list change alone may therefore be insufficient on modern firmware. See the [Android manifest documentation](https://developer.android.com/guide/topics/manifest/uses-native-library-element).

For a build intended to request these libraries explicitly, the declarations would be:

```xml
<uses-native-library android:name="libmaet.so" android:required="false" />
<uses-native-library android:name="libsxqk.so" android:required="false" />
<uses-native-library android:name="libsxqk_skia.so" android:required="false" />
```

`required="false"` permits installation when a library is absent; it does not supply the library or make SPI decoding available. Device-side namespace configuration is still necessary. Setting it to `true` instead can prevent installation on devices that do not advertise the library.

The application does not modify the public library list, install a root module, or repair native library access automatically.

## Using the app

1. Install the APK matching your device architecture, or use the universal APK.
2. Grant the storage access requested by the app.
3. Select an SPI from the discovered files or choose a custom source folder.
4. Preview the image. For animations, use the frame controls and play/pause button.
5. If the sheet is split incorrectly, choose the correct column/row grid manually.
6. Convert to PNG, batch-convert the listed files, or open the editor.
7. In the editor, modify the artwork and export it as PNG or SPI.

By default, the file browser checks these directories without recursively scanning subdirectories:

```text
/system/media
/system/omc/VZW/res/media
/odm/omc/VZW/res/media
/product/omc/VZW/res/media
```

Use the custom folder option for other firmware/carrier paths. The main browser resolves folder selections to local filesystem paths, so some document providers may not work there; the editor also supports opening a file through the Android picker.

Default export destinations in shared storage are:

| Output | Location |
| --- | --- |
| Converted image or full decoded sheet | `Documents/MaetPlayer/<name>.png` |
| Current frame | `Documents/MaetPlayer/<name>_f01.png` (frame number varies) |
| All detected frames | `Documents/MaetPlayer/<name>_frames/<name>_01.png`, etc. |
| Edited SPI saved to Documents | `Documents/MaetPlayer/edited/<filename>.spi` |
| Editor export through the Android save picker | User-selected destination |

## MAET and SPI: technical overview

In this project, **MAET** refers to the Samsung native codec exposed by `libmaet.so`, while **SPI** refers to the `.spi` asset stream passed to that codec. Samsung uses these assets for low-power charging graphics and related system artwork.

The description below documents the behavior implemented in this repository. It is not a complete Samsung format specification. The app implements the outer chunk framing and native API integration; Samsung's library handles the compressed payload syntax. Details such as complete header bitfields, prediction rules, transforms, entropy tables, and all profile variants are not implemented or specified here.

### Outer SPI stream layout

The reader treats a file as consecutive length-prefixed chunks:

```text
+----------------------+-----------------------------+
| uint32 payload_size  | payload_size bytes of MAET  |
| 4 bytes, little-endian| bitstream payload           |
+----------------------+-----------------------------+
| uint32 payload_size  | next MAET payload           |
+----------------------+-----------------------------+
| ...                                                |
+----------------------------------------------------+
```

| Relative offset | Size | Meaning |
| --- | --- | --- |
| `+0x00` | 4 bytes | Size of this chunk's payload, excluding the length field |
| `+0x04` | `payload_size` bytes | Encoded data supplied to `maetd_decode()` |
| `+0x04 + payload_size` | Next record | Following chunk's size field, if present |

The native code reads and writes the size as a host `uint32_t`; the supported Android ARM environments are little-endian. There is no separate outer magic signature checked by this parser. A `.spi` extension alone does not validate the contents.

The project's encoder emits exactly two chunks for one input bitmap:

```text
[4-byte header length][MAET sequence header]
[4-byte frame length ][MAET encoded image  ]
```

Thus `file_size = 8 + header_payload_size + frame_payload_size` for this encoder's output. A header chunk is not an animation frame, and the number of chunks must not be interpreted as the number of frames.

The UI identifies compact sequence headers as **Short SQH**, labeled `0xAA 0x11`. This is a label for the codec header mode, not a fixed signature at file offset zero: the first four bytes of this SPI wrapper are a chunk length. The header is generated by Samsung's encoder rather than assembled manually by the app.

### How decoding works

```text
SPI file / byte array
        |
        v
Kotlin MaetDecoder -> libmaet_jni.so
        |
        v
Read length-prefixed chunks in order
        |
        v
libmaet.so: initialize -> create context -> decode payloads
        |
        v
Query dimensions -> clone decoded pixels as RGBA8888
        |
        v
Android Bitmap -> optional sprite slicing -> preview / editor / PNG
```

1. **Load native libraries.** `MaetDecoder` loads the app's `libmaet_jni.so` with `System.loadLibrary("maet_jni")`. The bridge attempts `dlopen()` on `libsxqk_skia.so`, `libsxqk.so`, and `libmaet.so`, using `RTLD_NOW | RTLD_GLOBAL`, then resolves codec functions with `dlsym()`.
2. **Initialize the codec.** The bridge requires `maet_init()` to succeed and creates a decoder with `maetd_create()`, passing a two-element `uint64_t` initialization array containing `{1, 0}`.
3. **Feed chunks sequentially.** Each payload is wrapped in a zero-initialized `BitbDesc` with a data pointer and byte count, then passed to `maetd_decode()` using the same context. The four-byte outer length is not included in the payload passed to the codec.
4. **Query the decoded image.** `maetd_config()` obtains width with command `0xC9`, height with `0xCA`, and the reported color scheme with `0x19D` where needed. These are native API command IDs, not SPI file offsets.
5. **Obtain pixels.** The bridge allocates `width × height × 4` bytes and calls `maetd_clone()` with an `ImgbDesc` requesting codec colorspace `500` (RGBA8888), stride `width × 4`, and the output buffer.
6. **Create Android output.** Bitmap-returning APIs create `Bitmap.Config.ARGB_8888` images and premultiply the RGB channels by alpha. The native surface preview writes RGBA rows to an `ANativeWindow`. PNG conversion uses Android's bitmap compression API.
7. **Release resources.** Decoder contexts are deleted when the symbol is available, and temporary native pixel buffers are freed.

The single-image decoding path feeds all chunks and then clones the decoder's current image. For a sprite sheet, that image is the complete sheet. For a stream containing multiple decoded pictures, it is the final current image rather than an export of every frame.

The frame-array path checks each successful decode's status array. When `stat[2]` is `2` or `18`, it clones the current decoded picture into a bitmap. If no pictures were collected during the loop, it attempts one final clone. These values are the bridge's observed frame-output markers, not a complete enumeration of MAET chunk types.

The parser stops when a size is zero or extends past the available bytes. It can therefore stop at trailing or malformed data rather than rejecting the entire file. The single-image path logs decode return values but does not abort on every per-chunk codec error; this implementation is not a strict bitstream validator.

### Native buffer ABI

The bridge reconstructs Samsung's native descriptors in [maet_jni.cpp](app/src/main/cpp/maet_jni.cpp). They are in-memory call structures, **not serialized SPI headers**.

| Descriptor | Key offsets used by the bridge |
| --- | --- |
| `BitbDesc` | `+0x20`: payload pointer; `+0x30`: payload size/capacity |
| `ImgbDesc` | `+0x20`: width; `+0x24`: height; `+0x30`: colorspace; `+0x34`: byte stride; `+0x44`: secondary height; `+0x58`: pixel pointer |
| `MaeteCdesc` | Encoder creation parameters: version, dimensions, rate control, QP, frame interval, colorspace, and callback pointers |
| `MaeteStat` | Encoded byte count, frame number/type, QP, and slice information |

The descriptor definitions and padding are firmware/ABI-sensitive. Although both ARM ABIs are configured for builds, that configuration alone does not establish that the reconstructed layout works with every 32-bit or 64-bit Samsung library.

### Alpha and pixel representation

The native bitmap-returning path treats cloned pixels as straight RGBA and converts them to Android's premultiplied representation:

```text
premultiplied_channel = (straight_channel * alpha + 127) / 255
```

Fully transparent pixels are zeroed. Encoding performs the reverse conversion for partially transparent pixels, with rounding and clamping, before handing the input to MAET. This prevents normal Android drawing from misinterpreting transparent edges. Premultiplication/unpremultiplication can introduce rounding differences, so even the QP 0 mode does not imply byte-identical recovery of the original SPI file or every original transparent RGB value.

## Animation and sprite-sheet handling

There are two distinct representations:

- **Multiple decoded pictures:** `decodeSpiFrames()` / `decodeSpiBytesFrames()` collect pictures emitted by the codec. When there is more than one, the frame loader uses them directly.
- **One decoded sprite sheet:** if decoding produces one image, `SpiFrameSplitter` determines whether it contains a grid and slices it into frames in row-major order: left to right, then top to bottom.

Known layouts encoded in the source are:

| Asset name | Grid | Result |
| --- | --- | --- |
| `charging_vi_level*.spi` | 11 columns × 4 rows | 44 frames, provided dimensions divide evenly |
| `new_vi_level_*.spi` | 5 × 5 | 25 frames; a 3300 × 1005 sheet yields 660 × 201 tiles |
| `percentage.spi` | 10 × 1 | Ten digit tiles when dimensions and aspect ratio match |
| Known static assets such as `charging_vi_100.spi`, `battery_error.spi`, and `new_vi_*_100.spi` | 1 × 1 | Keep the image intact |

Other images use pixel-based heuristics. The detector considers dividing grids with up to 16 columns/rows and at most 64 total tiles, compares boundary occupancy and luminance changes, then scores sampled tile silhouettes and luminance similarity. It falls back to one image when no candidate qualifies. This is inference from pixels, not grid metadata parsed from the MAET payload.

The preview player schedules frames at **90 ms intervals**, approximately **11.1 frames per second**. It does not derive original playback timing from the stream. Grid slicing likewise does not recover the timing or state-selection logic used by Samsung's system charging application.

For a multi-picture stream, the frame loader stores the first picture as its sheet reference; there is no original combined sheet. The native full-image conversion path instead returns the final decoder image. Use **Export All Frames** to preserve the separately decoded pictures as PNGs.

## Encoding edited artwork back to SPI

Encoding uses Samsung's `maete_create`, `maete_config`, `maete_encode_header`, `maete_push`, `maete_encode`, and `maete_delete` exports.

The bridge prepares straight RGBA8888 pixels, creates an encoder with descriptor version `1`, disables rate control, selects an all-intra frame interval of `1`, requests profile `2`, generates a sequence header, pushes the bitmap, and encodes one image. Header and image are then written using the length-prefixed framing described above.

| Setting | Range/default | Implementation |
| --- | --- | --- |
| QP | `0..51`, default `0` | Constant quantization parameter; UI describes `0` as lossless RGBA and higher values as quality/size tradeoffs using YUVA |
| Compact header | Default enabled | Short SQH option via command `0x501B` |
| SBAC entropy coding | Default enabled | Codec entropy-coding option via command `0x5015` |
| Complexity | `1..5`, default `3` | Encoder effort setting via command `0x0834` |
| Profile | Fixed `2` | Command `0x501A`; selected in the bridge to preserve RGBA/colorspace and alpha flags |
| Pixel format | Fixed `500` | RGBA8888 input descriptor |

The compressed coding tools and exact quality behavior are supplied by the device library; the project does not independently implement or fully document them. The bridge currently does not check every configuration command's return value, so firmware support for each option must be verified on-device.

**Multi-frame editor export assembles the frames into a single sprite-sheet bitmap and encodes that bitmap.** It does not recreate an original multi-picture stream or preserve its original chunk structure, timing, or codec metadata. A file that decodes successfully in this app is not automatically guaranteed to behave identically in Samsung's system consumer.

The Documents export path attempts to decode the new bytes for a visual verification preview. This is not a byte-for-byte losslessness test or an exhaustive compatibility test.

## Building from source

The checked-in configuration uses:

- Android Gradle Plugin `9.0.1` and Gradle wrapper `9.2.1`.
- Gradle daemon Java toolchain `21`; Java source/target compatibility `11`.
- Compile SDK `36`, minor API level `1`; target SDK `36`; minimum SDK `21`.
- CMake `3.22.1`, C++17, and an Android NDK installation supported by the configured toolchain.
- ARMv7, ARM64, and universal APK outputs.

Open the repository in a compatible Android Studio installation, install the matching Android SDK/NDK/CMake components, let Gradle sync, and build the `app` module. SDK paths belong in your local Android Studio configuration or `local.properties`.

From PowerShell on Windows:

```powershell
.\gradlew.bat assembleDebug
```

From a Unix shell:

```sh
./gradlew assembleDebug
```

APKs are written under `app/build/outputs/apk/debug/`. The build compiles the JNI bridge and links Android platform libraries; it dynamically loads Samsung's codec at runtime. Building successfully on a desktop does not provide `libmaet.so` or establish device compatibility.

The sprite-grid unit tests can be run with:

```powershell
.\gradlew.bat testDebugUnitTest
```

These tests cover Kotlin grid detection using generated pixel data. Actual MAET decoding/encoding and native ABI compatibility require tests on a supported Samsung device.

## Source map

| File | Responsibility |
| --- | --- |
| [MainActivity.kt](app/src/main/java/org/crazyromteam/maetplayer/MainActivity.kt) | OneUI player activity host |
| [PlayerController.kt](app/src/main/java/org/crazyromteam/maetplayer/PlayerController.kt) | Shared library, embedded preview, editor navigation, grid selection, PNG and batch conversion |
| [MaetDecoder.kt](app/src/main/java/org/crazyromteam/maetplayer/MaetDecoder.kt) | Kotlin external function declarations and JNI library loading |
| [maet_jni.cpp](app/src/main/cpp/maet_jni.cpp) | Samsung library loading, native ABI descriptors, SPI framing, codec calls, pixel conversion |
| [SpiFrameSplitter.kt](app/src/main/java/org/crazyromteam/maetplayer/SpiFrameSplitter.kt) | Known layouts, heuristic grid detection, frame slicing, sheet assembly |
| [SpiEditorActivity.kt](app/src/main/java/org/crazyromteam/maetplayer/SpiEditorActivity.kt) | OneUI editor activity host |
| [EditorController.kt](app/src/main/java/org/crazyromteam/maetplayer/EditorController.kt) | Shared editor workflow, frame state, undo/redo, encoder options, exports |
| [SpiEditorCanvasView.kt](app/src/main/java/org/crazyromteam/maetplayer/SpiEditorCanvasView.kt) | Drawing, view transforms, interactive overlays, canvas tools |
| [SpiColorTools.kt](app/src/main/java/org/crazyromteam/maetplayer/SpiColorTools.kt) | Palette extraction, color replacement, fill, adjustments, image transforms |
| [SpiIconLibrary.kt](app/src/main/java/org/crazyromteam/maetplayer/SpiIconLibrary.kt) | Built-in editor icon artwork |
| [SpiFrameSplitterTest.java](app/src/test/java/org/crazyromteam/maetplayer/SpiFrameSplitterTest.java) | Generated sprite-grid detection tests |

## Troubleshooting

| Symptom | What to check |
| --- | --- |
| `Failed to load libmaet.so` | Confirm the firmware contains a matching-ABI library and exposes it to the app namespace. Review the public library list and, on modern builds, manifest requirements. |
| `Failed to load libsxqk.so` / `libsxqk_skia.so` | Check supporting libraries, their dependencies, and visibility. These load failures are logged; required codec symbols determine whether decoding can proceed. |
| `Required libmaet decoder symbols missing` | The library could not load or does not export the expected decoder API. |
| Viewing works but encoding fails | The firmware may lack compatible `maete_*` encoder exports or reject an encoder option/input. |
| No SPI files listed | Check storage permissions, actual firmware paths, and the custom folder selection. The scan is not recursive. |
| Frames are cut incorrectly | Select the grid manually; pixel heuristics cannot identify every layout. |
| Playback speed differs from Samsung's charging screen | The preview uses a fixed 90 ms interval rather than original application timing. |
| Export fails | Check shared storage permissions, destination availability, free space, and the status message. |
| Large sheets fail or the app runs out of memory | One RGBA image requires approximately `width × height × 4` bytes; decoded frames, sheets, overlays, and undo snapshots add further copies. |
| The APK installs but SPI operations fail | Installation does not verify the presence, visibility, exported symbols, or ABI compatibility of Samsung's runtime codec. |

Native diagnostics use the `MAET-BRIDGE` log tag:

```sh
adb logcat -s MAET-BRIDGE
```
