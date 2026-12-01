package com.clipvault.app.features.autofill

import com.clipvault.app.data.local.MatchingMode
import com.clipvault.app.features.vault.LoginPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream

class DomainMatcherTest {

    private lateinit var psl: PublicSuffixList

    @Before
    fun setup() {
        val pslData = """
            // ICANN domains
            com
            co.uk
            *.jp
            !city.kawasaki.jp

            // ===BEGIN PRIVATE DOMAINS===
            github.io
        """.trimIndent()

        psl = PublicSuffixList.parse(ByteArrayInputStream(pslData.toByteArray(Charsets.UTF_8)))
        DomainMatcher.setPslForTesting(psl)
    }

    @Test
    fun `psl correctly resolves registrable domains`() {
        assertEquals("example.com", psl.getRegistrableDomain("login.example.com"))
        assertEquals("service.co.uk", psl.getRegistrableDomain("auth.service.co.uk"))
        assertEquals("sub.tokyo.jp", psl.getRegistrableDomain("sub.tokyo.jp"))
        assertEquals("sub.tokyo.jp", psl.getRegistrableDomain("login.sub.tokyo.jp"))
        assertEquals("city.kawasaki.jp", psl.getRegistrableDomain("city.kawasaki.jp"))

        // Private domains isolation
        assertEquals("a.github.io", psl.getRegistrableDomain("a.github.io"))
        assertEquals("b.github.io", psl.getRegistrableDomain("b.github.io"))
        assertEquals("a.github.io", psl.getRegistrableDomain("sub.a.github.io"))
    }

    @Test
    fun `normalizeHost strips ports userinfo and trailing dots`() {
        val raw = "https://user:pass@Login.Example.COM:8080/path?query=1"
        assertEquals("login.example.com", DomainMatcher.normalizeHost(raw))

        val trailingDot = "example.com."
        assertEquals("example.com", DomainMatcher.normalizeHost(trailingDot))
    }

    @Test
    fun `normalizeHost converts IDN to punycode`() {
        val idn = "münchen.de"
        assertEquals("xn--mnchen-3ya.de", DomainMatcher.normalizeHost(idn))
    }

    @Test
    fun `matchesIdentity exact host and base domain modes`() {
        val identity = RequestIdentity(
            packageName = "com.android.chrome",
            webDomain = "login.example.com",
            webScheme = "https",
        )

        val entryBaseOnly = LoginPayload(
            username = "alice",
            urls = listOf("https://example.com"),
        )
        val entryExactHost = LoginPayload(
            username = "alice",
            urls = listOf("https://login.example.com"),
        )

        // Base domain mode
        assertEquals(
            MatchQuality.BASE_DOMAIN,
            DomainMatcher.matchesIdentity(identity, entryBaseOnly, psl, MatchingMode.BASE_DOMAIN, false),
        )
        assertEquals(
            MatchQuality.EXACT_HOST,
            DomainMatcher.matchesIdentity(identity, entryExactHost, psl, MatchingMode.BASE_DOMAIN, false),
        )

        // Exact host mode
        assertNull(
            DomainMatcher.matchesIdentity(identity, entryBaseOnly, psl, MatchingMode.EXACT_HOST, false),
        )
        assertEquals(
            MatchQuality.EXACT_HOST,
            DomainMatcher.matchesIdentity(identity, entryExactHost, psl, MatchingMode.EXACT_HOST, false),
        )
    }

    @Test
    fun `phishing lookalike domains do NOT match`() {
        val targetIdentity = RequestIdentity(
            packageName = "com.android.chrome",
            webDomain = "example.com.evil.net",
            webScheme = "https",
        )
        val legitEntry = LoginPayload(
            username = "victim",
            urls = listOf("https://example.com"),
        )

        assertNull(
            DomainMatcher.matchesIdentity(targetIdentity, legitEntry, psl, MatchingMode.BASE_DOMAIN, false),
        )

        val targetSubdomainPhish = RequestIdentity(
            packageName = "com.android.chrome",
            webDomain = "example-com.net",
            webScheme = "https",
        )
        assertNull(
            DomainMatcher.matchesIdentity(targetSubdomainPhish, legitEntry, psl, MatchingMode.BASE_DOMAIN, false),
        )
    }

    @Test
    fun `https downgrade protection prevents matching https entries on http requests`() {
        val insecureIdentity = RequestIdentity(
            packageName = "com.android.chrome",
            webDomain = "example.com",
            webScheme = "http",
        )
        val httpsEntry = LoginPayload(
            username = "alice",
            urls = listOf("https://example.com"),
        )
        val httpEntry = LoginPayload(
            username = "bob",
            urls = listOf("http://example.com"),
        )

        // Even with allowOnNonHttps = true, https entries NEVER match http requests
        assertNull(
            DomainMatcher.matchesIdentity(insecureIdentity, httpsEntry, psl, MatchingMode.BASE_DOMAIN, true),
        )
        assertNull(
            DomainMatcher.matchesIdentity(insecureIdentity, httpsEntry, psl, MatchingMode.BASE_DOMAIN, false),
        )

        // http entry only matches when allowOnNonHttps is true
        assertNull(
            DomainMatcher.matchesIdentity(insecureIdentity, httpEntry, psl, MatchingMode.BASE_DOMAIN, false),
        )
        assertEquals(
            MatchQuality.EXACT_HOST,
            DomainMatcher.matchesIdentity(insecureIdentity, httpEntry, psl, MatchingMode.BASE_DOMAIN, true),
        )
    }

    @Test
    fun `app matching matches linkedApps exactly`() {
        val appIdentity = RequestIdentity(
            packageName = "com.bank.app",
            webDomain = null,
        )
        val matchedEntry = LoginPayload(
            username = "user",
            linkedApps = listOf("com.bank.app"),
        )
        val unmatchedEntry = LoginPayload(
            username = "user",
            linkedApps = listOf("com.other.app"),
        )

        assertEquals(
            MatchQuality.LINKED_APP,
            DomainMatcher.matchesIdentity(appIdentity, matchedEntry, psl, MatchingMode.BASE_DOMAIN, false),
        )
        assertNull(
            DomainMatcher.matchesIdentity(appIdentity, unmatchedEntry, psl, MatchingMode.BASE_DOMAIN, false),
        )
    }

    @Test
    fun `rankMatches prioritizes exact host, favorites, recency, and caps at 5`() {
        val matches = (1..10).map { i ->
            AutofillMatchResult(
                entryId = i.toLong(),
                title = "Entry $i",
                maskedUsername = "user$i",
                quality = if (i == 1) MatchQuality.EXACT_HOST else MatchQuality.BASE_DOMAIN,
                isFavorite = (i == 2),
                lastUsedAt = i * 1000L,
            )
        }

        val ranked = DomainMatcher.rankMatches(matches, maxResults = 5)
        assertEquals(5, ranked.size)
        // First must be the EXACT_HOST match (i == 1)
        assertEquals(1L, ranked[0].entryId)
        // Second must be the favorite BASE_DOMAIN match (i == 2)
        assertEquals(2L, ranked[1].entryId)
    }

    @Test
    fun `phishing matrix 10 hostile host test cases`() {
        val legit = LoginPayload(
            username = "victim",
            urls = listOf("https://example.com"),
        )

        // Case 1: Trailing dot in identity matches base domain cleanly without bypass
        val dotId = RequestIdentity("com.browser", "example.com.", "https")
        assertEquals(
            MatchQuality.EXACT_HOST,
            DomainMatcher.matchesIdentity(dotId, legit, psl, MatchingMode.BASE_DOMAIN, false),
        )

        // Case 2: Uppercase / mixed case host matches normalized domain
        val upperId = RequestIdentity("com.browser", "ExAmPlE.CoM", "https")
        assertEquals(
            MatchQuality.EXACT_HOST,
            DomainMatcher.matchesIdentity(upperId, legit, psl, MatchingMode.BASE_DOMAIN, false),
        )

        // Case 3: Userinfo trick in normalized URL
        assertEquals("attacker.com", DomainMatcher.normalizeHost("https://example.com:password@attacker.com/login"))

        // Case 4: Port trick in normalized URL
        assertEquals("example.com", DomainMatcher.normalizeHost("https://example.com:8443/auth"))

        // Case 5: Null webDomain with http scheme cannot match web entries
        val nullWebId = RequestIdentity("com.browser", null, "http")
        assertNull(DomainMatcher.matchesIdentity(nullWebId, legit, psl, MatchingMode.BASE_DOMAIN, true))

        // Case 6: Subdomain takeover lookalike on different root domain
        val lookalikeId = RequestIdentity("com.browser", "example.com.attacker.com", "https")
        assertNull(DomainMatcher.matchesIdentity(lookalikeId, legit, psl, MatchingMode.BASE_DOMAIN, false))

        // Case 7: Public-suffix private domains isolation (alice.github.io must NOT match bob.github.io)
        val aliceGithub = LoginPayload(username = "alice", urls = listOf("https://alice.github.io"))
        val bobId = RequestIdentity("com.browser", "bob.github.io", "https")
        assertNull(DomainMatcher.matchesIdentity(bobId, aliceGithub, psl, MatchingMode.BASE_DOMAIN, false))

        // Case 8: Embedded path trick (attacker.com/example.com)
        assertEquals("attacker.com", DomainMatcher.normalizeHost("https://attacker.com/example.com"))

        // Case 9: Backslash separator trick
        assertEquals("attacker.com", DomainMatcher.normalizeHost("https://attacker.com\\example.com"))

        // Case 10: Numeric IP vs domain identity (192.168.1.1 should not match example.com)
        val ipId = RequestIdentity("com.browser", "192.168.1.1", "https")
        assertNull(DomainMatcher.matchesIdentity(ipId, legit, psl, MatchingMode.BASE_DOMAIN, false))
    }
}

