package com.clipvault.app.debug

import android.annotation.SuppressLint
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.webkit.WebView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.app.Activity

/**
 * Debug-only test harness activity providing native login, sign-up, username-only, and WebView forms.
 * Excluded from release builds.
 */
class AutofillTestActivity : Activity() {

    lateinit var loginUsernameEdit: EditText
    lateinit var loginPasswordEdit: EditText
    lateinit var loginSubmitButton: Button

    lateinit var signupNewPasswordEdit: EditText
    lateinit var signupSubmitButton: Button

    lateinit var usernameOnlyEdit: EditText
    lateinit var usernameOnlySubmitButton: Button

    lateinit var webView: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = ScrollView(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }

        // Section 1: Native Login Form
        container.addView(TextView(this).apply { text = "1. Native Login Form" })
        loginUsernameEdit = EditText(this).apply {
            id = View.generateViewId()
            hint = "Username"
            setAutofillHints(View.AUTOFILL_HINT_USERNAME)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
        }
        container.addView(loginUsernameEdit)

        loginPasswordEdit = EditText(this).apply {
            id = View.generateViewId()
            hint = "Password"
            setAutofillHints(View.AUTOFILL_HINT_PASSWORD)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
        }
        container.addView(loginPasswordEdit)

        loginSubmitButton = Button(this).apply {
            text = "Login"
            setOnClickListener {
                loginUsernameEdit.clearFocus()
                loginPasswordEdit.clearFocus()
            }
        }
        container.addView(loginSubmitButton)

        // Section 2: Native Sign-Up Form (NEW_PASSWORD)
        container.addView(TextView(this).apply { text = "2. Native Sign-Up Form" })
        signupNewPasswordEdit = EditText(this).apply {
            id = View.generateViewId()
            hint = "New Password"
            setAutofillHints("newPassword")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
        }
        container.addView(signupNewPasswordEdit)

        signupSubmitButton = Button(this).apply {
            text = "Sign Up"
            setOnClickListener {
                signupNewPasswordEdit.clearFocus()
            }
        }
        container.addView(signupSubmitButton)

        // Section 3: Username-Only Step Form
        container.addView(TextView(this).apply { text = "3. Username-Only Form" })
        usernameOnlyEdit = EditText(this).apply {
            id = View.generateViewId()
            hint = "Username only"
            setAutofillHints(View.AUTOFILL_HINT_USERNAME)
            inputType = InputType.TYPE_CLASS_TEXT
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
        }
        container.addView(usernameOnlyEdit)

        usernameOnlySubmitButton = Button(this).apply {
            text = "Next"
            setOnClickListener {
                usernameOnlyEdit.clearFocus()
            }
        }
        container.addView(usernameOnlySubmitButton)

        // Section 4: WebView Form
        container.addView(TextView(this).apply { text = "4. WebView Form (webDomain test)" })
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
            val html = """
                <!DOCTYPE html>
                <html>
                <body>
                    <form action="/login" method="post">
                        <input type="text" name="username" autocomplete="username" placeholder="Web Username"><br>
                        <input type="password" name="password" autocomplete="current-password" placeholder="Web Password"><br>
                        <button type="submit">Web Login</button>
                    </form>
                </body>
                </html>
            """.trimIndent()
            loadDataWithBaseURL("https://example.com/login", html, "text/html", "UTF-8", null)
        }
        container.addView(webView)

        root.addView(container)
        setContentView(root)
    }
}

