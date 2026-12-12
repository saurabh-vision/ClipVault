# Privacy & Security Verification Architecture

ClipVault provides a built-in **"Verify it yourself"** inspection suite that surfaces verifiable, runtime-derived evidence and build assertions directly to the user. Rather than asking users to trust marketing claims, ClipVault allows users and auditors to verify every security and privacy invariant directly in the app or via standard Android SDK command-line utilities.

---

## 1. Verifiable Invariants & Checks

The verification engine evaluates **10 specific runtime and build-time checks** grouped into four categories:

### A. Network
1. **No Internet Permission (`NO_INTERNET_PERMISSION`)**
   - **What it checks:** Confirms that `android.permission.INTERNET` is absent from the installed package's requested permissions.
   - **Enforcement:** Android enforces socket restrictions at the Linux kernel level (UID-based networking filters) and framework binder IPC level. An app without `INTERNET` cannot open raw sockets, connect to HTTP endpoints, or resolve DNS queries.
   - **Audit Command:**
     ```bash
     adb shell dumpsys package com.saurabhvision.clipvault | grep -i permission
     ```

2. **Network Capability Self-Test (`NETWORK_SELF_TEST`)**
   - **What it checks:** On explicit user request, attempts a 1-second non-blocking socket connection to loopback (`127.0.0.1:9`).
   - **Expected Result:** Throws `java.lang.SecurityException` ("Permission denied (missing INTERNET permission)").
   - **Boundaries:** Runs only when initiated by the user. Does not touch external IP addresses, domain names, or cellular/Wi-Fi interfaces.

### B. Components & Attack Surface
3. **No Tracker or Analytics Components (`NO_ANALYTICS_COMPONENTS`)**
   - **What it checks:** Scans all declared activities, services, broadcast receivers, and content providers in the installed package against a denylist of 27 commercial tracking, advertising, analytics, and crash-reporting SDKs.
   - **Audit Command:**
     ```bash
     apkanalyzer manifest components app-release.apk
     ```

4. **Exported Attack Surface (`EXPORTED_ATTACK_SURFACE`)**
   - **What it checks:** Asserts that only intentional, well-defined OS integration points are exported:
     - `MainActivity` (Launcher intent filter)
     - `ShareReceiverActivity` (`ACTION_SEND` and `ACTION_PROCESS_TEXT`)
     - `ClipKeyboardService` (`android.permission.BIND_INPUT_METHOD`)
     - `ClipAutofillService` (`android.permission.BIND_AUTOFILL_SERVICE`)
   - All internal activities, database providers, and services have `android:exported="false"`.
   - **Audit Command:**
     ```bash
     adb shell dumpsys package com.saurabhvision.clipvault | grep -A 10 "Activity Provider Service Receiver"
     ```

5. **Declared Permissions Audit (`DECLARED_PERMISSIONS`)**
   - **What it checks:** Plain-language audit of all permissions requested in the package. ClipVault requests only:
     - `android.permission.USE_BIOMETRIC` (optional local vault unlock)
     - `androidx.core.content.FileProvider` (local share card image dispatch, no permission)
     - Removes `android.permission.ACCESS_NETWORK_STATE` (stripped via manifest merge rule).
   - **Audit Command:**
     ```bash
     aapt2 dump badging app-release.apk | grep uses-permission
     ```

### C. Build & Signing Integrity
6. **Not Debuggable (`NOT_DEBUGGABLE`)**
   - **What it checks:** Inspects `ApplicationInfo.FLAG_DEBUGGABLE`. Production release builds must not be debuggable to prevent JDWP attachment and memory extraction.

7. **System Backup Disabled (`BACKUP_DISABLED`)**
   - **What it checks:** Verifies `ApplicationInfo.FLAG_ALLOW_BACKUP == 0` (`android:allowBackup="false"`).
   - **Purpose:** Prevents Android Cloud Backup and `adb backup` from extracting encrypted databases, encryption keys, or DataStore preferences.
   - **Audit Command:**
     ```bash
     aapt2 dump xmltree app-release.apk --file AndroidManifest.xml | grep -i allowBackup
     ```

8. **Signing Certificate Fingerprint (`SIGNING_CERTIFICATE`)**
   - **What it checks:** Extracts the SHA-256 fingerprint of the signing certificate from `SigningInfo` (API 28+) or `signatures` (API 26-27).
   - **Verification:** Users can match this fingerprint against the official published release key on GitHub or F-Droid.
   - **Audit Command:**
     ```bash
     apksigner verify --print-certs app-release.apk
     ```

9. **Installation Source (`INSTALL_SOURCE`)**
   - **What it checks:** Identifies the installer package (e.g., F-Droid, Google Play, GitHub Session/Sideload).

10. **Build-Time Dependency Audit (`BUILD_DEPENDENCY_AUDIT`)**
    - **What it checks:** Loads `dependencies.txt` packaged as an asset during build. Verifies that the Gradle release classpath was checked against the 27 tracker SDK coordinates and contained 0 matches.
    - **Build Task:**
      ```bash
      ./gradlew checkNoTrackerDependencies
      ```

---

## 2. Local Database Encryption Check

- **SQLCipher Database Header Verification (`DATABASE_ENCRYPTED`)**
  - Standard SQLite databases begin with the 16-byte ASCII header string `"SQLite format 3\000"`.
  - ClipVault verifies the raw 16-byte header of `/data/data/com.saurabhvision.clipvault/databases/clipvault.db`.
  - When properly encrypted via SQLCipher v4, the header contains pseudorandom ciphertext bytes and NEVER matches the SQLite plaintext magic string.

---

## 3. Honest Claims & Limitations

ClipVault adheres to a strict **honest claims policy**:

> [!IMPORTANT]
> **What this verification suite CAN prove:**
> 1. The currently installed APK declares zero network permissions.
> 2. Android's OS kernel will actively block any socket opened by this UID.
> 3. The release binary contains no known tracking, ad, or telemetry libraries in its dependency tree.
> 4. The local SQLite database file is encrypted with SQLCipher.
> 5. System cloud and ADB backups are disabled.
> 6. The `CAMERA` permission is used strictly on-demand on the Scan screen with zero image persistence to disk.

> [!WARNING]
> **What this verification suite CANNOT prove:**
> 1. It cannot detect OS-level spyware, malicious custom ROMs, or compromised device firmware.
> 2. It cannot inspect the integrity of a rooted device if a privileged root process intercepts system calls.
> 3. It cannot guarantee what an uninstalled older build of another application did in the past.
> 4. It does not replace personal source code inspection and building directly from source on GitHub.

