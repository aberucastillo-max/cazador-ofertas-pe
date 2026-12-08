"""Fast public VTEX Catalog API scraper for Peruvian stores (Promart, Oechsle, Coolbox, PlazaVea)."""

import json
import urllib.request
from typing import List, Dict, Any

HEADERS = {
    "User-Agent": (
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
        "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    ),
    "Accept": "application/json",
}


def fetch_vtex_store(
    store_name: str,
    base_url: str,
    pages: int = 4,
    page_size: int = 50,
    min_discount: int = 60,
) -> List[Dict[str, Any]]:
    """Fetch top discounted products from a VTEX store sorted by OrderByBestDiscountDESC."""
    deals: List[Dict[str, Any]] = []
    seen_ids = set()

    for page in range(pages):
        start = page * page_size
        end = start + page_size - 1
        url = (
            f"{base_url.rstrip('/')}/api/catalog_system/pub/products/search"
            f"?_from={start}&_to={end}&O=OrderByBestDiscountDESC"
        )
        req = urllib.request.Request(url, headers=HEADERS)
        try:
            with urllib.request.urlopen(req, timeout=20) as resp:
                raw = resp.read().decode("utf-8", errors="ignore")
                products = json.loads(raw)
        except Exception as exc:
            print(f"[{store_name}] Error fetching page {page + 1}: {exc}")
            break

        if not isinstance(products, list) or not products:
            break

        for prod in products:
            prod_id = str(prod.get("productId", ""))
            if not prod_id or prod_id in seen_ids:
                continue

            items = prod.get("items") or []
            if not items:
                continue

            best_offer = None
            best_img = ""
            for item in items:
                images = item.get("images") or []
                if images and not best_img:
                    best_img = images[0].get("imageUrl", "")
                for seller in item.get("sellers") or []:
                    offer = seller.get("commertialOffer") or {}
                    price = float(offer.get("Price") or 0)
                    list_price = float(offer.get("ListPrice") or 0)
                    available = int(offer.get("AvailableQuantity") or 0)
                    if available > 0 and price > 0 and list_price > price:
                        disc = round((1 - price / list_price) * 100)
                        if best_offer is None or disc > best_offer["discount_pct"]:
                            best_offer = {
                                "price": price,
                                "original_price": list_price,
                                "discount_pct": disc,
                                "seller": (seller.get("sellerName") or store_name).strip(),
                                "stock_qty": available,
                            }

            if not best_offer or best_offer["discount_pct"] < min_discount:
                continue

            seen_ids.add(prod_id)
            categories = prod.get("categories") or []
            category = categories[0].strip("/").replace("/", " > ") if categories else "General"
            savings = round(best_offer["original_price"] - best_offer["price"], 2)

            deals.append({
                "id": f"{store_name.lower()}-{prod_id}",
                "store": store_name,
                "seller": best_offer["seller"],
                "stock_qty": best_offer["stock_qty"],
                "title": (prod.get("productName") or "").strip(),
                "brand": (prod.get("brand") or "").strip(),
                "price": round(best_offer["price"], 2),
                "original_price": round(best_offer["original_price"], 2),
                "discount_pct": best_offer["discount_pct"],
                "savings": savings,
                "image_url": best_img,
                "product_url": prod.get("link") or "",
                "category": category,
                "details": f"Vendido por {best_offer['seller']} • Ahorras S/ {savings:,.2f}",
            })

    print(f"[{store_name}] Raw candidates >= {min_discount}%: {len(deals)}")
    return deals
