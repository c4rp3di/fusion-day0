package com.day0.survival.data

data class Hazard(val text: String, val guides: List<String>)

/** Avisos de peligro por género o especie. Se muestran SIEMPRE que coincidan, aunque la ficha no lo diga. */
object Hazards {
    private val toxicPlants = mapOf(
        "conium" to "Cicuta: mortal. Se confunde con perejil, zanahoria silvestre y anís.",
        "cicuta" to "Cicuta acuática: mortal.", "oenanthe" to "Algunas especies (p. ej. O. crocata) son mortales: raíces que parecen nabos.",
        "digitalis" to "Dedalera: tóxica para el corazón.", "atropa" to "Belladona: bayas negras muy tóxicas.",
        "hyoscyamus" to "Beleño: tóxico (delirio).", "datura" to "Estramonio: muy tóxica.", "taxus" to "Tejo: casi toda la planta es mortal.",
        "nerium" to "Adelfa: muy tóxica; ni su humo ni su leña.", "aconitum" to "Acónito: mortal.", "ricinus" to "Ricino: la semilla es mortal.",
        "convallaria" to "Lirio de los valles: tóxico; se confunde con el ajo silvestre.", "colchicum" to "Cólquico: mortal; se confunde con ajo silvestre.",
        "veratrum" to "Veratro: tóxico.", "laburnum" to "Lluvia de oro: semillas tóxicas.", "daphne" to "Dafne: bayas tóxicas.",
        "toxicodendron" to "Provoca dermatitis grave por contacto.", "heracleum" to "Algunas especies (H. mantegazzianum) causan quemaduras con la luz solar.",
        "euphorbia" to "Látex irritante: evita ojos y boca.", "arum" to "Aro: irritante y tóxico.", "phytolacca" to "Fitolaca: tóxica.",
        "helleborus" to "Eléboro: tóxico.", "ranunculus" to "Ranúnculo: irritante, tóxico crudo.", "solanum dulcamara" to "Dulcamara: bayas tóxicas.",
        "solanum nigrum" to "Tóxico si no está maduro.", "nicotiana" to "Tabaco: tóxico.", "abrus" to "Abrus: semillas mortales.",
        "manihot" to "Yuca: tóxica si no se procesa.", "cytisus" to "Retama: tóxica.", "lantana" to "Lantana: bayas tóxicas.",
        "hedera" to "Hiedra: bayas tóxicas.", "ilex" to "Acebo: bayas tóxicas.", "vinca" to "Vinca: tóxica.", "cerbera" to "Cerbera: muy tóxica.",
        "thevetia" to "Adelfa amarilla: semillas mortales.", "strychnos" to "Estricnina: mortal.", "dieffenbachia" to "Irritante y tóxica."
    )
    private val toxicFungi = mapOf(
        "amanita phalloides" to "Oronja verde: MORTAL (hígado). Síntomas tardíos.", "amanita virosa" to "Ángel destructor: MORTAL.",
        "amanita verna" to "MORTAL.", "amanita muscaria" to "Falsa oronja: tóxica (alucinógena).", "amanita pantherina" to "Tóxica.",
        "galerina" to "Galerina: MORTAL, parecida a setas comestibles.", "lepiota" to "Algunas lepiotas son MORTALES.",
        "cortinarius" to "Algunos cortinarios (C. orellanus) dañan los riñones.", "gyromitra" to "Falsa colmenilla: tóxica.",
        "inocybe" to "Inocibes: tóxicas.", "clitocybe" to "Algunas clitocibes son tóxicas.", "entoloma" to "Algunos entolomas son tóxicos.",
        "omphalotus" to "Seta de olivo: tóxica.", "hypholoma fasciculare" to "Tóxica."
    )
    private val venomous = mapOf(
        "vipera" to "Víbora: venenosa. Inmoviliza y evacua.", "crotalus" to "Cascabel: venenosa.", "bothrops" to "Venenosa.", "naja" to "Cobra: venenosa.",
        "bitis" to "Venenosa.", "dendroaspis" to "Mamba: muy venenosa.", "laticauda" to "Venenosa.", "micrurus" to "Coral: muy venenosa.",
        "agkistrodon" to "Venenosa.", "echis" to "Venenosa.", "oxyuranus" to "Muy venenosa.", "pseudonaja" to "Venenosa.",
        "latrodectus" to "Viuda negra: picadura peligrosa.", "loxosceles" to "Araña violinista: picadura peligrosa.", "phoneutria" to "Araña errante brasileña: peligrosa.",
        "atrax" to "Peligrosa.", "androctonus" to "Escorpión: peligroso.", "leiurus" to "Escorpión: peligroso.", "buthus" to "Escorpión: puede ser peligroso.",
        "centruroides" to "Escorpión: puede ser peligroso.", "tityus" to "Escorpión: peligroso.", "ixodes" to "Garrapata: vigila enfermedad de Lyme.",
        "vespa" to "Avispas/avispones: riesgo de anafilaxia.", "apis" to "Abejas: riesgo de anafilaxia.", "solenopsis" to "Hormiga de fuego: picaduras dolorosas.",
        "heloderma" to "Venenoso.", "hydrophis" to "Serpiente marina: venenosa."
    )

    fun check(sci: String): Hazard? {
        val s = sci.lowercase().trim()
        val genus = s.substringBefore(' ')
        for ((k, v) in toxicFungi) if (s.startsWith(k)) return Hazard("⚠ $v No comer: confundir una seta mortal con una comestible es la causa más común de intoxicación grave.", listOf("pl_toxicas", "am_intoxicaciones"))
        for ((k, v) in toxicPlants) if (s.startsWith(k) || genus == k) return Hazard("⚠ $v", listOf("pl_toxicas", "am_intoxicaciones"))
        for ((k, v) in venomous) if (genus == k) return Hazard("⚠ $v", listOf("pa_serpiente", "pa_picaduras", "pa_anafilaxia"))
        return null
    }
}
