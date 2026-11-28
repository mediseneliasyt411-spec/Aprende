"""Vercel (Python): recomienda la siguiente lección a partir del progreso que manda la página.
No guarda nada en el servidor: recibe el progreso (JSON) en cada petición."""
import json
from http.server import BaseHTTPRequestHandler
from urllib.parse import parse_qs, urlparse

LECCIONES = ["var", "if", "for", "fn", "lst", "exc", "oop", "rec", "big", "ds"]
LENGUAJES = ["py", "java", "js"]


class Recomendador:
    """Analiza las notas de cada lección y decide qué estudiar después."""

    def __init__(self, progreso, lang):
        self.lang = lang if lang in LENGUAJES else "py"
        self.progreso = progreso if isinstance(progreso, dict) else {}

    def nota(self, leccion):
        v = self.progreso.get(f"{self.lang}-{leccion}")
        return v if isinstance(v, (int, float)) and not isinstance(v, bool) else None

    def recomendar(self):
        for l in LECCIONES:
            if self.nota(l) is None:
                return {"lang": self.lang, "leccion": l, "motivo": "Es la siguiente lección de tu ruta."}
        peor = min(LECCIONES, key=self.nota)
        if self.nota(peor) < 3:
            return {"lang": self.lang, "leccion": peor,
                    "motivo": f"Sacaste {self.nota(peor)} de 3. Repásala para reforzar."}
        return {"lang": self.lang, "leccion": "examen", "motivo": "Completaste todo con 3 de 3. ¡Hora del examen final!"}


class handler(BaseHTTPRequestHandler):
    def _responder(self, obj, codigo=200):
        datos = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(codigo)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(datos)

    def do_POST(self):
        lang = parse_qs(urlparse(self.path).query).get("lang", ["py"])[0]
        try:
            n = min(int(self.headers.get("Content-Length", 0)), 50_000)
            progreso = json.loads(self.rfile.read(n).decode("utf-8", "replace") or "{}")
        except (ValueError, TypeError):
            self._responder({"error": "JSON inválido"}, 400)
            return
        self._responder(Recomendador(progreso, lang).recomendar())

    def do_GET(self):
        self._responder({"error": "Usa POST con tu progreso en JSON"}, 405)
