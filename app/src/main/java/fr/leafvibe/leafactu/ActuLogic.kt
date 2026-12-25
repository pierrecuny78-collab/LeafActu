package fr.leafvibe.leafactu

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Article d'actualité, qu'il vienne d'un flux, du cache ou des enregistrés. */
data class Article(
    val title: String,
    val summary: String = "",
    val link: String = "",
    val publishedRaw: String = "",
    val publishedMillis: Long = 0L,
    val source: String = "",
    val category: String = "Monde",
    val region: String = "Monde",
    val imageUrl: String? = null,
    val savedAt: Long = 0L,
    val readAt: Long = 0L,
    val note: String = "",
    val tags: List<String> = emptyList()
) {
    val id: String get() = articleId(link, title, source)
}

/** Compatibilité avec l'ancien nom utilisé par le cache 1.5.0. */
typealias LiveArticle = Article

data class SourceDef(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val custom: Boolean = false,
    val lastError: String = "",
    val lastOkAt: Long = 0L,
    val lastCount: Int = 0
)

fun articleId(link: String, title: String, source: String): String {
    val base = link.trim().ifBlank { "$source|$title" }.lowercase(Locale.ROOT)
    return base.hashCode().toUInt().toString(16) + "-" + base.length
}

fun normalizeText(s: String): String =
    Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")

fun cleanHtml(raw: String): String {
    var s = raw
        .replace(Regex("(?is)<script.*?</script>"), " ")
        .replace(Regex("(?is)<style.*?</style>"), " ")
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</p>"), "\n")
        .replace(Regex("<[^>]+>"), " ")
    val entities = mapOf(
        "&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"",
        "&#39;" to "'", "&apos;" to "'", "&nbsp;" to " ", "&eacute;" to "é",
        "&egrave;" to "è", "&agrave;" to "à", "&ccedil;" to "ç", "&rsquo;" to "’",
        "&lsquo;" to "‘", "&hellip;" to "…", "&mdash;" to "—", "&ndash;" to "–"
    )
    for ((k, v) in entities) s = s.replace(k, v)
    s = s.replace(Regex("&#(\\d+);")) { m ->
        m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: " "
    }
    return s.replace(Regex("[ \\t]+"), " ")
        .replace(Regex("\\n{3,}"), "\n\n")
        .lines().joinToString("\n") { it.trim() }.trim()
}

fun extractImage(html: String): String? {
    val m = Regex("""<img[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(html)
        ?: return null
    return m.groupValues[1].takeIf { it.startsWith("https://") || it.startsWith("http://") }
}

private val datePatterns = listOf(
    "EEE, dd MMM yyyy HH:mm:ss Z",
    "EEE, dd MMM yyyy HH:mm:ss zzz",
    "EEE, dd MMM yyyy HH:mm Z",
    "dd MMM yyyy HH:mm:ss Z",
    "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
    "yyyy-MM-dd'T'HH:mm:ssXXX",
    "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
    "yyyy-MM-dd'T'HH:mm:ss'Z'",
    "yyyy-MM-dd'T'HH:mm:ss",
    "yyyy-MM-dd HH:mm:ss",
    "yyyy-MM-dd"
)

/** Parse une date RSS (RFC 822) ou Atom (ISO 8601). 0 si illisible. */
fun parseDateMillis(raw: String): Long {
    val s = raw.trim()
    if (s.isBlank()) return 0L
    for (pattern in datePatterns) {
        try {
            val fmt = SimpleDateFormat(pattern, Locale.ENGLISH)
            fmt.isLenient = false
            if (pattern.endsWith("'Z'")) fmt.timeZone = TimeZone.getTimeZone("UTC")
            val d = fmt.parse(s)
            if (d != null) return d.time
        } catch (_: Exception) { /* essai suivant */ }
    }
    // Repli : retirer le nom de fuseau entre parenthèses, ex. (UTC)
    val stripped = s.replace(Regex("\\s*\\([^)]*\\)\\s*$"), "")
    if (stripped != s) return parseDateMillis(stripped)
    return 0L
}

fun formatDateFr(millis: Long, now: Long = System.currentTimeMillis()): String {
    if (millis <= 0L) return "Date non précisée"
    val diffMin = (now - millis) / 60000L
    return when {
        diffMin < 1 -> "À l'instant"
        diffMin < 60 -> "Il y a $diffMin min"
        diffMin < 60 * 24 -> "Il y a ${diffMin / 60} h"
        diffMin < 60 * 24 * 7 -> "Il y a ${diffMin / (60 * 24)} j"
        else -> SimpleDateFormat("d MMM yyyy", Locale.FRENCH).format(java.util.Date(millis))
    }
}

fun classifyCategory(title: String, summary: String, source: String = ""): String {
    val text = normalizeText("$title $summary $source")
    val rules = listOf(
        "Sport" to listOf("football", "sport", "match", "championnat", "olympique", "tennis", "rugby", "espn", "coupe du monde"),
        "Technologie" to listOf("technologie", "numerique", "intelligence artificielle", "logiciel", "cyber", "smartphone", "robot", "numerama", "01net", "the verge", "ars technica", "jeux video", "ign"),
        "Sciences" to listOf("science", "recherche", "scientifique", "espace", "nasa", "esa", "astronomie", "futura", "sciencedaily"),
        "Santé" to listOf("sante", "medecine", "hopital", "maladie", "vaccin", "who", "unicef", "epidemie"),
        "Économie" to listOf("economie", "entreprise", "bourse", "marche", "inflation", "emploi", "budget", "les echos"),
        "Environnement" to listOf("climat", "environnement", "ecologie", "pollution", "biodiversite", "energie renouvelable"),
        "Culture" to listOf("culture", "cinema", "musique", "festival", "livre", "exposition", "france culture"),
        "Bonnes nouvelles" to listOf("good news", "positive news", "bonne nouvelle"),
        "Politique" to listOf("gouvernement", "president", "election", "parlement", "ministre", "politique", "diplomatie")
    )
    return rules.firstOrNull { (_, kw) -> kw.any { text.contains(it) } }?.first ?: "Monde"
}

fun classifyRegion(title: String, summary: String): String {
    val text = normalizeText("$title $summary")
    return when {
        listOf("alsace", "strasbourg", "colmar", "mulhouse", "bas-rhin", "haut-rhin").any { text.contains(it) } -> "Alsace"
        listOf("france", "paris", "lyon", "marseille", "bordeaux", "toulouse", "lille", "francais").any { text.contains(it) } -> "France"
        listOf("allemagne", "berlin", "munich", "hambourg").any { text.contains(it) } -> "Allemagne"
        listOf("europe", "bruxelles", "union europeenne").any { text.contains(it) } -> "Europe"
        listOf("etats-unis", "washington", "new york", "amerique").any { text.contains(it) } -> "Amérique"
        listOf("chine", "japon", "inde", "asie", "coree").any { text.contains(it) } -> "Asie"
        listOf("afrique", "nigeria", "kenya", "senegal", "maroc").any { text.contains(it) } -> "Afrique"
        else -> "Monde"
    }
}

/** Fusion sans doublons : le premier exemplaire gagne, les métadonnées personnelles sont conservées. */
fun mergeArticles(vararg lists: List<Article>): List<Article> {
    val byId = LinkedHashMap<String, Article>()
    for (list in lists) for (a in list) {
        val existing = byId[a.id]
        byId[a.id] = if (existing == null) a else existing.copy(
            summary = existing.summary.ifBlank { a.summary },
            imageUrl = existing.imageUrl ?: a.imageUrl,
            publishedMillis = if (existing.publishedMillis > 0) existing.publishedMillis else a.publishedMillis,
            savedAt = maxOf(existing.savedAt, a.savedAt),
            readAt = maxOf(existing.readAt, a.readAt),
            note = existing.note.ifBlank { a.note },
            tags = (existing.tags + a.tags).distinct()
        )
    }
    return byId.values.sortedWith(
        compareByDescending<Article> { it.publishedMillis }
            .thenByDescending { it.savedAt }
            .thenBy { normalizeText(it.title) }
    )
}

/** Cache borné : les plus récents d'abord, jamais les enregistrés. */
fun boundCache(articles: List<Article>, max: Int = 300): List<Article> {
    val sorted = mergeArticles(articles)
    if (sorted.size <= max) return sorted
    val kept = sorted.take(max).toMutableList()
    val keptIds = kept.map { it.id }.toSet()
    kept += sorted.drop(max).filter { it.savedAt > 0 && it.id !in keptIds }
    return kept
}

/** Bascule enregistrer/retirer. Retourne la nouvelle liste des enregistrés. */
fun toggleSaved(saved: List<Article>, article: Article, now: Long): List<Article> =
    if (saved.any { it.id == article.id }) saved.filterNot { it.id == article.id }
    else mergeArticles(listOf(article.copy(savedAt = if (article.savedAt > 0) article.savedAt else now)), saved)

fun matchesSearch(article: Article, query: String): Boolean {
    val q = normalizeText(query).trim()
    if (q.isBlank()) return true
    val hay = normalizeText(
        "${article.title} ${article.summary} ${article.source} ${article.category} ${article.region} ${article.note} ${article.tags.joinToString(" ")}"
    )
    return q.split(Regex("\\s+")).all { hay.contains(it) }
}

fun matchesTopic(article: Article, topic: String): Boolean {
    val t = normalizeText(topic).trim()
    if (t.isBlank()) return false
    return normalizeText("${article.title} ${article.summary} ${article.category}").contains(t)
}

fun isValidFeedUrl(url: String): Boolean {
    val u = url.trim()
    return (u.startsWith("https://") || u.startsWith("http://")) &&
        u.length > 12 && !u.contains(' ') && u.substringAfter("://").contains('.')
}

fun sourceId(url: String): String =
    "src-" + url.trim().lowercase(Locale.ROOT).hashCode().toUInt().toString(16)

/**
 * Catalogue par défaut, vérifié le 26 décembre 2026.
 * Vérifiés en direct (200 + articles) : NASA, ScienceDaily, ESPN, NPR, ESA France,
 * The Verge, Ars Technica, IGN, ONU Info, OMS, Good News Network, UNICEF UK.
 * Retirés car cassés/périmés prouvés : AP News (403), Vie publique (HTML),
 * CNRS (flux test périmé), ESA/UNICEF anciennes adresses (404, remplacées).
 * Les flux français/européens ci-dessous sont les adresses officielles connues ;
 * ils n'ont pas pu être joints depuis la machine de build (proxy), l'app affiche
 * l'erreur par source et permet de désactiver chaque source.
 */
fun defaultSources(): List<SourceDef> = listOf(
    "France 24" to "https://www.france24.com/fr/rss",
    "Franceinfo" to "https://www.francetvinfo.fr/titres.rss",
    "RFI" to "https://www.rfi.fr/fr/rss",
    "Le Monde" to "https://www.lemonde.fr/rss/une.xml",
    "BBC News - World" to "https://feeds.bbci.co.uk/news/world/rss.xml",
    "The Guardian - World" to "https://www.theguardian.com/world/rss",
    "Euronews" to "https://www.euronews.com/rss?format=mrss&level=theme&name=news",
    "Les Échos" to "https://www.lesechos.fr/rss/rss_une.xml",
    "Libération" to "https://www.liberation.fr/arc/outboundfeeds/rss-all/?outputType=xml",
    "Le Figaro" to "https://www.lefigaro.fr/rss/figaro_actualites.xml",
    "Numerama" to "https://www.numerama.com/feed/",
    "01net" to "https://www.01net.com/rss/actualites/",
    "Futura" to "https://www.futura-sciences.com/rss/actualites.xml",
    "NASA" to "https://www.nasa.gov/news-release/feed/",
    "ScienceDaily" to "https://www.sciencedaily.com/rss/all.xml",
    "ESPN" to "https://www.espn.com/espn/rss/news",
    "NPR" to "https://feeds.npr.org/1001/rss.xml",
    "DW Français" to "https://rss.dw.com/rdf/rss-fr-all",
    "RTBF" to "https://rss.rtbf.be/article/rss/rtbfinfo/info",
    "La Croix" to "https://www.la-croix.com/RSS/UNIVERSAL",
    "France Culture" to "https://www.radiofrance.fr/franceculture/rss",
    "ESA France" to "https://www.esa.int/fr/rss/france.rss",
    "The Verge" to "https://www.theverge.com/rss/index.xml",
    "Ars Technica" to "https://feeds.arstechnica.com/arstechnica/index",
    "IGN" to "https://feeds.feedburner.com/ign/all",
    "ONU Info" to "https://news.un.org/feed/subscribe/fr/news/all/rss.xml",
    "UNICEF UK" to "https://www.unicef.org.uk/press-releases/feed/",
    "OMS" to "https://www.who.int/rss-feeds/news-english.xml",
    "Good News Network" to "https://www.goodnewsnetwork.org/feed/",
    "Positive News" to "https://www.positive.news/feed/"
).map { (name, url) -> SourceDef(sourceId(url), name, url) }

// ---------- Sérialisation JSON (compatible ancien format 1.5.0) ----------

fun articleToJson(a: Article): JSONObject = JSONObject().apply {
    put("title", a.title); put("summary", a.summary); put("link", a.link)
    put("published", a.publishedRaw); put("publishedMillis", a.publishedMillis)
    put("source", a.source); put("category", a.category); put("region", a.region)
    put("imageUrl", a.imageUrl ?: ""); put("savedAt", a.savedAt); put("readAt", a.readAt)
    put("note", a.note); put("tags", JSONArray(a.tags))
}

fun articleFromJson(x: JSONObject): Article? {
    val title = x.optString("title").trim()
    if (title.isBlank()) return null
    val raw = x.optString("published")
    val millis = x.optLong("publishedMillis", 0L).takeIf { it > 0 } ?: parseDateMillis(raw)
    val tagsArr = x.optJSONArray("tags")
    val tags = if (tagsArr == null) emptyList()
        else (0 until tagsArr.length()).mapNotNull { tagsArr.optString(it).takeIf { t -> t.isNotBlank() } }
    return Article(
        title = title,
        summary = x.optString("summary"),
        link = x.optString("link"),
        publishedRaw = raw,
        publishedMillis = millis,
        source = x.optString("source"),
        category = x.optString("category").ifBlank { "Monde" },
        region = x.optString("region").ifBlank { "Monde" },
        imageUrl = x.optString("imageUrl").takeIf { it.isNotBlank() },
        savedAt = x.optLong("savedAt", 0L),
        readAt = x.optLong("readAt", 0L),
        note = x.optString("note"),
        tags = tags
    )
}

fun articlesToJson(items: List<Article>): String =
    JSONArray().apply { items.forEach { put(articleToJson(it)) } }.toString()

fun articlesFromJson(raw: String): List<Article> = runCatching {
    val arr = JSONArray(raw)
    (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::articleFromJson) }
}.getOrDefault(emptyList())

fun sourcesToJson(items: List<SourceDef>): String = JSONArray().apply {
    items.forEach { s -> put(JSONObject().apply {
        put("id", s.id); put("name", s.name); put("url", s.url)
        put("enabled", s.enabled); put("custom", s.custom)
        put("lastError", s.lastError); put("lastOkAt", s.lastOkAt); put("lastCount", s.lastCount)
    }) }
}.toString()

fun sourcesFromJson(raw: String): List<SourceDef> = runCatching {
    val arr = JSONArray(raw)
    (0 until arr.length()).mapNotNull { i ->
        val x = arr.optJSONObject(i) ?: return@mapNotNull null
        val url = x.optString("url").trim()
        if (!isValidFeedUrl(url)) return@mapNotNull null
        SourceDef(
            id = x.optString("id").ifBlank { sourceId(url) },
            name = x.optString("name").ifBlank { url },
            url = url,
            enabled = x.optBoolean("enabled", true),
            custom = x.optBoolean("custom", false),
            lastError = x.optString("lastError"),
            lastOkAt = x.optLong("lastOkAt", 0L),
            lastCount = x.optInt("lastCount", 0)
        )
    }
}.getOrDefault(emptyList())

/** Fusionne le catalogue par défaut avec les réglages stockés, sans perdre les sources perso. */
fun mergeSources(stored: List<SourceDef>): List<SourceDef> {
    if (stored.isEmpty()) return defaultSources()
    val storedByUrl = stored.associateBy { it.url.trim().lowercase(Locale.ROOT) }
    val merged = defaultSources().map { def ->
        storedByUrl[def.url.lowercase(Locale.ROOT)]?.copy(name = def.name, custom = false) ?: def
    }
    val defaultUrls = defaultSources().map { it.url.lowercase(Locale.ROOT) }.toSet()
    val custom = stored.filter { it.custom && it.url.lowercase(Locale.ROOT) !in defaultUrls }
    return merged + custom
}

data class ImportResult(
    val saved: List<Article>,
    val history: List<Article>,
    val sources: List<SourceDef>,
    val topics: List<String>,
    val addedSaved: Int,
    val addedSources: Int
)

/**
 * Import en fusion, jamais destructif : accepte le format 2.0 et l'ancien
 * format 1.5.0 (preferences + savedArticles). Aucun clear().
 */
fun mergeImport(
    raw: String,
    currentSaved: List<Article>,
    currentHistory: List<Article>,
    currentSources: List<SourceDef>,
    currentTopics: List<String>
): ImportResult {
    val json = JSONObject(raw)
    require(
        json.optString("format") in listOf("leafactu-backup", "leafactu-export") ||
            json.has("savedArticles") || json.has("saved")
    ) { "Ce fichier n'est pas une sauvegarde LeafActu" }

    val importedSaved = articlesFromJson(
        (json.optJSONArray("saved") ?: json.optJSONArray("savedArticles") ?: JSONArray()).toString()
    )
    val importedHistory = articlesFromJson((json.optJSONArray("history") ?: JSONArray()).toString())
    val importedSources = sourcesFromJson((json.optJSONArray("sources") ?: JSONArray()).toString())
    val topicsArr = json.optJSONArray("topics")
    val importedTopics = if (topicsArr == null) emptyList()
        else (0 until topicsArr.length()).mapNotNull { topicsArr.optString(it).takeIf { t -> t.isNotBlank() } }

    // Ancien format : favoris dans preferences.favorites (clés lien/titre)
    val legacyFavKeys = runCatching {
        val prefs = json.optJSONObject("preferences")
        val fav = prefs?.optJSONArray("favorites")
        if (fav == null) emptySet()
        else (0 until fav.length()).map { fav.optString(it) }.toSet()
    }.getOrDefault(emptySet())
    val legacySaved = importedSaved.map { a ->
        if (a.savedAt == 0L && (a.link in legacyFavKeys || a.title in legacyFavKeys))
            a.copy(savedAt = 1L) else a
    }

    val beforeSaved = currentSaved.map { it.id }.toSet()
    val mergedSaved = mergeArticles(currentSaved, legacySaved)
    val mergedHistory = mergeArticles(currentHistory, importedHistory)
    val beforeSources = currentSources.map { it.url.lowercase(Locale.ROOT) }.toSet()
    val mergedSources = mergeSources(currentSources + importedSources)
    val mergedTopics = (currentTopics + importedTopics).map { it.trim() }
        .filter { it.isNotBlank() }.distinctBy { normalizeText(it) }

    return ImportResult(
        saved = mergedSaved,
        history = mergedHistory,
        sources = mergedSources,
        topics = mergedTopics,
        addedSaved = mergedSaved.count { it.id !in beforeSaved },
        addedSources = mergedSources.count { it.url.lowercase(Locale.ROOT) !in beforeSources }
    )
}

fun buildExport(
    saved: List<Article>,
    history: List<Article>,
    sources: List<SourceDef>,
    topics: List<String>,
    exportedAt: Long
): String = JSONObject().apply {
    put("format", "leafactu-export")
    put("version", 2)
    put("exportedAt", exportedAt)
    put("saved", JSONArray(articlesToJson(saved)))
    put("history", JSONArray(articlesToJson(history)))
    put("sources", JSONArray(sourcesToJson(sources)))
    put("topics", JSONArray(topics))
}.toString(2)
