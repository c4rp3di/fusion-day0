package com.day0.survival.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class HfRepo(val id: String, val downloads: Long, val likes: Int)
data class HfFile(val name: String, val size: Long)

/** Modelo del catálogo integrado (repos públicos de Hugging Face; los tamaños son aproximados). */
data class CatalogModel(
    val label: String, val repo: String, val file: String, val approxMb: Int, val note: String, val needsToken: Boolean = false
)

object Hf {
    val catalog = listOf(
        CatalogModel("Salamandra 2B Instruct (BSC, ibérico/español)", "BSC-LT/salamandra-2b-instruct-gguf", "", 1700, "Multilingüe europeo (castellano, catalán, gallego, euskera). Elige la cuantización Q4_K_M."),
        CatalogModel("Qwen2.5 0.5B Instruct (muy rápido)", "Qwen/Qwen2.5-0.5B-Instruct-GGUF", "qwen2.5-0.5b-instruct-q4_k_m.gguf", 400, "Mínimo consumo; respuestas simples."),
        CatalogModel("Qwen2.5 1.5B Instruct (equilibrado)", "Qwen/Qwen2.5-1.5B-Instruct-GGUF", "qwen2.5-1.5b-instruct-q4_k_m.gguf", 1100, "Buen equilibrio calidad/batería."),
        CatalogModel("Qwen2.5 3B Instruct (recomendado)", "Qwen/Qwen2.5-3B-Instruct-GGUF", "qwen2.5-3b-instruct-q4_k_m.gguf", 2100, "Mejor razonamiento; usa más batería y RAM."),
        CatalogModel("Llama 3.2 1B Instruct", "bartowski/Llama-3.2-1B-Instruct-GGUF", "Llama-3.2-1B-Instruct-Q4_K_M.gguf", 800, "Pequeño y multilingüe."),
        CatalogModel("Llama 3.2 3B Instruct", "bartowski/Llama-3.2-3B-Instruct-GGUF", "Llama-3.2-3B-Instruct-Q4_K_M.gguf", 2000, "Muy buen modelo de 3B."),
        CatalogModel("Gemma 3 1B Instruct", "unsloth/gemma-3-1b-it-GGUF", "gemma-3-1b-it-Q4_K_M.gguf", 800, "Compacto de Google."),
        CatalogModel("Phi-3.5 mini Instruct", "bartowski/Phi-3.5-mini-instruct-GGUF", "Phi-3.5-mini-instruct-Q4_K_M.gguf", 2400, "Fuerte en razonamiento; más pesado.")
    )

    fun resolveUrl(repo: String, file: String) = "https://huggingface.co/$repo/resolve/main/$file"

    private fun isHf(url: URL) = url.host == "huggingface.co" || url.host.endsWith(".huggingface.co")

    /** GET con redirecciones manuales: el token solo se envía a huggingface.co, nunca al CDN firmado. */
    private fun get(urlStr: String, token: String): String {
        var url = URL(urlStr)
        repeat(5) {
            val c = url.openConnection() as HttpURLConnection
            c.connectTimeout = 12_000; c.readTimeout = 20_000
            c.instanceFollowRedirects = false
            if (token.isNotBlank() && isHf(url)) c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("User-Agent", "Day0/1.0")
            val code = c.responseCode
            if (code in 300..399) {
                val loc = c.getHeaderField("Location") ?: error("Redirección sin destino")
                url = URL(url, loc); c.disconnect(); return@repeat
            }
            if (code == 401 || code == 403) { c.disconnect(); error("Acceso denegado (HTTP $code): este modelo requiere token y aceptar su licencia en huggingface.co") }
            if (code !in 200..299) { c.disconnect(); error("HTTP $code") }
            val txt = c.inputStream.bufferedReader().use { it.readText() }
            c.disconnect()
            return txt
        }
        error("Demasiadas redirecciones")
    }

    suspend fun search(query: String, onlyGguf: Boolean, token: String): Result<List<HfRepo>> = withContext(Dispatchers.IO) {
        runCatching {
            val q = URLEncoder.encode(query.trim(), "UTF-8")
            val u = "https://huggingface.co/api/models?search=$q" + (if (onlyGguf) "&filter=gguf" else "") +
                "&sort=downloads&direction=-1&limit=20"
            val arr = JSONArray(get(u, token))
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                HfRepo(o.optString("id", o.optString("modelId")), o.optLong("downloads"), o.optInt("likes"))
            }
        }
    }

    suspend fun files(repo: String, token: String): Result<List<HfFile>> = withContext(Dispatchers.IO) {
        runCatching {
            val o = JSONObject(get("https://huggingface.co/api/models/${repo.trim()}?blobs=true", token))
            val sib = o.optJSONArray("siblings") ?: JSONArray()
            (0 until sib.length()).map { sib.getJSONObject(it) }
                .map { HfFile(it.optString("rfilename"), it.optLong("size", -1L)) }
                .filter { f ->
                    val n = f.name.lowercase()
                    n.endsWith(".gguf") || n.endsWith(".task") || n.endsWith(".tflite") ||
                        ((n.endsWith(".txt") || n.endsWith(".csv")) && !n.contains("readme") && !n.contains("license") && f.size in 0..2_000_000L)
                }
                .sortedBy { it.size }
        }
    }
}
