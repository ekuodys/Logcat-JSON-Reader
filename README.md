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

## Install
Download the ZIP from the repo's **Releases** page, then in Android Studio: **Settings → Plugins → ⚙️ → Install Plugin from Disk…** and restart. The build is unsigned, so Studio will warn about an unknown source.

## Publishing a new version
1. Bump `version` in `build.gradle.kts` (e.g. `0.1.1`) and commit.
2. Run the tests and build the plugin ZIP:

       JAVA_HOME="$HOME/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew test buildPlugin

   The file is `build/distributions/Logcat-JSON-Reader-<version>.zip`.
3. Tag and push:

       git tag v<version>
       git push origin main v<version>

4. On GitHub: **Releases → Draft a new release**, choose the tag, add release notes, attach the ZIP, and publish. Optionally include its checksum (`shasum -a 256 <zip>`).
   With the GitHub CLI: `gh release create v<version> build/distributions/Logcat-JSON-Reader-<version>.zip --title "v<version>" --notes "..."`.

Release notes should mention that the build is unsigned and that sensitive-data masking is not implemented yet, so it should not be used with real payment data.
