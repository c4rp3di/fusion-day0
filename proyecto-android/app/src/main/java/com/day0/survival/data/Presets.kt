package com.day0.survival.data

data class ItemTemplate(
    val name: String, val category: String, val unit: String, val qty: Double,
    val dailyPerPerson: Double = 0.0, val kcalPerUnit: Double = 0.0, val litersPerUnit: Double = 0.0, val shelfMonths: Int = 0
)

data class Crop(val name: String, val sowNorth: List<Int>, val daysToHarvest: Int, val note: String, val kcalPer100g: Int)

object Presets {
    val checklists: Map<String, List<String>> = linkedMapOf(
        "gobag" to listOf(
            "Agua (mínimo 3 L por persona y día × 3 días)", "Filtro de agua o pastillas potabilizadoras",
            "Comida no perecedera para 3 días (barritas, frutos secos, latas)", "Botiquín personal + medicación habitual 7 días",
            "Linterna frontal + pilas de repuesto", "Navaja multiusos / cuchillo", "Mechero, cerillas impermeables y yesca",
            "Manta térmica y poncho impermeable", "Ropa de abrigo de repuesto y calcetines", "Silbato de emergencia",
            "Mapa en papel y brújula de la zona", "Cargador solar / powerbank cargado", "Cable de carga y adaptadores",
            "Radio de pilas o de manivela", "Copias de documentos (DNI, seguros, recetas) en bolsa estanca",
            "Dinero en efectivo en billetes pequeños", "Mascarillas FFP2 y guantes", "Bolsas de basura grandes (múltiples usos)",
            "Cuerda o paracord (15 m)", "Cinta americana", "Artículos de higiene y papel higiénico", "Lista de contactos en papel"
        ),
        "hogar" to listOf(
            "Reserva de agua: 3 L por persona y día (mínimo 14 días)", "Comida para 14 días rotada por caducidad", "Abrelatas manual",
            "Cocina alternativa (camping gas) con combustible y uso SOLO en exterior ventilado", "Linternas y lámparas con pilas",
            "Radio a pilas / manivela", "Botiquín completo y manual de primeros auxilios", "Extintor revisado y manta ignífuga",
            "Detector de humo y de CO funcionando", "Pilas de repuesto y powerbanks cargados", "Conocer cómo cortar agua, gas y electricidad",
            "Documentos importantes en bolsa estanca", "Medicamentos de uso crónico para 30 días", "Productos de higiene y limpieza (lejía sin aditivos)",
            "Herramientas básicas (martillo, llave inglesa, destornilladores, cinta)", "Mantas y sacos de dormir", "Plan de evacuación y punto de encuentro",
            "Comida y suministros para mascotas"
        ),
        "largo" to listOf(
            "Fuente de agua sostenible (pozo, captación de lluvia, filtración a gran escala)", "Almacén de comida 3-12 meses con rotación",
            "Semillas heirloom y plan de huerto", "Herramientas manuales de calidad (hacha, sierra, azada, pala)", "Sistema de energía autónomo (solar + baterías)",
            "Combustible de calor/cocina y leña seca", "Botiquín ampliado y formación en primeros auxilios", "Antibióticos y medicación crónica: coordínalo con tu médico",
            "Sistema de comunicación sin red (PMR/LoRa/radioaficionado)", "Sistema de saneamiento (letrina, jabón, gestión de residuos)",
            "Trueque: bienes pequeños útiles (sal, cerillas, jabón, pilas)", "Biblioteca offline (manuales, mapas, guías)", "Seguridad del refugio: cerraduras, iluminación, vigilancia por turnos",
            "Plan de comunidad: vecinos con habilidades complementarias", "Ropa y calzado de repuesto por estaciones", "Material de reparación y piezas de recambio"
        ),
        "familia" to listOf(
            "Punto de encuentro A (cerca de casa)", "Punto de encuentro B (fuera del barrio)", "Contacto fuera de la zona que todos conocen",
            "Todos saben cortar agua, gas y electricidad", "Todos saben usar el botiquín básico", "Plan para niños, mayores y mascotas",
            "Rutas de evacuación practicadas a pie", "Mochilas de emergencia revisadas cada 6 meses", "Teléfonos importantes apuntados en papel",
            "Mensaje clave acordado (palabra de seguridad)", "Simulacro familiar realizado este año"
        ),
        "botiquin" to listOf(
            "Gasas estériles y compresas", "Vendas elásticas y de gasa", "Esparadrapo y apósitos adhesivos", "Suero fisiológico / agua estéril",
            "Antiséptico (clorhexidina o povidona)", "Guantes de nitrilo", "Tijeras y pinzas", "Termómetro", "Manta térmica",
            "Torniquete certificado", "Vendaje compresivo de emergencia", "Analgésico/antitérmico habitual (según indicación médica)",
            "Antihistamínico (según indicación médica)", "Sales de rehidratación oral", "Medicación personal y recetas",
            "Máscara de reanimación", "Cuaderno y bolígrafo para anotar constantes"
        )
    )

    val checklistNames: Map<String, String> = linkedMapOf(
        "gobag" to "🎒 Mochila 72 h", "hogar" to "🏠 Hogar 14 días", "largo" to "🏕️ Largo plazo",
        "familia" to "👨‍👩‍👧 Plan familiar", "botiquin" to "🩹 Botiquín"
    )

    val itemTemplates = listOf(
        ItemTemplate("Botella de agua 1,5 L", Cat.AGUA, "ud", 6.0, dailyPerPerson = 2.0, litersPerUnit = 1.5, shelfMonths = 12),
        ItemTemplate("Garrafa de agua 5 L", Cat.AGUA, "ud", 4.0, dailyPerPerson = 0.6, litersPerUnit = 5.0, shelfMonths = 12),
        ItemTemplate("Pastillas potabilizadoras", Cat.AGUA, "ud", 50.0, shelfMonths = 60),
        ItemTemplate("Arroz", Cat.COMIDA, "kg", 5.0, dailyPerPerson = 0.1, kcalPerUnit = 3500.0, shelfMonths = 36),
        ItemTemplate("Pasta", Cat.COMIDA, "kg", 5.0, dailyPerPerson = 0.1, kcalPerUnit = 3500.0, shelfMonths = 36),
        ItemTemplate("Legumbres secas", Cat.COMIDA, "kg", 5.0, dailyPerPerson = 0.08, kcalPerUnit = 3400.0, shelfMonths = 36),
        ItemTemplate("Latas de conserva", Cat.COMIDA, "ud", 20.0, dailyPerPerson = 1.0, kcalPerUnit = 350.0, shelfMonths = 36),
        ItemTemplate("Frutos secos", Cat.COMIDA, "kg", 2.0, dailyPerPerson = 0.05, kcalPerUnit = 6000.0, shelfMonths = 12),
        ItemTemplate("Barritas energéticas", Cat.COMIDA, "ud", 20.0, dailyPerPerson = 2.0, kcalPerUnit = 220.0, shelfMonths = 18),
        ItemTemplate("Aceite de oliva", Cat.COMIDA, "L", 3.0, dailyPerPerson = 0.03, kcalPerUnit = 8000.0, shelfMonths = 18),
        ItemTemplate("Sal", Cat.COMIDA, "kg", 2.0, shelfMonths = 0),
        ItemTemplate("Azúcar / miel", Cat.COMIDA, "kg", 2.0, dailyPerPerson = 0.03, kcalPerUnit = 3900.0, shelfMonths = 0),
        ItemTemplate("Pilas AA", Cat.ENERGIA, "ud", 16.0, shelfMonths = 60),
        ItemTemplate("Powerbank 20000 mAh", Cat.ENERGIA, "ud", 2.0),
        ItemTemplate("Combustible camping gas (cartucho)", Cat.ENERGIA, "ud", 4.0, shelfMonths = 60),
        ItemTemplate("Leña seca", Cat.ENERGIA, "kg", 100.0),
        ItemTemplate("Vendas", Cat.MEDICO, "ud", 6.0, shelfMonths = 48),
        ItemTemplate("Gasas estériles", Cat.MEDICO, "ud", 20.0, shelfMonths = 48),
        ItemTemplate("Sales de rehidratación", Cat.MEDICO, "ud", 10.0, shelfMonths = 24),
        ItemTemplate("Medicación crónica (días)", Cat.MEDICO, "días", 30.0, shelfMonths = 12),
        ItemTemplate("Lejía sin aditivos (potabilizar)", Cat.HIGIENE, "L", 2.0, shelfMonths = 6),
        ItemTemplate("Jabón", Cat.HIGIENE, "ud", 6.0),
        ItemTemplate("Papel higiénico", Cat.HIGIENE, "rollos", 24.0, dailyPerPerson = 0.1),
        ItemTemplate("Bolsas de basura grandes", Cat.HIGIENE, "ud", 30.0),
        ItemTemplate("Cuerda / paracord", Cat.HERRAMIENTAS, "m", 30.0),
        ItemTemplate("Cinta americana", Cat.HERRAMIENTAS, "ud", 2.0),
        ItemTemplate("Lona / poncho", Cat.REFUGIO, "ud", 2.0),
        ItemTemplate("Saco de dormir", Cat.REFUGIO, "ud", 1.0),
        ItemTemplate("Radio a pilas / manivela", Cat.COMUNICACION, "ud", 1.0)
    )

    /** Meses 1..12 de siembra en hemisferio norte; para el sur se desplaza 6 meses. */
    val crops = listOf(
        Crop("Patata", listOf(2, 3, 4), 100, "Alta energía y almacena bien. Evita plantar donde hubo tomate.", 77),
        Crop("Judía verde", listOf(4, 5, 6), 65, "Fija nitrógeno. Sembrar con suelo cálido.", 31),
        Crop("Lenteja / garbanzo", listOf(2, 3, 11), 110, "Proteína almacenable. Secar al sol.", 350),
        Crop("Calabaza", listOf(4, 5), 120, "Se conserva meses en seco. Muy productiva.", 26),
        Crop("Zanahoria", listOf(3, 4, 5, 6, 7, 8), 80, "Se deja en el suelo en invierno suave.", 41),
        Crop("Cebolla", listOf(1, 2, 9, 10), 150, "Se conserva trenzada en lugar seco.", 40),
        Crop("Ajo", listOf(10, 11, 12), 200, "Siembra en otoño. Antibacteriano y de larga conservación.", 149),
        Crop("Col / repollo", listOf(6, 7, 8), 120, "Resiste frío; fermentable (chucrut).", 25),
        Crop("Espinaca / acelga", listOf(2, 3, 9, 10), 50, "Cosecha rápida y continua.", 23),
        Crop("Lechuga", listOf(2, 3, 4, 9, 10), 50, "Escalonar siembras cada 2 semanas.", 15),
        Crop("Tomate", listOf(2, 3, 4), 90, "Trasplantar tras heladas. Conservas y salsa.", 18),
        Crop("Maíz", listOf(4, 5), 110, "Calórico y secable; sembrar en bloques.", 365),
        Crop("Rábano", listOf(2, 3, 4, 9, 10), 28, "Muy rápido, bueno para empezar.", 16),
        Crop("Remolacha", listOf(3, 4, 5, 6, 7), 70, "Raíz y hoja comestibles.", 43)
    )

    val phonetic = listOf(
        "A" to "Alfa", "B" to "Bravo", "C" to "Charlie", "D" to "Delta", "E" to "Eco", "F" to "Foxtrot", "G" to "Golf",
        "H" to "Hotel", "I" to "India", "J" to "Juliett", "K" to "Kilo", "L" to "Lima", "M" to "Mike", "N" to "November",
        "O" to "Oscar", "P" to "Papa", "Q" to "Quebec", "R" to "Romeo", "S" to "Sierra", "T" to "Tango", "U" to "Uniform",
        "V" to "Victor", "W" to "Whiskey", "X" to "X-ray", "Y" to "Yankee", "Z" to "Zulu"
    )

    val morse: Map<Char, String> = mapOf(
        'A' to ".-", 'B' to "-...", 'C' to "-.-.", 'D' to "-..", 'E' to ".", 'F' to "..-.", 'G' to "--.", 'H' to "....",
        'I' to "..", 'J' to ".---", 'K' to "-.-", 'L' to ".-..", 'M' to "--", 'N' to "-.", 'O' to "---", 'P' to ".--.",
        'Q' to "--.-", 'R' to ".-.", 'S' to "...", 'T' to "-", 'U' to "..-", 'V' to "...-", 'W' to ".--", 'X' to "-..-",
        'Y' to "-.--", 'Z' to "--..", '0' to "-----", '1' to ".----", '2' to "..---", '3' to "...--", '4' to "....-",
        '5' to ".....", '6' to "-....", '7' to "--...", '8' to "---..", '9' to "----."
    )

    val emergencyNumbers = listOf(
        "Unión Europea (todos los países)" to "112", "España" to "112 (policía 091, guardia civil 062)", "México" to "911",
        "Estados Unidos / Canadá" to "911", "Argentina" to "911 (emergencias) / 107 (salud)", "Chile" to "133 carabineros · 131 ambulancia · 132 bomberos",
        "Colombia" to "123", "Perú" to "105 policía · 116 bomberos · 106 SAMU", "Reino Unido" to "999 / 112", "Marruecos" to "19 policía · 15 protección civil",
        "Mar (socorro marítimo VHF)" to "Canal 16 (156.800 MHz)", "Aviación (socorro)" to "121.500 MHz"
    )

    val radioFrequencies = listOf(
        "PMR446 (Europa, sin licencia)" to "446.00625 – 446.19375 MHz · 16 canales · 0,5 W · alcance 1-5 km",
        "FRS/GMRS (América)" to "462/467 MHz · canales 1-22 · FRS sin licencia",
        "CB (banda ciudadana)" to "27 MHz · canal 9 (AM) emergencias en EEUU · canal 19 tráfico",
        "Radioaficionado VHF/UHF" to "145.500 MHz (llamada FM) · 433.500 MHz · requiere licencia (en emergencia se permite pedir ayuda)",
        "Radioaficionado HF emergencia" to "3.760 · 7.110 · 14.300 MHz (redes de emergencia habituales)",
        "Marina VHF" to "Canal 16 (156.8 MHz) socorro y llamada · canal 9 llamada secundaria",
        "Aviación" to "121.5 MHz socorro internacional",
        "Radio AM/FM emisoras de emergencia" to "RNE (España) y emisoras públicas: escucha FM/AM local para avisos",
        "Meshtastic (LoRa)" to "868 MHz (UE) · 915 MHz (América) · 433 MHz según región · alcance 2-30 km con línea de vista"
    )

    val groundSignals = listOf(
        "V" to "Necesito ayuda (letra V en el suelo, ≥ 3 m)",
        "X" to "Necesito asistencia médica",
        "N" to "No / negativo",
        "Y" to "Sí / afirmativo",
        "→" to "Voy en esta dirección",
        "□" to "Necesito alimentos y agua",
        "II" to "Necesito medicinas",
        "LL" to "Todo bien"
    ) + listOf("3 señales (silbato, fogatas, destellos)" to "Señal internacional de socorro; 1 minuto de pausa y repetir")
}
