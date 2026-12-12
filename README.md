# Logcat-JSON-Reader

Android Studio plugin that captures JSON payloads from `adb logcat`, beautifies them and compares two of them side by side (IntelliJ Diff viewer, object key order ignored).

Local only: no network calls, nothing written to disk. Do not commit real logs or payment data; use synthetic fixtures.

## MVP features
- Live capture from `adb logcat` (Start / Stop / Clear)
- JSON detection in log lines (string-aware, validated)
- Beautified preview, Copy JSON
- Filter by tag, time or content
- Select two entries, Compare selected

## Not yet implemented
Multi-line JSON reconstruction, sensitive-data masking, ignore-fields UI, export, expand/collapse.

## Build & run
Requires a JDK that can run the target Android Studio (the build uses the local install, see `build.gradle.kts`; override with `-PstudioPath=...`).

    ./gradlew test
    ./gradlew runIde
