package pe.ofertas.cazador.model

object ResaleScorer {

    private val highDemandKeywords = listOf(
        "celular", "smartphone", "iphone", "galaxy", "redmi", "poco ",
        "televisor", "smart tv", "qled", "oled", "nanocell", "mini led",
        "laptop", "notebook", "macbook", "chromebook", "tablet", "ipad",
        "taladro", "atornillador", "amoladora", "rotomartillo", "sierra", "nivelador", "esmeril",
        "refrigeradora", "lavadora", "secadora", "lavaseca", "congeladora", "cocina ",
        "microondas", "freidora", "licuadora", "aspiradora", "robot aspirador", "cafetera",
        "aire acondicionado", "terma", "deshumedecedor",
        "parlante", "audifono", "audífono", "soundbar", "barra de sonido",
        "consola", "playstation", "ps5", "nintendo", "xbox", "monitor", "impresora",
        "zapatilla", "bicicleta", "colchon", "colchón", "silla gamer", "escritorio",
        "juego de comedor", "sofa", "sofá", "ropero", "juego de ollas", "bateria de cocina"
    )

    private val bulkHardwareKeywords = listOf(
        "aplique", "luminaria", "reflector", "foco led", "panel led", "downlight",
        "interruptor", "tomacorriente", "llave termica", "griferia", "grifería", "ducha"
    )

    private val lowLiquidityKeywords = listOf(
        "adorno", "navidad", "navideñ", "pesebre", "guirnalda", "corona nav", "bola rosada",
        "case ", "funda ", "mica ", "protector de pantalla", "correa para reloj",
        "sujetador de cable", "organizador de cable", "licencia digital", "juego digital",
        "servilleta", "individual de mesa", "portavela", "vela arom", "papel regalo",
        "bolsa de regalo", "llavero", "sticker", "broca ", "lija ", "tarugo"
    )

    private val tier1Brands = listOf(
        "samsung", "lg", "sony", "apple", "xiaomi", "motorola", "honor", "huawei",
        "lenovo", "hp", "asus", "acer", "dell", "msi", "epson", "canon", "brother",
        "makita", "bosch", "dewalt", "stanley", "black+decker", "black & decker", "truper", "karcher",
        "oster", "philips", "electrolux", "indurama", "mabe", "sole", "urrea", "vainsa", "trebol",
        "whirlpool", "frigidaire", "thomas", "imaco", "taurus", "record", "tramontina",
        "jbl", "bose", "marshall", "anker", "logitech", "razer", "hyperx",
        "adidas", "nike", "puma", "vans", "reebok", "skechers", "new balance", "fila", "umbro", "converse",
        "hisense", "tcl", "aoc", "panasonic", "bticino", "schneider", "paraíso", "paraiso", "cisne", "rosen"
    )

    fun evaluate(
        title: String,
        brand: String,
        category: String,
        price: Double,
        savings: Double,
        discountPct: Int,
        isVerified1P: Boolean
    ): Pair<Int, Boolean> {
        val t = title.lowercase()
        val b = brand.lowercase()
        val c = category.lowercase()
        val titleBrand = "$b $t"
        val fullText = "$b $t $c"

        var score = 0

        if (lowLiquidityKeywords.any { fullText.contains(it) }) {
            score -= 40
        } else if (highDemandKeywords.any { titleBrand.contains(it) }) {
            score += 35
        } else if (bulkHardwareKeywords.any { titleBrand.contains(it) }) {
            score += 18
        }

        if (tier1Brands.any { b.contains(it) || " $t ".contains(" $it ") }) {
            score += 25
        }

        if (isVerified1P) {
            score += 15
        }

        if (savings >= 150.0) {
            score += 20
        } else if (savings >= 70.0) {
            score += 14
        } else if (savings >= 35.0) {
            score += 8
        } else if (price in 0.01..5.0 && discountPct >= 85 && bulkHardwareKeywords.any { titleBrand.contains(it) }) {
            score += 15
        }

        if (discountPct >= 65) {
            score += 15
        } else if (discountPct >= 50) {
            score += 10
        } else if (discountPct >= 35) {
            score += 5
        }

        val finalScore = score.coerceIn(0, 110)
        val isHighResale = finalScore >= 65 && savings >= 20.0
        return finalScore to isHighResale
    }
}
