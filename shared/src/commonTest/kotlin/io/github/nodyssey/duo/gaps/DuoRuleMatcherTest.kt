package io.github.nodyssey.duo.gaps

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DuoRuleMatcherTest {

    @Test
    fun `literal rules split on ascii and fullwidth commas and match case-insensitively`() {
        val compiled = DuoRuleMatcher.compile(
            listOf(
                DuoKeywordRule(
                    pattern = "Giveaway，推广",
                    type = DuoKeywordRuleType.BLOCK,
                    mode = DuoKeywordAction.FOLD,
                ),
            ),
        )
        val hitEn = compiled.match("big giveaway thread", DuoRuleScope.POST_LIST_TITLE)
        assertEquals(DuoKeywordAction.FOLD, hitEn.action)
        assertTrue(hitEn.isFolded)

        val hitZh = compiled.match("限时推广链接", DuoRuleScope.COMMENT)
        assertEquals(DuoKeywordAction.FOLD, hitZh.action)

        val miss = compiled.match("normal discussion", DuoRuleScope.POST_LIST_TITLE)
        assertNull(miss.action)
    }

    @Test
    fun `regex rules are always case insensitive and invalid regex is safely skipped`() {
        assertTrue(DuoRuleMatcher.looksLikeRegexRule("/vps|dmit/g"))
        assertTrue(DuoRuleMatcher.isValidRegexRule("/vps|dmit/g"))
        assertTrue(DuoRuleMatcher.looksLikeRegexRule("/[unclosed/"))
        assertFalse(DuoRuleMatcher.isValidRegexRule("/[unclosed/"))
        assertFalse(DuoRuleMatcher.looksLikeRegexRule("/api/v1"))

        val compiled = DuoRuleMatcher.compile(
            listOf(
                DuoKeywordRule(pattern = "/[unclosed/", type = DuoKeywordRuleType.BLOCK, mode = DuoKeywordAction.HIDE),
                DuoKeywordRule(pattern = "/out|sold/", type = DuoKeywordRuleType.HIGHLIGHT),
            ),
        )
        val hit = compiled.match("Item SOLD, check out", DuoRuleScope.POST_LIST_TITLE)
        assertEquals(DuoKeywordAction.HIGHLIGHT, hit.action)
        assertEquals(listOf(DuoTextRange(5, 9), DuoTextRange(17, 20)), hit.highlightRanges)
    }

    @Test
    fun `zero-length regex terminates safely without hanging`() {
        val compiled = DuoRuleMatcher.compile(
            listOf(
                DuoKeywordRule(pattern = "/(?=a)/", type = DuoKeywordRuleType.HIGHLIGHT),
            ),
        )
        val hit = compiled.match("aba", DuoRuleScope.COMMENT)
        assertTrue(hit.matchedRules.size == 1)
        assertTrue(hit.highlightRanges.isEmpty())
    }

    @Test
    fun `main post and friends only allow highlight while hide overrides fold`() {
        val compiled = DuoRuleMatcher.compile(
            listOf(
                DuoKeywordRule(pattern = "promo", type = DuoKeywordRuleType.BLOCK, mode = DuoKeywordAction.FOLD),
                DuoKeywordRule(pattern = "spam", type = DuoKeywordRuleType.BLOCK, mode = DuoKeywordAction.HIDE),
                DuoKeywordRule(pattern = "deal", type = DuoKeywordRuleType.HIGHLIGHT),
            ),
        )

        val normalList = compiled.match("promo spam deal", DuoRuleScope.POST_LIST_TITLE, isFriend = false)
        assertEquals(DuoKeywordAction.HIDE, normalList.action)
        assertEquals(listOf(DuoTextRange(11, 15)), normalList.highlightRanges)

        val mainPost = compiled.match("promo spam deal", DuoRuleScope.MAIN_POST, isFriend = false)
        assertEquals(DuoKeywordAction.HIGHLIGHT, mainPost.action)
        assertFalse(mainPost.isHidden)
        assertFalse(mainPost.isFolded)

        val friendReply = compiled.match("promo spam deal", DuoRuleScope.COMMENT, isFriend = true)
        assertEquals(DuoKeywordAction.HIGHLIGHT, friendReply.action)
        assertFalse(friendReply.isHidden)
        assertFalse(friendReply.isFolded)
    }

    @Test
    fun `low level rank gate hides only when enabled and needRank exceeds myRank`() {
        assertTrue(DuoRuleMatcher.shouldHideByRank(enabled = true, needRank = 3, myRank = 2))
        assertTrue(DuoRuleMatcher.shouldHideByRank(enabled = true, needRank = 1, myRank = null))
        assertFalse(DuoRuleMatcher.shouldHideByRank(enabled = true, needRank = 2, myRank = 2))
        assertFalse(DuoRuleMatcher.shouldHideByRank(enabled = true, needRank = null, myRank = 0))
        assertFalse(DuoRuleMatcher.shouldHideByRank(enabled = false, needRank = 6, myRank = 0))
    }
}
