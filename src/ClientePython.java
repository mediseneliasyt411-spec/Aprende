import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Paths;
import java.time.Duration;

/** Arranca el servicio de Python y le manda peticiones HTTP (Java -> Python). */
public class ClientePython {
    public static final int PUERTO = 5001;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private Process proceso;
    private boolean activo = false;

    public boolean iniciar() {
        for (String cmd : new String[]{"python3", "python", "py"}) {
            try {
                Process prueba = new ProcessBuilder(cmd, "--version").redirectErrorStream(true).start();
                prueba.getInputStream().readAllBytes();
                if (prueba.waitFor() != 0) continue;

                ProcessBuilder pb = new ProcessBuilder(cmd, Paths.get("python", "servicio.py").toString(),
                        String.valueOf(PUERTO), "datos");
                pb.inheritIO();
                pb.environment().put("PYTHONIOENCODING", "utf-8");
                proceso = pb.start();
                Runtime.getRuntime().addShutdownHook(new Thread(() -> proceso.destroy()));

                for (int i = 0; i < 30; i++) {          // espera hasta ~4.5 s a que responda
                    Thread.sleep(150);
                    if (get("/salud") != null) { activo = true; return true; }
                }
                proceso.destroy();
                return false;
            } catch (IOException | InterruptedException e) {
                // probamos el siguiente comando
            }
        }
        return false;
    }

    public boolean isActivo() { return activo; }

    public String get(String ruta) {
        return enviar(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + PUERTO + ruta))
                .timeout(Duration.ofSeconds(5)).build());
    }

    public String post(String ruta, String cuerpo) {
        return enviar(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + PUERTO + ruta))
                .timeout(Duration.ofSeconds(20)).POST(HttpRequest.BodyPublishers.ofString(cuerpo)).build());
    }

    private String enviar(HttpRequest peticion) {
        try {
            HttpResponse<String> r = http.send(peticion, HttpResponse.BodyHandlers.ofString());
            return r.statusCode() == 200 ? r.body() : null;
        } catch (Exception e) {
            return null;
        }
    }
}
