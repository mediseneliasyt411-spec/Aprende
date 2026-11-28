import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import javax.tools.ToolProvider;
import java.awt.Desktop;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;

/** Servidor web de Kit: sirve la página, guarda el progreso y ejecuta código. */
public class Servidor {
    private static final String JSON = "application/json; charset=utf-8";
    private final ClientePython python = new ClientePython();
    private final EjecutorJava ejecutorJava = new EjecutorJava();
    private final AlmacenProgreso almacen;
    private final Path pagina = Paths.get("public", "index.html");

    public Servidor() throws IOException {
        almacen = new AlmacenProgreso(Paths.get("datos"));
    }

    // ---------- utilidades JSON ----------
    public static String texto(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        return sb.append('"').toString();
    }

    public static String resultado(boolean ok, String salida, String error, long ms) {
        return "{\"ok\":" + ok + ",\"salida\":" + texto(salida) + ",\"error\":" + texto(error) + ",\"ms\":" + ms + "}";
    }

    // ---------- manejo de peticiones ----------
    private void manejar(HttpExchange ex) throws IOException {
        try {
            String host = ex.getRequestHeaders().getFirst("Host");
            if (host == null || !(host.startsWith("localhost:") || host.startsWith("127.0.0.1:") || host.startsWith("[::1]:"))) {
                enviar(ex, 403, JSON, "{\"error\":\"host no permitido\"}");
                return;
            }
            String ruta = ex.getRequestURI().getPath(), metodo = ex.getRequestMethod();
            Map<String, String> q = consulta(ex.getRequestURI().getRawQuery());

            if (ruta.equals("/") || ruta.equals("/index.html")) {
                enviar(ex, 200, "text/html; charset=utf-8", Files.readString(pagina));
                return;
            }
            if (!ruta.startsWith("/api/")) { enviar(ex, 404, JSON, "{\"error\":\"no existe\"}"); return; }

            // Defensa contra otras páginas que intenten usar el servidor desde tu navegador (CSRF)
            if (!metodo.equals("GET") && ex.getRequestHeaders().getFirst("X-Kit") == null) {
                enviar(ex, 403, JSON, "{\"error\":\"falta cabecera X-Kit\"}");
                return;
            }

            switch (ruta) {
                case "/api/salud":
                    enviar(ex, 200, JSON, "{\"python\":" + python.isActivo()
                            + ",\"jdk\":" + (ToolProvider.getSystemJavaCompiler() != null) + ",\"persistencia\":true}");
                    break;
                case "/api/ejecutar":
                    enviar(ex, 200, JSON, ejecutar(q.getOrDefault("lang", ""), leerCuerpo(ex)));
                    break;
                case "/api/progreso":
                    progreso(ex, metodo, AlmacenProgreso.limpiar(q.get("usuario")));
                    break;
                case "/api/ranking":
                    proxy(ex, python.get("/ranking"));
                    break;
                case "/api/recomendar":
                    proxy(ex, python.get("/recomendar?usuario="
                            + URLEncoder.encode(AlmacenProgreso.limpiar(q.get("usuario")), StandardCharsets.UTF_8)
                            + "&lang=" + URLEncoder.encode(q.getOrDefault("lang", "py"), StandardCharsets.UTF_8)));
                    break;
                default:
                    enviar(ex, 404, JSON, "{\"error\":\"no existe\"}");
            }
        } catch (Exception e) {
            enviar(ex, 500, JSON, "{\"error\":" + texto(String.valueOf(e.getMessage())) + "}");
        }
    }

    private String ejecutar(String lang, String codigo) {
        if (lang.equals("java")) return ejecutorJava.ejecutar(codigo);
        if (lang.equals("py")) {
            String r = python.isActivo() ? python.post("/ejecutar", codigo) : null;
            return r != null ? r : resultado(false, "", "El servicio de Python no está disponible.", 0);
        }
        return resultado(false, "", "Ese lenguaje no se ejecuta en el servidor.", 0);
    }

    private void progreso(HttpExchange ex, String metodo, String usuario) throws IOException {
        if (usuario.isEmpty()) { enviar(ex, 400, JSON, "{\"error\":\"usuario inválido\"}"); return; }
        if (metodo.equals("GET")) {
            enviar(ex, 200, JSON, almacen.leer(usuario));
        } else {
            String cuerpo = leerCuerpo(ex);
            if (!cuerpo.trim().startsWith("{")) { enviar(ex, 400, JSON, "{\"error\":\"JSON inválido\"}"); return; }
            almacen.guardar(usuario, cuerpo);
            enviar(ex, 200, JSON, "{\"ok\":true}");
        }
    }

    private void proxy(HttpExchange ex, String respuesta) throws IOException {
        if (respuesta == null) enviar(ex, 503, JSON, "{\"error\":\"servicio de Python no disponible\"}");
        else enviar(ex, 200, JSON, respuesta);
    }

    private static String leerCuerpo(HttpExchange ex) throws IOException {
        return new String(ex.getRequestBody().readNBytes(200_000), StandardCharsets.UTF_8);
    }

    private static void enviar(HttpExchange ex, int codigo, String tipo, String cuerpo) throws IOException {
        byte[] datos = cuerpo.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", tipo);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(codigo, datos.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(datos); }
    }

    private static Map<String, String> consulta(String raw) {
        Map<String, String> m = new HashMap<>();
        if (raw == null) return m;
        for (String par : raw.split("&")) {
            int i = par.indexOf('=');
            if (i > 0) m.put(URLDecoder.decode(par.substring(0, i), StandardCharsets.UTF_8),
                             URLDecoder.decode(par.substring(i + 1), StandardCharsets.UTF_8));
        }
        return m;
    }

    // ---------- arranque ----------
    public static void main(String[] args) throws Exception {
        int puerto = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
        Servidor s = new Servidor();
        System.out.println(s.python.iniciar() ? "Servicio Python: activo"
                : "Servicio Python: NO disponible (solo funcionarán Java y JavaScript)");

        HttpServer http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), puerto), 0);
        http.createContext("/", ex -> {
            try { s.manejar(ex); } catch (IOException e) { /* conexión cerrada */ } finally { ex.close(); }
        });
        http.setExecutor(Executors.newFixedThreadPool(8));
        http.start();

        String url = "http://localhost:" + puerto;
        System.out.println("Kit esta listo en " + url + "   (Ctrl+C para detener)");
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE))
                Desktop.getDesktop().browse(URI.create(url));
        } catch (Throwable t) {
            // si no se puede abrir el navegador, el usuario entra manualmente
        }
    }
}
