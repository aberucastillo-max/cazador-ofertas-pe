"""Commercial resale probability & liquidity scorer for Peruvian retail arbitrage.

Evaluates every deal on 5 objective criteria (0-110 pts):
1. High-demand / fast-turnover product category (+35 pts) vs low-liquidity accessories/seasonal (-40 pts)
2. Recognized tier-1 brand in Peru (+25 pts)
3. Official 1P verified store warranty/invoice (+15 pts)
4. Absolute margin in Soles (S/ savings) or bulk-arbitrage S/ 1-5 hardware clearance (+20 pts)
5. Discount depth percentage (+15 pts)

Items scoring >= 65 pts are flagged `is_high_resale = True` so they rank first and render
in a distinct amber/gold highlight without splitting into a separate group.
"""

from typing import Dict, Any, Tuple

HIGH_DEMAND_KEYWORDS = (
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
    "juego de comedor", "sofa", "sofá", "ropero", "olla", "vaporera", "sarten", "sartén", "bateria de cocina",
)

BULK_HARDWARE_KEYWORDS = (
    "aplique", "luminaria", "reflector", "foco led", "panel led", "downlight",
    "interruptor", "tomacorriente", "llave termica", "griferia", "grifería", "ducha",
)

LOW_LIQUIDITY_KEYWORDS = (
    "adorno", "navidad", "navideñ", "pesebre", "guirnalda", "corona nav", "bola rosada",
    "case ", "funda ", "mica ", "protector de pantalla", "correa para reloj",
    "sujetador de cable", "organizador de cable", "licencia digital", "juego digital",
    "servilleta", "individual de mesa", "portavela", "vela arom", "papel regalo",
    "bolsa de regalo", "llavero", "sticker", "broca ", "lija ", "tarugo",
)

TIER1_BRANDS = (
    "samsung", "lg", "sony", "apple", "xiaomi", "motorola", "honor", "huawei",
    "lenovo", "hp", "asus", "acer", "dell", "msi", "epson", "canon", "brother",
    "makita", "bosch", "dewalt", "stanley", "black+decker", "black & decker", "truper", "karcher",
    "oster", "philips", "electrolux", "indurama", "mabe", "sole", "urrea", "vainsa", "trebol",
    "whirlpool", "fridgidare", "frigidaire", "thomas", "imaco", "taurus", "record", "tramontina",
    "jbl", "bose", "marshall", "anker", "logitech", "razer", "hyperx",
    "adidas", "nike", "puma", "vans", "reebok", "skechers", "new balance", "fila", "umbro", "converse",
    "hisense", "tcl", "aoc", "panasonic", "bticino", "schneider", "paraíso", "paraiso", "cisne", "rosen",
)


def compute_resale_score(deal: Dict[str, Any]) -> Tuple[int, bool]:
    title = (deal.get("title") or "").lower()
    brand = (deal.get("brand") or "").lower()
    category = (deal.get("category") or "").lower()
    title_brand = f"{brand} {title}"
    full_text = f"{brand} {title} {category}"

    price = float(deal.get("price") or 0)
    savings = float(deal.get("savings") or 0)
    disc = int(deal.get("discount_pct") or 0)
    is_1p = bool(deal.get("is_verified_seller", True))

    score = 0

    # 1. Liquidity & category demand (check title+brand so accessories don't inherit parent category)
    if any(bad in full_text for bad in LOW_LIQUIDITY_KEYWORDS):
        score -= 40
    elif any(good in title_brand for good in HIGH_DEMAND_KEYWORDS):
        score += 35
    elif any(hw in title_brand for hw in BULK_HARDWARE_KEYWORDS):
        score += 18

    # 2. Tier-1 brand recognition
    if any(b in brand or f" {b} " in f" {title} " for b in TIER1_BRANDS):
        score += 25

    # 3. Official 1P verified store
    if is_1p:
        score += 15

    # 4. Absolute profit margin in Soles (or extreme <= S/ 5 bulk hardware clearance)
    if savings >= 150:
        score += 20
    elif savings >= 70:
        score += 14
    elif savings >= 35:
        score += 8
    elif 0 < price <= 5.0 and disc >= 85 and any(hw in title_brand for hw in BULK_HARDWARE_KEYWORDS):
        score += 15

    # 5. Discount depth
    if disc >= 65:
        score += 15
    elif disc >= 50:
        score += 10
    elif disc >= 35:
        score += 5

    score = max(0, min(110, score))
    is_high_resale = score >= 65 and savings >= 20
    return score, is_high_resale
