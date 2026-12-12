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
1. Download `Logcat-JSON-Reader-<version>.zip` from the repo's **Releases** page. Do not unzip it.
2. Open Android Studio.
   - On the welcome screen: **Plugins** (left sidebar) → ⚙️ gear icon at the top.
   - Or inside a project: **Settings** (`Cmd+,` on macOS, `Ctrl+Alt+S` on Windows/Linux) → **Plugins** → ⚙️ gear icon at the top.
3. Choose **Install Plugin from Disk…** and select the downloaded ZIP.
4. Studio warns that the plugin is from an unknown source (the build is unsigned). Accept to continue.
5. Click **Apply / OK**, then **Restart IDE** when prompted.
6. After the restart, open the **Logcat JSON Reader** tool window from the bar at the bottom of the IDE (or **View → Tool Windows → Logcat JSON Reader**).
7. Start an emulator or connect a device with USB debugging enabled, pick it in the device dropdown (use **Refresh devices** if it is missing), and click **Start capture**.

**Updating:** open **Settings → Plugins → Installed**, find *Logcat JSON Reader*, uninstall it (⋮ menu → Uninstall), restart, then install the new ZIP the same way.

**Requirements:** Android Studio build 262 or newer (2026.2+), and `adb` available in the Android SDK (`ANDROID_HOME`, the default SDK location, or on `PATH`).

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
