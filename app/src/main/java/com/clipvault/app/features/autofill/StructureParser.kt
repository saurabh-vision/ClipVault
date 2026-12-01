package com.clipvault.app.features.autofill

import android.app.assist.AssistStructure
import android.os.Build
import android.text.InputType
import android.view.View
import android.view.ViewStructure
import android.view.autofill.AutofillId
import java.util.ArrayDeque
import java.util.Locale

/**
 * Pure parser and analyzer for Android AssistStructure view hierarchies.
 */
object StructureParser {
    const val MAX_NODES = 5000
    const val MAX_DEPTH = 64

    private val EXCLUSION_KEYWORDS = setOf(
        "search", "query", "find", "filter", "captcha", "coupon",
        "promo", "otp", "code", "token", "sms", "pin", "verify",
        "confirm", "retype", "repeat",
    )

    private val USERNAME_KEYWORDS = setOf(
        "user", "username", "login", "account", "handle", "identifier",
    )

    private val EMAIL_KEYWORDS = setOf(
        "email", "e-mail", "mail",
    )

    private val PASSWORD_KEYWORDS = setOf(
        "password", "passwd", "pass", "pwd", "secret",
    )

    private val NEW_PASSWORD_HINTS = setOf(
        "newpassword", "new_password", "new-password",
    )

    private val PASSWORD_HINTS = setOf(
        "password", "currentpassword", "current-password", "current_password",
    )

    private val USERNAME_HINTS = setOf(
        "username", "user", "login",
    )

    private val EMAIL_HINTS = setOf(
        "email", "emailaddress", "email-address", "email_address",
    )

    /**
     * Traverses [AssistStructure] iteratively, extracts flat [FieldNode]s, and identifies the target form.
     */
    fun parseStructure(
        structure: AssistStructure?,
        focusedId: AutofillId?,
    ): Pair<RequestIdentity, ParsedForm?> {
        if (structure == null) {
            return RequestIdentity(packageName = "") to null
        }

        val activityComponent = structure.activityComponent
        val defaultPackage = activityComponent?.packageName.orEmpty()

        val rawNodes = extractNodesIterative(structure)
        val requestIdentity = resolveRequestIdentity(rawNodes, defaultPackage)

        val analyzedNodes = rawNodes.map { node ->
            node.copy(role = detectRole(node))
        }

        val form = selectForm(analyzedNodes, focusedId)
        return requestIdentity to form
    }

    /**
     * Iteratively extracts view nodes up to [MAX_NODES] and [MAX_DEPTH].
     */
    fun extractNodesIterative(structure: AssistStructure): List<FieldNode> {
        val results = mutableListOf<FieldNode>()
        val queue = ArrayDeque<Triple<AssistStructure.ViewNode, Int, Int>>() // node, depth, order

        var orderCounter = 0
        val windowCount = structure.windowNodeCount
        for (w in 0 until windowCount) {
            val window = structure.getWindowNodeAt(w)
            val root = window.rootViewNode ?: continue
            queue.add(Triple(root, 0, orderCounter++))
        }

        while (queue.isNotEmpty() && results.size < MAX_NODES) {
            val (vNode, depth, order) = queue.removeFirst()

            val fieldNode = adaptViewNode(vNode, depth, order)
            results.add(fieldNode)

            if (depth < MAX_DEPTH) {
                val childCount = vNode.childCount
                for (c in 0 until childCount) {
                    val child = vNode.getChildAt(c) ?: continue
                    queue.add(Triple(child, depth + 1, orderCounter++))
                }
            }
        }
        return results
    }

    /**
     * Adapts an Android [AssistStructure.ViewNode] into our pure Kotlin [FieldNode].
     */
    fun adaptViewNode(vNode: AssistStructure.ViewNode, depth: Int, order: Int): FieldNode {
        val hints = vNode.autofillHints?.toList() ?: emptyList()
        val tag = vNode.htmlInfo?.tag
        val attrs = extractHtmlAttributes(vNode.htmlInfo)
        val scheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            vNode.webScheme
        } else {
            null
        }

        val text = vNode.text?.toString()

        return FieldNode(
            autofillId = vNode.autofillId,
            autofillHints = hints,
            inputType = vNode.inputType,
            htmlTag = tag,
            htmlAttributes = attrs,
            idEntry = vNode.idEntry,
            hint = vNode.hint,
            className = vNode.className,
            isFocused = vNode.isFocused,
            importantForAutofill = isImportantForAutofill(vNode),
            isVisible = vNode.visibility == View.VISIBLE,
            webDomain = vNode.webDomain,
            webScheme = scheme,
            depth = depth,
            order = order,
            role = FieldRole.OTHER,
            textValue = text,
        )
    }

    private fun isImportantForAutofill(vNode: AssistStructure.ViewNode): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            vNode.importantForAutofill != View.IMPORTANT_FOR_AUTOFILL_NO
        } else {
            true
        }

    private fun extractHtmlAttributes(htmlInfo: ViewStructure.HtmlInfo?): Map<String, String> {
        if (htmlInfo == null) return emptyMap()
        val map = mutableMapOf<String, String>()
        val attributes = htmlInfo.attributes ?: return emptyMap()
        for (i in 0 until attributes.size) {
            val pair = attributes[i]
            if (pair != null && pair.first != null && pair.second != null) {
                map[pair.first.lowercase(Locale.ROOT)] = pair.second
            }
        }
        return map
    }

    /**
     * Resolves the request identity: prefer first valid webDomain/webScheme, else fallback to package name.
     */
    fun resolveRequestIdentity(nodes: List<FieldNode>, fallbackPackage: String): RequestIdentity {
        for (node in nodes) {
            val domain = node.webDomain?.trim()
            if (!domain.isNullOrBlank()) {
                val scheme = node.webScheme?.trim()?.lowercase(Locale.ROOT)
                return RequestIdentity(
                    packageName = fallbackPackage,
                    webDomain = domain.lowercase(Locale.ROOT),
                    webScheme = scheme,
                )
            }
        }
        return RequestIdentity(
            packageName = fallbackPackage,
            webDomain = null,
            webScheme = null,
        )
    }

    /**
     * Pure role detection following documented priority order:
     * 1. Autofill hints (native & HTML autocomplete)
     * 2. HTML input type
     * 3. InputType variations
     * 4. Keyword heuristics with exclusions
     */
    @Suppress("ReturnCount", "CyclomaticComplexMethod")
    fun detectRole(node: FieldNode): FieldRole {
        if (!node.isVisible || !node.importantForAutofill) {
            return FieldRole.OTHER
        }

        val allHints = (node.autofillHints + listOfNotNull(node.htmlAttributes["autocomplete"]))
            .map { it.lowercase(Locale.ROOT).trim() }

        for (hint in allHints) {
            if (NEW_PASSWORD_HINTS.any { hint.contains(it) }) return FieldRole.NEW_PASSWORD
            if (PASSWORD_HINTS.any { hint.contains(it) }) return FieldRole.PASSWORD
            if (EMAIL_HINTS.any { hint.contains(it) }) return FieldRole.EMAIL
            if (USERNAME_HINTS.any { hint.contains(it) }) return FieldRole.USERNAME
        }

        val htmlType = node.htmlAttributes["type"]?.lowercase(Locale.ROOT)?.trim()
        if (htmlType == "password") return FieldRole.PASSWORD
        if (htmlType == "email") return FieldRole.EMAIL

        val inputType = node.inputType
        val classMask = inputType and InputType.TYPE_MASK_CLASS
        if (classMask == InputType.TYPE_CLASS_TEXT) {
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            when (variation) {
                InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD -> return FieldRole.PASSWORD
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> return FieldRole.EMAIL
            }
        } else if (classMask == InputType.TYPE_CLASS_NUMBER) {
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            if (variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) {
                return FieldRole.PASSWORD
            }
        }

        val searchTerms = listOfNotNull(
            node.idEntry,
            node.hint,
            node.htmlAttributes["name"],
            node.htmlAttributes["id"],
        ).map { it.lowercase(Locale.ROOT) }

        if (searchTerms.any { term -> EXCLUSION_KEYWORDS.any { term.contains(it) } }) {
            return FieldRole.OTHER
        }

        if (searchTerms.any { term -> NEW_PASSWORD_HINTS.any { term.contains(it) } }) {
            return FieldRole.NEW_PASSWORD
        }
        if (searchTerms.any { term -> PASSWORD_KEYWORDS.any { term.contains(it) } }) {
            return FieldRole.PASSWORD
        }
        if (searchTerms.any { term -> EMAIL_KEYWORDS.any { term.contains(it) } }) {
            return FieldRole.EMAIL
        }
        if (searchTerms.any { term -> USERNAME_KEYWORDS.any { term.contains(it) } }) {
            return FieldRole.USERNAME
        }

        return FieldRole.OTHER
    }

    /**
     * Selects the form surrounding the focused field or the first valid credential form.
     */
    @Suppress("ComplexMethod", "ReturnCount")
    fun selectForm(nodes: List<FieldNode>, focusedId: AutofillId?): ParsedForm? {
        val eligible = nodes.filter { it.role != FieldRole.OTHER && it.autofillId != null }
        if (eligible.isEmpty()) return null

        val focusedNode = eligible.firstOrNull { it.autofillId == focusedId }
            ?: eligible.firstOrNull { it.isFocused }
            ?: eligible.first()

        val passwords = eligible.filter { it.role == FieldRole.PASSWORD }
        val newPasswords = eligible.filter { it.role == FieldRole.NEW_PASSWORD }
        val usernames = eligible.filter { it.role == FieldRole.USERNAME || it.role == FieldRole.EMAIL }

        val hasNewPassword = newPasswords.isNotEmpty()

        val targetPassword = passwords.minByOrNull { kotlin.math.abs(it.order - focusedNode.order) }

        val targetUsername = if (targetPassword != null) {
            usernames.filter { it.order < targetPassword.order }
                .maxByOrNull { it.order }
                ?: usernames.minByOrNull { kotlin.math.abs(it.order - targetPassword.order) }
        } else {
            usernames.minByOrNull { kotlin.math.abs(it.order - focusedNode.order) }
        }

        val isLoginRelevant = targetPassword != null ||
            (targetUsername != null && (focusedNode == targetUsername ||
                targetUsername.order < (passwords.firstOrNull()?.order ?: Int.MAX_VALUE)))

        if (!isLoginRelevant && !hasNewPassword) {
            return null
        }

        return ParsedForm(
            targetField = focusedNode,
            usernameField = targetUsername,
            passwordField = targetPassword,
            hasNewPassword = hasNewPassword,
            allFields = eligible,
        )
    }
}

