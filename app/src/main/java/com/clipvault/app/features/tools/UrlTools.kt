package com.clipvault.app.features.tools

import java.net.IDN
import java.util.Locale

/**
 * Pure-Kotlin offline utilities for URL normalization, conservative tracking-parameter removal,
 * URL extraction from free text, and local lookalike heuristics.
 */
object UrlTools {

    /**
     * Conservative list of known ad/campaign tracking parameters.
     * Deliberately excludes ambiguous/functional parameters such as `si` and `ref`.
     */
    val TRACKING_PARAM_NAMES: Set<String> = setOf(
        "fbclid",
        "gclid",
        "dclid",
        "msclkid",
        "mc_cid",
        "mc_eid",
        "igshid",
        "yclid",
        "_hsenc",
        "_hsmi",
        "ref_src",
        "ref_url",
    )

    private const val MIN_HOST_DOT_LEN = 3

    internal val FREE_TEXT_URL_REGEX = Regex("(?:https?://|www\\.)[^\\s<>\"']+")

    /**
     * Normalizes a raw clip string for browser opening if and only if it represents a safe
     * `http` or `https` URL (defaulting `www.` and bare domains to `https://`).
     *
     * Rejects `javascript:`, `intent:`, `file:`, `content:`, `data:`, and malformed/multiline targets.
     */
    fun normalizeForOpen(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || UrlSyntaxHelpers.containsControlOrWhitespace(trimmed)) return null

        val candidate = UrlSyntaxHelpers.buildHttpCandidate(trimmed) ?: return null
        val parsed = UrlSyntaxHelpers.parseAuthority(candidate) ?: return null
        if (!UrlSyntaxHelpers.isValidHostPort(parsed.hostPort)) return null

        return candidate
    }

    /**
     * Returns true if [url] contains at least one removable query parameter in [TRACKING_PARAM_NAMES]
     * or starting with `utm_`.
     */
    fun hasTrackingParams(url: String): Boolean {
        val qIdx = UrlSyntaxHelpers.findQueryStart(url)
        if (qIdx < 0) return false
        val fragIdx = url.indexOf('#', qIdx + 1)
        val rawQuery = if (fragIdx >= 0) url.substring(qIdx + 1, fragIdx) else url.substring(qIdx + 1)
        if (rawQuery.isEmpty()) return false
        return rawQuery.split('&').any { part -> UrlSyntaxHelpers.isTrackingParamToken(part) }
    }

    /**
     * Removes known tracking parameters from [url] while preserving parameter order,
     * repeated non-tracking keys, percent-encoding, and the `#fragment`.
     */
    fun removeTrackingParams(url: String): String {
        val hashIdx = url.indexOf('#')
        val beforeFrag = if (hashIdx >= 0) url.substring(0, hashIdx) else url
        val fragment = if (hashIdx >= 0) url.substring(hashIdx) else ""
        val qIdx = beforeFrag.indexOf('?')
        if (qIdx < 0 || qIdx == beforeFrag.lastIndex) return url

        val base = beforeFrag.substring(0, qIdx)
        val rawQuery = beforeFrag.substring(qIdx + 1)
        if (rawQuery.isEmpty()) return url

        val parts = rawQuery.split('&')
        val kept = parts.filterNot { UrlSyntaxHelpers.isTrackingParamToken(it) }
        if (kept.size == parts.size) return url

        return if (kept.isEmpty()) {
            base + fragment
        } else {
            "$base?${kept.joinToString("&")}$fragment"
        }
    }

    /**
     * Strips tracking parameters from every HTTP(S)/`www.` URL found inside arbitrary [text].
     *
     * @return Pair of updated text and count of URLs modified.
     */
    fun stripTrackingInText(text: String): Pair<String, Int> {
        if (text.isEmpty()) return text to 0
        var modifiedCount = 0
        val updated = FREE_TEXT_URL_REGEX.replace(text) { match ->
            val (core, suffix) = UrlSyntaxHelpers.splitTrailingPunctuation(match.value)
            val cleaned = removeTrackingParams(core)
            if (cleaned != core) {
                modifiedCount++
            }
            cleaned + suffix
        }
        return updated to modifiedCount
    }

    /**
     * Extracts unique HTTP(S)/`www.` URLs in order of first appearance from free-form [text].
     */
    fun extractUrls(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val seen = LinkedHashSet<String>()
        FREE_TEXT_URL_REGEX.findAll(text).forEach { match ->
            val (core, _) = UrlSyntaxHelpers.splitTrailingPunctuation(match.value)
            if (core.isNotEmpty()) {
                seen.add(core)
            }
        }
        return seen.toList()
    }

    /**
     * Computes local heuristic [UrlRisk] flags for [url]. Never claims definitive proof of malice.
     */
    fun assessUrl(url: String): UrlAssessment {
        val normalized = normalizeForOpen(url) ?: url.trim()
        val schemeEnd = normalized.indexOf("://")
        val scheme = if (schemeEnd > 0) {
            normalized.substring(0, schemeEnd).lowercase(Locale.ROOT)
        } else {
            "https"
        }
        val parsed = UrlSyntaxHelpers.parseAuthority(normalized)
        if (parsed == null) {
            return UrlAssessment(
                normalizedUrl = normalized,
                rawHost = "",
                displayHost = "",
                risks = emptySet(),
            )
        }

        val (host, port) = UrlRiskHelpers.splitHostAndPort(parsed.hostPort)
        val displayHost = UrlRiskHelpers.toDisplayHost(host)
        val risks = buildSet {
            if (parsed.hasUserInfo) add(UrlRisk.USERINFO_IN_URL)
            if (UrlRiskHelpers.hasPunycodeLabel(host)) add(UrlRisk.PUNYCODE_HOST)
            if (UrlRiskHelpers.hasMixedScripts(displayHost)) add(UrlRisk.MIXED_SCRIPT_HOST)
            if (UrlRiskHelpers.isIpHost(host)) add(UrlRisk.IP_HOST)
            if (UrlRiskHelpers.isNonStandardPort(scheme, port)) add(UrlRisk.NON_STANDARD_PORT)
        }
        return UrlAssessment(
            normalizedUrl = normalized,
            rawHost = host,
            displayHost = displayHost,
            risks = risks,
        )
    }
}

private object UrlSyntaxHelpers {

    private const val UTM_PREFIX = "utm_"
    private const val MAX_PORT = 65_535
    private const val MIN_HOST_DOT_LEN = 3

    private val IPV4_NUMERIC_REGEX = Regex("^\\d{1,10}$")
    private val PORT_DIGITS_REGEX = Regex("^\\d{1,5}$")
    private val TRAILING_PUNCTUATION = setOf('.', ',', ';', ':', '!', '?')

    data class AuthorityParts(
        val hasUserInfo: Boolean,
        val hostPort: String,
    )

    fun containsControlOrWhitespace(text: String): Boolean =
        text.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }

    fun buildHttpCandidate(trimmed: String): String? {
        val schemeSep = trimmed.indexOf("://")
        if (schemeSep >= 0) {
            val scheme = trimmed.substring(0, schemeSep).lowercase(Locale.ROOT)
            if (scheme != "http" && scheme != "https") return null
            val rest = trimmed.substring(schemeSep + 3)
            if (rest.isEmpty()) return null
            return "$scheme://$rest"
        }

        if (trimmed.startsWith("[")) {
            val closeBracket = trimmed.indexOf(']')
            if (closeBracket <= 1) return null
            return "https://$trimmed"
        }

        val colonIdx = trimmed.indexOf(':')
        if (colonIdx >= 0) {
            val beforeDelimiter = isColonBeforeDelimiter(trimmed, colonIdx)
            if (beforeDelimiter && !isBareHostWithPort(trimmed, colonIdx)) {
                return null
            }
        }

        return "https://$trimmed"
    }

    private fun isColonBeforeDelimiter(text: String, colonIdx: Int): Boolean {
        val slash = text.indexOf('/')
        val query = text.indexOf('?')
        val hash = text.indexOf('#')
        val firstDelim = listOf(slash, query, hash).filter { it >= 0 }.minOrNull() ?: Int.MAX_VALUE
        return colonIdx < firstDelim
    }

    private fun isBareHostWithPort(text: String, colonIdx: Int): Boolean {
        val beforeColon = text.substring(0, colonIdx)
        if (!beforeColon.contains('.')) return false
        val afterColon = text.substring(colonIdx + 1)
        val portPart = afterColon.substringBefore('/').substringBefore('?').substringBefore('#')
        val port = portPart.toIntOrNull() ?: return false
        return PORT_DIGITS_REGEX.matches(portPart) && port in 1..MAX_PORT
    }

    fun parseAuthority(url: String): AuthorityParts? {
        val schemeSep = url.indexOf("://")
        if (schemeSep < 0) return null
        val afterScheme = url.substring(schemeSep + 3)
        val endIdx = afterScheme.indexOfAny(charArrayOf('/', '?', '#')).let { idx ->
            if (idx < 0) afterScheme.length else idx
        }
        val authority = afterScheme.substring(0, endIdx)
        if (authority.isEmpty()) return null

        val atIdx = authority.lastIndexOf('@')
        val hasUserInfo = atIdx >= 0
        val hostPort = if (hasUserInfo) authority.substring(atIdx + 1) else authority
        if (hostPort.isEmpty()) return null
        return AuthorityParts(hasUserInfo = hasUserInfo, hostPort = hostPort)
    }

    fun isValidHostPort(hostPort: String): Boolean {
        if (hostPort.startsWith("[")) {
            val closeBracket = hostPort.indexOf(']')
            if (closeBracket <= 1) return false
            val after = hostPort.substring(closeBracket + 1)
            return after.isEmpty() || isValidPortSuffix(after)
        }
        val colonCount = hostPort.count { it == ':' }
        if (colonCount > 1) return false
        val colonIdx = hostPort.indexOf(':')
        val host = if (colonIdx >= 0) {
            if (!isValidPortSuffix(hostPort.substring(colonIdx))) return false
            hostPort.substring(0, colonIdx)
        } else {
            hostPort
        }
        if (host.length < MIN_HOST_DOT_LEN && !IPV4_NUMERIC_REGEX.matches(host)) return false
        if (host.startsWith('.') || host.endsWith('.') || host.contains("..")) return false
        return host.contains('.') || IPV4_NUMERIC_REGEX.matches(host)
    }

    private fun isValidPortSuffix(suffix: String): Boolean {
        if (!suffix.startsWith(":")) return false
        val portText = suffix.substring(1)
        if (!PORT_DIGITS_REGEX.matches(portText)) return false
        val port = portText.toIntOrNull() ?: return false
        return port in 1..MAX_PORT
    }

    fun findQueryStart(url: String): Int {
        val hashIdx = url.indexOf('#')
        val limit = if (hashIdx >= 0) hashIdx else url.length
        val qIdx = url.indexOf('?')
        return if (qIdx in 0 until limit) qIdx else -1
    }

    fun isTrackingParamToken(token: String): Boolean {
        if (token.isEmpty()) return false
        val key = token.substringBefore('=').lowercase(Locale.ROOT)
        return key.startsWith(UTM_PREFIX) || key in UrlTools.TRACKING_PARAM_NAMES
    }

    fun splitTrailingPunctuation(rawToken: String): Pair<String, String> {
        var end = rawToken.length
        while (end > 0) {
            val ch = rawToken[end - 1]
            val isUnbalancedCloseParen = ch == ')' &&
                rawToken.substring(0, end).count { it == ')' } > rawToken.substring(0, end).count { it == '(' }
            if (ch in TRAILING_PUNCTUATION || isUnbalancedCloseParen) {
                end--
            } else {
                break
            }
        }
        return rawToken.substring(0, end) to rawToken.substring(end)
    }
}

private object UrlRiskHelpers {

    private const val HTTP_DEFAULT_PORT = 80
    private const val HTTPS_DEFAULT_PORT = 443

    private val IPV4_OCTET_REGEX = Regex(
        "^(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(?:\\.(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$",
    )
    private val IPV4_NUMERIC_REGEX = Regex("^\\d{1,10}$")

    private val CONFUSABLE_MIXED_SCRIPTS = setOf(
        Character.UnicodeScript.CYRILLIC,
        Character.UnicodeScript.GREEK,
        Character.UnicodeScript.ARMENIAN,
        Character.UnicodeScript.CHEROKEE,
    )

    fun splitHostAndPort(hostPort: String): Pair<String, Int?> {
        if (hostPort.startsWith("[")) {
            val closeBracket = hostPort.indexOf(']')
            if (closeBracket < 0) return hostPort to null
            val ipv6 = hostPort.substring(0, closeBracket + 1)
            val rest = hostPort.substring(closeBracket + 1)
            val port = if (rest.startsWith(":")) rest.substring(1).toIntOrNull() else null
            return ipv6 to port
        }
        val colonIdx = hostPort.indexOf(':')
        if (colonIdx < 0) return hostPort to null
        val host = hostPort.substring(0, colonIdx)
        val port = hostPort.substring(colonIdx + 1).toIntOrNull()
        return host to port
    }

    fun toDisplayHost(host: String): String {
        if (host.startsWith("[")) return host
        return runCatching { IDN.toUnicode(host) }.getOrElse { host }
    }

    fun hasPunycodeLabel(rawHost: String): Boolean =
        rawHost.split('.').any { it.startsWith("xn--", ignoreCase = true) }

    fun hasMixedScripts(displayHost: String): Boolean {
        if (displayHost.isEmpty() || displayHost.startsWith("[")) return false
        val wholeHostScripts = HashSet<Character.UnicodeScript>()
        val nonTldLabels = displayHost.split('.').dropLast(1)
        val nonTldScripts = HashSet<Character.UnicodeScript>()

        for ((index, label) in displayHost.split('.').withIndex()) {
            val labelScripts = collectMeaningfulScripts(label)
            if (labelScripts.size > 1) return true
            wholeHostScripts.addAll(labelScripts)
            if (index < nonTldLabels.size) {
                nonTldScripts.addAll(labelScripts)
            }
        }

        if (nonTldScripts.size > 1) return true
        return Character.UnicodeScript.LATIN in wholeHostScripts &&
            wholeHostScripts.any { it in CONFUSABLE_MIXED_SCRIPTS }
    }

    private fun collectMeaningfulScripts(text: String): Set<Character.UnicodeScript> {
        val scripts = HashSet<Character.UnicodeScript>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val script = Character.UnicodeScript.of(cp)
            if (
                script != Character.UnicodeScript.COMMON &&
                script != Character.UnicodeScript.INHERITED &&
                script != Character.UnicodeScript.UNKNOWN
            ) {
                scripts.add(script)
            }
            i += Character.charCount(cp)
        }
        return scripts
    }

    fun isIpHost(host: String): Boolean {
        if (host.startsWith("[") && host.endsWith("]")) return true
        return IPV4_OCTET_REGEX.matches(host) || IPV4_NUMERIC_REGEX.matches(host)
    }

    fun isNonStandardPort(scheme: String, port: Int?): Boolean {
        if (port == null) return false
        return !((scheme == "http" && port == HTTP_DEFAULT_PORT) || (scheme == "https" && port == HTTPS_DEFAULT_PORT))
    }
}
