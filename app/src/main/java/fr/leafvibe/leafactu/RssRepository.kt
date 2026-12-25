package fr.leafvibe.leafactu

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import javax.xml.parsers.DocumentBuilderFactory

data class SourceResult(
    val source: SourceDef,
    val articles: List<Article>,
    val error: String? = null
)

object RssRepository {

    /** Charge toutes les sources activées en parallèle ; chaque erreur reste visible par source. */
    suspend fun loadAll(sources: List<SourceDef>): List<SourceResult> = withContext(Dispatchers.IO) {
        coroutineScope {
            sources.filter { it.enabled }.map { source ->
                async {
                    withTimeoutOrNull(20000L) {
                        runCatching { SourceResult(source, fetch(source)) }
                            .getOrElse { e -> SourceResult(source, emptyList(), friendlyError(e)) }
                    } ?: SourceResult(source, emptyList(), "Délai dépassé (20 s)")
                }
            }.awaitAll()
        }
    }

    suspend fun loadOne(source: SourceDef): SourceResult = withContext(Dispatchers.IO) {
        withTimeoutOrNull(20000L) {
            runCatching { SourceResult(source, fetch(source)) }
                .getOrElse { e -> SourceResult(source, emptyList(), friendlyError(e)) }
        } ?: SourceResult(source, emptyList(), "Délai dépassé (20 s)")
    }

    private fun friendlyError(e: Throwable): String = when (e) {
        is java.net.UnknownHostException -> "Adresse introuvable (pas de connexion ?)"
        is java.net.SocketTimeoutException -> "Délai dépassé"
        is javax.net.ssl.SSLException -> "Erreur de certificat SSL"
        else -> e.message?.take(140)?.ifBlank { null } ?: e.javaClass.simpleName
    }

    private fun fetch(source: SourceDef): List<Article> {
        val connection = (URL(source.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000
            readTimeout = 15000
            requestMethod = "GET"
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "LeafActu/2.0 (Android RSS reader)")
            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) error("HTTP $code")
            val bytes = connection.inputStream.use { input ->
                val buf = ByteArray(2_000_000)
                var total = 0
                while (total < buf.size) {
                    val n = input.read(buf, total, buf.size - total)
                    if (n < 0) break
                    total += n
                }
                buf.copyOf(total)
            }
            val articles = parseFeedXml(String(bytes, Charsets.UTF_8), source.name)
            if (articles.isEmpty()) error("Flux lu mais aucun article (format non reconnu ?)")
            return articles
        } finally {
            connection.disconnect()
        }
    }

    /** Parse RSS 2.0, RDF et Atom. Fonction pure, testée en JVM. */
    fun parseFeedXml(xml: String, sourceName: String): List<Article> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isExpandEntityReferences = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        }
        val doc = factory.newDocumentBuilder()
            .parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        val items = mutableListOf<Element>()
        for (tag in listOf("item", "entry")) {
            val nodes = doc.getElementsByTagName(tag)
            for (i in 0 until nodes.length) (nodes.item(i) as? Element)?.let { items.add(it) }
        }
        return items.mapNotNull { item -> parseItem(item, sourceName) }
            .distinctBy { it.id }
    }

    private fun childText(item: Element, vararg names: String): String {
        val children = item.childNodes
        for (name in names) {
            for (i in 0 until children.length) {
                val node = children.item(i)
                if (node.nodeType == Node.ELEMENT_NODE &&
                    node.nodeName.equals(name, ignoreCase = true)
                ) {
                    val text = node.textContent?.trim().orEmpty()
                    if (text.isNotBlank()) return text
                }
            }
        }
        return ""
    }

    private fun parseItem(item: Element, sourceName: String): Article? {
        val title = cleanHtml(childText(item, "title"))
        if (title.isBlank()) return null

        var link = ""
        var imageUrl: String? = null
        val children = item.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val el = node as Element
            when (el.nodeName.lowercase()) {
                "link" -> {
                    val href = el.getAttribute("href").trim()
                    val rel = el.getAttribute("rel").trim()
                    val type = el.getAttribute("type").trim()
                    when {
                        href.isNotBlank() && rel == "enclosure" && type.startsWith("image") ->
                            if (imageUrl == null) imageUrl = href
                        href.isNotBlank() && (rel.isBlank() || rel == "alternate") ->
                            if (link.isBlank()) link = href
                        href.isBlank() -> {
                            val text = el.textContent?.trim().orEmpty()
                            if (link.isBlank() && text.isNotBlank()) link = text
                        }
                    }
                }
                "enclosure", "media:thumbnail", "media:content", "thumbnail", "itunes:image" -> {
                    val url = el.getAttribute("url").trim().ifBlank { el.getAttribute("href").trim() }
                    val type = el.getAttribute("type").trim()
                    if (imageUrl == null && url.isNotBlank() &&
                        (type.isBlank() || type.startsWith("image"))
                    ) imageUrl = url
                }
                "guid" -> {
                    val text = el.textContent?.trim().orEmpty()
                    if (link.isBlank() && (text.startsWith("https://") || text.startsWith("http://"))) link = text
                }
            }
        }

        val rawSummary = childText(item, "description", "summary", "content:encoded", "content")
        val summary = cleanHtml(rawSummary).take(1200)
        val publishedRaw = childText(item, "pubDate", "published", "updated", "dc:date", "date")
        if (imageUrl == null) imageUrl = extractImage(rawSummary)

        return Article(
            title = title,
            summary = summary,
            link = link,
            publishedRaw = publishedRaw,
            publishedMillis = parseDateMillis(publishedRaw),
            source = sourceName,
            category = classifyCategory(title, summary, sourceName),
            region = classifyRegion(title, summary),
            imageUrl = imageUrl?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
        )
    }
}
