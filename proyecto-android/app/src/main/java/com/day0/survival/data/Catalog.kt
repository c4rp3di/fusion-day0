package com.day0.survival.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.Reader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.ZipInputStream

// ============================================================ red
object Net {
    const val UA = "Day0/1.0 (Android; offline survival app)"

    fun get(url: String, timeout: Int = 15000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeout; c.readTimeout = timeout
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept", "application/json")
        val code = c.responseCode
        if (code !in 200..299) { c.disconnect(); error("HTTP $code") }
        val txt = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        c.disconnect()
        return txt
    }

    fun download(url: String, out: File, onProgress: (Long, Long) -> Unit = { _, _ -> }) {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20000; c.readTimeout = 30000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", UA)
        val code = c.responseCode
        if (code !in 200..299) { c.disconnect(); error("HTTP $code") }
        val total = c.contentLengthLong
        c.inputStream.use { i -> FileOutputStream(out).use { o ->
            val buf = ByteArray(1 shl 16); var done = 0L; var lastUi = 0L
            while (true) {
                val n = i.read(buf); if (n < 0) break
                o.write(buf, 0, n); done += n
                val now = System.currentTimeMillis()
                if (now - lastUi > 500) { lastUi = now; onProgress(done, total) }
            }
        } }
        c.disconnect()
    }
}

// ============================================================ ficha
data class SpeciesCard(
    val sci: String,
    val group: String,
    val commonEs: String = "",
    val commonEn: String = "",
    val family: String = "",
    val summary: String = "",
    val sections: List<Pair<String, String>> = emptyList(),
    val lang: String = "",
    val wikiUrl: String = "",
    val thumbUrl: String = "",
    val imageFile: String = "",
    val full: Boolean = false,
    val fetchedAt: Long = 0L,
    val source: String = "Wikipedia (CC BY-SA)",
    val custom: Boolean = false
) {
    fun displayName(): String = if (commonEs.isNotBlank()) commonEs.replaceFirstChar { it.uppercase() } else sci

    fun toJson(): JSONObject = JSONObject().apply {
        put("sci", sci); put("group", group); put("commonEs", commonEs); put("commonEn", commonEn); put("family", family)
        put("summary", summary); put("lang", lang); put("wikiUrl", wikiUrl); put("thumbUrl", thumbUrl); put("imageFile", imageFile)
        put("full", full); put("fetchedAt", fetchedAt); put("source", source); put("custom", custom)
        put("sections", JSONArray().also { a -> sections.forEach { (h, t) -> a.put(JSONObject().put("h", h).put("t", t)) } })
    }

    companion object {
        fun fromJson(o: JSONObject): SpeciesCard {
            val secs = ArrayList<Pair<String, String>>()
            o.optJSONArray("sections")?.let { a -> for (i in 0 until a.length()) { val s = a.getJSONObject(i); secs.add(Pair(s.optString("h"), s.optString("t"))) } }
            return SpeciesCard(
                o.optString("sci"), o.optString("group"), o.optString("commonEs"), o.optString("commonEn"), o.optString("family"),
                o.optString("summary"), secs, o.optString("lang"), o.optString("wikiUrl"), o.optString("thumbUrl"), o.optString("imageFile"),
                o.optBoolean("full"), o.optLong("fetchedAt"), o.optString("source", "Wikipedia (CC BY-SA)"), o.optBoolean("custom")
            )
        }
    }
}

data class CatalogRow(val sci: String, val group: String, val common: String, val family: String, val hasText: Boolean)

class CatalogStore(context: Context) {
    val dir = File(context.filesDir, "catalog").also { it.mkdirs() }
    val imgDir = File(dir, "img").also { it.mkdirs() }
    private val indexFile = File(dir, "index.tsv")
    private var idx: HashMap<String, CatalogRow>? = null

    fun slug(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(80)
    private fun fileOf(sci: String) = File(dir, "sp_" + slug(sci) + ".json")

    fun get(sci: String): SpeciesCard? = try {
        val f = fileOf(sci)
        if (f.exists()) SpeciesCard.fromJson(JSONObject(f.readText())) else null
    } catch (_: Exception) { null }

    @Synchronized
    private fun index(): HashMap<String, CatalogRow> {
        idx?.let { return it }
        val m = HashMap<String, CatalogRow>()
        try {
            if (indexFile.exists()) indexFile.forEachLine { l ->
                val p = l.split('\t')
                if (p.size >= 5) m[slug(p[0])] = CatalogRow(p[0], p[1], p[2], p[3], p[4] == "1")
            }
        } catch (_: Exception) { }
        idx = m
        return m
    }

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')

    @Synchronized
    fun put(c: SpeciesCard) {
        fileOf(c.sci).writeText(c.toJson().toString())
        val row = CatalogRow(c.sci, c.group, c.commonEs, c.family, c.summary.isNotBlank())
        index()[slug(c.sci)] = row
        try { indexFile.appendText(listOf(clean(row.sci), clean(row.group), clean(row.common), clean(row.family), if (row.hasText) "1" else "0").joinToString("\t") + "\n") } catch (_: Exception) { }
    }

    fun rows(): List<CatalogRow> = index().values.toList()
    fun count(group: String) = index().values.count { it.group == group }
    fun has(sci: String) = fileOf(sci).exists()

    fun search(q: String, group: String): List<CatalogRow> {
        val n = Kb.fold(q.trim())
        return index().values.filter { (group == "Todos" || it.group == group) && (n.isEmpty() || Kb.fold(it.sci).contains(n) || Kb.fold(it.common).contains(n)) }
            .sortedWith(compareByDescending<CatalogRow> { it.hasText }.thenBy { it.sci })
    }

    fun clear(group: String) {
        index().values.filter { it.group == group }.forEach { fileOf(it.sci).delete() }
        val keep = index().values.filter { it.group != group }
        idx = HashMap(keep.associateBy { slug(it.sci) })
        indexFile.writeText(keep.joinToString("") { listOf(clean(it.sci), clean(it.group), clean(it.common), clean(it.family), if (it.hasText) "1" else "0").joinToString("\t") + "\n" })
    }
}

// ============================================================ Wikipedia
data class WikiPage(val title: String, val extract: String, val thumb: String, val url: String, val lang: String)

object Wiki {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun isDisambig(t: String): Boolean {
        val l = t.lowercase().take(300)
        return l.contains("puede referirse a") || l.contains("may refer to") || l.contains("pueden referirse") || t.isBlank()
    }

    private fun parse(json: String, lang: String): Pair<Map<String, WikiPage>, Pair<Map<String, String>, Map<String, String>>> {
        val q = JSONObject(json).optJSONObject("query") ?: return Pair(emptyMap(), Pair(emptyMap(), emptyMap()))
        val byTitle = HashMap<String, WikiPage>()
        q.optJSONObject("pages")?.let { pages ->
            for (k in pages.keys()) {
                val p = pages.getJSONObject(k)
                if (p.has("missing")) continue
                val ex = p.optString("extract")
                if (isDisambig(ex)) continue
                val t = p.optString("title")
                byTitle[t] = WikiPage(t, ex, p.optJSONObject("thumbnail")?.optString("source") ?: "", p.optString("fullurl"), lang)
            }
        }
        fun map(a: JSONArray?): Map<String, String> {
            val m = HashMap<String, String>()
            if (a != null) for (i in 0 until a.length()) { val o = a.getJSONObject(i); m[o.optString("from")] = o.optString("to") }
            return m
        }
        return Pair(byTitle, Pair(map(q.optJSONArray("normalized")), map(q.optJSONArray("redirects"))))
    }

    /** Hasta 20 títulos de una vez: solo introducción. Devuelve original → página (solo los encontrados). */
    fun introBatch(lang: String, titles: List<String>): Map<String, WikiPage> {
        val url = "https://$lang.wikipedia.org/w/api.php?action=query&format=json&redirects=1&prop=extracts%7Cpageimages%7Cinfo" +
            "&exintro=1&explaintext=1&exlimit=max&piprop=thumbnail&pithumbsize=500&pilimit=max&inprop=url&titles=" + enc(titles.joinToString("|"))
        val (pages, maps) = parse(Net.get(url), lang)
        val out = HashMap<String, WikiPage>()
        for (t in titles) {
            var cur = t
            cur = maps.first[cur] ?: cur
            cur = maps.second[cur] ?: cur
            cur = maps.first[cur] ?: cur
            pages[cur]?.let { out[t] = it }
        }
        return out
    }

    /** Artículo completo de una página. */
    fun full(lang: String, title: String): WikiPage? {
        val url = "https://$lang.wikipedia.org/w/api.php?action=query&format=json&redirects=1&prop=extracts%7Cpageimages%7Cinfo" +
            "&explaintext=1&exsectionformat=wiki&piprop=thumbnail&pithumbsize=600&inprop=url&titles=" + enc(title)
        return parse(Net.get(url, 25000), lang).first.values.firstOrNull()
    }

    private val wanted = Regex("(?i)(uso|aplicaci|gastronom|culinar|cocin|medicin|propiedad|toxic|veneno|peligro|cultivo|cuidado|descripci|distribuci|h[aá]bitat|ecolog|usage|uses|toxicity|description|distribution|habitat|cultivation|medicinal|culinary|ecology|edible|comestible|alimenta|folklore|etnobot)")

    /** Separa introducción y secciones útiles de un texto con encabezados "== X ==". */
    fun sections(extract: String): Pair<String, List<Pair<String, String>>> {
        val re = Regex("(?m)^=+\\s*(.+?)\\s*=+\\s*$")
        val ms = re.findAll(extract).toList()
        val intro = (if (ms.isEmpty()) extract else extract.substring(0, ms[0].range.first)).trim()
        val out = ArrayList<Pair<String, String>>()
        for (i in ms.indices) {
            val h = ms[i].groupValues[1]
            val end = if (i + 1 < ms.size) ms[i + 1].range.first else extract.length
            val body = extract.substring(ms[i].range.last + 1, end).trim()
            if (body.length > 40 && wanted.containsMatchIn(h)) out.add(Pair(h, body.take(1800)))
            if (out.size >= 8) break
        }
        return Pair(intro.take(2500), out)
    }

    fun commonFromIntro(intro: String, sci: String): String {
        val first = intro.lineSequence().firstOrNull()?.trim() ?: return ""
        val i = first.indexOf(" (")
        if (i < 3 || i > 55) return ""
        var head = first.substring(0, i).trim()
        for (a in listOf("El ", "La ", "Los ", "Las ", "Un ", "Una ", "The ", "An ", "A ")) if (head.startsWith(a)) { head = head.removePrefix(a); break }
        head = head.trim()
        if (head.equals(sci, true) || head.lowercase().startsWith(sci.lowercase().substringBefore(' ')) || head.any { it.isDigit() }) return ""
        return head
    }
}

// ============================================================ GBIF
object Gbif {
    /** (familia, nombre común en español, nombre común en inglés) */
    fun names(sci: String): Triple<String, String, String> {
        val m = JSONObject(Net.get("https://api.gbif.org/v1/species/match?name=" + URLEncoder.encode(sci, "UTF-8")))
        val key = m.optLong("usageKey", 0L)
        val family = m.optString("family")
        if (key == 0L) return Triple(family, "", "")
        val arr = JSONObject(Net.get("https://api.gbif.org/v1/species/$key/vernacularNames?limit=200")).optJSONArray("results") ?: JSONArray()
        var es = ""; var en = ""
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val n = o.optString("vernacularName"); val l = o.optString("language")
            if (es.isEmpty() && l == "spa" && n.isNotBlank()) es = n
            if (en.isEmpty() && l == "eng" && n.isNotBlank()) en = n
            if (es.isNotEmpty() && en.isNotEmpty()) break
        }
        return Triple(family, es, en)
    }
}

// ============================================================ constructor de catálogos
data class BuildState(val running: Boolean = false, val group: String = "", val done: Int = 0, val total: Int = 0, val msg: String = "")

class CatalogBuilder(private val store: CatalogStore, private val scope: CoroutineScope) {
    val state = MutableStateFlow(BuildState())
    private var job: Job? = null

    fun start(group: String, names: List<String>) {
        if (state.value.running) return
        val todo = names.map { it.trim() }.filter { it.length > 3 && !it.equals("background", true) && !store.has(it) }.distinct()
        if (todo.isEmpty()) { state.value = BuildState(false, group, 0, 0, "Todo el catálogo de $group ya está descargado."); return }
        state.value = BuildState(true, group, 0, todo.size, "Empezando…")
        job = scope.launch(Dispatchers.IO) {
            var done = 0
            try {
                for (batch in todo.chunked(20)) {
                    if (!isActive) break
                    val es = try { Wiki.introBatch("es", batch) } catch (_: Exception) { null }
                    if (es == null) { state.value = BuildState(false, group, done, todo.size, "Sin conexión o Wikipedia no responde. Pulsa de nuevo para reanudar."); return@launch }
                    val missing = batch.filter { it !in es }
                    val en = if (missing.isEmpty()) emptyMap() else try { Wiki.introBatch("en", missing) } catch (_: Exception) { emptyMap() }
                    for (n in batch) {
                        val pg = es[n] ?: en[n]
                        val intro = pg?.extract?.trim() ?: ""
                        store.put(SpeciesCard(
                            sci = n, group = group, commonEs = if (pg?.lang == "es") Wiki.commonFromIntro(intro, n) else "",
                            commonEn = if (pg?.lang == "en") Wiki.commonFromIntro(intro, n) else "",
                            summary = intro.take(2500), lang = pg?.lang ?: "", wikiUrl = pg?.url ?: "", thumbUrl = pg?.thumb ?: "",
                            fetchedAt = System.currentTimeMillis()
                        ))
                        done++
                    }
                    state.value = BuildState(true, group, done, todo.size, "Descargando fichas…")
                    delay(300)
                }
                state.value = BuildState(false, group, done, todo.size, "Catálogo listo: $done fichas. Abre una ficha para completar su texto y foto.")
            } catch (e: Exception) {
                state.value = BuildState(false, group, done, todo.size, "Error: ${e.message}. Pulsa de nuevo para reanudar.")
            }
        }
    }

    fun cancel() { job?.cancel(); state.value = state.value.copy(running = false, msg = "Pausado: pulsa descargar para reanudar.") }

    /** Completa una ficha con el artículo entero, nombres comunes y foto. Necesita red. */
    suspend fun enrich(card: SpeciesCard): SpeciesCard = withContext(Dispatchers.IO) {
        var c = card
        try {
            var pg = Wiki.full("es", c.sci)
            if (pg == null) pg = Wiki.full("en", c.sci)
            if (pg != null) {
                val (intro, secs) = Wiki.sections(pg.extract)
                c = c.copy(
                    summary = if (intro.isNotBlank()) intro else c.summary, sections = secs, lang = pg.lang, wikiUrl = pg.url.ifBlank { c.wikiUrl },
                    thumbUrl = pg.thumb.ifBlank { c.thumbUrl },
                    commonEs = if (c.commonEs.isBlank() && pg.lang == "es") Wiki.commonFromIntro(intro, c.sci) else c.commonEs
                )
            }
        } catch (_: Exception) { }
        try {
            val (fam, es, en) = Gbif.names(c.sci)
            c = c.copy(family = fam.ifBlank { c.family }, commonEs = if (es.isNotBlank()) es else c.commonEs, commonEn = if (en.isNotBlank()) en else c.commonEn)
        } catch (_: Exception) { }
        if (c.thumbUrl.isNotBlank() && (c.imageFile.isBlank() || !File(c.imageFile).exists())) {
            try {
                val f = File(store.imgDir, store.slug(c.sci) + ".jpg")
                Net.download(c.thumbUrl, f)
                c = c.copy(imageFile = f.absolutePath)
            } catch (_: Exception) { }
        }
        c = c.copy(full = true, fetchedAt = System.currentTimeMillis())
        store.put(c)
        c
    }
}

// ============================================================ Duke (CC0)
object Csv {
    /** Analiza un CSV de forma incremental. onRow devuelve false para parar. */
    fun parse(r: Reader, onRow: (List<String>) -> Boolean) {
        val row = ArrayList<String>(); val sb = StringBuilder()
        var inQ = false; var delim = ','
        var first = true
        val buf = CharArray(8192)
        var pendingQuote = false
        fun endField() { row.add(sb.toString()); sb.setLength(0) }
        fun endRow(): Boolean { endField(); val ok = onRow(ArrayList(row)); row.clear(); return ok }
        while (true) {
            val n = r.read(buf); if (n < 0) break
            for (k in 0 until n) {
                val ch = buf[k]
                if (first && (ch == '\n')) { delim = if (sb.count { it == '\t' } > sb.count { it == ',' }) '\t' else ','; }
                if (inQ) {
                    if (pendingQuote) {
                        pendingQuote = false
                        if (ch == '"') { sb.append('"'); continue } else inQ = false
                    } else if (ch == '"') { pendingQuote = true; continue } else { sb.append(ch); continue }
                }
                when {
                    ch == '"' && sb.isEmpty() -> inQ = true
                    ch == delim -> endField()
                    ch == '\n' -> { first = false; if (!endRow()) return }
                    ch == '\r' -> {}
                    else -> sb.append(ch)
                }
            }
        }
        if (sb.isNotEmpty() || row.isNotEmpty()) endRow()
    }
}

class DukeStore(context: Context, private val store: CatalogStore) {
    private val file = File(store.dir, "duke_uses.tsv")
    private var map: HashMap<String, List<String>>? = null
    val available: Boolean get() = file.exists()
    val progress = MutableStateFlow("")
    val running = MutableStateFlow(false)
    private val cache = context.cacheDir

    private fun load(): HashMap<String, List<String>> {
        map?.let { return it }
        val m = HashMap<String, List<String>>()
        try { if (file.exists()) file.forEachLine { l ->
            val p = l.split('\t'); if (p.size == 2) m[p[0]] = p[1].split("§").filter { it.isNotBlank() }
        } } catch (_: Exception) { }
        map = m
        return m
    }

    fun uses(sci: String): List<String> {
        val m = load()
        val k = sci.lowercase().trim()
        return m[k] ?: m[k.split(' ').take(2).joinToString(" ")] ?: emptyList()
    }

    suspend fun import(scope: CoroutineScope) {
        if (running.value) return
        running.value = true
        withContext(Dispatchers.IO) {
            try {
                progress.value = "Descargando base Duke (dominio público)…"
                val zip = File(cache, "duke.zip")
                Net.download("https://ndownloader.figshare.com/files/43363335", zip) { d, t -> progress.value = "Descargando Duke… ${d / 1_048_576} MB" + if (t > 0) " de ${t / 1_048_576}" else "" }
                progress.value = "Analizando tablas…"
                val tax = HashMap<String, String>()                       // id -> nombre científico
                val uses = HashMap<String, LinkedHashSet<String>>()       // id -> usos
                val report = StringBuilder()
                ZipInputStream(FileInputStream(zip)).use { zis ->
                    while (true) {
                        val e = zis.nextEntry ?: break
                        val name = e.name.substringAfterLast('/')
                        if (e.isDirectory || !name.lowercase().endsWith(".csv")) continue
                        val rd = InputStreamReader(zis, Charsets.UTF_8)
                        var header: List<String>? = null
                        var idCol = -1; var taxCols = listOf<Int>(); var useCols = listOf<Int>()
                        var kind = ""
                        val up = name.uppercase()
                        Csv.parse(rd) { row ->
                            if (header == null) {
                                val h = row.map { it.trim().trim('"').uppercase() }
                                header = h
                                report.append(name).append(": ").append(h.take(14).joinToString(",")).append("\n")
                                idCol = h.indexOfFirst { it == "FNFNUM" }.let { if (it >= 0) it else h.indexOfFirst { c -> c.endsWith("NUM") || c == "ID" } }
                                val tIdx = h.indexOfFirst { it == "TAXON" || it == "SPECIES_NAME" || it == "SCIENTIFIC_NAME" || it == "LATIN" }
                                val gIdx = h.indexOf("GENUS"); val sIdx = h.indexOf("SPECIES")
                                if (idCol >= 0 && (tIdx >= 0 || (gIdx >= 0 && sIdx >= 0)) && !up.contains("ETHNO")) {
                                    kind = "tax"; taxCols = if (tIdx >= 0) listOf(tIdx) else listOf(gIdx, sIdx)
                                } else if (idCol >= 0 && up.contains("ETHNO")) {
                                    kind = "use"
                                    val bad = Regex("REF|CITATION|AUTHOR|DATE|PAGE|NUM|^ID|MEMO|COMMENT")
                                    useCols = h.indices.filter { it != idCol && !bad.containsMatchIn(h[it]) }
                                }
                                kind != ""
                            } else {
                                if (idCol in row.indices) {
                                    val id = row[idCol].trim()
                                    if (kind == "tax" && id.isNotEmpty()) {
                                        val n = taxCols.joinToString(" ") { c -> row.getOrElse(c) { "" }.trim() }.trim()
                                        if (n.contains(' ')) tax[id] = n.lowercase().split(' ').take(2).joinToString(" ")
                                    } else if (kind == "use" && id.isNotEmpty()) {
                                        val s = useCols.map { c -> row.getOrElse(c) { "" }.trim() }.filter { it.isNotEmpty() && !it.all { ch -> ch.isDigit() } }
                                            .joinToString(" · ").take(160)
                                        if (s.length > 2) {
                                            val set = uses.getOrPut(id) { LinkedHashSet() }
                                            if (set.size < 30) set.add(s)
                                        }
                                    }
                                }
                                true
                            }
                        }
                    }
                }
                zip.delete()
                if (tax.isEmpty() || uses.isEmpty()) {
                    progress.value = "No reconozco el formato de las tablas de Duke (taxonomía=${tax.size}, usos=${uses.size}). Columnas detectadas:\n" + report.toString().take(1500)
                } else {
                    val out = StringBuilder(); var n = 0
                    for ((id, u) in uses) {
                        val sci = tax[id] ?: continue
                        out.append(sci).append('\t').append(u.joinToString("§").replace('\t', ' ').replace('\n', ' ')).append('\n'); n++
                    }
                    file.writeText(out.toString())
                    map = null
                    progress.value = "Duke importado: usos de $n plantas."
                }
            } catch (e: Exception) {
                progress.value = "Error con Duke: ${e.message}"
            }
            Unit
        }
        running.value = false
    }
}
