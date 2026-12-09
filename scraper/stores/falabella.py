"""Falabella Group Peru scraper (Saga Falabella, Sodimac, Tottus) sharing a single Chromium session."""

import os
import re
from typing import List, Dict, Any
from urllib.parse import quote_plus
from playwright.sync_api import sync_playwright

STORE_CONFIGS = [
    {
        "store": "Saga Falabella",
        "prefix": "falabella",
        "search_tpl": "https://www.falabella.com.pe/falabella-pe/search?Ntt={q}",
        "default_seller": "Falabella",
        "terms": [
            "liquidacion",
            "remate",
            "televisor",
            "laptop",
            "celular",
            "zapatillas",
            "refrigeradora",
            "lavadora",
            "herramientas",
            "olla",
            "oster",
            "freidora",
            "licuadora",
            "microondas",
            "aspiradora",
            "audifonos",
            "parlante",
            "colchon",
            "muebles",
            "silla",
            "bicicleta",
        ],
    },
    {
        "store": "Sodimac",
        "prefix": "sodimac",
        "search_tpl": "https://www.sodimac.com.pe/sodimac-pe/buscar?Ntt={q}",
        "default_seller": "Sodimac",
        "terms": [
            "liquidacion",
            "taladro",
            "herramientas",
            "muebles",
            "iluminacion",
            "electrohogar",
            "olla",
            "colchon",
        ],
    },
    {
        "store": "Tottus",
        "prefix": "tottus",
        "search_tpl": "https://www.tottus.com.pe/tottus-pe/buscar?Ntt={q}",
        "default_seller": "Tottus",
        "terms": [
            "liquidacion",
            "televisor",
            "celular",
            "electrodomesticos",
            "hogar",
            "olla",
            "freidora",
        ],
    },
]

PRICE_RE = re.compile(r"S/\s*([\d,]+(?:\.\d{1,2})?)")
DISC_RE = re.compile(r"-(\d{1,2})%")


def _parse_price(text: str) -> float:
    return float(text.replace(",", ""))


def _clean_url(href: str) -> str:
    return href.split("?")[0] if "?" in href else href


def _upgrade_image(url: str) -> str:
    return url.replace("width=240,height=240", "width=480,height=480") if url else ""


def fetch_falabella(min_discount: int = 40) -> List[Dict[str, Any]]:
    """Scrape Saga Falabella, Sodimac, and Tottus in a single shared Playwright browser."""
    all_deals: List[Dict[str, Any]] = []

    chrome_path = "/usr/bin/google-chrome"
    launch_kwargs: Dict[str, Any] = {
        "headless": True,
        "args": ["--no-sandbox", "--disable-dev-shm-usage"],
    }
    if os.path.exists(chrome_path):
        launch_kwargs["executable_path"] = chrome_path

    try:
        with sync_playwright() as p:
            browser = p.chromium.launch(**launch_kwargs)
            context = browser.new_context(
                user_agent=(
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                    "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                ),
                viewport={"width": 1280, "height": 900},
            )
            page = context.new_page()

            for cfg in STORE_CONFIGS:
                store_name = cfg["store"]
                prefix = cfg["prefix"]
                seen_ids = set()
                store_deals: List[Dict[str, Any]] = []

                for term in cfg["terms"]:
                    url = cfg["search_tpl"].format(q=quote_plus(term))
                    try:
                        page.goto(url, wait_until="domcontentloaded", timeout=22000)
                        page.wait_for_timeout(2600)
                    except Exception as exc:
                        print(f"[{store_name}] Timeout/error on '{term}': {exc}")
                        continue

                    raw_pods = page.evaluate(
                        """() => {
                            const pods = Array.from(document.querySelectorAll('a[id^="testId-pod-"]'));
                            return pods.map(el => ({
                                id: el.id || '',
                                href: el.href || '',
                                img: el.querySelector('img')?.src || el.querySelector('img')?.getAttribute('data-src') || '',
                                text: (el.innerText || '').trim()
                            }));
                        }"""
                    )

                    for pod in raw_pods:
                        pod_id = pod["id"].replace("testId-pod-", "").strip()
                        if not pod_id or pod_id in seen_ids:
                            continue

                        low_text = pod["text"].lower()
                        if any(bad in low_text for bad in ("agotado", "sin stock", "no disponible", "producto no encontrado")):
                            continue

                        lines = [ln.strip() for ln in pod["text"].splitlines() if ln.strip()]
                        if len(lines) < 3:
                            continue

                        # Depurar ofertas fantasma sin opción de envío a domicilio ni retiro en tienda
                        has_fulfillment = any(
                            kw in low_text for kw in ("llega", "retira", "envío", "envio", "despacho")
                        )
                        if not has_fulfillment:
                            continue

                        prices = [_parse_price(m) for m in PRICE_RE.findall(pod["text"])]
                        if len(prices) < 2:
                            continue

                        current_price = min(prices)
                        original_price = max(prices)
                        if original_price <= current_price or current_price <= 0:
                            continue

                        disc_match = DISC_RE.search(pod["text"])
                        disc_pct = (
                            int(disc_match.group(1))
                            if disc_match
                            else round((1 - current_price / original_price) * 100)
                        )
                        computed_pct = round((1 - current_price / original_price) * 100)
                        disc_pct = max(disc_pct, computed_pct)

                        if disc_pct < min_discount:
                            continue

                        seen_ids.add(pod_id)
                        brand = lines[0]
                        title = lines[1] if len(lines) > 1 else brand
                        seller_line = next(
                            (ln for ln in lines if ln.startswith("Por ")),
                            f"Por {cfg['default_seller']}",
                        )
                        seller_name = seller_line.replace("Por ", "").strip() or cfg["default_seller"]
                        delivery_notes = [ln for ln in lines if "Llega" in ln or "Retira" in ln]
                        savings = round(original_price - current_price, 2)
                        extra = " • ".join(delivery_notes[:2])
                        details = f"{seller_line} • Ahorras S/ {savings:,.2f}" + (f" • {extra}" if extra else "")

                        store_deals.append({
                            "id": f"{prefix}-{pod_id}",
                            "store": store_name,
                            "seller": seller_name,
                            "stock_qty": 0,
                            "title": title,
                            "brand": brand,
                            "price": round(current_price, 2),
                            "original_price": round(original_price, 2),
                            "discount_pct": disc_pct,
                            "savings": savings,
                            "image_url": _upgrade_image(pod["img"]),
                            "product_url": _clean_url(pod["href"]),
                            "category": term.capitalize(),
                            "details": details,
                        })

                print(f"[{store_name}] Found {len(store_deals)} deals >= {min_discount}%")
                all_deals.extend(store_deals)

            browser.close()
    except Exception as exc:
        print(f"[Falabella Group] Browser error: {exc}")

    return all_deals
