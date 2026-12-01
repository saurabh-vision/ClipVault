# Security Policy — ClipVault

ClipVault is designed around a zero-trust, privacy-first threat model. We take vulnerabilities seriously and appreciate responsible disclosure.

## Supported Versions

Only the latest release candidate or stable release receives active security patches:

| Version | Supported |
|---------|-----------|
| 1.0.0-rc.1 | ✅ Yes |
| < 1.0.0-rc.1 | ❌ No |

---

## Reporting a Vulnerability

> [!CAUTION]
> **Do NOT file public GitHub issues for security vulnerabilities.**

To report a vulnerability responsibly:
1. Use **GitHub Private Vulnerability Reporting** directly at:
   **[https://github.com/saurabh-vision/clipvault/security/advisories](https://github.com/saurabh-vision/clipvault/security/advisories)**
2. Provide a detailed summary including:
   - Affected component(s) (e.g. key derivation, biometric auth, clipboard isolation)
   - Step-by-step reproduction instructions or proof-of-concept
   - Impact assessment
   - Suggested remediation (if known)

### Response Timeline
- **Initial Acknowledgement:** Within 48 hours.
- **Triage & Assessment:** Within 7 business days.
- **Fix & Advisory Release:** Coordinated disclosure typically within 30 to 90 days depending on severity.

---

## What is NOT Considered a Vulnerability

The following scenarios are explicitly out-of-scope based on ClipVault's threat model:

1. **Compromised Host OS / Rooted Device:** If an attacker has root privileges or physical unrestricted access to an unlocked device running compromised operating system components, local app sandboxing guarantees no longer hold.
2. **Keylogger / Malicious Active Keyboard:** If a user chooses to use a third-party keyboard known to leak keystrokes instead of ClipVault Keyboard, ClipVault cannot prevent that third-party keyboard from observing inputs.
3. **Intentional Offline Status:** Inability to sync across devices or lack of remote recovery is a design feature, not a bug.

