package com.focuswall.engine

import org.junit.Assert.*
import org.junit.Test

class UrlsTest {
    @Test fun parsesWhatAddressBarsShow() {
        assertEquals("youtube.com", Urls.parse("youtube.com/watch?v=1")!!.host)
        assertEquals("m.youtube.com", Urls.parse("https://m.youtube.com/")!!.host)
        assertEquals("example.com", Urls.parse("HTTPS://WWW.Example.COM")!!.host)
        assertEquals("example.com", Urls.parse("example.com:8080/a")!!.host)
        assertEquals("example.com", Urls.parse("\u200eexample.com\u200e")!!.host)
        assertEquals("192.168.1.1", Urls.parse("192.168.1.1/admin")!!.host)
        assertEquals("xn--mgbh0fb.com", Urls.parse("مثال.com")!!.host)
    }

    @Test fun rejectsSearchesHintsAndInternalPages() {
        listOf(null, "", "Search or type URL", "how to focus", "chrome://settings", "about:blank", "focus", "file:///a.html", "3.14 is pi")
            .forEach { assertNull(it, Urls.parse(it)) }
    }

    @Test fun userInfoCannotDisguiseTheHost() {
        assertEquals("evil.com", Urls.parse("https://good.com@evil.com/")!!.host)
    }

    @Test fun domainMatchesSubdomainsButNotLookalikes() {
        assertTrue(Urls.matchesWebsite(Urls.parse("old.reddit.com/r/x")!!, "reddit.com"))
        assertFalse(Urls.matchesWebsite(Urls.parse("notreddit.com")!!, "reddit.com"))
        assertFalse(Urls.matchesWebsite(Urls.parse("reddit.com.evil.org")!!, "reddit.com"))
    }

    @Test fun pathEntriesMatchOnlyBelowThatPath() {
        val site = Urls.normalizeWebsite("https://www.youtube.com/shorts/")!!
        assertEquals("youtube.com/shorts", site)
        assertTrue(Urls.matchesWebsite(Urls.parse("youtube.com/shorts/abc")!!, site))
        assertTrue(Urls.matchesWebsite(Urls.parse("m.youtube.com/shorts")!!, site))
        assertFalse(Urls.matchesWebsite(Urls.parse("youtube.com/shortsale")!!, site))
        assertFalse(Urls.matchesWebsite(Urls.parse("youtube.com/")!!, site))
    }

    @Test fun keywordsMatchDecodedAddresses() {
        assertTrue(Urls.matchesKeyword(Urls.parse("google.com/search?q=online%20casino")!!, "online casino"))
        assertTrue(Urls.matchesKeyword(Urls.parse("google.com/search?q=online+casino")!!, "online casino"))
        assertTrue(Urls.matchesKeyword(Urls.parse("google.com/search?q=%D9%84%D8%B9%D8%A8%D8%A9")!!, "لعبة"))
        assertTrue(Urls.matchesKeyword(Urls.parse("site.com/100%")!!, "100%"))
    }

    @Test fun domainSetMatchesParents() {
        val set = DomainSet.of(sequenceOf("bad.com", "", "worse.co.uk"))
        assertEquals(2, set.size)
        assertTrue(set.matches("a.b.bad.com"))
        assertTrue(set.matches("worse.co.uk"))
        assertFalse(set.matches("notbad.com"))
        assertFalse(set.matches("co.uk"))
        assertFalse(DomainSet.EMPTY.matches("bad.com"))
    }
}
