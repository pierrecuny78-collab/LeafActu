package fr.leafvibe.leafactu

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.List
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.random.Random

private val LeafGreen = Color(0xFF206B4D)
private val LeafBrown = Color(0xFF6B4935)
private val LeafGold = Color(0xFFC5A46D)
private val LeafCream = Color(0xFFDCCBB1)
private val Page = Color(0xFFF7F4ED)
private const val PREFS = "leafactu_preferences"
private const val CACHE_MAX = 300
private const val PAGE_SIZE = 40

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installCrashJournal(this)
        val shared = if (intent?.action == Intent.ACTION_SEND)
            intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty() else ""
        try {
            setContent { LeafActuApp(shared) }
        } catch (e: Throwable) {
            setContentView(TextView(this).apply {
                text = "LeafActu n'a pas pu démarrer.\n\n${e.message}\n\nTes articles enregistrés sont conservés. Rouvre l'application ou envoie une capture de cet écran."
                textSize = 16f
                setPadding(48, 48, 48, 48)
            })
        }
    }
}

private fun installCrashJournal(context: Context) {
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        runCatching {
            File(context.filesDir, "crash.txt").writeText(
                "${java.util.Date()} — ${error.javaClass.simpleName}: ${error.message}\n" +
                    error.stackTrace.take(12).joinToString("\n") { "  at $it" }
            )
        }
        previous?.uncaughtException(thread, error)
    }
}

private fun toast(context: Context, message: String) =
    Toast.makeText(context, message, Toast.LENGTH_LONG).show()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeafActuApp(sharedText: String = "") {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()

    // --- État chargé depuis le stockage, migration 1.5.0 sans perte ---
    var cache by remember { mutableStateOf<List<Article>>(emptyList()) }
    var saved by remember { mutableStateOf<List<Article>>(emptyList()) }
    var history by remember { mutableStateOf<List<Article>>(emptyList()) }
    var sources by remember { mutableStateOf<List<SourceDef>>(emptyList()) }
    var topics by remember { mutableStateOf<List<String>>(emptyList()) }
    var followedSources by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loaded by remember { mutableStateOf(false) }

    var tab by remember { mutableStateOf("Présent") }
    var showSettings by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Article?>(null) }
    var category by remember { mutableStateOf(prefs.getString("category", "Toutes") ?: "Toutes") }
    var region by remember { mutableStateOf(prefs.getString("region", "Toutes") ?: "Toutes") }
    var layout by remember { mutableStateOf(prefs.getString("layout", "cards") ?: "cards") }
    var calm by remember { mutableStateOf(prefs.getBoolean("calm", false)) }
    var dark by remember { mutableStateOf(prefs.getBoolean("dark", false)) }
    var textScale by remember { mutableStateOf(prefs.getFloat("text_scale", 1f)) }
    var alerts by remember { mutableStateOf(prefs.getBoolean("alerts", false)) }
    var refreshing by remember { mutableStateOf(false) }
    var lastRefresh by remember { mutableStateOf(prefs.getLong("last_refresh", 0L)) }
    var searchInput by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var visibleCount by remember { mutableIntStateOf(PAGE_SIZE) }

    fun persistAll() {
        prefs.edit()
            .putString("v2_cache", articlesToJson(boundCache(cache, CACHE_MAX)))
            .putString("v2_saved", articlesToJson(saved))
            .putString("v2_history", articlesToJson(history.take(200)))
            .putString("v2_sources", sourcesToJson(sources))
            .putStringSet("v2_topics", topics.toSet())
            .putStringSet("v2_followed_sources", followedSources)
            .putString("category", category).putString("region", region)
            .putString("layout", layout).putBoolean("calm", calm)
            .putBoolean("dark", dark).putFloat("text_scale", textScale)
            .putBoolean("alerts", alerts).putLong("last_refresh", lastRefresh)
            .apply()
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val v2Saved = prefs.getString("v2_saved", null)
            if (v2Saved == null) {
                // Migration 1.5.0 : anciens favoris + enregistrés + cache, rien n'est effacé.
                val oldSaved = articlesFromJson(prefs.getString("saved_articles", "[]") ?: "[]")
                val favKeys = prefs.getStringSet("favorites", emptySet()) ?: emptySet()
                val oldCache = articlesFromJson(prefs.getString("news_cache", "[]") ?: "[]")
                val migratedSaved = mergeArticles(
                    oldSaved.map { if (it.savedAt == 0L) it.copy(savedAt = 1L) else it },
                    oldCache.filter { it.link in favKeys || it.title in favKeys }
                        .map { it.copy(savedAt = if (it.savedAt == 0L) 1L else it.savedAt) }
                )
                cache = boundCache(oldCache, CACHE_MAX)
                saved = migratedSaved
                history = emptyList()
                sources = defaultSources()
                topics = emptyList()
                followedSources = emptySet()
            } else {
                cache = articlesFromJson(prefs.getString("v2_cache", "[]") ?: "[]")
                saved = articlesFromJson(v2Saved)
                history = articlesFromJson(prefs.getString("v2_history", "[]") ?: "[]")
                sources = mergeSources(sourcesFromJson(prefs.getString("v2_sources", "[]") ?: "[]"))
                topics = (prefs.getStringSet("v2_topics", emptySet()) ?: emptySet()).sorted()
                followedSources = prefs.getStringSet("v2_followed_sources", emptySet()) ?: emptySet()
            }
            // Lien partagé vers LeafActu : enregistré dans Passé, jamais perdu.
            val sharedUrl = Regex("https?://\\S+").find(sharedText)?.value
            if (!sharedUrl.isNullOrBlank() && saved.none { it.link == sharedUrl }) {
                val title = sharedText.replace(sharedUrl, "").trim().ifBlank { "Lien partagé" }
                saved = mergeArticles(
                    listOf(Article(title = title, link = sharedUrl, source = "Partagé",
                        savedAt = System.currentTimeMillis())),
                    saved
                )
            }
        }
        loaded = true
        persistAll()
        val stale = System.currentTimeMillis() - lastRefresh > 30 * 60 * 1000L
        if (cache.isEmpty() || stale) refresh(context, sources, cache, topics, alerts,
            onStart = { refreshing = true },
            onDone = { newCache, newSources, at ->
                cache = newCache; sources = newSources; lastRefresh = at
                refreshing = false; persistAll()
            })
    }

    LaunchedEffect(searchInput) {
        delay(250)
        searchQuery = searchInput
        visibleCount = PAGE_SIZE
    }
    LaunchedEffect(tab, category, region) { visibleCount = PAGE_SIZE }

    fun toggleSave(article: Article) {
        saved = toggleSaved(saved, article, System.currentTimeMillis())
        persistAll()
        toast(context, if (saved.any { it.id == article.id }) "Article enregistré" else "Retiré des enregistrés")
    }

    fun openReader(article: Article) {
        selected = article
        history = mergeArticles(
            listOf(article.copy(readAt = System.currentTimeMillis())), history
        ).take(200)
        persistAll()
    }

    val colors = if (dark) darkColorScheme(
        primary = Color(0xFF7FC8A9), secondary = LeafGold, background = Color(0xFF141A16),
        surface = Color(0xFF1E2620), onBackground = Color(0xFFE8EDE9), onSurface = Color(0xFFE8EDE9)
    ) else lightColorScheme(
        primary = LeafGreen, secondary = LeafGold, tertiary = LeafBrown,
        background = Page, surface = Color.White
    )

    MaterialTheme(colorScheme = colors) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when {
                selected != null -> ReaderScreen(
                    article = selected!!,
                    isSaved = saved.any { it.id == selected!!.id },
                    textScale = textScale,
                    onBack = { selected = null },
                    onToggleSave = { toggleSave(selected!!) },
                    onSaveNote = { note, tags ->
                        val updated = selected!!.copy(note = note, tags = tags)
                        selected = updated
                        saved = mergeArticles(
                            listOf(updated.copy(savedAt = if (updated.savedAt == 0L) System.currentTimeMillis() else updated.savedAt)),
                            saved
                        )
                        persistAll()
                        toast(context, "Note enregistrée dans Passé")
                    }
                )
                showSettings -> SettingsScreen(
                    category = category, region = region, layout = layout, calm = calm,
                    dark = dark, textScale = textScale,
                    onCategory = { category = it; persistAll() },
                    onRegion = { region = it; persistAll() },
                    onLayout = { layout = it; persistAll() },
                    onCalm = { calm = it; persistAll() },
                    onDark = { dark = it; persistAll() },
                    onTextScale = { textScale = it; persistAll() },
                    onExport = { buildExport(saved, history, sources, topics, System.currentTimeMillis()) },
                    onImport = { raw ->
                        runCatching {
                            val result = mergeImport(raw, saved, history, sources, topics)
                            saved = result.saved; history = result.history
                            sources = result.sources; topics = result.topics
                            persistAll()
                            "Import fusionné : +${result.addedSaved} enregistré(s), +${result.addedSources} source(s), aucun doublon, rien effacé."
                        }.getOrElse { "Import impossible : ${it.message}" }
                    },
                    onClose = { showSettings = false }
                )
                else -> Scaffold(
                    topBar = {
                        TopAppBar(
                            title = {
                                Column {
                                    Text("🍃 LeafActu", fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary)
                                    Text("Présent • Passé • Futur", fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = .65f))
                                }
                            },
                            actions = {
                                if (refreshing) CircularProgressIndicator(
                                    Modifier.size(22.dp).padding(end = 4.dp),
                                    color = MaterialTheme.colorScheme.primary, strokeWidth = 2.dp
                                )
                                IconButton(onClick = {
                                    scope.launch {
                                        refresh(context, sources, cache, topics, alerts,
                                            onStart = { refreshing = true },
                                            onDone = { newCache, newSources, at ->
                                                cache = newCache; sources = newSources
                                                lastRefresh = at; refreshing = false; persistAll()
                                            })
                                    }
                                }) { Icon(Icons.Outlined.Refresh, "Actualiser") }
                                IconButton(onClick = { showSettings = true }) {
                                    Icon(Icons.Outlined.Settings, "Réglages")
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background)
                        )
                    },
                    bottomBar = {
                        NavigationBar {
                            listOf(
                                "Présent" to Icons.Outlined.Home,
                                "Passé" to Icons.Outlined.DateRange,
                                "Futur" to Icons.Outlined.Notifications,
                                "Sources" to Icons.Outlined.List
                            ).forEach { (name, icon) ->
                                NavigationBarItem(
                                    selected = tab == name,
                                    onClick = { tab = name },
                                    icon = { Icon(icon, name) },
                                    label = { Text(name, fontSize = 11.sp) }
                                )
                            }
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.background
                ) { padding ->
                    Box(Modifier.padding(padding).fillMaxSize()) {
                        if (!loaded) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            }
                        } else when (tab) {
                            "Présent" -> PresentScreen(
                                articles = cache, savedIds = saved.map { it.id }.toSet(),
                                sources = sources, refreshing = refreshing,
                                lastRefresh = lastRefresh,
                                category = category, region = region,
                                onCategory = { category = it; persistAll() },
                                onRegion = { region = it; persistAll() },
                                searchInput = searchInput, onSearch = { searchInput = it },
                                searchQuery = searchQuery,
                                layout = layout, calm = calm, textScale = textScale,
                                visibleCount = visibleCount,
                                onMore = { visibleCount += PAGE_SIZE },
                                onOpen = ::openReader,
                                onToggleSave = ::toggleSave,
                                onRandom = {
                                    val pool = cache.filter { matchesSearch(it, searchQuery) }
                                    if (pool.isNotEmpty()) openReader(pool[Random.nextInt(pool.size)])
                                },
                                onGoSources = { tab = "Sources" }
                            )
                            "Passé" -> PastScreen(
                                saved = saved, history = history, cache = cache,
                                searchInput = searchInput, onSearch = { searchInput = it },
                                searchQuery = searchQuery, textScale = textScale, calm = calm,
                                onOpen = ::openReader, onToggleSave = ::toggleSave
                            )
                            "Futur" -> FutureScreen(
                                topics = topics, sources = sources,
                                followedSources = followedSources,
                                articles = mergeArticles(cache, saved),
                                alerts = alerts,
                                onAlerts = { alerts = it; persistAll() },
                                onAddTopic = { t ->
                                    if (topics.none { normalizeText(it) == normalizeText(t) }) {
                                        topics = (topics + t).sorted(); persistAll()
                                    }
                                },
                                onRemoveTopic = { t -> topics = topics - t; persistAll() },
                                onToggleFollowedSource = { id ->
                                    followedSources =
                                        if (id in followedSources) followedSources - id
                                        else followedSources + id
                                    persistAll()
                                },
                                savedIds = saved.map { it.id }.toSet(),
                                textScale = textScale, calm = calm,
                                onOpen = ::openReader, onToggleSave = ::toggleSave
                            )
                            else -> SourcesScreen(
                                sources = sources,
                                onToggle = { source ->
                                    sources = sources.map {
                                        if (it.id == source.id) it.copy(enabled = !it.enabled) else it
                                    }
                                    persistAll()
                                },
                                onDelete = { source ->
                                    sources = sources.filterNot { it.id == source.id }
                                    persistAll()
                                },
                                onAdd = { name, url, onResult ->
                                    scope.launch {
                                        val def = SourceDef(sourceId(url), name, url, custom = true)
                                        if (sources.any { it.url.equals(url, true) }) {
                                            onResult("Cette source est déjà dans la liste.")
                                        } else {
                                            val result = RssRepository.loadOne(def)
                                            val stored = def.copy(
                                                lastError = result.error ?: "",
                                                lastOkAt = if (result.error == null) System.currentTimeMillis() else 0L,
                                                lastCount = result.articles.size
                                            )
                                            sources = sources + stored
                                            if (result.articles.isNotEmpty()) {
                                                cache = boundCache(mergeArticles(result.articles, cache), CACHE_MAX)
                                            }
                                            persistAll()
                                            onResult(
                                                if (result.error == null)
                                                    "Source ajoutée : ${result.articles.size} article(s) récupéré(s)."
                                                else "Source ajoutée mais en erreur pour le moment : ${result.error}"
                                            )
                                        }
                                    }
                                },
                                onReset = {
                                    val custom = sources.filter { it.custom }
                                    sources = defaultSources() + custom
                                    persistAll()
                                    toast(context, "Catalogue par défaut restauré, sources perso conservées")
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

private suspend fun refresh(
    context: Context,
    sources: List<SourceDef>,
    oldCache: List<Article>,
    topics: List<String>,
    alerts: Boolean,
    onStart: () -> Unit,
    onDone: (List<Article>, List<SourceDef>, Long) -> Unit
) {
    onStart()
    val results = RssRepository.loadAll(sources)
    val fresh = results.flatMap { it.articles }
    val oldIds = oldCache.map { it.id }.toSet()
    val newCache = boundCache(mergeArticles(fresh, oldCache), CACHE_MAX)
    val now = System.currentTimeMillis()
    val byId = results.associateBy { it.source.id }
    val newSources = sources.map { source ->
        val result = byId[source.id] ?: return@map source
        source.copy(
            lastError = result.error ?: "",
            lastOkAt = if (result.error == null) now else source.lastOkAt,
            lastCount = if (result.error == null) result.articles.size else source.lastCount
        )
    }
    if (alerts && topics.isNotEmpty()) {
        val matches = fresh.filter { it.id !in oldIds && topics.any { t -> matchesTopic(it, t) } }
        if (matches.isNotEmpty()) notifyMatches(context, matches)
    }
    onDone(newCache, newSources, now)
}

private fun notifyMatches(context: Context, matches: List<Article>) {
    if (Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (Build.VERSION.SDK_INT >= 26) {
        manager.createNotificationChannel(
            NotificationChannel("leafactu_sujets", "Sujets suivis", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }
    val first = matches.first()
    val notification = android.app.Notification.Builder(context, "leafactu_sujets")
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle("LeafActu : ${matches.size} nouvel article suivi")
        .setContentText(first.title)
        .setStyle(android.app.Notification.BigTextStyle().bigText(first.title))
        .setAutoCancel(true)
        .build()
    runCatching { manager.notify(2001, notification) }
}

// ---------------- Écrans ----------------

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value, onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        singleLine = true,
        label = { Text(label) },
        leadingIcon = { Icon(Icons.Outlined.Search, null) },
        trailingIcon = if (value.isNotBlank()) {
            { IconButton(onClick = { onChange("") }) { Icon(Icons.Outlined.Close, "Effacer") } }
        } else null
    )
}

@Composable
private fun PresentScreen(
    articles: List<Article>, savedIds: Set<String>, sources: List<SourceDef>,
    refreshing: Boolean, lastRefresh: Long,
    category: String, region: String,
    onCategory: (String) -> Unit, onRegion: (String) -> Unit,
    searchInput: String, onSearch: (String) -> Unit, searchQuery: String,
    layout: String, calm: Boolean, textScale: Float,
    visibleCount: Int, onMore: () -> Unit,
    onOpen: (Article) -> Unit, onToggleSave: (Article) -> Unit,
    onRandom: () -> Unit, onGoSources: () -> Unit
) {
    val categories = remember(articles) {
        listOf("Toutes") + articles.map { it.category }.distinct().sorted()
    }
    val regions = listOf("Toutes", "France", "Alsace", "Europe", "Allemagne", "Amérique", "Asie", "Afrique", "Monde")
    val visible = articles.filter { a ->
        (category == "Toutes" || a.category == category) &&
            (region == "Toutes" || a.region == region || a.region == "Monde") &&
            matchesSearch(a, searchQuery)
    }
    val errors = sources.filter { it.enabled && it.lastError.isNotBlank() }
    var showErrors by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("L'actualité", fontSize = 23.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary)
                Text(
                    when {
                        refreshing -> "Actualisation en cours, cache affiché…"
                        lastRefresh > 0 -> "${visible.size} article(s) • màj ${formatDateFr(lastRefresh)} • flux RSS, Internet requis pour actualiser"
                        else -> "${visible.size} article(s) • flux RSS"
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = .65f)
                )
            }
            TextButton(onClick = onRandom, enabled = articles.isNotEmpty()) { Text("🎲 Aléatoire") }
        }
        SearchField(searchInput, onSearch, "Rechercher (titre, source, sujet…)")
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            categories.forEach { c ->
                FilterChip(selected = category == c, onClick = { onCategory(c) },
                    label = { Text(c, fontSize = 12.sp) })
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            regions.forEach { r ->
                FilterChip(selected = region == r, onClick = { onRegion(r) },
                    label = { Text(r, fontSize = 12.sp) })
            }
        }
        if (errors.isNotEmpty()) {
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    .clickable { showErrors = !showErrors },
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Warning, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("${errors.size} source(s) en erreur — toucher pour ${if (showErrors) "masquer" else "voir"}",
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (showErrors) {
                        Spacer(Modifier.height(6.dp))
                        errors.forEach { s ->
                            Text("• ${s.name} : ${s.lastError}", fontSize = 11.sp)
                        }
                        TextButton(onClick = onGoSources) { Text("Gérer les sources") }
                    }
                }
            }
        }
        if (visible.isEmpty()) {
            Column(Modifier.padding(24.dp)) {
                Text(
                    if (articles.isEmpty()) "Aucun article pour le moment."
                    else "Aucun article ne correspond à ces filtres.",
                    fontWeight = FontWeight.Bold, fontSize = 16.sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (articles.isEmpty())
                        "Vérifie ta connexion Internet puis touche Actualiser. Les articles déjà récupérés restent lisibles hors ligne dans Passé."
                    else "Essaie une autre recherche, catégorie ou région.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = .7f)
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(visible.take(visibleCount), key = { it.id }) { article ->
                    ArticleCard(article, article.id in savedIds, layout, calm, textScale,
                        onOpen = { onOpen(article) }, onToggleSave = { onToggleSave(article) })
                }
                if (visible.size > visibleCount) {
                    item {
                        OutlinedButton(onClick = onMore, modifier = Modifier.fillMaxWidth()) {
                            Text("Afficher plus (${visible.size - visibleCount} restants)")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PastScreen(
    saved: List<Article>, history: List<Article>, cache: List<Article>,
    searchInput: String, onSearch: (String) -> Unit, searchQuery: String,
    textScale: Float, calm: Boolean,
    onOpen: (Article) -> Unit, onToggleSave: (Article) -> Unit
) {
    var section by remember { mutableStateOf("Enregistrés") }
    val pool = when (section) {
        "Historique" -> history
        "Archives" -> cache.filter { it.publishedMillis > 0 &&
            it.publishedMillis < System.currentTimeMillis() - 7L * 24 * 3600 * 1000 }
        else -> saved
    }
    val visible = pool.filter { matchesSearch(it, searchQuery) }
    Column(Modifier.fillMaxSize()) {
        Text("Passé", fontSize = 23.sp, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("Enregistrés" to saved.size, "Historique" to history.size, "Archives" to pool.size)
                .forEach { (name, count) ->
                    FilterChip(selected = section == name, onClick = { section = name },
                        label = { Text(if (name == "Archives") name else "$name ($count)", fontSize = 12.sp) })
                }
        }
        SearchField(searchInput, onSearch, "Rechercher dans ma bibliothèque")
        if (visible.isEmpty()) {
            Column(Modifier.padding(24.dp)) {
                Text(when (section) {
                    "Historique" -> "Aucun article lu pour le moment."
                    "Archives" -> "Aucune archive de plus de 7 jours dans le cache."
                    else -> "Aucun article enregistré."
                }, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.height(6.dp))
                Text(when (section) {
                    "Historique" -> "Les articles que tu ouvres apparaîtront ici."
                    "Archives" -> "Le cache garde les 300 articles les plus récents, les enregistrés ne sont jamais effacés."
                    else -> "Touche le cœur sur un article du Présent pour le retrouver ici, même hors ligne."
                }, fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = .7f))
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(visible.take(120), key = { it.id }) { article ->
                    ArticleCard(article, saved.any { it.id == article.id }, "list", calm, textScale,
                        onOpen = { onOpen(article) }, onToggleSave = { onToggleSave(article) })
                }
            }
        }
    }
}

@Composable
private fun FutureScreen(
    topics: List<String>, sources: List<SourceDef>, followedSources: Set<String>,
    articles: List<Article>, alerts: Boolean, onAlerts: (Boolean) -> Unit,
    onAddTopic: (String) -> Unit, onRemoveTopic: (String) -> Unit,
    onToggleFollowedSource: (String) -> Unit,
    savedIds: Set<String>, textScale: Float, calm: Boolean,
    onOpen: (Article) -> Unit, onToggleSave: (Article) -> Unit
) {
    val context = LocalContext.current
    var newTopic by remember { mutableStateOf("") }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onAlerts(true)
        else toast(context, "Notifications refusées : le suivi reste visible ici, sans alerte.")
    }
    val matching = articles.filter { a ->
        topics.any { matchesTopic(a, it) } ||
            sources.any { it.id in followedSources && it.name == a.source }
    }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column {
                Text("Futur", fontSize = 23.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary)
                Text("Sujets et sources à suivre. Les alertes sont locales, seulement si tu les actives ; aucune prévision n'est présentée comme un fait.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = .7f))
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newTopic, onValueChange = { newTopic = it },
                    modifier = Modifier.weight(1f), singleLine = true,
                    label = { Text("Sujet à suivre (ex. espace, Alsace…)") }
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    if (newTopic.isNotBlank()) { onAddTopic(newTopic.trim()); newTopic = "" }
                }) { Icon(Icons.Outlined.Add, null); Text("Suivre") }
            }
        }
        if (topics.isNotEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    topics.forEach { topic ->
                        FilterChip(selected = true, onClick = { onRemoveTopic(topic) },
                            label = { Text("$topic ✕", fontSize = 12.sp) })
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Alertes nouveaux articles suivis", fontWeight = FontWeight.SemiBold)
                    Text("Notification locale lors d'une actualisation, si un sujet suivi apparaît.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = .65f))
                }
                Switch(checked = alerts, onCheckedChange = { want ->
                    if (want && Build.VERSION.SDK_INT >= 33 &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else onAlerts(want)
                })
            }
        }
        item {
            Text("Sources suivies en priorité", fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary)
        }
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                sources.filter { it.enabled }.forEach { source ->
                    FilterChip(
                        selected = source.id in followedSources,
                        onClick = { onToggleFollowedSource(source.id) },
                        label = { Text(source.name, fontSize = 12.sp) }
                    )
                }
            }
        }
        item {
            Text(
                if (matching.isEmpty()) "Aucun article suivi pour le moment. Ajoute un sujet ou une source, puis actualise le Présent."
                else "${matching.size} article(s) correspondant à ton suivi",
                fontWeight = FontWeight.SemiBold, fontSize = 13.sp
            )
        }
        items(matching.take(60), key = { it.id }) { article ->
            ArticleCard(article, article.id in savedIds, "list", calm, textScale,
                onOpen = { onOpen(article) }, onToggleSave = { onToggleSave(article) })
        }
    }
}

@Composable
private fun SourcesScreen(
    sources: List<SourceDef>,
    onToggle: (SourceDef) -> Unit,
    onDelete: (SourceDef) -> Unit,
    onAdd: (String, String, (String) -> Unit) -> Unit,
    onReset: () -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Column {
                Text("Sources", fontSize = 23.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary)
                Text("${sources.count { it.enabled }} activée(s) sur ${sources.size}. Flux RSS/Atom officiels uniquement, aucun contournement. L'erreur de chaque source est affichée ici.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = .7f))
            }
        }
        item {
            Card(shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ajouter une source RSS/Atom", fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = name, onValueChange = { name = it },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Nom (ex. Mon journal)") })
                    OutlinedTextField(value = url, onValueChange = { url = it },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Adresse du flux https://…") })
                    Button(
                        enabled = !adding && isValidFeedUrl(url),
                        onClick = {
                            adding = true
                            onAdd(name.ifBlank { url.trim() }, url.trim()) { message ->
                                adding = false
                                toast(context, message)
                                if (message.startsWith("Source ajoutée")) { name = ""; url = "" }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (adding) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Outlined.Add, null)
                        Spacer(Modifier.width(6.dp)); Text("Tester et ajouter")
                    }
                }
            }
        }
        items(sources, key = { it.id }) { source ->
            Card(shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(source.name + if (source.custom) " (perso)" else "",
                            fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(source.url, fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f),
                            maxLines = 1)
                        Text(
                            when {
                                source.lastError.isNotBlank() -> "⚠️ ${source.lastError}"
                                source.lastOkAt > 0 -> "✓ ${source.lastCount} article(s) • ${formatDateFr(source.lastOkAt)}"
                                else -> "Pas encore actualisée"
                            },
                            fontSize = 11.sp,
                            color = if (source.lastError.isNotBlank())
                                MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary
                        )
                    }
                    if (source.custom) {
                        IconButton(onClick = { onDelete(source) }) {
                            Icon(Icons.Outlined.Delete, "Retirer cette source")
                        }
                    }
                    Switch(checked = source.enabled, onCheckedChange = { onToggle(source) })
                }
            }
        }
        item {
            OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
                Text("Restaurer le catalogue par défaut (sources perso conservées)")
            }
        }
    }
}

@Composable
private fun ReaderScreen(
    article: Article, isSaved: Boolean, textScale: Float,
    onBack: () -> Unit, onToggleSave: () -> Unit,
    onSaveNote: (String, List<String>) -> Unit
) {
    val context = LocalContext.current
    var note by remember(article.id) { mutableStateOf(article.note) }
    var tagsText by remember(article.id) { mutableStateOf(article.tags.joinToString(", ")) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Retour") }
            Text("Lecture", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onToggleSave) {
                Icon(if (isSaved) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                    if (isSaved) "Retirer des enregistrés" else "Enregistrer",
                    tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = { shareArticle(context, article) }) {
                Icon(Icons.Outlined.Share, "Partager")
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!article.imageUrl.isNullOrBlank()) {
                RemoteImage(article.imageUrl, article.title,
                    Modifier.fillMaxWidth().heightIn(max = 280.dp))
            }
            Text("${article.category.uppercase()} • ${article.source} • ${article.region}",
                fontSize = 11.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary)
            Text(article.title, fontSize = (22 * textScale).sp, fontWeight = FontWeight.Bold)
            Text(
                formatDateFr(article.publishedMillis) +
                    if (article.publishedRaw.isNotBlank()) " • ${article.publishedRaw}" else "",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = .65f)
            )
            if (article.summary.isNotBlank()) {
                Text(article.summary, fontSize = (15 * textScale).sp, lineHeight = (22 * textScale).sp)
            } else {
                Text("Ce flux ne fournit pas de résumé. Ouvre la source pour lire l'article complet.",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = .7f))
            }
            if (article.link.startsWith("http")) {
                Button(onClick = { openLink(context, article.link) },
                    modifier = Modifier.fillMaxWidth()) {
                    Text("Ouvrir chez ${article.source.ifBlank { "la source" }}")
                }
                Text("LeafActu affiche le titre et le résumé du flux officiel ; l'article complet reste chez la source.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = .6f))
            }
            HorizontalDivider()
            Text("Ma note et mes étiquettes", fontWeight = FontWeight.Bold)
            OutlinedTextField(value = note, onValueChange = { note = it },
                modifier = Modifier.fillMaxWidth(), minLines = 2,
                label = { Text("Note personnelle") })
            OutlinedTextField(value = tagsText, onValueChange = { tagsText = it },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Étiquettes séparées par des virgules") })
            OutlinedButton(
                onClick = {
                    onSaveNote(note.trim(),
                        tagsText.split(",").map { it.trim() }.filter { it.isNotBlank() })
                },
                modifier = Modifier.fillMaxWidth()
            ) { Icon(Icons.Outlined.Check, null); Spacer(Modifier.width(6.dp)); Text("Enregistrer note et étiquettes") }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SettingsScreen(
    category: String, region: String, layout: String, calm: Boolean,
    dark: Boolean, textScale: Float,
    onCategory: (String) -> Unit, onRegion: (String) -> Unit,
    onLayout: (String) -> Unit, onCalm: (Boolean) -> Unit,
    onDark: (Boolean) -> Unit, onTextScale: (Float) -> Unit,
    onExport: () -> String, onImport: (String) -> String,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(onExport().toByteArray(Charsets.UTF_8))
                } ?: error("écriture impossible")
            }.isSuccess
            toast(context, if (ok) "Sauvegarde JSON exportée" else "Export impossible")
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            toast(context, if (raw == null) "Import impossible : fichier illisible" else onImport(raw))
        }
    }
    val crash = remember {
        runCatching { File(context.filesDir, "crash.txt").readText() }.getOrDefault("")
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) { Icon(Icons.Outlined.ArrowBack, "Retour") }
            Text("Réglages", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Affichage", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = layout == "cards", onClick = { onLayout("cards") },
                    label = { Text("Cartes avec image") })
                FilterChip(selected = layout == "list", onClick = { onLayout("list") },
                    label = { Text("Liste compacte") })
            }
            SettingSwitch("Mode calme (sans images)", calm, onCalm)
            SettingSwitch("Thème sombre", dark, onDark)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0.9f to "Petit texte", 1f to "Texte normal", 1.15f to "Grand texte")
                    .forEach { (scale, label) ->
                        FilterChip(selected = textScale == scale, onClick = { onTextScale(scale) },
                            label = { Text(label, fontSize = 12.sp) })
                    }
            }
            HorizontalDivider()
            Text("Filtres par défaut du Présent", fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Toutes", "Monde", "Politique", "Technologie", "Sciences", "Sport",
                    "Économie", "Environnement", "Culture", "Santé", "Bonnes nouvelles")
                    .forEach { c ->
                        FilterChip(selected = category == c, onClick = { onCategory(c) },
                            label = { Text(c, fontSize = 12.sp) })
                    }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Toutes", "France", "Alsace", "Europe", "Allemagne", "Amérique", "Asie", "Afrique", "Monde")
                    .forEach { r ->
                        FilterChip(selected = region == r, onClick = { onRegion(r) },
                            label = { Text(r, fontSize = 12.sp) })
                    }
            }
            HorizontalDivider()
            Text("Sauvegarde et transfert", fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary)
            Text("Exporte enregistrés, historique, sources et sujets suivis. L'import fusionne sans doublons et n'efface jamais rien. Cherche le fichier dans Téléchargements.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = .7f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { exportLauncher.launch("LeafActu_backup.json") },
                    modifier = Modifier.weight(1f)) { Text("Exporter JSON") }
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.weight(1f)) { Text("Importer JSON") }
            }
            HorizontalDivider()
            Text("À propos", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text("LeafActu 2.0.0 — lecteur RSS/Atom. Les articles viennent des flux officiels des sources ; Internet est requis pour actualiser, le cache et les enregistrés restent lisibles hors ligne. Aucun article complet n'est copié : la lecture complète se fait chez la source.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = .7f))
            if (crash.isNotBlank()) {
                Text("Journal de plantage", fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error)
                Text(crash.take(1200), fontSize = 11.sp)
                OutlinedButton(onClick = {
                    runCatching { File(context.filesDir, "crash.txt").delete() }
                    toast(context, "Journal effacé")
                }) { Text("Effacer le journal") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ArticleCard(
    article: Article, isSaved: Boolean, layout: String, calm: Boolean, textScale: Float,
    onOpen: () -> Unit, onToggleSave: () -> Unit
) {
    val context = LocalContext.current
    Card(
        Modifier.fillMaxWidth().clickable { onOpen() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column {
            if (layout == "cards" && !calm && !article.imageUrl.isNullOrBlank()) {
                RemoteImage(article.imageUrl, article.title,
                    Modifier.fillMaxWidth().heightIn(max = 220.dp))
            }
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = LeafCream.copy(alpha = .5f), shape = RoundedCornerShape(50)) {
                        Text(article.category, Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            color = LeafGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("${article.source} • ${article.region} • ${formatDateFr(article.publishedMillis)}",
                        fontSize = 11.sp, modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f))
                    IconButton(onClick = onToggleSave, modifier = Modifier.size(36.dp)) {
                        Icon(
                            if (isSaved) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                            if (isSaved) "Retirer des enregistrés" else "Enregistrer",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = { shareArticle(context, article) },
                        modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Outlined.Share, "Partager")
                    }
                }
                Text(article.title, fontSize = (16 * textScale).sp, fontWeight = FontWeight.Bold)
                if (article.summary.isNotBlank()) {
                    Text(article.summary.take(280), fontSize = (13 * textScale).sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .75f))
                }
                if (article.note.isNotBlank() || article.tags.isNotEmpty()) {
                    Text(
                        listOfNotNull(
                            article.note.takeIf { it.isNotBlank() }?.let { "📝 $it" },
                            article.tags.takeIf { it.isNotEmpty() }
                                ?.joinToString(" ") { "#$it" }
                        ).joinToString("  "),
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.primary
                    )
                }
                if (article.readAt > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Check, null, Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(4.dp))
                        Text("Lu ${formatDateFr(article.readAt)}", fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
                    }
                }
            }
        }
    }
}

private val imageCache = object : LinkedHashMap<String, Bitmap>(24, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?) = size > 24
}

@Composable
private fun RemoteImage(url: String, description: String, modifier: Modifier) {
    var bitmap by remember(url) { mutableStateOf<Bitmap?>(synchronized(imageCache) { imageCache[url] }) }
    LaunchedEffect(url) {
        if (bitmap == null) {
            bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8000; readTimeout = 8000
                        setRequestProperty("User-Agent", "LeafActu/2.0")
                    }
                    try {
                        if (connection.responseCode !in 200..299) null
                        else connection.inputStream.use { input ->
                            val bytes = input.readBytes()
                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                            var sample = 1
                            while (bounds.outWidth / (sample * 2) >= 900 ||
                                bounds.outHeight / (sample * 2) >= 900
                            ) sample *= 2
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
                                BitmapFactory.Options().apply { inSampleSize = sample })
                        }
                    } finally { connection.disconnect() }
                }.getOrNull()?.also { synchronized(imageCache) { imageCache[url] = it } }
            }
        }
    }
    val bmp = bitmap
    if (bmp != null) {
        // Image entière, jamais coupée.
        Image(bmp.asImageBitmap(), contentDescription = description,
            modifier = modifier, contentScale = ContentScale.Fit)
    }
}

private fun openLink(context: Context, link: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
    }.onFailure { toast(context, "Impossible d'ouvrir ce lien") }
}

private fun shareArticle(context: Context, article: Article) {
    val text = listOf(article.title, article.source, article.link)
        .filter { it.isNotBlank() }.joinToString("\n")
    runCatching {
        context.startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, article.title)
                putExtra(Intent.EXTRA_TEXT, text)
            }, "Partager l'article"
        ))
    }
}
