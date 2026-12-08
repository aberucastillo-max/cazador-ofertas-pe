"""Ripley Peru adapter.

Note: simple.ripley.com.pe is currently protected by a Cloudflare anti-bot challenge
("Just a moment..." / HTTP 403 on automated requests). Per ethical scraping and
security guidelines, we do not attempt to bypass Cloudflare challenges.
This module checks whether the endpoint is directly accessible and skips gracefully
if gated by Cloudflare.
"""

import urllib.request
import urllib.error
from typing import List, Dict, Any


def fetch_ripley(min_discount: int = 60) -> List[Dict[str, Any]]:
    """Attempt to reach Ripley Peru; skip cleanly if Cloudflare challenge is active."""
    url = "https://simple.ripley.com.pe/api/v2/products"
    req = urllib.request.Request(
        url,
        headers={
            "User-Agent": (
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            ),
            "Accept": "application/json",
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            if resp.status == 200:
                print("[Ripley] Endpoint accessible (not expected under Cloudflare).")
    except urllib.error.HTTPError as exc:
        print(f"[Ripley] Skipped: protected by anti-bot / HTTP {exc.code} (Cloudflare). No bypass attempted.")
    except Exception as exc:
        print(f"[Ripley] Skipped: {exc}")
    return []
