"""Generate a 2-column responsive HTML report (docs/index.html) with scrollbar, jump buttons, and configurable %."""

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
    html {{
      scroll-behavior: smooth;
      scrollbar-width: auto;
      scrollbar-color: var(--blue) #1e293b;
    }}
    /* Barra de desplazamiento visible y fácil de arrastrar */
    ::-webkit-scrollbar {{
      width: 14px;
    }}
    ::-webkit-scrollbar-track {{
      background: #1e293b;
    }}
    ::-webkit-scrollbar-thumb {{
      background: var(--blue);
      border-radius: 999px;
      border: 3px solid #1e293b;
    }}
    ::-webkit-scrollbar-thumb:hover {{
      background: #7dd3fc;
    }}
    body {{
      margin: 0;
      font-family: system-ui, -apple-system, Segoe UI, Roboto, sans-serif;
      background: var(--bg);
      color: var(--text);
      padding: 16px;
      padding-bottom: 80px;
    }}
    header {{
      max-width: 1440px;
      margin: 0 auto 16px;
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      align-items: center;
      gap: 12px;
      border-bottom: 1px solid var(--border);
      padding-bottom: 14px;
    }}
    h1 {{ margin: 0; font-size: 1.35rem; }}
    .meta {{ color: var(--muted); font-size: 0.85rem; margin-top: 4px; }}
    .controls {{
      max-width: 1440px;
      margin: 0 auto 16px;
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: center;
    }}
    .filter-btn {{
      background: var(--card);
      color: var(--text);
      border: 1px solid var(--border);
      padding: 7px 12px;
      border-radius: 999px;
      cursor: pointer;
      font-size: 0.82rem;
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
      padding: 8px 12px;
      border-radius: 8px;
      min-width: 200px;
      flex: 1;
      max-width: 300px;
    }}
    /* Aprovecha todo el ancho en tablet (3-4+ col) y mantiene 2 columnas en celular */
    .grid {{
      max-width: 1440px;
      margin: 0 auto;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(225px, 1fr));
      gap: 14px;
    }}
    @media (max-width: 540px) {{
      .grid {{
        grid-template-columns: repeat(2, minmax(0, 1fr));
        gap: 10px;
      }}
    }}
    .card {{
      background: var(--card);
      border: 1px solid var(--border);
      border-radius: 12px;
      overflow: hidden;
      display: flex;
      flex-direction: column;
      transition: transform 0.15s ease;
    }}
    .card:hover {{ transform: translateY(-2px); }}
    .img-wrap {{
      position: relative;
      background: #ffffff;
      height: 175px;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 8px;
    }}
    .img-wrap img {{
      max-width: 100%;
      max-height: 100%;
      object-fit: contain;
    }}
    .badge-disc {{
      position: absolute;
      top: 8px;
      left: 8px;
      background: var(--accent);
      color: #fff;
      font-weight: 800;
      padding: 3px 9px;
      border-radius: 999px;
      font-size: 0.82rem;
    }}
    .badge-store {{
      position: absolute;
      top: 8px;
      right: 8px;
      background: rgba(15, 23, 42, 0.88);
      color: #fff;
      padding: 3px 7px;
      border-radius: 6px;
      font-size: 0.72rem;
      font-weight: 600;
    }}
    .badge-1p {{
      position: absolute;
      bottom: 8px;
      left: 8px;
      background: rgba(22, 163, 74, 0.92);
      color: #fff;
      padding: 2px 7px;
      border-radius: 5px;
      font-size: 0.7rem;
      font-weight: 700;
    }}
    .body {{
      padding: 12px;
      display: flex;
      flex-direction: column;
      gap: 5px;
      flex: 1;
    }}
    .brand {{ color: var(--blue); font-size: 0.74rem; font-weight: 700; text-transform: uppercase; }}
    .title {{
      font-size: 0.9rem;
      font-weight: 600;
      line-height: 1.28;
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
      overflow: hidden;
    }}
    .prices {{ display: flex; align-items: baseline; flex-wrap: wrap; gap: 8px; margin-top: 2px; }}
    .price-now {{ color: var(--green); font-size: 1.15rem; font-weight: 800; }}
    .price-old {{ color: var(--muted); text-decoration: line-through; font-size: 0.82rem; }}
    .details {{ color: var(--muted); font-size: 0.76rem; line-height: 1.3; }}
    .cta {{
      margin-top: auto;
      display: block;
      text-align: center;
      background: var(--blue);
      color: #0f172a;
      text-decoration: none;
      font-weight: 700;
      padding: 8px;
      border-radius: 8px;
      font-size: 0.85rem;
    }}
    /* Botones flotantes para ir al Inicio y al Final de la lista */
    .jump-nav {{
      position: fixed;
      right: 18px;
      bottom: 18px;
      display: flex;
      flex-direction: column;
      gap: 8px;
      z-index: 50;
    }}
    .jump-btn {{
      background: rgba(30, 41, 59, 0.95);
      color: var(--blue);
      border: 1px solid var(--blue);
      border-radius: 999px;
      padding: 9px 13px;
      font-size: 0.82rem;
      font-weight: 700;
      cursor: pointer;
      box-shadow: 0 4px 12px rgba(0, 0, 0, 0.45);
    }}
    .jump-btn:hover {{
      background: var(--blue);
      color: #0f172a;
    }}
  </style>
</head>
<body>
  <header id="topAnchor">
    <div>
      <h1>🔥 Cazador Comercial de Ofertas Perú (<span id="titleDisc">&ge;{min_discount}%</span> OFF)</h1>
      <div class="meta">Actualizado cada hora: {html.escape(updated_at)} • <span id="countLabel">{len(deals)}</span> ofertas en 2 columnas • 🛡️ {rejected_fake} falsos descuentos 3P bloqueados</div>
    </div>
    <a class="cta" style="margin-top:0; background:#22c55e; padding:10px 16px;" href="./cazador-ofertas-pe.apk" download>📲 Descargar APK Android</a>
  </header>

  <div class="controls">
    <button class="filter-btn store-btn active" data-store="ALL">Todas</button>
    {store_buttons}
    <button id="only1pBtn" class="filter-btn only1p-btn">✅ Solo 1P Oficial</button>
    <select id="minDiscSelect" class="filter-btn" style="font-weight:700;">
      <option value="40">&ge; 40% OFF</option>
      <option value="50">&ge; 50% OFF</option>
      <option value="60" selected>&ge; 60% OFF (Por defecto)</option>
      <option value="70">&ge; 70% OFF</option>
      <option value="80">&ge; 80% OFF</option>
    </select>
    <input id="searchInput" class="search-box" type="search" placeholder="Buscar producto o marca..." />
  </div>

  <div id="grid" class="grid"></div>
  <div id="bottomAnchor"></div>

  <div class="jump-nav">
    <button class="jump-btn" onclick="window.scrollTo({{top: 0, behavior: 'smooth'}})" title="Ir al inicio de la lista">⬆️ Inicio</button>
    <button class="jump-btn" onclick="document.getElementById('bottomAnchor').scrollIntoView({{behavior: 'smooth'}})" title="Ir al final de la lista">⬇️ Final</button>
  </div>

  <script>
    const DEALS = {deals_json_embedded};
    let activeStore = "ALL";
    let only1P = false;
    let minDisc = {min_discount};
    let query = "";

    function render() {{
      const grid = document.getElementById("grid");
      const filtered = DEALS.filter(d => {{
        const matchDisc = d.discount_pct >= minDisc;
        const matchStore = activeStore === "ALL" || d.store === activeStore;
        const match1P = !only1P || d.is_verified_seller;
        const q = query.toLowerCase();
        const matchQuery = !q || d.title.toLowerCase().includes(q) || d.brand.toLowerCase().includes(q) || d.category.toLowerCase().includes(q);
        return matchDisc && matchStore && match1P && matchQuery;
      }});
      document.getElementById("countLabel").textContent = filtered.length;
      document.getElementById("titleDisc").innerHTML = `&ge;${{minDisc}}%`;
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

    document.getElementById("minDiscSelect").addEventListener("change", e => {{
      minDisc = parseInt(e.target.value, 10) || 60;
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
