package com.day0.survival.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Un documento de la biblioteca. Si [url] está vacío, solo hay página oficial (se descarga a mano e importa). */
data class LibEntry(
    val id: String, val title: String, val cat: String, val org: String, val lang: String, val license: String,
    val mb: Int, val url: String, val page: String, val note: String, val custom: Boolean = false
)

data class LibDl(val id: String = "", val done: Long = 0, val total: Long = -1, val running: Boolean = false, val msg: String = "")

object LibraryCatalog {
    const val C_SURV = "Supervivencia"
    const val C_HEALTH = "Salud"
    const val C_HUM = "Ayuda humanitaria"
    const val C_TRADES = "Oficios y taller"
    const val C_ELEC = "Electricidad y mecánica"
    const val C_FARM = "Agricultura y alimentos"
    const val C_WATER = "Agua y saneamiento"
    const val C_NAV = "Orientación"
    const val C_SRC = "Más fuentes"
    const val C_MINE = "Mis documentos"
    val cats = listOf(C_SURV, C_HEALTH, C_HUM, C_TRADES, C_ELEC, C_FARM, C_WATER, C_NAV, C_SRC, C_MINE)

    private const val GOV = "Obra del gobierno de EE. UU. (dominio público)"
    private const val HESP = "Licencia abierta de Hesperian: copia sin fines de lucro y con crédito"
    private const val FAO = "FAO: libre uso y copia no comercial con cita de la fuente"
    private const val GOVINFO = "https://www.govinfo.gov/content/pkg/"

    private fun gi(id: String) = GOVINFO + id + "/pdf/" + id + ".pdf"

    val builtin = listOf(
        // ---------------- Supervivencia
        LibEntry("fm3_05_70", "FM 3-05.70 · Manual de supervivencia del Ejército (2002)", C_SURV, "US Army", "EN", GOV, 9,
            "https://biotech.law.lsu.edu/blaw/DOD/fm3-05-70.pdf", "", "El manual de supervivencia más completo: agua, fuego, refugio, alimentos, plantas, orientación, señales, primeros auxilios. Muy ilustrado."),
        LibEntry("fm21_76_1", "FM 21-76-1 · Supervivencia, evasión y recuperación (1999)", C_SURV, "US Army / Marines / Navy / USAF", "EN", GOV, 4,
            "https://irp.fas.org/doddir/army/fm21-76-1.pdf", "", "Guía de bolsillo: decisiones, señales, agua, comida, refugio."),
        LibEntry("usmc_survival", "MCRP 3-02F · Supervivencia (Marines)", C_SURV, "US Marine Corps", "EN", GOV, 12,
            "https://archive.org/download/MManuals/UsMarineCorps-Survival-Mcrp3-02f.pdf", "", "Versión de los Marines del manual FM 21-76."),
        // ---------------- Salud
        LibEntry("msf_gct", "Guía clínica y terapéutica (Médicos Sin Fronteras)", C_HEALTH, "MSF", "ES", "© MSF; acceso libre para uso sanitario (ver su web)", 0,
            "https://medicalguidelines.msf.org/sites/default/files/pdf/guideline-170-es.pdf", "https://medicalguidelines.msf.org/es",
            "Protocolos de diagnóstico y tratamiento de enfermedades comunes en entornos sin recursos (≈400 páginas). Para personal sanitario: es lo más cercano a un médico en papel."),
        LibEntry("msf_meds", "Medicamentos esenciales (MSF)", C_HEALTH, "MSF", "ES", "© MSF; acceso libre para uso sanitario", 0, "",
            "https://medicalguidelines.msf.org/es", "Fichas de medicamentos: dosis, contraindicaciones y precauciones. Descárgalo en la web y usa «Importar PDF»."),
        LibEntry("fm4_25_11", "FM 4-25.11 · Primeros auxilios (2002)", C_HEALTH, "US Army / Navy / USAF", "EN", GOV, 10,
            "https://irp.fas.org/doddir/milmed/first.pdf", "", "Primeros auxilios ilustrados paso a paso: hemorragias, fracturas, quemaduras, shock, vía aérea, férulas."),
        LibEntry("selfaid_buddyaid", "Autoayuda y ayuda al compañero (Army)", C_HEALTH, "US Army", "EN", GOV, 3,
            "https://archive.org/download/MManuals/SelfAidBuddyAidIs0877.pdf", "", "Cuidados inmediatos en el lugar del herido."),
        LibEntry("hesp_doctor", "Donde no hay doctor (David Werner)", C_HEALTH, "Hesperian", "ES", HESP, 0, "",
            "https://hesperian.org/home-espanol", "El manual de salud más usado del mundo para quien vive lejos de médicos. Descárgalo gratis en esa página y usa «Importar PDF». Muy ilustrado."),
        LibEntry("hesp_dentista", "Donde no hay dentista", C_HEALTH, "Hesperian", "ES", HESP, 0, "",
            "https://hesperian.org/home-espanol", "Cuidado de dientes y encías con pocos recursos."),
        LibEntry("hesp_mujeres", "Donde no hay doctor para mujeres", C_HEALTH, "Hesperian", "ES", HESP, 0, "",
            "https://hesperian.org/home-espanol", "Salud de la mujer, embarazo y parto, sin servicios cercanos."),
        // ---------------- Ayuda humanitaria
        LibEntry("sphere_2018", "Manual Esfera 2018 · Normas mínimas en emergencias", C_HUM, "Asociación Esfera", "ES", "© Asociación Esfera; acceso libre (ver su web)", 0,
            "https://spherestandards.org/wp-content/uploads/El-manual-Esfera-2018-ES.pdf", "https://spherestandards.org/es/manual-2018/",
            "Normas mínimas de agua, saneamiento, higiene, alimentación, refugio y salud en emergencias: cuánta agua, cuánto espacio, cuántas letrinas por persona."),
        LibEntry("sphere_amigable", "Manual Esfera Amigable (versión gráfica)", C_HUM, "Esfera / Save the Children", "ES", "Acceso libre (ver su web)", 0,
            "https://spherestandards.org/wp-content/uploads/5-Manual-Esfera-Amigable-2020.pdf", "", "Versión resumida e ilustrada del Manual Esfera, fácil de seguir."),
        // ---------------- Oficios y taller
        LibEntry("fm5_426", "FM 5-426 · Carpintería (1995)", C_TRADES, "US Army Engineers", "EN", GOV, 15,
            "https://archive.org/download/MManuals/UsArmyEngineerCarpentry1995.pdf", "", "Carpintería de obra: herramientas, estructuras, suelos, techos, encofrados, escaleras."),
        LibEntry("carp_ii", "Carpintería II (curso del Ejército)", C_TRADES, "US Army Engineer School", "EN", GOV, 8,
            "https://archive.org/download/MManuals/UsArmyEngineerCarpentryIi1995.pdf", "", "Suelos, escaleras, paredes y cubiertas."),
        LibEntry("carp_iii", "Carpintería III (curso del Ejército)", C_TRADES, "US Army Engineer School", "EN", GOV, 8,
            "https://archive.org/download/MManuals/UsArmyEngineerCarpentryIii1995.pdf", "", "Ebanistería y acabados."),
        LibEntry("tm5_226", "TM 5-226 · Carpintería (1943)", C_TRADES, "War Department", "EN", GOV, 0,
            gi("GOVPUB-W-03a728f32b526bcf223e31931ff1c3b2"), "", "Clásico de carpintería con muchos dibujos: herramientas, uniones, armazones."),
        LibEntry("plumbing", "Fontanería, tuberías y saneamiento (FM 3-34.471)", C_TRADES, "US Army / Marine Corps", "EN", GOV, 8,
            "https://www.marines.mil/portals/1/MCRP%203-17.7E%20z.pdf", "", "Redes de agua, desagües, calefacción y técnicas básicas de fontanería."),
        LibEntry("tm5_611", "TM 5-611 · Talleres: electricidad, mecánica, chapa, fontanería, madera", C_TRADES, "War Department", "EN", GOV, 0,
            gi("GOVPUB-W-69000ea7dd9bbffdfc18c0f1565234f5"), "", "Cómo montar y organizar un taller de mantenimiento con todos los oficios."),
        LibEntry("tm10_440", "TM 10-440 · El herrero y el soldador (1941)", C_TRADES, "War Department", "EN", GOV, 0,
            gi("GOVPUB-W-e51773b74947800cc98505c742d1bf92"), "", "Fragua, forja, temple, soldadura: hacer y reparar herramientas."),
        // ---------------- Electricidad y mecánica
        LibEntry("tm9_2852", "TM 9-2852 · Soldadura (teoría y práctica)", C_ELEC, "War Department", "EN", GOV, 0,
            "https://archive.org/download/TM9-2852/TM9-2852.pdf", "", "Soldadura oxiacetilénica y por arco, metales, técnicas y reparaciones."),
        LibEntry("tm1_406", "TM 1-406 · Fundamentos de electricidad y sistemas eléctricos", C_ELEC, "War Department", "EN", GOV, 0,
            gi("GOVPUB-W-03e76d080bf9be972e266b127608747c"), "", "Corriente, voltaje, baterías, cables, motores, instalaciones: electricidad básica ilustrada."),
        LibEntry("tm9_1825a", "TM 9-1825A · Equipo eléctrico (generadores, motores de arranque, baterías)", C_ELEC, "War Department", "EN", GOV, 0,
            "https://archive.org/download/TM9-1825A/TM9-1825A_text.pdf", "", "Reparación de dinamos, alternadores, arranques y reguladores."),
        LibEntry("tm10_510", "TM 10-510 · El vehículo a motor", C_ELEC, "War Department", "EN", GOV, 0,
            gi("GOVPUB-W-69512201742c054316cf76fea97f023f"), "", "Cómo funciona y se mantiene un motor y un vehículo: encendido, combustible, frenos, transmisión."),
        LibEntry("tm10_585", "TM 10-585 · Transmisiones automotrices", C_ELEC, "War Department", "EN", GOV, 0,
            gi("GOVPUB-W-6dfc6e0375832e323235f7e009fd2f76"), "", "Embrague, cajas de cambio, diferenciales: funcionamiento y averías."),
        LibEntry("tm9_2800", "TM 9-2800 · Vehículos militares (1943)", C_ELEC, "War Department", "EN", GOV, 0,
            "https://archive.org/download/TM9-2800/TM9-2800.pdf", "", "Catálogo de vehículos con datos y esquemas."),
        // ---------------- Agricultura y alimentos
        LibEntry("fao_huerta", "Una huerta para todos (FAO)", C_FARM, "FAO", "ES", FAO, 0,
            "https://coin.fao.org/coin-static/cms/media/1/12956304968670/cartilla_una_huerta_para_todos.pdf", "", "Manual de autoaprendizaje para producir hortalizas en familia: siembra, riego, abonos, plagas, calendario. Muy ilustrado."),
        LibEntry("fao_huerto_urbano", "Huerto familiar urbano (FAO)", C_FARM, "FAO", "ES", FAO, 0,
            "https://www.fao.org/3/a-as163s.pdf", "", "Cultivos que se dan bien en poco espacio, con días hasta cosecha."),
        LibEntry("fao_parcela", "Parcela integral agroecológica (FAO)", C_FARM, "FAO", "ES", FAO, 0,
            "https://www.fao.org/3/cc0390es/cc0390es.pdf", "", "Cómo diseñar una parcela diversa: rotación, asociación de cultivos y conservación del suelo."),
        LibEntry("fao_huerto_mesa", "Del huerto familiar a la mesa (FAO)", C_FARM, "FAO", "ES", FAO, 0,
            "https://www.fao.org/3/cc0742es/cc0742es.pdf", "", "Valor nutricional de lo que cultivas y recetas saludables."),
        LibEntry("usda_canning_intro", "USDA · Conservas caseras (introducción)", C_FARM, "USDA / NCHFP", "EN", GOV, 1,
            "https://nchfp.uga.edu/papers/guide/INTRO_HomeCanrev0715.pdf", "", "Introducción a la guía oficial de conservas. El resto de partes, en la página oficial."),
        LibEntry("usda_canning", "USDA · Guía completa de conservas (7 partes)", C_FARM, "USDA / NCHFP", "EN", GOV, 0, "",
            "https://nchfp.uga.edu/resources/category/usda-guide", "Conservas seguras: frutas, tomates, verduras, carnes, encurtidos, mermeladas. Descarga cada parte y usa «Importar PDF»."),
        // ---------------- Agua y saneamiento
        LibEntry("fm21_10", "FM 21-10 · Higiene y saneamiento de campaña (2000)", C_WATER, "US Army / Marine Corps", "EN", GOV, 0,
            "https://archive.org/download/MManuals/Fm21-10UsArmyFieldHygeineSanitation.pdf", "", "Agua potable, letrinas, residuos, plagas, higiene personal y prevención de enfermedades en campamentos."),
        // ---------------- Orientación
        LibEntry("fm3_25_26", "FM 3-25.26 · Lectura de mapas y navegación terrestre", C_NAV, "US Army", "EN", GOV, 0,
            "https://archive.org/download/MManuals/Fm3-25.26MapReadingAndLandNavigation.pdf", "", "Mapas, coordenadas, brújula, orientación sin instrumentos, rumbos y estimación de distancias."),
        LibEntry("fm21_26", "FM 21-26 · Lectura de mapas y navegación (1993)", C_NAV, "US Army", "EN", GOV, 0,
            "https://archive.org/download/MManuals/Fm21-26MapReadingAndLandNavigation1993.pdf", "", "Edición anterior, más corta."),
        // ---------------- Más fuentes
        LibEntry("src_mmanuals", "Colección de manuales militares (Archive.org)", C_SRC, "Archive.org", "EN", "Documentos de EE. UU. (mayoría dominio público)", 0, "",
            "https://archive.org/details/MManuals", "Cientos de manuales técnicos: mecánica, electricidad, soldadura, construcción, motores, radio, agricultura. Descarga el que necesites e impórtalo, o pega su enlace .pdf en «Añadir por URL»."),
        LibEntry("src_govinfo", "GovInfo · Manuales técnicos de la época de la Segunda Guerra Mundial", C_SRC, "US Government Publishing Office", "EN", GOV, 0, "",
            "https://www.govinfo.gov", "Busca «TM» + el oficio (masonry, plumbing, farming, cooking…). Copia el enlace del PDF y pégalo en «Añadir por URL»."),
        LibEntry("src_armypubs", "Army Publishing Directorate (publicaciones oficiales)", C_SRC, "US Army", "EN", GOV, 0, "",
            "https://armypubs.army.mil", "Fuente oficial de los manuales de campo actualizados."),
        LibEntry("src_fao", "FAO · Publicaciones en español", C_SRC, "FAO", "ES", FAO, 0, "",
            "https://www.fao.org/publications/es", "Agricultura, ganadería, pesca, apicultura, conservación de alimentos, bosques y agua. Muchas guías prácticas gratuitas."),
        LibEntry("src_hesperian", "Hesperian · Libros de salud comunitaria", C_SRC, "Hesperian", "ES", HESP, 0, "",
            "https://hesperian.org/home-espanol", "Salud, agua y saneamiento, discapacidad, primeros auxilios, salud de la mujer y de los niños.")
    )
}

class LibraryStore(context: Context) {
    private val ctx = context.applicationContext
    val dir = File(ctx.filesDir, "library").also { it.mkdirs() }
    private val customFile = File(dir, "custom.json")
    private val prefs = ctx.getSharedPreferences("library", Context.MODE_PRIVATE)
    val dl = MutableStateFlow(LibDl())
    val version = MutableStateFlow(0)

    fun file(id: String) = File(dir, "$id.pdf")
    fun has(id: String) = file(id).exists()
    fun sizeMb(id: String): Double = file(id).length() / 1_048_576.0
    fun lastPage(id: String) = prefs.getInt("page_$id", 0)
    fun saveLastPage(id: String, p: Int) { prefs.edit().putInt("page_$id", p).apply() }

    fun custom(): List<LibEntry> = try {
        if (!customFile.exists()) emptyList() else {
            val a = JSONArray(customFile.readText())
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                LibEntry(o.optString("id"), o.optString("title"), o.optString("cat", LibraryCatalog.C_MINE), o.optString("org", "Añadido por ti"),
                    o.optString("lang", "—"), o.optString("license", "Según el documento"), 0, o.optString("url"), "", o.optString("note"), true)
            }
        }
    } catch (_: Exception) { emptyList() }

    private fun saveCustom(list: List<LibEntry>) {
        val a = JSONArray()
        list.forEach { e -> a.put(JSONObject().put("id", e.id).put("title", e.title).put("cat", e.cat).put("org", e.org).put("lang", e.lang).put("license", e.license).put("url", e.url).put("note", e.note)) }
        customFile.writeText(a.toString())
    }

    fun all(): List<LibEntry> = LibraryCatalog.builtin + custom()

    private fun newId(title: String): String = "u_" + title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(30) + "_" + (System.currentTimeMillis() % 100000)

    fun addCustom(title: String, url: String): LibEntry {
        val e = LibEntry(newId(title), title, LibraryCatalog.C_MINE, "Añadido por ti", "—", "Según el documento", 0, url, "", "", true)
        saveCustom(custom() + e); version.value++
        return e
    }

    fun delete(e: LibEntry) {
        file(e.id).delete()
        if (e.custom) saveCustom(custom().filter { it.id != e.id })
        version.value++
    }

    private fun isPdf(f: File): Boolean = try { f.inputStream().use { val b = ByteArray(5); it.read(b); String(b, Charsets.ISO_8859_1).startsWith("%PDF") } } catch (_: Exception) { false }

    fun startDownload(scope: CoroutineScope, e: LibEntry) {
        if (dl.value.running || e.url.isBlank()) return
        dl.value = LibDl(e.id, 0, -1, true, "Conectando…")
        scope.launch(Dispatchers.IO) {
            val tmp = File(dir, e.id + ".part")
            try {
                Net.download(e.url, tmp) { d, t -> dl.value = LibDl(e.id, d, t, true, "") }
                if (!isPdf(tmp)) { tmp.delete(); error("El enlace no devolvió un PDF (puede haber cambiado)") }
                file(e.id).delete()
                if (!tmp.renameTo(file(e.id))) error("No se pudo guardar el archivo")
                dl.value = LibDl(e.id, 0, -1, false, "Descargado: ${e.title}")
            } catch (ex: Exception) {
                tmp.delete()
                dl.value = LibDl(e.id, 0, -1, false, "Error: ${ex.message}")
            }
            version.value++
        }
    }

    /** Copia un PDF elegido por el usuario y lo registra. */
    suspend fun importPdf(uri: Uri, forId: String? = null): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            var name = "documento"
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) { val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (i >= 0) name = c.getString(i) ?: name }
            }
            val id = forId ?: newId(name.removeSuffix(".pdf"))
            val tmp = File(dir, "$id.part")
            ctx.contentResolver.openInputStream(uri).use { i -> if (i == null) error("No se pudo abrir el archivo"); tmp.outputStream().use { o -> i.copyTo(o) } }
            if (!isPdf(tmp)) { tmp.delete(); error("El archivo no es un PDF") }
            file(id).delete(); tmp.renameTo(file(id))
            if (forId == null) {
                saveCustom(custom() + LibEntry(id, name.removeSuffix(".pdf"), LibraryCatalog.C_MINE, "Importado por ti", "—", "Según el documento", 0, "", "", "", true))
            }
            version.value++
            name
        }
    }
}
