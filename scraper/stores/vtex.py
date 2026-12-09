"""Fast public VTEX Catalog API scraper + real Checkout Simulation verifier."""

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


def _verify_vtex_checkout_availability(
    store_name: str,
    base_url: str,
    candidates: List[Dict[str, Any]],
) -> List[Dict[str, Any]]:
    """Verify real stock & fulfillment via VTEX orderForms/simulation to purge zombie offers."""
    if not candidates:
        return []

    verified: List[Dict[str, Any]] = []
    sim_url = f"{base_url.rstrip('/')}/api/checkout/pub/orderForms/simulation"
    sim_headers = {**HEADERS, "Content-Type": "application/json"}

    # Batch in chunks of 40 SKUs
    for i in range(0, len(candidates), 40):
        chunk = candidates[i : i + 40]
        payload = {
            "items": [
                {"id": c["_sku_id"], "quantity": 1, "seller": c["_seller_id"]}
                for c in chunk
            ],
            "country": "PER",
        }
        try:
            req = urllib.request.Request(
                sim_url,
                data=json.dumps(payload).encode("utf-8"),
                headers=sim_headers,
                method="POST",
            )
            with urllib.request.urlopen(req, timeout=12) as resp:
                sim_res = json.loads(resp.read().decode("utf-8", errors="ignore"))
            sim_items = sim_res.get("items") or []
            if len(sim_items) == len(chunk):
                for deal, sim_it in zip(chunk, sim_items):
                    av = sim_it.get("availability", "")
                    if av == "available":
                        deal.pop("_sku_id", None)
                        deal.pop("_seller_id", None)
                        verified.append(deal)
                continue
        except Exception:
            pass

        # Fallback if simulation endpoint rejects batch: keep candidates
        for deal in chunk:
            deal.pop("_sku_id", None)
            deal.pop("_seller_id", None)
            verified.append(deal)

    dropped = len(candidates) - len(verified)
    if dropped > 0:
        print(f"[{store_name}] Checkout purifier dropped {dropped} phantom/no-delivery offers.")
    return verified


def fetch_vtex_store(
    store_name: str,
    base_url: str,
    pages: int = 4,
    page_size: int = 50,
    min_discount: int = 40,
) -> List[Dict[str, Any]]:
    """Fetch top discounted products from a VTEX store sorted by OrderByBestDiscountDESC."""
    candidates: List[Dict[str, Any]] = []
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
                item_id = str(item.get("itemId") or "")
                images = item.get("images") or []
                if images and not best_img:
                    best_img = images[0].get("imageUrl", "")
                for seller in item.get("sellers") or []:
                    offer = seller.get("commertialOffer") or {}
                    if offer.get("IsAvailable") is False:
                        continue
                    if not offer.get("DeliverySlaSamples"):
                        continue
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
                                "seller_id": str(seller.get("sellerId") or "1"),
                                "sku_id": item_id,
                                "stock_qty": available,
                            }

            if not best_offer or best_offer["discount_pct"] < min_discount:
                continue

            seen_ids.add(prod_id)
            categories = prod.get("categories") or []
            category = categories[0].strip("/").replace("/", " > ") if categories else "General"
            savings = round(best_offer["original_price"] - best_offer["price"], 2)

            candidates.append({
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
                "_sku_id": best_offer["sku_id"],
                "_seller_id": best_offer["seller_id"],
            })

    verified = _verify_vtex_checkout_availability(store_name, base_url, candidates)
    print(f"[{store_name}] Verified available deals >= {min_discount}%: {len(verified)}")
    return verified
