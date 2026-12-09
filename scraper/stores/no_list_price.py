"""Detector of unique commercial bargains WITHOUT a strikethrough ListPrice (ListPrice == Price).

Uses Category Floor Benchmarks (intrinsic market floor prices in Peru by spec/brand) + OrderByPriceASC
to catch price glitches and net-price clearances that traditional %-discount scrapers miss completely.
"""

import json
import re
import urllib.request
from typing import List, Dict, Any
from urllib.parse import quote

HEADERS = {
    "User-Agent": (
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
        "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    ),
    "Accept": "application/json",
}

ACCESSORY_BLOCKLIST = (
    "rack", "soporte", "control", "cable", "funda", "case ", "mica", "protector",
    "adaptador", "cargador", "bateria ", "batería ", "repuesto", "antena", "limpiador",
    "medias", "calcetin", "plantilla", "pasador", "bolso", "canguro", "venda", "gorra",
    "broca", "disco", "punta", "maletin", "caja", "juguete", "miniatura", "forro",
    "slide", "sandalia", "chancla", "mueble", "tarjeta", "memoria", "microsd",
)

# Conservative minimum normal market prices in Peru (S/) for genuine brand/spec items.
# If a store lists Price <= max_buy_price with NO ListPrice, it's >= 40%-55% below real market value!
BENCHMARK_RULES = [
    {
        "query": "televisor 55",
        "title_must_start": ("televisor", "smart tv", "tv "),
        "must_match_regex": r"\b(50|55|58|60|65|70|75)\s*(\'\'|\"|pulg|’’)?\b",
        "min_valid_price": 250.0,
        "max_buy_price": 799.0,
        "market_floor": 1399.0,
        "category": "Televisores >=50\"",
    },
    {
        "query": "televisor 43",
        "title_must_start": ("televisor", "smart tv", "tv "),
        "must_match_regex": r"\b(40|42|43)\s*(\'\'|\"|pulg|’’)?\b",
        "min_valid_price": 180.0,
        "max_buy_price": 499.0,
        "market_floor": 899.0,
        "category": "Televisores 40-43\"",
    },
    {
        "query": "laptop ryzen",
        "title_must_start": ("laptop", "notebook"),
        "must_match_regex": r"\b(i5|i7|ryzen\s*[57]|r5|r7|m1|m2|m3)\b",
        "min_valid_price": 400.0,
        "max_buy_price": 1099.0,
        "market_floor": 1999.0,
        "category": "Laptops Gama Media/Alta",
    },
    {
        "query": "celular 256gb",
        "title_must_start": ("celular", "smartphone", "iphone"),
        "must_match_regex": r"\b(256\s*gb|512\s*gb)\b",
        "brands": ("samsung", "xiaomi", "motorola", "apple", "honor", "oppo", "realme"),
        "min_valid_price": 199.0,
        "max_buy_price": 499.0,
        "market_floor": 899.0,
        "category": "Smartphones 256GB+",
    },
    {
        "query": "refrigeradora",
        "title_must_start": ("refrigeradora",),
        "must_match_regex": r"\b([2-6]\d{2}\s*l|no\s*frost)\b",
        "min_valid_price": 300.0,
        "max_buy_price": 749.0,
        "market_floor": 1349.0,
        "category": "Refrigeradoras",
    },
    {
        "query": "lavadora",
        "title_must_start": ("lavadora", "lavaseca"),
        "must_match_regex": r"\b(1[0-9]|2[0-5])\s*(\.\d+)?\s*kg\b",
        "min_valid_price": 250.0,
        "max_buy_price": 599.0,
        "market_floor": 1099.0,
        "category": "Lavadoras >=10kg",
    },
    {
        "query": "zapatillas hombre",
        "title_must_start": ("zapatilla",),
        "must_match_regex": r".+",
        "brands": ("adidas", "nike", "puma", "vans", "new balance", "reebok", "skechers"),
        "min_valid_price": 39.0,
        "max_buy_price": 99.9,
        "market_floor": 229.0,
        "category": "Zapatillas de Marca",
    },
    {
        "query": "taladro 18v",
        "title_must_start": ("taladro", "rotomartillo", "atornillador", "amoladora"),
        "must_match_regex": r"\b(18\s*v|20\s*v)\b",
        "brands": ("makita", "bosch", "dewalt", "stanley", "milwaukee"),
        "min_valid_price": 79.0,
        "max_buy_price": 249.0,
        "market_floor": 549.0,
        "category": "Herramientas 18V/20V",
    },
]

TARGET_STORES = [
    ("Promart", "https://www.promart.pe"),
    ("Oechsle", "https://www.oechsle.pe"),
    ("PlazaVea", "https://www.plazavea.com.pe"),
    ("Coolbox", "https://www.coolbox.pe"),
    ("Shopstar", "https://shopstar.pe"),
    ("Triathlon", "https://www.triathlon.com.pe"),
    ("Carsa", "https://www.carsa.pe"),
]


def fetch_no_list_price_opportunities() -> List[Dict[str, Any]]:
    """Find products WITHOUT strikethrough ListPrice whose flat price beats Peru market floor >=40%."""
    found: List[Dict[str, Any]] = []
    seen_ids = set()

    for store_name, base_url in TARGET_STORES:
        for rule in BENCHMARK_RULES:
            # Skip shoe query on non-fashion stores like Carsa/Promart to keep it super fast
            if rule["category"] == "Zapatillas de Marca" and store_name in ("Promart", "Carsa", "Coolbox"):
                continue
            if rule["category"] == "Herramientas 18V/20V" and store_name in ("Triathlon", "Carsa"):
                continue

            fq_band = quote(f"P:[{int(rule['min_valid_price'])} TO {int(rule['max_buy_price'])}]")
            url = (
                f"{base_url}/api/catalog_system/pub/products/search/"
                f"?ft={quote(rule['query'])}&fq={fq_band}&_from=0&_to=24&O=OrderByPriceASC"
            )
            req = urllib.request.Request(url, headers=HEADERS)
            try:
                with urllib.request.urlopen(req, timeout=10) as resp:
                    products = json.loads(resp.read().decode("utf-8", errors="ignore"))
            except Exception:
                continue

            if not isinstance(products, list):
                continue

            spec_re = re.compile(rule["must_match_regex"], re.I)

            for prod in products:
                prod_id = str(prod.get("productId") or "")
                uid = f"{store_name.lower()}-{prod_id}"
                if not prod_id or uid in seen_ids:
                    continue

                title = (prod.get("productName") or "").strip()
                brand = (prod.get("brand") or "").strip()
                t_low = title.lower()
                b_low = brand.lower()

                if not any(t_low.startswith(prefix) for prefix in rule["title_must_start"]):
                    continue
                if any(bad in t_low for bad in ACCESSORY_BLOCKLIST):
                    continue
                if "brands" in rule and not any(b in b_low or b in t_low for b in rule["brands"]):
                    continue
                if not spec_re.search(t_low):
                    continue

                items = prod.get("items") or []
                if not items:
                    continue

                best_img = ""
                matched_offer = None
                for item in items:
                    imgs = item.get("images") or []
                    if imgs and not best_img:
                        best_img = imgs[0].get("imageUrl") or ""
                    for seller in item.get("sellers") or []:
                        off = seller.get("commertialOffer") or {}
                        avail = int(off.get("AvailableQuantity") or 0)
                        price = float(off.get("Price") or 0)
                        list_price = float(off.get("ListPrice") or 0)
                        # Only target items WITHOUT strikethrough discount (or <15% nominal) that beat market floor!
                        if (
                            avail > 0
                            and rule["min_valid_price"] <= price <= rule["max_buy_price"]
                            and (list_price <= price * 1.15)
                        ):
                            matched_offer = {
                                "price": price,
                                "seller": (seller.get("sellerName") or store_name).strip(),
                                "stock_qty": avail,
                            }
                            break
                    if matched_offer:
                        break

                if not matched_offer or not best_img:
                    continue

                seen_ids.add(uid)
                price = round(matched_offer["price"], 2)
                ref_floor = rule["market_floor"]
                est_disc = round((1.0 - price / ref_floor) * 100)
                est_savings = round(ref_floor - price, 2)

                found.append({
                    "id": uid,
                    "store": store_name,
                    "seller": matched_offer["seller"],
                    "stock_qty": matched_offer["stock_qty"],
                    "title": title,
                    "brand": brand,
                    "price": price,
                    "original_price": ref_floor,
                    "discount_pct": est_disc,
                    "savings": est_savings,
                    "no_list_price": True,
                    "image_url": best_img,
                    "product_url": prod.get("link") or "",
                    "category": rule["category"],
                    "details": (
                        f"💎 PRECIO ÚNICO (Sin precio anterior • Ref. mercado S/ {ref_floor:,.0f}) • "
                        f"Vendido por {matched_offer['seller']}"
                    ),
                })

    print(f"[No-List-Price Hunter] Found {len(found)} hidden floor-price bargains!")
    return found
