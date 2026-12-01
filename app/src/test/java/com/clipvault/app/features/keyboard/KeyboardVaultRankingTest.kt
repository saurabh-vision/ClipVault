package com.clipvault.app.features.keyboard

import com.clipvault.app.features.vault.VaultEntrySummary
import com.clipvault.app.features.vault.VaultEntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardVaultRankingTest {

    private fun createSummary(
        id: Long,
        title: String,
        type: VaultEntryType = VaultEntryType.LOGIN,
        isFavorite: Boolean = false,
        updatedAt: Long = 1000L,
        isCorrupted: Boolean = false,
    ): VaultEntrySummary {
        return VaultEntrySummary(
            id = id,
            type = type,
            title = title,
            subtitle = "user@example.com",
            isFavorite = isFavorite,
            updatedAt = updatedAt,
            isCorrupted = isCorrupted,
        )
    }

    @Test
    fun `matchesPackage matches relevant tokens and ignores noise words`() {
        val entry = createSummary(1, "GitHub")

        assertTrue(matchesPackage(entry, "com.github.android"))
        assertTrue(matchesPackage(entry, "org.github.mobile"))
        assertFalse(matchesPackage(entry, "com.google.android.apps.messaging"))
        assertFalse(matchesPackage(entry, null))
        assertFalse(matchesPackage(entry, ""))
    }

    @Test
    fun `rankVaultEntries filters out non-login and non-wifi entries`() {
        val login = createSummary(1, "Login", type = VaultEntryType.LOGIN)
        val wifi = createSummary(2, "Home Wi-Fi", type = VaultEntryType.WIFI)
        val card = createSummary(3, "Credit Card", type = VaultEntryType.CARD)
        val note = createSummary(4, "Secret Note", type = VaultEntryType.SECURE_NOTE)
        val id = createSummary(5, "Passport", type = VaultEntryType.IDENTITY)

        val ranked = rankVaultEntries(listOf(login, wifi, card, note, id), packageName = null)

        assertEquals(2, ranked.size)
        assertEquals(setOf(1L, 2L), ranked.map { it.id }.toSet())
    }

    @Test
    fun `rankVaultEntries filters out corrupted entries`() {
        val normal = createSummary(1, "Valid Login", isCorrupted = false)
        val corrupted = createSummary(2, "Broken Login", isCorrupted = true)

        val ranked = rankVaultEntries(listOf(normal, corrupted), packageName = null)

        assertEquals(1, ranked.size)
        assertEquals(1L, ranked.first().id)
    }

    @Test
    fun `rankVaultEntries prioritizes favorites first`() {
        val nonFav = createSummary(1, "Regular", isFavorite = false, updatedAt = 5000L)
        val fav = createSummary(2, "Fav", isFavorite = true, updatedAt = 1000L)

        val ranked = rankVaultEntries(listOf(nonFav, fav), packageName = null)

        assertEquals(listOf(2L, 1L), ranked.map { it.id })
    }

    @Test
    fun `rankVaultEntries prioritizes package matches after favorites`() {
        val favNoMatch = createSummary(1, "Slack", isFavorite = true)
        val matchNonFav = createSummary(2, "GitHub", isFavorite = false)
        val regular = createSummary(3, "Dropbox", isFavorite = false)

        val ranked = rankVaultEntries(
            listOf(regular, matchNonFav, favNoMatch),
            packageName = "com.github.android",
        )

        assertEquals(listOf(1L, 2L, 3L), ranked.map { it.id })
    }

    @Test
    fun `rankVaultEntries orders by recency when favorite and package match status are equal`() {
        val older = createSummary(1, "Alpha", updatedAt = 1000L)
        val newer = createSummary(2, "Beta", updatedAt = 2000L)

        val ranked = rankVaultEntries(listOf(older, newer), packageName = null)

        assertEquals(listOf(2L, 1L), ranked.map { it.id })
    }

    @Test
    fun `rankVaultEntries limits output to 30 items`() {
        val entries = (1..50).map { i ->
            createSummary(i.toLong(), "Item $i")
        }

        val ranked = rankVaultEntries(entries, packageName = null)

        assertEquals(30, ranked.size)
    }

    @Test
    fun `rankVaultEntries respects active KeyboardVaultFilter`() {
        val favLogin = createSummary(1, "Fav Login", type = VaultEntryType.LOGIN, isFavorite = true)
        val nonFavLogin = createSummary(2, "Regular Login", type = VaultEntryType.LOGIN, isFavorite = false)
        val wifi = createSummary(3, "Office Wi-Fi", type = VaultEntryType.WIFI, isFavorite = true)

        val all = rankVaultEntries(listOf(favLogin, nonFavLogin, wifi), null, KeyboardVaultFilter.ALL)
        assertEquals(3, all.size)

        val favs = rankVaultEntries(listOf(favLogin, nonFavLogin, wifi), null, KeyboardVaultFilter.FAVORITES)
        assertEquals(listOf(1L, 3L), favs.map { it.id })

        val logins = rankVaultEntries(listOf(favLogin, nonFavLogin, wifi), null, KeyboardVaultFilter.LOGINS)
        assertEquals(listOf(1L, 2L), logins.map { it.id })

        val wifis = rankVaultEntries(listOf(favLogin, nonFavLogin, wifi), null, KeyboardVaultFilter.WIFI)
        assertEquals(listOf(3L), wifis.map { it.id })
    }
}
