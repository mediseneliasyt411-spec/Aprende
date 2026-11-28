import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/** Compila y ejecuta código Java del usuario en un proceso aparte, con límite de tiempo. */
public class EjecutorJava {
    private static final int LIMITE = 10_000;

    public String ejecutar(String codigo) {
        long t0 = System.currentTimeMillis();
        JavaCompiler compilador = ToolProvider.getSystemJavaCompiler();
        if (compilador == null)
            return Servidor.resultado(false, "", "Falta el JDK: instala un JDK (no solo el JRE) para ejecutar Java.", 0);
        Path dir = null;
        try {
            dir = Files.createTempDirectory("kit_java");
            Path fuente = dir.resolve("Main.java");
            Files.writeString(fuente, codigo, StandardCharsets.UTF_8);

            ByteArrayOutputStream errores = new ByteArrayOutputStream();
            int rc = compilador.run(null, null, errores, "-encoding", "UTF-8", "-d", dir.toString(), fuente.toString());
            if (rc != 0)
                return Servidor.resultado(false, "", limpiar(errores.toString(StandardCharsets.UTF_8), dir), ms(t0));

            Path out = dir.resolve("out.txt"), err = dir.resolve("err.txt");
            String java = Paths.get(System.getProperty("java.home"), "bin", "java").toString();
            Process p = new ProcessBuilder(java, "-Xmx128m", "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8",
                    "-cp", dir.toString(), "Main")
                    .redirectOutput(out.toFile()).redirectError(err.toFile()).start();

            if (!p.waitFor(5, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return Servidor.resultado(false, leer(out), "Tiempo agotado: ¿hay un ciclo infinito?", ms(t0));
            }
            return Servidor.resultado(p.exitValue() == 0, leer(out), limpiar(leer(err), dir), ms(t0));
        } catch (Exception e) {
            return Servidor.resultado(false, "", "Error interno: " + e.getMessage(), ms(t0));
        } finally {
            borrar(dir);
        }
    }

    private static long ms(long t0) { return System.currentTimeMillis() - t0; }

    private static String leer(Path p) throws Exception {
        String s = Files.exists(p) ? Files.readString(p, StandardCharsets.UTF_8) : "";
        return s.length() > LIMITE ? s.substring(0, LIMITE) + "\n[salida recortada]" : s;
    }

    private static String limpiar(String texto, Path dir) {
        return texto.replace(dir.toString() + File.separator, "").trim();
    }

    private static void borrar(Path dir) {
        if (dir == null) return;
        try (Stream<Path> s = Files.walk(dir)) {
            s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (Exception e) {
            // si no se puede borrar ahora, el sistema limpia la carpeta temporal después
        }
    }
}
