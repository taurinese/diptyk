package dev.diptyk.launcher.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RegionalEditionsTest {

    private fun game(stem: String, system: SystemId = SystemId.GC, dir: String = ""): GameEntry {
        val rel = if (dir.isEmpty()) "$stem.iso" else "$dir/$stem.iso"
        return GameEntry(
            id = "${system.folderName}:$rel",
            systemId = system,
            title = RomScanner.cleanDisplayTitle(stem),
            rawFileName = stem,
            romFile = File(system.folderName, rel),
            relativePath = rel,
        )
    }

    @Test
    fun groupsExplicitWellKnownRegionTokensWithSameRemainingTitle() {
        val usa = game("Sonic Adventure (USA)")
        val japan = game("Sonic Adventure (Japan)")
        val europe = game("Sonic Adventure (Europe)")
        val index = RegionalEditionIndex(listOf(usa, japan, europe))

        val group = index.groupOf(usa.id)
        assertNotNull(group)
        assertEquals(3, group!!.members.size)
        assertEquals(setOf("USA", "Japan", "Europe"), group.members.map { it.regionLabel }.toSet())
        assertEquals(group.key, index.groupOf(japan.id)!!.key)
        assertEquals(group.key, index.groupOf(europe.id)!!.key)
        assertTrue(index.hasEditions(usa.id))
    }

    @Test
    fun differentRevisionsOrDiscsNeverGroup() {
        val plain = game("Sonic Adventure (USA)")
        val usaRev1 = game("Sonic Adventure (USA) (Rev 1)")
        val japanRev1 = game("Sonic Adventure (Japan) (Rev 1)")
        val usaDisc1 = game("Sonic Adventure (USA) (Disc 1)")
        val japanDisc1 = game("Sonic Adventure (Japan) (Disc 1)")
        val usaDisc2 = game("Sonic Adventure (USA) (Disc 2)")

        val index = RegionalEditionIndex(
            listOf(plain, usaRev1, japanRev1, usaDisc1, japanDisc1, usaDisc2),
        )

        assertNull(index.groupOf(plain.id))
        assertFalse(index.hasEditions(plain.id))

        val revGroup = index.groupOf(usaRev1.id)
        assertNotNull(revGroup)
        assertEquals(2, revGroup!!.members.size)
        assertEquals(revGroup.key, index.groupOf(japanRev1.id)!!.key)

        val disc1Group = index.groupOf(usaDisc1.id)
        assertNotNull(disc1Group)
        assertEquals(2, disc1Group!!.members.size)
        assertEquals(disc1Group.key, index.groupOf(japanDisc1.id)!!.key)

        assertNull(index.groupOf(usaDisc2.id))
    }

    @Test
    fun missingRegionTokenNeverGroups() {
        val tagged = game("Sonic Adventure (USA)")
        val untagged = game("Sonic Adventure")
        val index = RegionalEditionIndex(listOf(tagged, untagged))
        assertNull(index.groupOf(tagged.id))
        assertNull(index.groupOf(untagged.id))
    }

    @Test
    fun mixedConsolesNeverGroup() {
        val gc = game("Sonic Adventure (USA)", SystemId.GC)
        val dc = game("Sonic Adventure (Japan)", SystemId.DREAMCAST)
        val index = RegionalEditionIndex(listOf(gc, dc))
        assertNull(index.groupOf(gc.id))
        assertNull(index.groupOf(dc.id))
    }

    @Test
    fun ambiguousOrUnknownTokensNeverGroup() {
        val proto = game("Sonic Adventure (Prototype)")
        val usa = game("Sonic Adventure (USA)")
        val rev = game("Sonic Adventure (Rev 1)")
        val beta = game("Sonic Adventure (Beta)")
        val index = RegionalEditionIndex(listOf(proto, usa, rev, beta))
        assertNull(index.groupOf(proto.id))
        assertNull(index.groupOf(usa.id))
        assertNull(index.groupOf(rev.id))
        assertNull(index.groupOf(beta.id))
    }

    @Test
    fun multiRegionTagIsRecognizedAsRegion() {
        val jpUsa = game("Sonic Adventure (Japan, USA)")
        val europe = game("Sonic Adventure (Europe)")
        val index = RegionalEditionIndex(listOf(jpUsa, europe))
        val group = index.groupOf(jpUsa.id)
        assertNotNull(group)
        assertEquals(2, group!!.members.size)
        assertEquals(group.key, index.groupOf(europe.id)!!.key)
    }

    @Test
    fun bracketStyleTagsAreRecognized() {
        val usa = game("Sonic Adventure [USA]")
        val japan = game("Sonic Adventure [Japan]")
        val index = RegionalEditionIndex(listOf(usa, japan))
        val group = index.groupOf(usa.id)
        assertNotNull(group)
        assertEquals(2, group!!.members.size)
    }

    @Test
    fun differentBaseTitlesNeverGroup() {
        val a = game("Sonic Adventure (USA)")
        val b = game("Sonic Adventure 2 (USA)")
        val c = game("Sonic Adventure 2 (Japan)")
        val index = RegionalEditionIndex(listOf(a, b, c))
        assertNull(index.groupOf(a.id))
        val group = index.groupOf(b.id)
        assertNotNull(group)
        assertEquals(2, group!!.members.size)
        assertEquals(group.key, index.groupOf(c.id)!!.key)
    }

    @Test
    fun singleGameWithRegionTokenIsNotAGroup() {
        val solo = game("Sonic Adventure (USA)")
        val index = RegionalEditionIndex(listOf(solo))
        assertNull(index.groupOf(solo.id))
        assertFalse(index.hasEditions(solo.id))
    }

    @Test
    fun groupKeyIsStableAcrossRebuildsAndOrderings() {
        val usa = game("Sonic Adventure (USA)")
        val japan = game("Sonic Adventure (Japan)")
        val index1 = RegionalEditionIndex(listOf(usa, japan))
        val index2 = RegionalEditionIndex(listOf(japan, usa))
        assertEquals(index1.groupOf(usa.id)!!.key, index2.groupOf(usa.id)!!.key)
    }

    @Test
    fun accentedAndCasedTitlesGroupTogether() {
        val usa = game("Sonic Adventuré (USA)")
        val japan = game("sonic adventure (Japan)")
        val index = RegionalEditionIndex(listOf(usa, japan))
        val group = index.groupOf(usa.id)
        assertNotNull(group)
        assertEquals(2, group!!.members.size)
    }

    @Test
    fun mixedRegionAndNonRegionTagInOneParenthesisIsNotARegion() {
        val mixed = game("Sonic Adventure (USA, Rev 1)")
        val usa = game("Sonic Adventure (USA)")
        val index = RegionalEditionIndex(listOf(mixed, usa))
        assertNull(index.groupOf(mixed.id))
        assertNull(index.groupOf(usa.id))
    }

    @Test
    fun regionLabelReflectsTheToken() {
        val usa = game("Sonic Adventure (USA)")
        val japan = game("Sonic Adventure (Japan)")
        val index = RegionalEditionIndex(listOf(usa, japan))
        val group = index.groupOf(usa.id)!!
        val labels = group.members.associate { it.game.id to it.regionLabel }
        assertEquals("USA", labels[usa.id])
        assertEquals("Japan", labels[japan.id])
    }

    // --- Finding 3: same-region duplicates must NOT group ---

    @Test
    fun sameRegionDuplicatesNeverGroup() {
        val usa1 = game("Sonic Adventure (USA)", dir = "a")
        val usa2 = game("Sonic Adventure (USA)", dir = "b")
        val japan = game("Sonic Adventure (Japan)")
        val index = RegionalEditionIndex(listOf(usa1, usa2, japan))
        // Two USA files make the set ambiguous: no group forms at all
        assertNull(index.groupOf(usa1.id))
        assertNull(index.groupOf(usa2.id))
        assertNull(index.groupOf(japan.id))
        assertFalse(index.hasEditions(usa1.id))
    }

    @Test
    fun ambiguousSetWithDuplicateRegionTokenNeverGroups() {
        val usa = game("Sonic Adventure (USA)")
        val jpUsa = game("Sonic Adventure (Japan, USA)")
        val europe = game("Sonic Adventure (Europe)")
        val index = RegionalEditionIndex(listOf(usa, jpUsa, europe))
        // USA appears in both the first and second file's region tokens
        assertNull(index.groupOf(usa.id))
        assertNull(index.groupOf(jpUsa.id))
        assertNull(index.groupOf(europe.id))
    }

    @Test
    fun ntscAloneIsNotUSA() {
        val ntsc = game("Sonic Adventure (NTSC)")
        val usa = game("Sonic Adventure (USA)")
        val index = RegionalEditionIndex(listOf(ntsc, usa))
        assertNull(index.groupOf(ntsc.id))
        assertNull(index.groupOf(usa.id))
    }

    @Test
    fun palAloneIsNotEurope() {
        val pal = game("Sonic Adventure (PAL)")
        val europe = game("Sonic Adventure (Europe)")
        val index = RegionalEditionIndex(listOf(pal, europe))
        assertNull(index.groupOf(pal.id))
        assertNull(index.groupOf(europe.id))
    }

    @Test
    fun ntscUSpecificTokenStillGroups() {
        val ntscU = game("Sonic Adventure (NTSC-U)")
        val japan = game("Sonic Adventure (Japan)")
        val index = RegionalEditionIndex(listOf(ntscU, japan))
        val group = index.groupOf(ntscU.id)
        assertNotNull(group)
        assertEquals(2, group!!.members.size)
    }

    @Test
    fun unmatchedDelimitersNeverGroup() {
        val unclosed = game("Sonic Adventure (USA")
        val unopened = game("Sonic Adventure USA)")
        val mismatched = game("Sonic Adventure [USA)")
        val extraClose = game("Sonic Adventure (USA))")
        val japan = game("Sonic Adventure (Japan)")
        val index = RegionalEditionIndex(listOf(unclosed, unopened, mismatched, extraClose, japan))
        assertNull(index.groupOf(unclosed.id))
        assertNull(index.groupOf(unopened.id))
        assertNull(index.groupOf(mismatched.id))
        assertNull(index.groupOf(extraClose.id))
        assertNull(index.groupOf(japan.id))
    }

    @Test
    fun collisionFreeKeyDistinguishesCommaInTagFromSeparateTags() {
        // (A,B) as one tag vs (A)(B) as two tags must produce different keys
        val commaTag = game("Game (USA) (A,B)")
        val commaTagJP = game("Game (Japan) (A,B)")
        val separateTags = game("Game (USA) (A) (B)")
        val separateTagsJP = game("Game (Japan) (A) (B)")

        val index = RegionalEditionIndex(listOf(commaTag, commaTagJP, separateTags, separateTagsJP))

        val commaGroup = index.groupOf(commaTag.id)
        assertNotNull(commaGroup)
        assertEquals(2, commaGroup!!.members.size)
        assertEquals(commaGroup.key, index.groupOf(commaTagJP.id)!!.key)

        val separateGroup = index.groupOf(separateTags.id)
        assertNotNull(separateGroup)
        assertEquals(2, separateGroup!!.members.size)
        assertEquals(separateGroup.key, index.groupOf(separateTagsJP.id)!!.key)

        // The two groupings must have different keys
        assertFalse(commaGroup.key == separateGroup.key)
    }

    @Test
    fun multiRegionTagWithUniqueTokensStillGroups() {
        val jpUsa = game("Sonic Adventure (Japan, USA)")
        val europe = game("Sonic Adventure (Europe)")
        val asia = game("Sonic Adventure (Asia)")
        val index = RegionalEditionIndex(listOf(jpUsa, europe, asia))
        val group = index.groupOf(jpUsa.id)
        assertNotNull(group)
        assertEquals(3, group!!.members.size)
    }

    // --- Final review: empty base title and malformed/empty tokens ---

    @Test
    fun emptyBaseTitleAfterTagStrippingNeverGroups() {
        // Files with no identifiable title beyond the region tag must not group.
        val usa = game("(USA)")
        val japan = game("(Japan)")
        val index = RegionalEditionIndex(listOf(usa, japan))
        assertNull(index.groupOf(usa.id))
        assertNull(index.groupOf(japan.id))
        assertFalse(index.hasEditions(usa.id))
    }

    @Test
    fun emptyBaseTitleWithNonRegionTagNeverGroups() {
        val usa = game("(USA) (Rev 1)")
        val japan = game("(Japan) (Rev 1)")
        val index = RegionalEditionIndex(listOf(usa, japan))
        assertNull(index.groupOf(usa.id))
        assertNull(index.groupOf(japan.id))
    }

    @Test
    fun trailingCommaInRegionTagIsNotARegionToken() {
        // "(USA,)" silently drops the empty part; must not be treated as a region tag.
        val malformed = game("Sonic Adventure (USA,)")
        val japan = game("Sonic Adventure (Japan)")
        val index = RegionalEditionIndex(listOf(malformed, japan))
        assertNull(index.groupOf(malformed.id))
        assertNull(index.groupOf(japan.id))
    }

    @Test
    fun leadingCommaInRegionTagIsNotARegionToken() {
        val malformed = game("Sonic Adventure (,USA)")
        val japan = game("Sonic Adventure (Japan)")
        val index = RegionalEditionIndex(listOf(malformed, japan))
        assertNull(index.groupOf(malformed.id))
        assertNull(index.groupOf(japan.id))
    }

    @Test
    fun doubleCommaInRegionTagIsNotARegionToken() {
        val malformed = game("Sonic Adventure (USA,,Japan)")
        val europe = game("Sonic Adventure (Europe)")
        val index = RegionalEditionIndex(listOf(malformed, europe))
        assertNull(index.groupOf(malformed.id))
        assertNull(index.groupOf(europe.id))
    }

    @Test
    fun mixedDelimiterStylesStillGroupWithRealTitle() {
        // "(USA) [Rev 1]" vs "(Japan) [Rev 1]" must group when preceded by a real title.
        val usa = game("Sonic Adventure (USA) [Rev 1]")
        val japan = game("Sonic Adventure (Japan) [Rev 1]")
        val index = RegionalEditionIndex(listOf(usa, japan))
        val group = index.groupOf(usa.id)
        assertNotNull(group)
        assertEquals(2, group!!.members.size)
        assertEquals(group.key, index.groupOf(japan.id)!!.key)
    }

    @Test
    fun mixedDelimiterStylesWithDifferentNonRegionTagsNeverGroup() {
        val usa = game("Sonic Adventure (USA) [Rev 1]")
        val japan = game("Sonic Adventure (Japan) (Rev 2)")
        val index = RegionalEditionIndex(listOf(usa, japan))
        assertNull(index.groupOf(usa.id))
        assertNull(index.groupOf(japan.id))
    }
}
