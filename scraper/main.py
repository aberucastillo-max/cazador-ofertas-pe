"""Main orchestrator for Cazador de Ofertas Perú with Commercial Anti-Fake-Discount Filter."""

import json
import os
from datetime import datetime, timezone, timedelta
from pathlib import Path
from typing import List, Dict, Any

from stores.vtex import fetch_vtex_store
from stores.falabella import fetch_falabella
from stores.hiraoka import fetch_hiraoka
from stores.ripley import fetch_ripley
from stores.no_list_price import fetch_no_list_price_opportunities
from report_html import generate_html_report
from resale_scorer import compute_resale_score

PERU_TZ = timezone(timedelta(hours=-5))
# Recolectamos desde 40% OFF para que el usuario pueda ajustar el % libremente (40%-95%) en el APK y la web
MIN_DISCOUNT = int(os.environ.get("MIN_DISCOUNT", "40"))
DEFAULT_DISPLAY_DISCOUNT = int(os.environ.get("DEFAULT_DISPLAY_DISCOUNT", "60"))
MAX_DEALS = int(os.environ.get("MAX_DEALS", "1200"))
STRICT_ANTI_FAKE = os.environ.get("STRICT_ANTI_FAKE", "1") != "0"

ROOT_DIR = Path(__file__).resolve().parent.parent
DOCS_DIR = ROOT_DIR / "docs"

OFFICIAL_SELLER_KEYWORDS = (
    "falabella",
    "promart",
    "oechsle",
    "coolbox",
    "rash",
    "plazavea",
    "plaza vea",
    "sodimac",
    "tottus",
    "carsa",
    "hiraoka",
    "shopstar",
    "triathlon",
    "topitop",
    "aruma",
    "casaideas",
    "casa ideas",
    "efe",
    "curacao",
    "tai loy",
    "wong",
    "metro",
    "makita",
    "philips",
    "samsung",
    "lg",
    "sony",
)


def is_official_1p_seller(seller: str, store: str) -> bool:
    s = (seller or "").strip().lower()
    if not s or s == store.lower():
        return True
    return any(kw in s for kw in OFFICIAL_SELLER_KEYWORDS)


def is_fake_inflated_3p(deal: Dict[str, Any], is_1p: bool, prev_price: float | None) -> bool:
    """Reject 3P marketplace listings with artificially inflated ListPrice."""
    if is_1p:
        return False

    orig = float(deal.get("original_price") or 0)
    price = float(deal.get("price") or 0)
    disc = int(deal.get("discount_pct") or 0)

    # 1. Absurd list price cap for 3P marketplace sellers (e.g., S/ 59,999 speaker)
    if orig >= 12000:
        return True

    # 2. Extreme >=80% claimed discount on high list price (>= S/ 700) by unverified 3P seller
    #    unless our own history.json observed a real price drop!
    confirmed_drop = prev_price is not None and price < prev_price * 0.85
    if disc >= 80 and orig >= 700 and not confirmed_drop:
        return True

    # 3. Suspicious round-9999 / 4999 list price inflation on mid-ticket 3P items
    if disc >= 85 and orig >= 400 and price >= 80 and not confirmed_drop:
        return True

    return False


def main() -> None:
    DOCS_DIR.mkdir(parents=True, exist_ok=True)
    now_pe = datetime.now(PERU_TZ)
    updated_at = now_pe.strftime("%Y-%m-%d %H:%M PET")

    history_path = DOCS_DIR / "history.json"
    history: Dict[str, float] = {}
    if history_path.exists():
        try:
            history = json.loads(history_path.read_text(encoding="utf-8"))
        except Exception:
            history = {}

    all_deals: List[Dict[str, Any]] = []

    # 1. Tiendas VTEX (Promart, Oechsle, Coolbox, PlazaVea, Carsa + nuevas aprobadas: Shopstar, Triathlon, Topitop, Aruma, Casaideas)
    vtex_targets = [
        ("Promart", "https://www.promart.pe", 3),
        ("Oechsle", "https://www.oechsle.pe", 3),
        ("Coolbox", "https://www.coolbox.pe", 3),
        ("PlazaVea", "https://www.plazavea.com.pe", 3),
        ("Carsa", "https://www.carsa.pe", 2),
        ("Shopstar", "https://shopstar.pe", 3),
        ("Triathlon", "https://www.triathlon.com.pe", 2),
        ("Topitop", "https://www.topitop.pe", 2),
        ("Aruma", "https://www.aruma.pe", 2),
        ("Casaideas", "https://www.casaideas.com.pe", 2),
    ]
    for store_name, base_url, pages in vtex_targets:
        all_deals.extend(fetch_vtex_store(store_name, base_url, pages=pages, min_discount=MIN_DISCOUNT))

    # 2. Hiraoka (SSR HTML rápido)
    all_deals.extend(fetch_hiraoka(min_discount=MIN_DISCOUNT))

    # 3. Grupo Falabella (Saga Falabella, Sodimac y Tottus en una sola sesión Playwright)
    all_deals.extend(fetch_falabella(min_discount=MIN_DISCOUNT))

    # 4. Cazador de oportunidades únicas SIN precio anterior (pisos de mercado por especificación)
    all_deals.extend(fetch_no_list_price_opportunities())

    # 5. Ripley (omite limpiamente si Cloudflare anti-bot está activo)
    all_deals.extend(fetch_ripley(min_discount=MIN_DISCOUNT))

    # Deduplicate and apply strict commercial anti-fake-discount filter
    deduped = {d["id"]: d for d in all_deals if d.get("image_url") and d.get("product_url")}
    rejected_fake = 0
    clean_deals: List[Dict[str, Any]] = []

    for d in deduped.values():
        seller = d.get("seller") or d["store"]
        is_1p = is_official_1p_seller(seller, d["store"])
        prev_price = history.get(d["id"])

        # Si la tienda quitó el precio anterior pero nuestro history.json registró un precio mayor previo,
        # recuperamos el descuento implícito real!
        if prev_price is not None and prev_price > d["price"] * 1.15 and d["original_price"] <= d["price"] * 1.05:
            d["original_price"] = round(prev_price, 2)
            d["savings"] = round(prev_price - d["price"], 2)
            d["discount_pct"] = round((1.0 - d["price"] / prev_price) * 100)
            d["no_list_price"] = True

        if STRICT_ANTI_FAKE and is_fake_inflated_3p(d, is_1p, prev_price):
            rejected_fake += 1
            continue

        d["is_verified_seller"] = is_1p
        stock_qty = int(d.get("stock_qty") or 0)
        stock_badge = ""
        if 0 < stock_qty <= 10:
            stock_badge = f" • ⚡ Últimas {stock_qty} und."
        elif stock_qty > 10:
            stock_badge = f" • 📦 Stock: {stock_qty}"

        seller_badge = "✅ 1P Oficial" if is_1p else "🏪 Marketplace 3P"
        no_lp_prefix = (
            f"💎 SIN PRECIO ANTERIOR (Ref. S/ {d['original_price']:,.0f}) • "
            if d.get("no_list_price")
            else ""
        )
        base_detail = f"{no_lp_prefix}{seller_badge} ({seller}) • Ahorras S/ {d['savings']:,.2f}{stock_badge}"

        if prev_price is None:
            d["is_new"] = True
            d["details"] = "🆕 NUEVA • " + base_detail
        elif d["price"] < prev_price:
            drop_pct = round((1 - d["price"] / prev_price) * 100)
            d["is_new"] = True
            d["details"] = f"📉 BAJÓ -{drop_pct}% • " + base_detail
        else:
            d["is_new"] = False
            d["details"] = base_detail

        d["scraped_at"] = updated_at
        resale_score, is_high_resale = compute_resale_score(d)
        d["resale_score"] = resale_score
        d["is_high_resale"] = is_high_resale
        if is_high_resale:
            d["details"] = f"💰 Reventa ({resale_score} pts) • " + d["details"]
        history[d["id"]] = d["price"]
        clean_deals.append(d)

    print(f"[Anti-Fake Filter] Rejected {rejected_fake} artificially inflated 3P marketplace listings.")

    # Balance up to 90 per store prioritizing high-resale commercial opportunities first
    by_store: Dict[str, List[Dict[str, Any]]] = {}
    for d in clean_deals:
        by_store.setdefault(d["store"], []).append(d)

    balanced: List[Dict[str, Any]] = []
    for store_deals in by_store.values():
        store_deals.sort(
            key=lambda d: (
                1 if d["is_high_resale"] else 0,
                d["discount_pct"],
                d["resale_score"],
                d["savings"],
            ),
            reverse=True,
        )
        balanced.extend(store_deals[:120])

    # Sort globally: High-Resale commercial deals FIRST (by discount & score), followed smoothly by all others
    sorted_deals = sorted(
        balanced,
        key=lambda d: (
            1 if d["is_high_resale"] else 0,
            d["discount_pct"],
            d["resale_score"],
            1 if d["is_verified_seller"] else 0,
            d["savings"],
        ),
        reverse=True,
    )[:MAX_DEALS]

    history_existed = history_path.exists()
    history_path.write_text(json.dumps(history, indent=2), encoding="utf-8")

    # Registrar telemetría de patrones horarios y días de semana cuando ya existe línea base
    patterns_path = DOCS_DIR / "price_patterns.json"
    days_es = ["Lun", "Mar", "Mie", "Jue", "Vie", "Sab", "Dom"]
    patterns: Dict[str, Any] = {
        "by_weekday": {d: 0 for d in days_es},
        "by_hour_pet": {f"{h:02d}": 0 for h in range(24)},
        "by_store": {},
        "last_updated": updated_at,
    }
    if patterns_path.exists():
        try:
            patterns.update(json.loads(patterns_path.read_text(encoding="utf-8")))
        except Exception:
            pass

    if history_existed:
        wk = days_es[now_pe.weekday()]
        hr = f"{now_pe.hour:02d}"
        new_events = [d for d in clean_deals if d.get("is_new")]
        if new_events:
            patterns["by_weekday"][wk] = patterns["by_weekday"].get(wk, 0) + len(new_events)
            patterns["by_hour_pet"][hr] = patterns["by_hour_pet"].get(hr, 0) + len(new_events)
            for ev in new_events:
                st = ev["store"]
                st_entry = patterns["by_store"].setdefault(st, {"by_weekday": {}, "by_hour_pet": {}})
                st_entry["by_weekday"][wk] = st_entry["by_weekday"].get(wk, 0) + 1
                st_entry["by_hour_pet"][hr] = st_entry["by_hour_pet"].get(hr, 0) + 1
        patterns["last_updated"] = updated_at

    patterns_path.write_text(json.dumps(patterns, indent=2, ensure_ascii=False), encoding="utf-8")

    payload = {
        "updated_at": updated_at,
        "min_discount": MIN_DISCOUNT,
        "default_display_discount": DEFAULT_DISPLAY_DISCOUNT,
        "strict_anti_fake": STRICT_ANTI_FAKE,
        "rejected_fake_count": rejected_fake,
        "total": len(sorted_deals),
        "deals": sorted_deals,
    }

    deals_json_path = DOCS_DIR / "deals.json"
    deals_json_path.write_text(json.dumps(payload, indent=2, ensure_ascii=False), encoding="utf-8")

    html_path = DOCS_DIR / "index.html"
    html_path.write_text(
        generate_html_report(sorted_deals, updated_at, DEFAULT_DISPLAY_DISCOUNT, rejected_fake),
        encoding="utf-8",
    )

    print(f"\nSaved {len(sorted_deals)} verified deals (>= {MIN_DISCOUNT}%) to {deals_json_path} and {html_path}")


if __name__ == "__main__":
    main()
