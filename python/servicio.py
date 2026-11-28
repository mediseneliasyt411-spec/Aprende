"""Servicio Python de Kit: ejecuta código Python y analiza el progreso de los usuarios.
Uso: python servicio.py [puerto] [carpeta_datos]"""
import glob
import json
import os
import re
import subprocess
import sys
import tempfile
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

LECCIONES = ["var", "if", "for", "fn", "lst", "exc", "oop", "rec", "big", "ds"]
LENGUAJES = ["py", "java", "js"]


def limpiar(usuario):
    return re.sub(r"[^a-z0-9_-]", "", usuario.lower())[:30]


class EjecutorPython:
    """Ejecuta código Python en un proceso aparte, con tiempo máximo."""
    TIEMPO_MAX = 5
    LIMITE = 10_000

    def ejecutar(self, codigo):
        inicio = time.time()
        with tempfile.TemporaryDirectory() as carpeta:
            ruta = os.path.join(carpeta, "main.py")
            with open(ruta, "w", encoding="utf-8") as f:
                f.write(codigo)
            try:
                p = subprocess.run([sys.executable, "-I", ruta], capture_output=True, timeout=self.TIEMPO_MAX,
                                   cwd=carpeta, env={**os.environ, "PYTHONIOENCODING": "utf-8"})
                salida = p.stdout.decode("utf-8", "replace")
                error = p.stderr.decode("utf-8", "replace").replace(carpeta + os.sep, "")
                ok = p.returncode == 0
            except subprocess.TimeoutExpired:
                salida, error, ok = "", "Tiempo agotado: ¿hay un ciclo infinito?", False
        return {"ok": ok, "salida": salida[:self.LIMITE], "error": error.strip()[:self.LIMITE],
                "ms": int((time.time() - inicio) * 1000)}


class Estadisticas:
    """Lee el progreso guardado por Java y calcula ranking y recomendaciones."""

    def __init__(self, carpeta):
        self.carpeta = carpeta

    def _cargar(self):
        datos = {}
        for ruta in glob.glob(os.path.join(self.carpeta, "progreso_*.json")):
            nombre = os.path.basename(ruta)[len("progreso_"):-len(".json")]
            try:
                with open(ruta, encoding="utf-8") as f:
                    contenido = json.load(f)
                if isinstance(contenido, dict):
                    datos[nombre] = contenido
            except (OSError, ValueError):
                pass
        return datos

    @staticmethod
    def _xp(progreso):
        try:
            return int(progreso.get("_xp", 0))
        except (TypeError, ValueError):
            return 0

    @staticmethod
    def rango(xp):
        return "Aprendiz" if xp < 100 else "Programador" if xp < 300 else "Ingeniero" if xp < 600 else "Maestro"

    def ranking(self):
        filas = []
        for usuario, p in self._cargar().items():
            xp = self._xp(p)
            lecciones = sum(1 for g in LENGUAJES for l in LECCIONES if f"{g}-{l}" in p)
            filas.append({"usuario": usuario, "xp": xp, "rango": self.rango(xp), "lecciones": lecciones})
        return sorted(filas, key=lambda f: -f["xp"])[:20]

    def recomendar(self, usuario, lang):
        lang = lang if lang in LENGUAJES else "py"
        p = self._cargar().get(usuario, {})
        notas = {}
        for l in LECCIONES:
            v = p.get(f"{lang}-{l}")
            notas[l] = v if isinstance(v, (int, float)) else None
        for l in LECCIONES:
            if notas[l] is None:
                return {"lang": lang, "leccion": l, "motivo": "Es la siguiente lección de tu ruta."}
        peor = min(LECCIONES, key=lambda l: notas[l])
        if notas[peor] < 3:
            return {"lang": lang, "leccion": peor, "motivo": f"Sacaste {notas[peor]} de 3. Repásala para reforzar."}
        return {"lang": lang, "leccion": "examen", "motivo": "Completaste todo con 3 de 3. ¡Hora del examen final!"}


class Manejador(BaseHTTPRequestHandler):
    ejecutor = EjecutorPython()
    stats = None

    def _responder(self, obj, codigo=200):
        datos = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(codigo)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(datos)))
        self.end_headers()
        self.wfile.write(datos)

    def do_GET(self):
        url = urlparse(self.path)
        q = parse_qs(url.query)
        if url.path == "/salud":
            self._responder({"ok": True})
        elif url.path == "/ranking":
            self._responder(self.stats.ranking())
        elif url.path == "/recomendar":
            self._responder(self.stats.recomendar(limpiar(q.get("usuario", [""])[0]), q.get("lang", ["py"])[0]))
        else:
            self._responder({"error": "no existe"}, 404)

    def do_POST(self):
        if urlparse(self.path).path != "/ejecutar":
            self._responder({"error": "no existe"}, 404)
            return
        n = min(int(self.headers.get("Content-Length", 0)), 100_000)
        codigo = self.rfile.read(n).decode("utf-8", "replace")
        self._responder(self.ejecutor.ejecutar(codigo))

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    puerto = int(sys.argv[1]) if len(sys.argv) > 1 else 5001
    Manejador.stats = Estadisticas(sys.argv[2] if len(sys.argv) > 2 else "datos")
    print(f"Python escuchando en 127.0.0.1:{puerto}", flush=True)
    ThreadingHTTPServer(("127.0.0.1", puerto), Manejador).serve_forever()
