"""Interval local fallback. Python 3.10+, standard library only."""
import json
import os
import re
import time
from functools import lru_cache
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import build_opener, HTTPRedirectHandler


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


@lru_cache(maxsize=256)
def fetch(url, bucket):
    with build_opener(NoRedirect).open(url, timeout=8) as response:
        data = json.loads(response.read(2_000_000))
    if not isinstance(data, dict):
        raise ValueError()
    return data


def lookup(kind, imdb, tmdb=None):
    result = {"type": kind, "imdb": imdb, "region": "IN", "errors": {}}
    errors = result["errors"]

    def provider(name, url, env, field):
        token = os.getenv(env, "").strip()
        if not token:
            errors[name] = "not_configured"
            return {}
        try:
            return fetch(url + "?" + urlencode({field: token}), int(time.time() // 600))
        except HTTPError as exc:
            errors[name] = exc.code
        except (OSError, ValueError):
            errors[name] = "unavailable"
        return {}

    data = provider("mdblist", f"https://api.mdblist.com/imdb/{kind}/{imdb}/",
                    "MDBLIST_API_KEY", "apikey")
    if data:
        result["metadata"] = {k: data[k] for k in (
            "title", "year", "released", "description", "runtime", "poster",
            "backdrop", "ratings", "genres", "ids", "status", "trailer"
        ) if k in data}
    ids = data.get("ids")
    tmdb = tmdb or (ids.get("tmdb") if isinstance(ids, dict) else None)
    if not re.fullmatch(r"[1-9][0-9]{0,9}", str(tmdb)):
        errors["justwatch"] = "missing_tmdb_id"
        return result
    url = ("https://apis.justwatch.com/contentpartner/v2/content/offers/"
           f"object_type/{kind}/id_type/tmdb/id/{tmdb}/locale/en_IN")
    jw = provider("justwatch", url, "JUSTWATCH_PARTNER_TOKEN", "token")
    if jw:
        path = jw.get("full_path") or ""
        if jw.get("imdb_id") and jw["imdb_id"] != imdb:
            errors["justwatch"] = "title_mismatch"
        elif not isinstance(path, str) or not path.startswith("/in/"):
            errors["justwatch"] = "missing_india_link"
        else:
            result["justwatch"] = {"source": "JustWatch", "url": "https://www.justwatch.com" + path,
                "offers": jw.get("offers", []), "title": jw.get("title"),
                "year": jw.get("original_release_year"), "runtime": jw.get("runtime")}
    return result


def route(path):
    if path == "/health":
        return 200, {"status": "ok"}
    match = re.fullmatch(r"/v1/(movie|show)/(tt[0-9]{7,10})(?:/([1-9][0-9]{0,9}))?", path)
    if not match:
        return 404, {"error": "Expected /v1/movie|show/IMDB_ID[/TMDB_ID]"}
    data = lookup(*match.groups())
    return (200 if data.get("metadata") or data.get("justwatch") else 503), data


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_GET(self):
        status, data = route(self.path)
        body = json.dumps(data).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)


if __name__ == "__main__":
    ThreadingHTTPServer(("127.0.0.1", 8765), Handler).serve_forever()
