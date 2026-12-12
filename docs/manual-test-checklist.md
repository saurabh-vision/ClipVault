# ClipVault Manual Test Checklist (Real Device)

Use this step-by-step checklist before tagging a public release on a physical Android phone (recommended: Android 10+ and an OEM device such as Xiaomi/Samsung/OnePlus).

## 1. Install & Upgrade
- [ ] Clean install release APK/AAB: app icon, monochrome icon, label (`ClipVault`), and splash screen render cleanly.
- [ ] Upgrade install over previous version: existing clips, templates, and vault entries remain intact.
- [ ] App launches cleanly to Onboarding (fresh install) or Clips (existing setup).

## 2. Onboarding Wizard
- [ ] Wizard shows `Step X of N`, Back, and Skip on optional steps.
- [ ] Enable Keyboard shows Android's standard warning reassurance card and updates to a green check upon returning from Settings.
- [ ] Select Keyboard opens system IME picker and updates to a green check.
- [ ] OEM battery/autostart tip appears on supported OEMs and opens settings without crashing.
- [ ] "Try it" live test captures a copied string and advances cleanly.

## 3. Capture & Paste Loop
- [ ] **Auto mode (ClipVault Keyboard active):** Copy text in another app (Chrome/Notes) -> Clip appears in Clips tab and keyboard Clips strip.
- [ ] **Tile mode (another keyboard active):** Copy text -> tap Quick Settings **Save Clip** tile -> transparent `CaptureActivity` saves clip in one tap.
- [ ] **Paste:** Tap a clip on the keyboard Clips tab -> text inserts into the focused field in the target app.
- [ ] **Sensitive & Password fields:** Keyboard suppresses clipboard UI in password fields; sensitive clips are masked and require confirmation before paste.

## 4. Typing Keyboard
- [ ] Letters, single-tap Shift, double-tap Caps Lock, and auto-capitalization work.
- [ ] `123` and `=\<` symbol layers, comma/period, space, and Emoji panel work.
- [ ] Tools / grapheme operations (e.g. reverse/count on ZWJ emoji like `👨‍👩‍👧‍👦`) preserve whole emoji clusters on Android ICU.
- [ ] Backspace long-press repeats and deletes by word on prolonged hold.
- [ ] Enter adapts to `Send` / `Search` / `Go` / `Next` / `Done`.
- [ ] Switch-keyboard button switches back to Gboard/system keyboard cleanly.

## 5. Clips Tab
- [ ] Search filters via FTS4; special queries like `"a*(` do not crash; `"No results for ..."` appears cleanly.
- [ ] Filter chips (`All`, `Pinned`, `Favorites`, `OTP`, `Links`, `Phone`, `Email`, `Folders`) work.
- [ ] Date headers (`Pinned`, `Today`, `Yesterday`, `This week`, `Earlier`) render accurately.
- [ ] Single-tap copies without re-saving a duplicate; swipe right pins; swipe left moves to Trash with Undo snackbar.
- [ ] Overflow -> **View / Edit** opens detail sheet; edit-in-place updates clip content.
- [ ] Long-press enters multi-select; system Back exits multi-select first.

## 6. Templates
- [ ] Empty state **Add sample templates** adds 8 EN+HI examples only when tapped.
- [ ] Editor inserts variables (`{Name}`, `{Day}`, `{Month}`, `{Clipboard}`) at cursor; live preview highlights sample values.
- [ ] Fill form remembers last-used values and supports `Copy` and `Save as clip`.
- [ ] Keyboard Templates tab: no-var template inserts in 1 tap; with-var template opens inline mini-form and inserts via `commitText`.

## 7. Vault & Autofill
- [ ] Setup shows no-recovery warning and requires `"I understand"` checkbox.
- [ ] Unlock supports BiometricPrompt and Master Password; repeated failures trigger persisted progressive delay.
- [ ] Secrets are masked by default and auto-hide 10 s after reveal; copied password is marked sensitive (`EXTRA_IS_SENSITIVE`), not captured, and auto-cleared after 30 s if unchanged.
- [ ] `FLAG_SECURE` blanks recents thumbnail on Vault screens.
- [ ] Keyboard Vault tab requires unlock, inserts username/password separately, and locks again when keyboard closes.
- [ ] Change master password succeeds and unlocks with new password.
- [ ] Autofill offers matching domain/app credentials only after unlock.

## 8. Scan (OCR & QR)
- [ ] Opens from More, Clips FAB, and `ScanTileService`.
- [ ] Camera permission rationale, denied, and permanently denied ("Open settings") flows work.
- [ ] Gallery pick (`PickVisualMedia`) works even without camera permission.
- [ ] Text mode shutter captures and runs offline English/Hindi OCR; Cancel stops OCR without freezing UI.
- [ ] QR mode decodes URL (shows trust warning + Open link), Wi-Fi (masks password + sensitive copy + Save to Vault), Phone/Email/SMS.

## 9. Settings, Backup, Stats & Accessibility
- [ ] Essentials show Theme, Language (`en`/`hi` per-app locale on Android 13+), Capture status, History retention, Backup.
- [ ] Backup export creates `.cvbak` via SAF; Restore preview shows counts; wrong password / corrupt file fails safely.
- [ ] **Clear cache** removes temp cache only; **Clear remembered template values** resets template form memory.
- [ ] Stats shows on-device counts/breakdown or empty state for new users.
- [ ] Font scale `1.3x` / `2.0x` and TalkBack: no clipped text, >= 48dp touch targets, `contentDescription` on icons.
