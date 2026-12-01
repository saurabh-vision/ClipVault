package com.clipvault.app.features.keyboard

import android.content.Intent

class FakeKeyboardStatusChecker(
    var enabled: Boolean = false,
    var selected: Boolean = false,
) : KeyboardStatusChecker {

    var pickerShown: Boolean = false
    var settingsIntentCreated: Boolean = false

    override fun isEnabled(): Boolean = enabled

    override fun isSelected(): Boolean = selected

    override fun createInputMethodSettingsIntent(): Intent {
        settingsIntentCreated = true
        return Intent()
    }

    override fun showInputMethodPicker() {
        pickerShown = true
    }
}

