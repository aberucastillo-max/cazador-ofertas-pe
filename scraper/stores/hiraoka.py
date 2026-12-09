"""Fast HTTP SSR scraper for Hiraoka Peru (Magento 2)."""

import html as html_lib
import re
import urllib.request
from typing import List, Dict, Any
from urllib.parse import quote_plus

HEADERS = {
    "User-Agent": (
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
        "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    ),
    "Accept": "text/html,application/xhtml+xml",
}

HIRAOKA_TERMS = [
    "liquidacion",
    "oferta",
    "celular",
    "televisor",
    "laptop",
    "refrigeradora",
    "lavadora",
    "audifonos",
    "licuadora",
    "freidora",
    "aspiradora",
]

ITEM_RE = re.compile(r'<li class="item product product-item[^"]*">(.*?)</li>', re.S)
PROD_ID_RE = re.compile(r'data-product-id="(\d+)"')
FINAL_PRICE_RE = re.compile(r'data-price-amount="([0-9.]+)"\s+data-price-type="finalPrice"')
OLD_PRICE_RE = re.compile(r'data-price-amount="([0-9.]+)"\s+data-price-type="oldPrice"')
IMG_RE = re.compile(r'<img class="product-image-photo"[^>]*?\bsrc="([^"]+)"', re.S)
BRAND_RE = re.compile(r'product-item-brand">\s*(?:<a[^>]*>)?\s*([^<]+)', re.S)
NAME_LINK_RE = re.compile(
    r'product-item-name">\s*<a[^>]*href="([^"]+)"[^>]*>\s*(.*?)\s*</a>',
    re.S,
)


def fetch_hiraoka(
    search_terms: List[str] | None = None,
    min_discount: int = 40,
) -> List[Dict[str, Any]]:
    """Scrape discounted deals from Hiraoka Peru."""
    terms = search_terms or HIRAOKA_TERMS
    deals: List[Dict[str, Any]] = []
    seen_ids = set()

    for term in terms:
        url = f"https://hiraoka.com.pe/catalogsearch/result/?q={quote_plus(term)}&product_list_limit=36"
        req = urllib.request.Request(url, headers=HEADERS)
        try:
            with urllib.request.urlopen(req, timeout=15) as resp:
                raw_html = resp.read().decode("utf-8", errors="ignore")
        except Exception as exc:
            print(f"[Hiraoka] Error on '{term}': {exc}")
            continue

        for match in ITEM_RE.finditer(raw_html):
            blk = match.group(1)
            pid_m = PROD_ID_RE.search(blk)
            fp_m = FINAL_PRICE_RE.search(blk)
            op_m = OLD_PRICE_RE.search(blk)
            if not (pid_m and fp_m and op_m):
                continue

            pid = pid_m.group(1)
            if pid in seen_ids:
                continue

            price = float(fp_m.group(1))
            orig_price = float(op_m.group(1))
            if price <= 0 or orig_price <= price:
                continue

            disc_pct = round((1.0 - price / orig_price) * 100)
            if disc_pct < min_discount:
                continue

            nl_m = NAME_LINK_RE.search(blk)
            img_m = IMG_RE.search(blk)
            if not (nl_m and img_m):
                continue

            link = html_lib.unescape(nl_m.group(1)).strip()
            title = re.sub(r"\s+", " ", html_lib.unescape(nl_m.group(2))).strip()
            img_url = html_lib.unescape(img_m.group(1)).strip()
            brand_m = BRAND_RE.search(blk)
            brand = html_lib.unescape(brand_m.group(1)).strip() if brand_m else "Hiraoka"

            seen_ids.add(pid)
            savings = round(orig_price - price, 2)
            deals.append({
                "id": f"hiraoka-{pid}",
                "store": "Hiraoka",
                "seller": "Hiraoka",
                "stock_qty": 0,
                "title": title,
                "brand": brand,
                "price": round(price, 2),
                "original_price": round(orig_price, 2),
                "discount_pct": disc_pct,
                "savings": savings,
                "image_url": img_url,
                "product_url": link,
                "category": term.capitalize(),
                "details": f"Vendido por Hiraoka • Ahorras S/ {savings:,.2f}",
            })

    print(f"[Hiraoka] Found {len(deals)} deals >= {min_discount}%")
    return deals
