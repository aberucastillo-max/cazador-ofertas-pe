"""Generate a responsive HTML report (docs/index.html) with 1P filter, photos, links, and offer details."""

import html
import json
from typing import List, Dict, Any


def generate_html_report(
    deals: List[Dict[str, Any]],
    updated_at: str,
    min_discount: int,
    rejected_fake: int = 0,
) -> str:
    stores = sorted({d["store"] for d in deals})
    deals_json_embedded = json.dumps(deals, ensure_ascii=False)
    store_buttons = "\n".join(
        f'<button class="filter-btn store-btn" data-store="{html.escape(s)}">{html.escape(s)}</button>'
        for s in stores
    )

    return f"""<!DOCTYPE html>
<html lang="es">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>Cazador Comercial de Ofertas Perú — &ge;{min_discount}% OFF</title>
  <style>
    :root {{
      --bg: #0f172a;
      --card: #1e293b;
      --border: #334155;
      --text: #f8fafc;
      --muted: #94a3b8;
      --accent: #ef4444;
      --green: #22c55e;
      --blue: #38bdf8;
    }}
    * {{ box-sizing: border-box; }}
    body {{
      margin: 0;
      font-family: system-ui, -apple-system, Segoe UI, Roboto, sans-serif;
      background: var(--bg);
      color: var(--text);
      padding: 20px;
    }}
    header {{
      max-width: 1200px;
      margin: 0 auto 20px;
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      align-items: center;
      gap: 12px;
      border-bottom: 1px solid var(--border);
      padding-bottom: 16px;
    }}
    h1 {{ margin: 0; font-size: 1.5rem; }}
    .meta {{ color: var(--muted); font-size: 0.88rem; margin-top: 4px; }}
    .controls {{
      max-width: 1200px;
      margin: 0 auto 20px;
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: center;
    }}
    .filter-btn {{
      background: var(--card);
      color: var(--text);
      border: 1px solid var(--border);
      padding: 8px 14px;
      border-radius: 999px;
      cursor: pointer;
      font-size: 0.85rem;
    }}
    .filter-btn.active {{
      background: var(--blue);
      color: #0f172a;
      border-color: var(--blue);
      font-weight: 700;
    }}
    .only1p-btn.active {{
      background: var(--green);
      color: #0f172a;
      border-color: var(--green);
      font-weight: 700;
    }}
    .search-box {{
      margin-left: auto;
      background: var(--card);
      border: 1px solid var(--border);
      color: var(--text);
      padding: 8px 14px;
      border-radius: 8px;
      min-width: 220px;
    }}
    .grid {{
      max-width: 1200px;
      margin: 0 auto;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
      gap: 16px;
    }}
    .card {{
      background: var(--card);
      border: 1px solid var(--border);
      border-radius: 14px;
      overflow: hidden;
      display: flex;
      flex-direction: column;
      transition: transform 0.15s ease;
    }}
    .card:hover {{ transform: translateY(-2px); }}
    .img-wrap {{
      position: relative;
      background: #ffffff;
      height: 210px;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 10px;
    }}
    .img-wrap img {{
      max-width: 100%;
      max-height: 100%;
      object-fit: contain;
    }}
    .badge-disc {{
      position: absolute;
      top: 10px;
      left: 10px;
      background: var(--accent);
      color: #fff;
      font-weight: 800;
      padding: 4px 10px;
      border-radius: 999px;
      font-size: 0.9rem;
    }}
    .badge-store {{
      position: absolute;
      top: 10px;
      right: 10px;
      background: rgba(15, 23, 42, 0.88);
      color: #fff;
      padding: 4px 9px;
      border-radius: 6px;
      font-size: 0.75rem;
      font-weight: 600;
    }}
    .badge-1p {{
      position: absolute;
      bottom: 8px;
      left: 10px;
      background: rgba(22, 163, 74, 0.92);
      color: #fff;
      padding: 2px 8px;
      border-radius: 6px;
      font-size: 0.72rem;
      font-weight: 700;
    }}
    .body {{
      padding: 14px;
      display: flex;
      flex-direction: column;
      gap: 6px;
      flex: 1;
    }}
    .brand {{ color: var(--blue); font-size: 0.78rem; font-weight: 700; text-transform: uppercase; }}
    .title {{ font-size: 0.95rem; font-weight: 600; line-height: 1.3; }}
    .prices {{ display: flex; align-items: baseline; gap: 10px; margin-top: 4px; }}
    .price-now {{ color: var(--green); font-size: 1.25rem; font-weight: 800; }}
    .price-old {{ color: var(--muted); text-decoration: line-through; font-size: 0.9rem; }}
    .details {{ color: var(--muted); font-size: 0.8rem; line-height: 1.35; }}
    .cta {{
      margin-top: auto;
      display: block;
      text-align: center;
      background: var(--blue);
      color: #0f172a;
      text-decoration: none;
      font-weight: 700;
      padding: 10px;
      border-radius: 8px;
      font-size: 0.9rem;
    }}
  </style>
</head>
<body>
  <header>
    <div>
      <h1>🔥 Cazador Comercial de Ofertas Perú (&ge;{min_discount}% OFF)</h1>
      <div class="meta">Actualizado cada hora: {html.escape(updated_at)} • {len(deals)} ofertas verificadas • 🛡️ {rejected_fake} falsos descuentos 3P bloqueados</div>
    </div>
    <a class="cta" style="margin-top:0; background:#22c55e; padding:10px 16px;" href="./cazador-ofertas-pe.apk" download>📲 Descargar APK Android</a>
  </header>

  <div class="controls">
    <button class="filter-btn store-btn active" data-store="ALL">Todas ({len(deals)})</button>
    {store_buttons}
    <button id="only1pBtn" class="filter-btn only1p-btn">✅ Solo 1P Oficial</button>
    <input id="searchInput" class="search-box" type="search" placeholder="Buscar producto o marca..." />
  </div>

  <div id="grid" class="grid"></div>

  <script>
    const DEALS = {deals_json_embedded};
    let activeStore = "ALL";
    let only1P = false;
    let query = "";

    function render() {{
      const grid = document.getElementById("grid");
      const filtered = DEALS.filter(d => {{
        const matchStore = activeStore === "ALL" || d.store === activeStore;
        const match1P = !only1P || d.is_verified_seller;
        const q = query.toLowerCase();
        const matchQuery = !q || d.title.toLowerCase().includes(q) || d.brand.toLowerCase().includes(q) || d.category.toLowerCase().includes(q);
        return matchStore && match1P && matchQuery;
      }});
      grid.innerHTML = filtered.map(d => `
        <article class="card">
          <div class="img-wrap">
            <span class="badge-disc">-${{d.discount_pct}}%</span>
            <span class="badge-store">${{d.store}}</span>
            ${{d.is_verified_seller ? '<span class="badge-1p">✅ 1P Oficial</span>' : ''}}
            <img src="${{d.image_url}}" alt="${{d.title}}" loading="lazy" />
          </div>
          <div class="body">
            <div class="brand">${{d.brand || d.category}}</div>
            <div class="title">${{d.title}}</div>
            <div class="prices">
              <span class="price-now">S/ ${{d.price.toFixed(2)}}</span>
              <span class="price-old">S/ ${{d.original_price.toFixed(2)}}</span>
            </div>
            <div class="details">${{d.details}}</div>
            <a class="cta" href="${{d.product_url}}" target="_blank" rel="noopener noreferrer">Ver oferta ↗</a>
          </div>
        </article>
      `).join("");
    }}

    document.querySelectorAll(".store-btn").forEach(btn => {{
      btn.addEventListener("click", () => {{
        document.querySelectorAll(".store-btn").forEach(b => b.classList.remove("active"));
        btn.classList.add("active");
        activeStore = btn.dataset.store;
        render();
      }});
    }});

    document.getElementById("only1pBtn").addEventListener("click", e => {{
      only1P = !only1P;
      e.currentTarget.classList.toggle("active", only1P);
      render();
    }});

    document.getElementById("searchInput").addEventListener("input", e => {{
      query = e.target.value || "";
      render();
    }});

    render();
  </script>
</body>
</html>
"""
