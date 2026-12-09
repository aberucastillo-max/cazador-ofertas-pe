package pe.ofertas.cazador.model

data class Deal(
    val id: String,
    val store: String,
    val seller: String,
    val isVerifiedSeller: Boolean,
    val stockQty: Int,
    val title: String,
    val brand: String,
    val price: Double,
    val originalPrice: Double,
    val discountPct: Int,
    val savings: Double,
    val imageUrl: String,
    val productUrl: String,
    val category: String,
    val details: String,
    val scrapedAt: String,
    val resaleScore: Int = 0,
    val isHighResale: Boolean = false,
    val savedAt: String = "",
    val isNew: Boolean = false
)

data class DealsFeed(
    val updatedAt: String,
    val minDiscount: Int,
    val rejectedFakeCount: Int,
    val total: Int,
    val deals: List<Deal>
)
