# Reporting crashes and codec problems

If Maet Player crashes, open an issue with the release version, steps to reproduce, and the full crash log. You can report an undecoded log; the instructions below help make obfuscated names readable.

## Decode unreadable class or method names

Release builds use R8 shrinking, so a crash log may contain names such as `a8.t0` instead of `EditorController`.

1. Download `debug.7z` from **the same GitHub release as the APK that crashed**. A mapping from another release or local rebuild can produce incorrect results.
2. Extract it with 7-Zip or another tool that supports 7z/LZMA2. Check `debug/build-info.txt` and `debug/apk/output-metadata.json` for the release and build identity. `debug/apk/SHA256SUMS` records the published APK hashes.
3. Save the original Java/Kotlin stack trace as `crash.txt`. Include the exception, all `Caused by` sections, and stack frames.
4. Run [R8 Retrace](https://developer.android.com/tools/retrace), included in the Android SDK Command-line Tools, with `debug/mapping/mapping.txt`.

Linux/macOS (from the directory containing the extracted `debug` folder):

```sh
"$ANDROID_HOME/cmdline-tools/latest/bin/retrace" debug/mapping/mapping.txt crash.txt > crash-readable.txt
```

Windows PowerShell (adjust the SDK path if needed):

```powershell
& "$env:LOCALAPPDATA/Android/Sdk/cmdline-tools/latest/bin/retrace.bat" debug/mapping/mapping.txt crash.txt > crash-readable.txt
```

Attach both `crash.txt` and `crash-readable.txt` to the issue. If you cannot run Retrace, attach the original log and identify the exact release so we can decode it. Remove personal information from logs before posting.

`debug.7z` contains diagnostic files, not a debug APK or a codec installation. Its `mapping` folder also preserves R8 configuration, removal, and resource reports. `native-debug-symbols.zip` contains symbols for the app's native bridge; maintainers can use these with [ndk-stack](https://developer.android.com/ndk/guides/ndk-stack) for native crashes. Retrace does not decode native addresses, and this archive does not contain symbols for Samsung's proprietary codec libraries.

## If the log points to the Samsung codec

Messages such as `UnsatisfiedLinkError`, `dlopen failed`, missing `maet_*` symbols, or a native crash mentioning `libmaet.so` or `libmaet_jni.so` may indicate library access, codec/ABI compatibility, malformed input, or a bug in the app's native bridge. The log alone does not establish which one caused the problem.

Maet Player needs compatible Samsung codec libraries that are accessible to the app. Follow the repository's [device setup and native library access guide](README.md#device-setup-and-native-library-access); merely finding `libmaet.so` on the phone does not establish that the app can load it.

If you have access to a newer Samsung phone whose firmware includes compatible codec libraries **and exposes them to apps**, try the same APK, input file, and operation there. Newer firmware may behave differently, but it does not guarantee compatibility. Please report whether it works, fails in the same way, or produces a different error on each device. These comparisons can help us investigate.

## Include in your issue

- Release tag/Version Number and APK filename/ABI; include `build-info.txt` if available. State if this is a local build.
- Samsung model number, chipset if known, Android/One UI version, and firmware build number for each device tested.
- Whether the codec libraries are present and exposed to the app, and how library access was configured.
- The exact operation and reproduction steps, expected result, and actual result.
- Original and retraced crash logs; for a native crash, include the native backtrace/tombstone and build IDs if available.
- The affected SPI file if you can share it, or its dimensions and whether other files work.
- Results on any other Samsung phone tested, including successful results. If you cannot test another device, say so; you can still report the issue.
