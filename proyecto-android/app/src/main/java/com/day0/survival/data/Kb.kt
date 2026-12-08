package com.day0.survival.data

import android.content.Context
import java.text.Normalizer
import kotlin.math.ln

data class KbSection(val heading: String, val lines: List<String>) {
    val text: String get() = lines.joinToString("\n")
}

data class KbDoc(
    val id: String,
    val title: String,
    val category: String,
    val tags: List<String>,
    val urgent: Boolean,
    val sections: List<KbSection>
) {
    val body: String get() = sections.joinToString("\n\n") { (if (it.heading.isNotBlank()) it.heading + "\n" else "") + it.text }

    /** Pasos numerados "1. xxx" de todo el documento (para el modo guiado por voz). */
    val steps: List<String>
        get() = sections.flatMap { s -> s.lines.filter { Regex("^\\d+[.)]\\s+.*").matches(it) } }
            .map { it.replace(Regex("^\\d+[.)]\\s+"), "") }
}

data class KbHit(val doc: KbDoc, val score: Double, val passage: String)

object Kb {
    @Volatile var docs: List<KbDoc> = emptyList()
        private set
    private var idf = HashMap<String, Double>()
    private var tf = ArrayList<HashMap<String, Double>>()
    private var lens = ArrayList<Double>()
    private var avgLen = 1.0

    val loaded: Boolean get() = docs.isNotEmpty()
    val categories: List<String> get() = docs.map { it.category }.distinct().sorted()

    fun load(context: Context) {
        if (loaded) return
        val list = ArrayList<KbDoc>()
        try {
            val names = context.assets.list("guias") ?: emptyArray()
            for (n in names.sorted()) {
                if (!n.endsWith(".txt")) continue
                val txt = context.assets.open("guias/$n").bufferedReader(Charsets.UTF_8).use { it.readText() }
                parse(n.removeSuffix(".txt"), txt)?.let { list.add(it) }
            }
        } catch (_: Exception) { }
        docs = list
        buildIndex()
    }

    fun parse(id: String, text: String): KbDoc? {
        val lines = text.replace("\r", "").split("\n")
        var title = ""
        var cat = "General"
        var tags: List<String> = emptyList()
        var urgent = false
        val sections = ArrayList<KbSection>()
        var curHead = ""
        var cur = ArrayList<String>()
        fun flush() {
            if (cur.any { it.isNotBlank() } || curHead.isNotBlank()) sections.add(KbSection(curHead, cur.toList()))
            cur = ArrayList()
        }
        for (raw in lines) {
            val l = raw.trimEnd()
            when {
                l.startsWith("# ") && title.isEmpty() -> title = l.substring(2).trim()
                l.startsWith("@cat:") -> cat = l.substring(5).trim()
                l.startsWith("@tags:") -> tags = l.substring(6).split(",").map { it.trim() }.filter { it.isNotEmpty() }
                l.startsWith("@urgent:") -> urgent = l.substring(8).trim() == "true"
                l.startsWith("## ") -> { flush(); curHead = l.substring(3).trim() }
                else -> if (l.isNotBlank() || cur.isNotEmpty()) cur.add(l)
            }
        }
        flush()
        if (title.isEmpty()) return null
        return KbDoc(id, title, cat, tags, urgent, sections)
    }

    private val stop = setOf(
        "de", "la", "el", "en", "y", "a", "los", "las", "un", "una", "que", "por", "con", "para", "se", "del",
        "al", "lo", "es", "su", "como", "mas", "o", "pero", "si", "me", "mi", "te", "tu", "le", "no", "ya",
        "hay", "esta", "este", "esto", "muy", "sin", "sobre", "entre", "cuando", "donde", "qué", "cómo", "cual"
    )

    fun fold(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    fun tokens(s: String): List<String> =
        fold(s).split(Regex("[^a-z0-9]+")).filter { it.length > 1 && it !in stop }.map { stem(it) }

    private fun stem(w: String): String = when {
        w.length > 5 && w.endsWith("es") -> w.dropLast(2)
        w.length > 4 && w.endsWith("s") -> w.dropLast(1)
        else -> w
    }

    private fun buildIndex() {
        tf = ArrayList(); lens = ArrayList()
        val df = HashMap<String, Int>()
        for (d in docs) {
            val m = HashMap<String, Double>()
            fun add(text: String, w: Double) { tokens(text).forEach { m[it] = (m[it] ?: 0.0) + w } }
            add(d.title, 4.0); add(d.tags.joinToString(" "), 3.0); add(d.category, 1.0); add(d.body, 1.0)
            tf.add(m)
            lens.add(m.values.sum())
            m.keys.forEach { df[it] = (df[it] ?: 0) + 1 }
        }
        avgLen = if (lens.isEmpty()) 1.0 else lens.average()
        val n = docs.size.toDouble()
        idf = HashMap()
        df.forEach { (t, c) -> idf[t] = ln(1 + (n - c + 0.5) / (c + 0.5)) }
    }

    fun search(query: String, k: Int = 8): List<KbHit> {
        val q = tokens(query)
        if (q.isEmpty() || docs.isEmpty()) return emptyList()
        val k1 = 1.4; val b = 0.75
        val out = ArrayList<KbHit>()
        for (i in docs.indices) {
            var score = 0.0
            val m = tf[i]
            for (t in q) {
                val f = m[t] ?: continue
                val w = idf[t] ?: 0.0
                score += w * (f * (k1 + 1)) / (f + k1 * (1 - b + b * lens[i] / avgLen))
            }
            if (score > 0) out.add(KbHit(docs[i], score, bestPassage(docs[i], q)))
        }
        return out.sortedByDescending { it.score }.take(k)
    }

    private fun bestPassage(d: KbDoc, q: List<String>): String {
        var best = d.sections.firstOrNull()
        var bestScore = -1
        val qs = q.toSet()
        for (s in d.sections) {
            val sc = tokens(s.heading + " " + s.text).count { it in qs }
            if (sc > bestScore) { bestScore = sc; best = s }
        }
        val s = best ?: return ""
        return (if (s.heading.isNotBlank()) s.heading + ": " else "") + s.text.trim()
    }

    fun byId(id: String): KbDoc? = docs.firstOrNull { it.id == id }
    fun byCategory(c: String): List<KbDoc> = docs.filter { it.category == c }
}
