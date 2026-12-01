package com.clipvault.app.features.autofill

import android.text.InputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StructureParserTest {

    @Test
    fun `detectRole recognizes native autofill hints`() {
        val userNode = FieldNode(
            autofillId = null,
            autofillHints = listOf("username"),
        )
        val pwdNode = FieldNode(
            autofillId = null,
            autofillHints = listOf("password"),
        )
        val emailNode = FieldNode(
            autofillId = null,
            autofillHints = listOf("emailAddress"),
        )
        val newPwdNode = FieldNode(
            autofillId = null,
            autofillHints = listOf("newPassword"),
        )

        assertEquals(FieldRole.USERNAME, StructureParser.detectRole(userNode))
        assertEquals(FieldRole.PASSWORD, StructureParser.detectRole(pwdNode))
        assertEquals(FieldRole.EMAIL, StructureParser.detectRole(emailNode))
        assertEquals(FieldRole.NEW_PASSWORD, StructureParser.detectRole(newPwdNode))
    }

    @Test
    fun `detectRole recognizes HTML autocomplete and type attributes`() {
        val userNode = FieldNode(
            autofillId = null,
            htmlAttributes = mapOf("autocomplete" to "username"),
        )
        val pwdNode = FieldNode(
            autofillId = null,
            htmlAttributes = mapOf("type" to "password"),
        )
        val emailNode = FieldNode(
            autofillId = null,
            htmlAttributes = mapOf("type" to "email"),
        )
        val newPwdNode = FieldNode(
            autofillId = null,
            htmlAttributes = mapOf("autocomplete" to "new-password"),
        )

        assertEquals(FieldRole.USERNAME, StructureParser.detectRole(userNode))
        assertEquals(FieldRole.PASSWORD, StructureParser.detectRole(pwdNode))
        assertEquals(FieldRole.EMAIL, StructureParser.detectRole(emailNode))
        assertEquals(FieldRole.NEW_PASSWORD, StructureParser.detectRole(newPwdNode))
    }

    @Test
    fun `detectRole recognizes InputType variations`() {
        val pwdText = FieldNode(
            autofillId = null,
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
        )
        val pwdWeb = FieldNode(
            autofillId = null,
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        )
        val pwdNum = FieldNode(
            autofillId = null,
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
        )
        val emailText = FieldNode(
            autofillId = null,
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
        )

        assertEquals(FieldRole.PASSWORD, StructureParser.detectRole(pwdText))
        assertEquals(FieldRole.PASSWORD, StructureParser.detectRole(pwdWeb))
        assertEquals(FieldRole.PASSWORD, StructureParser.detectRole(pwdNum))
        assertEquals(FieldRole.EMAIL, StructureParser.detectRole(emailText))
    }

    @Test
    fun `detectRole keyword heuristics and exclusions`() {
        val userKeyword = FieldNode(autofillId = null, idEntry = "txt_login_user")
        val passKeyword = FieldNode(autofillId = null, hint = "Enter account password")
        val searchBox = FieldNode(autofillId = null, idEntry = "search_user_query")
        val otpBox = FieldNode(autofillId = null, hint = "Enter OTP code")
        val captchaBox = FieldNode(autofillId = null, idEntry = "captcha_input")

        assertEquals(FieldRole.USERNAME, StructureParser.detectRole(userKeyword))
        assertEquals(FieldRole.PASSWORD, StructureParser.detectRole(passKeyword))
        assertEquals(FieldRole.OTHER, StructureParser.detectRole(searchBox))
        assertEquals(FieldRole.OTHER, StructureParser.detectRole(otpBox))
        assertEquals(FieldRole.OTHER, StructureParser.detectRole(captchaBox))
    }

    @Test
    fun `detectRole skips invisible and non-important fields`() {
        val invisibleNode = FieldNode(
            autofillId = null,
            autofillHints = listOf("password"),
            isVisible = false,
        )
        val notImportantNode = FieldNode(
            autofillId = null,
            autofillHints = listOf("password"),
            importantForAutofill = false,
        )

        assertEquals(FieldRole.OTHER, StructureParser.detectRole(invisibleNode))
        assertEquals(FieldRole.OTHER, StructureParser.detectRole(notImportantNode))
    }

    @Test
    fun `resolveRequestIdentity prefers webDomain over fallback package`() {
        val nodes = listOf(
            FieldNode(autofillId = null, webDomain = null),
            FieldNode(autofillId = null, webDomain = "example.com", webScheme = "https"),
        )
        val identity = StructureParser.resolveRequestIdentity(nodes, "com.browser.app")

        assertEquals("com.browser.app", identity.packageName)
        assertEquals("example.com", identity.webDomain)
        assertEquals("https", identity.webScheme)
        assertTrue(identity.isWeb)
    }

    @Test
    fun `resolveRequestIdentity falls back to package when no webDomain present`() {
        val nodes = listOf(FieldNode(autofillId = null))
        val identity = StructureParser.resolveRequestIdentity(nodes, "com.native.app")

        assertEquals("com.native.app", identity.packageName)
        assertNull(identity.webDomain)
        assertNull(identity.webScheme)
        assertFalse(identity.isWeb)
    }
}

