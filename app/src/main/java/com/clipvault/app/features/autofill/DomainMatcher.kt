package com.clipvault.app.features.autofill

import android.content.Context
import com.clipvault.app.data.local.MatchingMode
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntrySummary
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.IDN
import java.net.URI
import java.util.Locale

/**
 * Public Suffix List rule.
 */
sealed class PslRule {
    abstract val rule: String
    abstract val labelCount: Int

    data class Exact(override val rule: String, override val labelCount: Int) : PslRule()
    data class Wildcard(override val rule: String, override val labelCount: Int) : PslRule()
    data class Exception(override val rule: String, override val labelCount: Int) : PslRule()
}

/**
 * Parsed representation of the Public Suffix List supporting standard PSL matching.
 */
class PublicSuffixList(
    private val exactRules: Map<String, Int>,
    private val wildcardRules: Map<String, Int>,
    private val exceptionRules: Map<String, Int>,
) {
    /**
     * Determines the registrable domain (base domain) for a normalized host string.
     * Returns null if the host has no registrable domain (e.g. is a public suffix itself or IP).
     */
    @Suppress("ReturnCount", "CyclomaticComplexMethod", "NestedBlockDepth")
    fun getRegistrableDomain(host: String): String? {
        val cleanHost = host.trim().trimEnd('.').lowercase(Locale.ROOT)
        if (cleanHost.isEmpty() || cleanHost == "localhost" || isIpAddress(cleanHost)) {
            return null
        }

        val labels = cleanHost.split('.')
        if (labels.size <= 1) return null

        var matchingRule: PslRule? = null

        // Check exception rules first (longest match)
        for (i in labels.indices) {
            val sub = labels.subList(i, labels.size).joinToString(".")
            val count = exceptionRules[sub]
            if (count != null) {
                matchingRule = PslRule.Exception(sub, count)
                break
            }
        }

        if (matchingRule == null) {
            for (i in labels.indices) {
                val sub = labels.subList(i, labels.size).joinToString(".")
                val exactCount = exactRules[sub]
                if (exactCount != null) {
                    if (matchingRule == null || exactCount > matchingRule.labelCount) {
                        matchingRule = PslRule.Exact(sub, exactCount)
                    }
                }

                // Check wildcard: e.g. *.jp matches foo.jp
                val parentSub = if (i + 1 < labels.size) labels.subList(i + 1, labels.size).joinToString(".") else ""
                val wildcardCount = wildcardRules[parentSub]
                if (wildcardCount != null) {
                    val effectiveCount = wildcardCount + 1
                    if (matchingRule == null || effectiveCount > matchingRule.labelCount) {
                        matchingRule = PslRule.Wildcard(parentSub, effectiveCount)
                    }
                }
            }
        }

        val suffixLabelCount = when (matchingRule) {
            is PslRule.Exception -> matchingRule.labelCount - 1
            is PslRule.Exact -> matchingRule.labelCount
            is PslRule.Wildcard -> matchingRule.labelCount
            null -> 1 // Default fallback to top-level domain
        }

        if (labels.size <= suffixLabelCount) {
            return null
        }

        val baseDomainStart = labels.size - suffixLabelCount - 1
        return labels.subList(baseDomainStart, labels.size).joinToString(".")
    }

    companion object {
        fun isIpAddress(host: String): Boolean {
            if (host.startsWith("[") && host.endsWith("]")) return true
            val parts = host.split('.')
            if (parts.size == 4) {
                return parts.all { it.toIntOrNull() in 0..255 }
            }
            return host.count { it == ':' } >= 2
        }

        fun parse(inputStream: InputStream): PublicSuffixList {
            val exact = HashMap<String, Int>()
            val wildcards = HashMap<String, Int>()
            val exceptions = HashMap<String, Int>()

            BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
                reader.forEachLine { line ->
                    val trimmed = line.trim()
                    if (trimmed.isEmpty() || trimmed.startsWith("//")) return@forEachLine
                    val rule = trimmed.split(Regex("\\s+")).first()
                    when {
                        rule.startsWith("!") -> {
                            val clean = rule.substring(1).lowercase(Locale.ROOT)
                            exceptions[clean] = clean.split('.').size
                        }
                        rule.startsWith("*.") -> {
                            val clean = rule.substring(2).lowercase(Locale.ROOT)
                            wildcards[clean] = clean.split('.').size
                        }
                        else -> {
                            val clean = rule.lowercase(Locale.ROOT)
                            exact[clean] = clean.split('.').size
                        }
                    }
                }
            }
            return PublicSuffixList(exact, wildcards, exceptions)
        }
    }
}

/**
 * Domain, app, and security matcher for autofill credentials.
 */
object DomainMatcher {
    private var cachedPsl: PublicSuffixList? = null
    private val pslLock = Any()

    /**
     * Lazily initializes PSL from asset stream.
     */
    fun getOrLoadPsl(context: Context): PublicSuffixList = synchronized(pslLock) {
        cachedPsl?.let { return it }
        val psl = try {
            context.assets.open("public_suffix_list.dat").use { stream ->
                PublicSuffixList.parse(stream)
            }
        } catch (_: Exception) {
            PublicSuffixList(emptyMap(), emptyMap(), emptyMap())
        }
        cachedPsl = psl
        psl
    }

    fun setPslForTesting(psl: PublicSuffixList?) = synchronized(pslLock) {
        cachedPsl = psl
    }

    /**
     * Normalizes a host string to lowercase punycode, stripping ports, userinfo, and trailing dots.
     */
    fun normalizeHost(rawHost: String?): String? {
        val trimmed = rawHost?.trim()?.trimEnd('.')?.lowercase(Locale.ROOT) ?: return null
        if (trimmed.isEmpty()) return null

        val stripped = trimmed
            .substringAfter("://")
            .substringBefore('/')
            .substringBefore('\\')
            .substringBefore('?')
            .substringBefore('#')
            .substringAfter('@')
            .substringBeforeLast(':') // strip port if present

        val candidate = stripped.trim()
        if (candidate.isEmpty() || candidate.length > 253) return null

        return try {
            IDN.toASCII(candidate, IDN.ALLOW_UNASSIGNED)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Extracts normalized host and scheme from a stored entry URL.
     */
    fun parseEntryUrl(rawUrl: String): Pair<String?, String?> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null to null
        val fullUrl = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        return try {
            val uri = URI(fullUrl)
            val host = normalizeHost(uri.host ?: trimmed.substringAfter("://").substringBefore('/'))
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
            host to scheme
        } catch (_: Exception) {
            normalizeHost(trimmed) to null
        }
    }

    /**
     * Evaluates whether a login entry matches the requested origin identity.
     */
    @Suppress("ComplexMethod", "ReturnCount", "LoopWithTooManyJumpStatements")
    fun matchesIdentity(
        identity: RequestIdentity,
        payload: LoginPayload,
        psl: PublicSuffixList,
        mode: MatchingMode,
        allowOnNonHttps: Boolean,
    ): MatchQuality? {
        // App matching: exact package name match in linkedApps
        if (!identity.isWeb) {
            return if (payload.linkedApps.contains(identity.packageName)) {
                MatchQuality.LINKED_APP
            } else {
                null
            }
        }

        // Web matching
        val requestHost = normalizeHost(identity.webDomain) ?: return null
        val requestScheme = identity.webScheme?.lowercase(Locale.ROOT)
        val isRequestHttps = requestScheme == "https"

        val requestBaseDomain = psl.getRegistrableDomain(requestHost) ?: requestHost

        var bestQuality: MatchQuality? = null

        for (rawUrl in payload.urls) {
            val (entryHost, entryScheme) = parseEntryUrl(rawUrl) ?: continue
            if (entryHost == null) continue

            // HTTPS downgrade protection rule:
            // If request is HTTP (or unknown) and entry uses HTTPS, do NOT match.
            // allowOnNonHttps relaxes this only if the entry itself is HTTP.
            val isEntryHttps = entryScheme == null || entryScheme == "https"
            if (!isRequestHttps && isEntryHttps) {
                continue
            }
            if (!isRequestHttps && !isEntryHttps && !allowOnNonHttps) {
                continue
            }

            // Host comparison
            if (entryHost == requestHost) {
                return MatchQuality.EXACT_HOST
            }

            if (mode == MatchingMode.BASE_DOMAIN) {
                val entryBaseDomain = psl.getRegistrableDomain(entryHost) ?: entryHost
                if (entryBaseDomain == requestBaseDomain) {
                    bestQuality = MatchQuality.BASE_DOMAIN
                }
            }
        }

        return bestQuality
    }

    /**
     * Ranks and caps matched credentials up to 5 entries deterministically:
     * EXACT_HOST > BASE_DOMAIN > LINKED_APP, then favorites first, then lastUsedAt desc.
     */
    fun rankMatches(
        matches: List<AutofillMatchResult>,
        maxResults: Int = 5,
    ): List<AutofillMatchResult> = matches
        .sortedWith(
            compareBy<AutofillMatchResult> { it.quality }
                .thenByDescending { it.isFavorite }
                .thenByDescending { it.lastUsedAt }
                .thenBy { it.title.lowercase(Locale.ROOT) },
        )
        .take(maxResults)
}

