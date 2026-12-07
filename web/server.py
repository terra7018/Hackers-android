import os
import shutil
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit


ROOT = Path(__file__).resolve().parent
APK_PATH = Path(os.environ.get("APK_PATH", "/home/ubuntu/hackers-app-data/hackers.apk"))
ROUTES = {
    "/": ("index.html", "text/html; charset=utf-8"),
    "/style.css": ("style.css", "text/css; charset=utf-8"),
    "/app.js": ("app.js", "text/javascript; charset=utf-8"),
    "/manifest.webmanifest": ("manifest.webmanifest", "application/manifest+json"),
    "/icon.svg": ("icon.svg", "image/svg+xml"),
    "/icon-192.png": ("icon-192.png", "image/png"),
    "/icon-512.png": ("icon-512.png", "image/png"),
}
CSP = (
    "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self'; "
    "manifest-src 'self'; connect-src https://hacker-news.firebaseio.com; "
    "base-uri 'none'; form-action 'none'; frame-ancestors 'none'"
)


class HackersHandler(BaseHTTPRequestHandler):
    timeout = 30

    def do_GET(self):
        self.serve_file(include_body=True)

    def do_HEAD(self):
        self.serve_file(include_body=False)

    def serve_file(self, include_body):
        route = urlsplit(self.path).path
        download = route == "/hackers.apk"
        if download:
            path, content_type = APK_PATH, "application/vnd.android.package-archive"
        elif route in ROUTES:
            name, content_type = ROUTES[route]
            path = ROOT / name
        else:
            self.send_error(404)
            return

        try:
            source = path.open("rb")
        except OSError:
            self.send_error(404, "Android download unavailable" if download else "Not found")
            return

        with source:
            self.send_response(200)
            self.send_header("Content-Type", content_type)
            self.send_header("Content-Length", str(os.fstat(source.fileno()).st_size))
            self.send_header("Content-Security-Policy", CSP)
            self.send_header("X-Content-Type-Options", "nosniff")
            self.send_header("Cache-Control", "no-cache")
            if download:
                self.send_header("Content-Disposition", 'attachment; filename="hackers.apk"')
            self.end_headers()
            if include_body:
                try:
                    shutil.copyfileobj(source, self.wfile)
                except (BrokenPipeError, ConnectionResetError):
                    pass


if __name__ == "__main__":
    port = int(os.environ.get("PORT", "3000"))
    with ThreadingHTTPServer(("0.0.0.0", port), HackersHandler) as server:
        print(f"Hackers listening on port {port}", flush=True)
        server.serve_forever()
