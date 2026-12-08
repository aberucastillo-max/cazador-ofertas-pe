# 🔥 Cazador Comercial de Ofertas Perú (>= 60% OFF)

Sistema automático para cazar oportunidades comerciales de alto descuento en tiendas peruanas (**Saga Falabella**, **Promart**, **Oechsle**, **Coolbox** y **PlazaVea**), ordenadas de mayor a menor descuento, con **foto, stock, validación 1P vs 3P, enlace directo y detalle de la oferta**.

## 📦 Descarga Directa del APK Android

Descarga el APK listo para instalar directamente aquí: [**📲 Descargar cazador-ofertas-pe.apk**](https://github.com/aberucastillo-max/cazador-ofertas-pe/raw/main/docs/cazador-ofertas-pe.apk) o desde el panel web en vivo [**aberucastillo-max.github.io/cazador-ofertas-pe**](https://aberucastillo-max.github.io/cazador-ofertas-pe/).
- **Preconfigurado**: Apunta automáticamente a `https://raw.githubusercontent.com/aberucastillo-max/cazador-ofertas-pe/main/docs/deals.json`.
- **Widget en pantalla de inicio**: Muestra el Top 3 de descuentos con botón `🔄` de actualización inmediata y apertura en 1 toque.
- **Trabajo en segundo plano (`WorkManager`)**: Revisa nuevas ofertas cada hora y dispara notificaciones `BigPictureStyle` con la foto del producto y botón **"Ver oferta"**.
- **Filtro "✅ Solo 1P Oficial"**: Filtra ofertas vendidas directamente por las tiendas oficiales y muestra cuántas unidades quedan en stock (`⚡ Últimas X und.`).

## 🛡️ Filtro Comercial Anti-Falso-Descuento

1. **Bloqueo automático de `ListPrice` inflados en Marketplace 3P**: Descarta automáticamente vendedores externos que inflan artificialmente el precio de lista (p. ej. S/ 59,999 o descuentos >= 80% no respaldados por caída real en `docs/history.json`).
2. **Clasificación `✅ 1P Oficial` vs `🏪 Marketplace 3P`**: Identifica inventario oficial y *cross-listing* corporativo (Intercorp / Falabella).
3. **Barrido cada hora (`0 * * * *`)**: Ejecutado gratis 24/7 mediante GitHub Actions (`.github/workflows/scrape-deals.yml`).

> **Nota sobre Ripley (`simple.ripley.com.pe`)**: Actualmente protege sus endpoints con Cloudflare anti-bot (HTTP 403 / Turnstile); `scraper/stores/ripley.py` lo detecta y omite limpiamente sin violar controles de acceso.
