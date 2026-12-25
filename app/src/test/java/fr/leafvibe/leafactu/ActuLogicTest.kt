package fr.leafvibe.leafactu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActuLogicTest {

    @Test fun parseRssDates() {
        assertTrue(parseDateMillis("Fri, 25 Dec 2026 01:01:22 +0100") > 0)
        assertTrue(parseDateMillis("Wed, 09 Dec 2026 01:00:23 +0100") > 0)
        assertTrue(parseDateMillis("Fri, 25 Dec 2026 01:01:22 GMT") > 0)
    }

    @Test fun parseAtomDates() {
        assertTrue(parseDateMillis("2026-12-25T10:30:00Z") > 0)
        assertTrue(parseDateMillis("2026-12-25T10:30:00+01:00") > 0)
        assertTrue(parseDateMillis("2026-12-25T10:30:00.123Z") > 0)
    }

    @Test fun parseBadDates() {
        assertEquals(0L, parseDateMillis(""))
        assertEquals(0L, parseDateMillis("pas une date"))
        assertEquals("Date non précisée", formatDateFr(0L))
    }

    @Test fun dateOrderIsRealNotString() {
        val older = Article("A", link = "https://x.fr/a", publishedMillis = parseDateMillis("Mon, 22 Dec 2026 10:00:00 +0100"))
        val newer = Article("B", link = "https://x.fr/b", publishedMillis = parseDateMillis("2026-12-25T09:00:00Z"))
        assertEquals(listOf("B", "A"), mergeArticles(listOf(older, newer)).map { it.title })
    }

    @Test fun cleanHtmlStripsTagsAndEntities() {
        assertEquals("Bonjour é & ça", cleanHtml("<p>Bonjour &eacute; &amp; ça</p>"))
        assertEquals("https://x.fr/i.jpg", extractImage("""<img src="https://x.fr/i.jpg">"""))
    }

    @Test fun parseRssFeed() {
        val xml = """<?xml version="1.0"?><rss version="2.0"><channel><title>Test</title>
            <item><title>Article un</title><link>https://x.fr/1</link>
            <description>&lt;p&gt;Résumé &amp;amp; suite&lt;/p&gt;</description>
            <pubDate>Fri, 25 Dec 2026 10:00:00 +0100</pubDate>
            <enclosure url="https://x.fr/1.jpg" type="image/jpeg"/></item>
            <item><title>Article deux</title><link>https://x.fr/2</link>
            <description>Autre</description><pubDate>Thu, 24 Dec 2026 10:00:00 +0100</pubDate></item>
            </channel></rss>"""
        val articles = RssRepository.parseFeedXml(xml, "Test")
        assertEquals(2, articles.size)
        assertEquals("Article un", articles[0].title)
        assertEquals("https://x.fr/1.jpg", articles[0].imageUrl)
        assertTrue(articles[0].publishedMillis > articles[1].publishedMillis)
        assertTrue(articles[0].summary.contains("Résumé"))
    }

    @Test fun parseAtomFeed() {
        val xml = """<?xml version="1.0"?><feed xmlns="http://www.w3.org/2005/Atom">
            <entry><title>Entrée Atom</title>
            <link rel="alternate" href="https://x.fr/atom"/>
            <link rel="enclosure" type="image/png" href="https://x.fr/atom.png"/>
            <summary>Résumé atom</summary><published>2026-12-25T08:00:00Z</published></entry>
            </feed>"""
        val articles = RssRepository.parseFeedXml(xml, "AtomTest")
        assertEquals(1, articles.size)
        assertEquals("https://x.fr/atom", articles[0].link)
        assertEquals("https://x.fr/atom.png", articles[0].imageUrl)
        assertTrue(articles[0].publishedMillis > 0)
    }

    @Test fun toggleSavedIsNotInverted() {
        val a = Article("Titre", link = "https://x.fr/a")
        val afterAdd = toggleSaved(emptyList(), a, 1000L)
        assertEquals(1, afterAdd.size)
        assertEquals(1000L, afterAdd[0].savedAt)
        val afterRemove = toggleSaved(afterAdd, a, 2000L)
        assertTrue(afterRemove.isEmpty())
    }

    @Test fun mergeDedupesAndKeepsPersonalData() {
        val fromFeed = Article("Titre", summary = "s", link = "https://x.fr/a")
        val savedCopy = fromFeed.copy(savedAt = 500L, note = "ma note", tags = listOf("espace"))
        val merged = mergeArticles(listOf(fromFeed), listOf(savedCopy))
        assertEquals(1, merged.size)
        assertEquals("ma note", merged[0].note)
        assertEquals(500L, merged[0].savedAt)
    }

    @Test fun cacheIsBoundedButKeepsSaved() {
        val many = (1..400).map {
            Article("A$it", link = "https://x.fr/$it", publishedMillis = it.toLong(),
                savedAt = if (it == 1) 999L else 0L)
        }
        val bounded = boundCache(many, 300)
        assertTrue(bounded.size <= 301)
        assertTrue(bounded.any { it.title == "A1" })
        assertTrue(bounded.any { it.title == "A400" })
    }

    @Test fun searchIgnoresAccents() {
        val a = Article("Météo en Alsace", summary = "Pluie à Strasbourg", source = "Test")
        assertTrue(matchesSearch(a, "meteo alsace"))
        assertTrue(matchesSearch(a, "STRASBOURG"))
        assertFalse(matchesSearch(a, "football"))
        assertTrue(matchesTopic(a, "alsace"))
    }

    @Test fun sourcesCatalogAndValidation() {
        val defaults = defaultSources()
        assertTrue(defaults.size >= 28)
        assertTrue(defaults.none { it.url.contains("cnrs.fr") })
        assertTrue(defaults.none { it.url.contains("apnews.com") })
        assertTrue(defaults.any { it.url == "https://www.esa.int/fr/rss/france.rss" })
        assertTrue(isValidFeedUrl("https://example.com/feed.xml"))
        assertFalse(isValidFeedUrl("pas une url"))
        assertFalse(isValidFeedUrl("ftp://example.com/feed"))
    }

    @Test fun mergeSourcesKeepsCustomAndSettings() {
        val stored = listOf(
            defaultSources()[0].copy(enabled = false, lastError = "HTTP 500"),
            SourceDef(sourceId("https://perso.fr/rss"), "Perso", "https://perso.fr/rss", custom = true)
        )
        val merged = mergeSources(stored)
        assertFalse(merged.first { it.url == defaultSources()[0].url }.enabled)
        assertTrue(merged.any { it.custom && it.name == "Perso" })
        assertEquals(defaultSources().size + 1, merged.size)
    }

    @Test fun exportImportRoundTripNoDuplicates() {
        val saved = listOf(Article("Un", link = "https://x.fr/1", savedAt = 10L, note = "n"))
        val sources = defaultSources()
        val exported = buildExport(saved, emptyList(), sources, listOf("espace"), 123L)
        val first = mergeImport(exported, emptyList(), emptyList(), sources, emptyList())
        assertEquals(1, first.addedSaved)
        assertEquals(listOf("espace"), first.topics)
        val second = mergeImport(exported, first.saved, first.history, first.sources, first.topics)
        assertEquals(0, second.addedSaved)
        assertEquals(0, second.addedSources)
        assertEquals(1, second.saved.size)
    }

    @Test fun legacyImportMergesWithoutClearing() {
        val legacy = """{"format":"leafactu-backup","version":1,
            "preferences":{"favorites":["https://x.fr/old"]},
            "savedArticles":[{"title":"Ancien","summary":"s","link":"https://x.fr/old",
            "published":"Fri, 25 Dec 2026 10:00:00 +0100","source":"Test",
            "category":"Monde","region":"Monde","imageUrl":""}]}"""
        val current = listOf(Article("Actuel", link = "https://x.fr/now", savedAt = 5L))
        val result = mergeImport(legacy, current, emptyList(), defaultSources(), emptyList())
        assertEquals(2, result.saved.size)
        assertTrue(result.saved.any { it.title == "Actuel" })
        assertTrue(result.saved.first { it.title == "Ancien" }.savedAt > 0)
        assertTrue(result.saved.first { it.title == "Ancien" }.publishedMillis > 0)
    }

    @Test fun articleJsonRoundTripKeepsOldFields() {
        val a = Article("Titre", "Résumé", "https://x.fr/a", "Fri, 25 Dec 2026 10:00:00 +0100",
            parseDateMillis("Fri, 25 Dec 2026 10:00:00 +0100"), "Source", "Sciences", "France",
            "https://x.fr/i.jpg", 42L, 43L, "note", listOf("a", "b"))
        val back = articlesFromJson(articlesToJson(listOf(a)))
        assertEquals(1, back.size)
        assertEquals(a.title, back[0].title)
        assertEquals(a.publishedMillis, back[0].publishedMillis)
        assertEquals(listOf("a", "b"), back[0].tags)
        // Ancien format 1.5.0 sans nouveaux champs
        val old = articlesFromJson(
            """[{"title":"Vieux","summary":"s","link":"https://x.fr/v","published":"2026-12-25T10:00:00Z","source":"S","category":"Monde","region":"Monde","imageUrl":""}]"""
        )
        assertEquals(1, old.size)
        assertTrue(old[0].publishedMillis > 0)
    }
}
