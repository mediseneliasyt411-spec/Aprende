# Kit: plataforma web para aprender a programar (Java + Python)

![CI](https://github.com/TU_USUARIO/TU_REPO/actions/workflows/ci.yml/badge.svg)

**Demo en línea (Vercel):** https://TU_PROYECTO.vercel.app

## Publicar en Vercel
1. Sube el proyecto a GitHub (repositorio nuevo):
   ```
   git init
   git add .
   git commit -m "Proyecto final: Kit"
   git branch -M main
   git remote add origin https://github.com/TU_USUARIO/TU_REPO.git
   git push -u origin main
   ```
2. En https://vercel.com: **Add New → Project → Import** tu repositorio → *Framework Preset*: **Other** → **Deploy**.
   No hace falta comando de build: `vercel.json` ya indica que la página está en `public/`.
3. Vercel te da una URL como `tu-proyecto.vercel.app`.

### Qué funciona en Vercel y qué no
| | En Vercel (en línea) | Versión local (`iniciar.bat` / `iniciar.sh`) |
|---|---|---|
| Lecciones, quizzes, examen, puntos | Sí | Sí |
| Retos en **JavaScript** | Sí (en tu navegador) | Sí |
| Retos en **Python** | Sí, en tu navegador con Pyodide (la primera vez descarga ~10 MB) | Sí, ejecutados por el servicio Python |
| Retos en **Java** | No: Vercel no tiene runtime de Java | Sí, compilados por el servidor Java |
| Recomendación de lección | Sí, con una **función Python** de Vercel (`api/recomendar.py`) | Sí, servicio Python |
| Usuarios con progreso en el servidor y ranking | No (el progreso se guarda en tu navegador) | Sí |

Vercel solo ejecuta páginas estáticas y funciones en Node, Python, Go y Ruby; **no ejecuta servidores Java**.
Para tener Java también en línea habría que usar otro servicio que acepte Docker (Render, Railway o Fly.io).
No se incluye porque ejecutar código ajeno en un servidor público necesita aislamiento (contenedores) y es un riesgo si se hace mal.
Por eso el código Python se ejecuta en el navegador y no en el servidor de Vercel.

## Cómo ejecutarlo
Requisitos: **JDK 11 o superior** (con `javac`) y **Python 3.8 o superior** en el PATH.

- Windows: doble clic en `iniciar.bat`
- Mac / Linux: `./iniciar.sh`

Se abre el navegador en http://localhost:8080 (si no, entra tú). Para detenerlo: `Ctrl+C`.
Puerto distinto: `./iniciar.sh 9000`.

## Arquitectura
```
Navegador (public/index.html: HTML + CSS + JavaScript)
      |  HTTP  (127.0.0.1:8080)
      v
Servidor.java ──────────── AlmacenProgreso.java ──> datos/progreso_<usuario>.json
      |   \
      |    └── EjecutorJava.java   compila y ejecuta código Java (javax.tools + proceso aparte, 5 s máx.)
      |  HTTP  (127.0.0.1:5001)
      v
python/servicio.py ─ EjecutorPython   ejecuta código Python (proceso aparte, 5 s máx.)
                   └ Estadisticas     ranking y recomendación leyendo datos/*.json
```
El código en JavaScript se ejecuta en el navegador dentro de un Web Worker (con límite de 3 s).

## Qué hace cada lenguaje
| Java (servidor) | Python (servicio) |
|---|---|
| Servidor HTTP (`com.sun.net.httpserver`) y rutas de la API | Ejecuta el código Python que escribe el usuario |
| Sirve la página y guarda el progreso por usuario | Calcula el ranking con el progreso de todos |
| Compila y ejecuta el código Java del usuario | Recomienda la siguiente lección (análisis de notas) |
| Arranca y supervisa el servicio de Python | |

## Conceptos de POO
| Concepto | Java | Python |
|---|---|---|
| Encapsulamiento | `AlmacenProgreso`, `ClientePython`, `EjecutorJava` (atributos privados) | `EjecutorPython`, `Estadisticas` |
| Abstracción / responsabilidad única | Cada clase tiene una tarea | Cada clase tiene una tarea |
| Composición | `Servidor` usa `ClientePython`, `EjecutorJava` y `AlmacenProgreso` | `Manejador` usa `EjecutorPython` y `Estadisticas` |
| Manejo de excepciones | `try/catch` en rutas, compilación y procesos | `try/except` en lectura de JSON y tiempo límite |

## API del servidor
| Ruta | Qué hace |
|---|---|
| `GET /` | La página web |
| `GET /api/salud` | Indica si hay Python y JDK |
| `POST /api/ejecutar?lang=py\|java` | Ejecuta el programa del cuerpo y regresa salida y errores |
| `GET/PUT /api/progreso?usuario=` | Lee o guarda el progreso (JSON) |
| `GET /api/ranking` | Ranking calculado por Python |
| `GET /api/recomendar?usuario=&lang=` | Lección recomendada por Python |

## Seguridad (importante)
Este sitio **ejecuta código que escribe el usuario**. Está pensado para correr en **tu computadora**:
- Solo escucha en `127.0.0.1` (nadie más en la red puede entrar).
- Las peticiones que modifican algo exigen la cabecera `X-Kit` y un `Host` local, para que otra página abierta en tu navegador no pueda usar el servidor.
- Cada programa corre en un proceso aparte con tiempo máximo de 5 s, pero **no es un sandbox completo**.
- **No lo publiques en internet tal cual.** Para eso habría que usar contenedores (Docker) o un servicio de ejecución aislada.

## Estructura
```
public/index.html           la página (Kit, el zorro tutor): la sirven Java en local y Vercel en línea
api/                        funciones Python para Vercel (salud, recomendar)
vercel.json                 configuración de Vercel
.github/workflows/ci.yml    pruebas automáticas (compila Java y prueba el servidor)
iniciar.bat / iniciar.sh    arrancan todo
src/                        Java: Servidor, EjecutorJava, ClientePython, AlmacenProgreso
python/servicio.py          Python: EjecutorPython, Estadisticas, Manejador
datos/                      progreso de los usuarios (JSON)
```

## Ideas para mejorar
- Base de datos (SQLite o MySQL) en lugar de archivos JSON.
- Inicio de sesión con contraseña.
- Ejecutar el código dentro de contenedores Docker para publicarlo con seguridad.
- Más lenguajes (C++, C#) y más lecciones.
