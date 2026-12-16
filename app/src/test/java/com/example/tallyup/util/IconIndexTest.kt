package com.example.tallyup.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class IconIndexTest {
    // Unit tests run with the module directory (app/) as the working directory.
    private val asset = File("src/main/assets/icons/mdi.tsv")
    private val popularFile = File("src/main/assets/icons/popular.txt")
    private val parsed by lazy { asset.useLines { IconParser.parse(it) } }

    @Test fun bundledLibraryIsLargeAndKeysAreUnique() {
        assertTrue(asset.exists())
        assertTrue("expected thousands of icons", parsed.entries.size > 5000)
        assertEquals(parsed.entries.size, parsed.entries.map { it.key }.toSet().size)
        assertTrue(parsed.entries.all { IconKeys.isMdi(it.key) && parsed.paths[it.key]!!.isNotEmpty() })
    }

    @Test fun defaultAndPopularIconsExist() {
        assertTrue(parsed.paths.containsKey(IconKeys.DEFAULT))
        val popular = popularFile.readLines().map { it.trim() }.filter { it.isNotEmpty() }
        assertTrue(popular.size > 100)
        popular.forEach { assertTrue("missing popular icon $it", parsed.paths.containsKey(IconKeys.mdi(it))) }
        listOf("account", "tag", "bank", "home-city", "car", "trending-up", "diamond-stone", "credit-card")
            .forEach { assertTrue("missing default $it", parsed.paths.containsKey(IconKeys.mdi(it))) }
    }

    @Test fun everyMajorFinanceGroupHasIcons() {
        val groups = parsed.entries.groupingBy { it.group }.eachCount()
        listOf(IconGroup.MONEY, IconGroup.FOOD, IconGroup.TRANSPORT, IconGroup.TRAVEL, IconGroup.SHOP, IconGroup.HOME,
            IconGroup.HEALTH, IconGroup.EDU, IconGroup.FUN, IconGroup.PEOPLE, IconGroup.PLACES, IconGroup.NATURE)
            .forEach { assertTrue("$it empty", (groups[it] ?: 0) > 20) }
    }

    @Test fun brandLogosAreNotBundled() {
        listOf("mdi:facebook", "mdi:google", "mdi:apple", "mdi:microsoft", "mdi:twitter", "mdi:youtube")
            .forEach { assertFalse(it, parsed.paths.containsKey(it)) }
    }

    @Test fun searchFindsByNameAndByKeyword() {
        val all = parsed.entries
        assertEquals("mdi:bank", IconSearch.search(all, "bank").first().key)
        assertTrue(IconSearch.search(all, "fuel").any { it.key == "mdi:gas-station" })
        assertTrue(IconSearch.search(all, "rupee").any { it.key == "mdi:currency-inr" })
        assertTrue(IconSearch.search(all, "savings").any { it.key == "mdi:piggy-bank" })
        assertTrue(IconSearch.search(all, "bank transfer").all { it.words.contains("bank") && it.words.contains("transfer") })
        assertTrue(IconSearch.search(all, "zzzzqq").isEmpty())
    }

    @Test fun styleAndGroupFiltersWork() {
        val all = parsed.entries
        assertTrue(IconSearch.search(all, "bank", style = IconStyle.OUTLINE).all { it.outline })
        assertTrue(IconSearch.search(all, "bank", style = IconStyle.FILLED).none { it.outline })
        assertTrue(IconSearch.search(all, "", group = IconGroup.FOOD).all { it.group == IconGroup.FOOD })
    }

    @Test fun legacyKeysAreUnchangedAndComplete() {
        val expected = setOf(
            "restaurant", "cart", "car", "bag", "receipt", "home", "health", "movie", "flight", "school", "work", "laptop",
            "gift", "savings", "coffee", "music", "game", "fuel", "wifi", "phone", "fitness", "pets", "child", "build",
            "wallet", "bank", "card", "more"
        )
        assertEquals(expected, LegacyIcons.keys)
        assertTrue(LegacyIcons.entries.none { it.key.startsWith(IconKeys.MDI_PREFIX) })
    }

    @Test fun keyHelpers() {
        assertTrue(IconKeys.isMdi("mdi:bank"))
        assertFalse(IconKeys.isMdi("mdi:"))
        assertFalse(IconKeys.isMdi("restaurant"))
        assertEquals("bank-transfer", IconKeys.mdiName("mdi:bank-transfer"))
    }

    @Test fun damagedLinesAreSkippedNotFatal() {
        val p = IconParser.parse(sequenceOf("ok\tmoney\tcash\tM0 0h1", "broken line", "", "x\tmoney\t\t"))
        assertEquals(1, p.entries.size)
        assertEquals(IconGroup.MONEY, p.entries[0].group)
    }

    @Test fun recentsAndFavouritesLists() {
        var r = emptyList<String>()
        r = IconLists.pushRecent(r, "a"); r = IconLists.pushRecent(r, "b"); r = IconLists.pushRecent(r, "a")
        assertEquals(listOf("a", "b"), r)
        assertEquals(IconLists.MAX_RECENT, (1..40).fold(emptyList<String>()) { acc, i -> IconLists.pushRecent(acc, "k$i") }.size)
        assertEquals(listOf("x"), IconLists.toggle(emptyList(), "x"))
        assertEquals(emptyList<String>(), IconLists.toggle(listOf("x"), "x"))
        assertEquals(listOf("a", "b"), IconLists.decode(IconLists.encode(listOf("a", "b"))))
        assertEquals(emptyList<String>(), IconLists.decode(null))
    }
}
