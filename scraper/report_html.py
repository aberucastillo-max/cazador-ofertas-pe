"""Generate responsive HTML report (docs/index.html) with High-Resale highlight and Favorites Snapshot tab."""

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
      --card-resale: #2b2112;
      --border: #334155;
      --gold: #f59e0b;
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
    ::-webkit-scrollbar {{ width: 14px; }}
    ::-webkit-scrollbar-track {{ background: #1e293b; }}
    ::-webkit-scrollbar-thumb {{
      background: var(--blue);
      border-radius: 999px;
      border: 3px solid #1e293b;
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
      margin: 0 auto 12px;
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
    .tabs {{
      max-width: 1440px;
      margin: 0 auto 14px;
      display: flex;
      gap: 10px;
    }}
    .tab-btn {{
      background: var(--card);
      color: var(--text);
      border: 1px solid var(--border);
      padding: 10px 18px;
      border-radius: 10px;
      cursor: pointer;
      font-weight: 700;
      font-size: 0.9rem;
    }}
    .tab-btn.active {{
      background: var(--blue);
      color: #0f172a;
      border-color: var(--blue);
    }}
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
      user-select: none;
    }}
    /* Color distinto para artículos de alta probabilidad de reventa (sin separarlos en grupo aparte) */
    .card.high-resale {{
      background: var(--card-resale);
      border: 2px solid var(--gold);
      box-shadow: 0 0 14px rgba(245, 158, 11, 0.16);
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
    .badge-resale-top {{
      position: absolute;
      top: 8px;
      right: 8px;
      background: rgba(43, 33, 18, 0.94);
      color: #fbbf24;
      border: 1px solid var(--gold);
      padding: 3px 7px;
      border-radius: 6px;
      font-size: 0.7rem;
      font-weight: 800;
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
    .fav-btn {{
      position: absolute;
      bottom: 6px;
      right: 8px;
      background: rgba(15, 23, 42, 0.85);
      border: none;
      border-radius: 999px;
      width: 34px;
      height: 34px;
      font-size: 1.05rem;
      cursor: pointer;
      display: flex;
      align-items: center;
      justify-content: center;
    }}
    .body {{
      padding: 12px;
      display: flex;
      flex-direction: column;
      gap: 5px;
      flex: 1;
    }}
    /* Izquierda: Marca | Derecha (misma altura): Tienda */
    .brand-row {{
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 8px;
    }}
    .brand {{
      color: var(--blue);
      font-size: 0.75rem;
      font-weight: 800;
      text-transform: uppercase;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }}
    .card.high-resale .brand {{
      color: #fbbf24;
    }}
    .store-inline {{
      background: rgba(15, 23, 42, 0.75);
      color: #e2e8f0;
      border: 1px solid var(--border);
      border-radius: 5px;
      padding: 2px 7px;
      font-size: 0.72rem;
      font-weight: 700;
      white-space: nowrap;
      flex-shrink: 0;
    }}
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
    .compare-note {{ font-size: 0.76rem; font-weight: 700; padding: 4px 6px; border-radius: 6px; background: rgba(56,189,248,0.12); color: var(--blue); }}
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
  </style>
</head>
<body>
  <header id="topAnchor">
    <div>
      <h1>🔥 Cazador Comercial de Ofertas Perú (<span id="titleDisc">&ge;{min_discount}%</span> OFF)</h1>
      <div class="meta">Actualizado cada hora: {html.escape(updated_at)} • <span id="countLabel">{len(deals)}</span> ofertas (dorado = 💰 alta reventa) • 🛡️ {rejected_fake} falsos bloq.</div>
    </div>
    <a class="cta" style="margin-top:0; background:#22c55e; padding:10px 16px;" href="./cazador-ofertas-pe.apk" download>📲 Descargar APK Android</a>
  </header>

  <div class="tabs">
    <button id="tabFeed" class="tab-btn active">🔥 Liquidaciones</button>
    <button id="tabFavs" class="tab-btn">❤️ Favoritos (<span id="favCount">0</span>)</button>
  </div>

  <div id="feedControls" class="controls">
    <button class="filter-btn store-btn active" data-store="ALL">Todas</button>
    {store_buttons}
    <button id="onlyNewBtn" class="filter-btn">🆕 Solo Nuevas</button>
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
    <button class="jump-btn" onclick="window.scrollTo({{top: 0, behavior: 'smooth'}})">⬆️ Inicio</button>
    <button class="jump-btn" onclick="document.getElementById('bottomAnchor').scrollIntoView({{behavior: 'smooth'}})">⬇️ Final</button>
  </div>

  <script>
    const DEALS = {deals_json_embedded};
    const LIVE_MAP = Object.fromEntries(DEALS.map(d => [d.id, d]));
    let favs = JSON.parse(localStorage.getItem("cazador_favs_v1") || "{{}}");
    let currentTab = "FEED";
    let activeStore = "ALL";
    let only1P = false;
    let onlyNew = false;
    let minDisc = {min_discount};
    let query = "";

    function saveFavs() {{
      localStorage.setItem("cazador_favs_v1", JSON.stringify(favs));
      document.getElementById("favCount").textContent = Object.keys(favs).length;
    }}

    window.toggleFav = function(id) {{
      if (favs[id]) {{
        delete favs[id];
      }} else {{
        const src = LIVE_MAP[id];
        if (src) {{
          favs[id] = {{ ...src, saved_at: new Date().toLocaleString("es-PE") }};
        }}
      }}
      saveFavs();
      render();
    }};

    function render() {{
      const grid = document.getElementById("grid");
      document.getElementById("favCount").textContent = Object.keys(favs).length;
      document.getElementById("feedControls").style.display = currentTab === "FEED" ? "flex" : "none";

      let list = [];
      if (currentTab === "FEED") {{
        list = DEALS.filter(d => {{
          const matchDisc = d.discount_pct >= minDisc;
          const matchStore = activeStore === "ALL" || d.store === activeStore;
          const match1P = !only1P || d.is_verified_seller;
          const matchNew = !onlyNew || d.is_new;
          const q = query.toLowerCase();
          const matchQuery = !q || d.title.toLowerCase().includes(q) || d.brand.toLowerCase().includes(q) || d.category.toLowerCase().includes(q);
          return matchDisc && matchStore && match1P && matchNew && matchQuery;
        }});
        document.getElementById("countLabel").textContent = list.length;
        document.getElementById("titleDisc").innerHTML = `&ge;${{minDisc}}%`;
      }} else {{
        list = Object.values(favs).reverse();
      }}

      grid.innerHTML = list.map(d => {{
        const isFav = Boolean(favs[d.id]);
        const hiClass = d.is_high_resale ? "high-resale" : "";
        let compareHtml = "";
        if (currentTab === "FAVS") {{
          const live = LIVE_MAP[d.id];
          let diffTxt = "📌 Oferta archivada (enlace guardado activo)";
          if (live) {{
            if (live.price < d.price - 0.1) diffTxt = `📉 ¡Bajó más! Hoy: S/ ${{live.price.toFixed(2)}}`;
            else if (live.price > d.price + 0.1) diffTxt = `📈 Subió hoy a S/ ${{live.price.toFixed(2)}} (guardaste mejor precio)`;
            else diffTxt = `⚖️ Mantiene el precio guardado (S/ ${{live.price.toFixed(2)}})`;
          }}
          compareHtml = `<div class="compare-note">Guardado: ${{d.saved_at}}<br/>${{diffTxt}}</div>`;
        }}
        return `
          <article class="card ${{hiClass}}" oncontextmenu="event.preventDefault(); toggleFav('${{d.id}}');">
            <div class="img-wrap">
              <span class="badge-disc">-${{d.discount_pct}}%${{d.is_new ? ' 🆕' : ''}}</span>
              ${{d.is_high_resale ? '<span class="badge-resale-top">💰 REVENTA</span>' : ''}}
              ${{d.is_verified_seller ? '<span class="badge-1p">✅ 1P</span>' : ''}}
              <button class="fav-btn" onclick="toggleFav('${{d.id}}')" title="Guardar/Quitar Favorito">${{isFav ? '❤️' : '🤍'}}</button>
              <img src="${{d.image_url}}" alt="${{d.title}}" loading="lazy" />
            </div>
            <div class="body">
              <div class="brand-row">
                <span class="brand">${{d.brand || d.category}}</span>
                <span class="store-inline">${{d.store}}</span>
              </div>
              <div class="title">${{d.title}}</div>
              <div class="prices">
                <span class="price-now">S/ ${{d.price.toFixed(2)}}</span>
                <span class="price-old">S/ ${{d.original_price.toFixed(2)}}</span>
              </div>
              ${{compareHtml}}
              <div class="details">${{d.details}}</div>
              <a class="cta" href="${{d.product_url}}" target="_blank" rel="noopener noreferrer">Ver oferta guardada ↗</a>
            </div>
          </article>
        `;
      }}).join("");
    }}

    document.getElementById("tabFeed").addEventListener("click", () => {{
      currentTab = "FEED";
      document.getElementById("tabFeed").classList.add("active");
      document.getElementById("tabFavs").classList.remove("active");
      render();
    }});
    document.getElementById("tabFavs").addEventListener("click", () => {{
      currentTab = "FAVS";
      document.getElementById("tabFavs").classList.add("active");
      document.getElementById("tabFeed").classList.remove("active");
      render();
    }});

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

    document.getElementById("onlyNewBtn").addEventListener("click", e => {{
      onlyNew = !onlyNew;
      e.currentTarget.classList.toggle("active", onlyNew);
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
