import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;

/** Guarda el progreso de cada usuario en un archivo JSON dentro de datos/. */
public class AlmacenProgreso {
    private final Path carpeta;

    public AlmacenProgreso(Path carpeta) throws IOException {
        this.carpeta = carpeta;
        Files.createDirectories(carpeta);
    }

    /** Deja solo letras minúsculas, números, guion y guion bajo (evita rutas peligrosas). */
    public static String limpiar(String usuario) {
        if (usuario == null) return "";
        String s = Normalizer.normalize(usuario, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase().replaceAll("[^a-z0-9_-]", "");
        return s.length() > 30 ? s.substring(0, 30) : s;
    }

    private Path ruta(String usuario) {
        return carpeta.resolve("progreso_" + limpiar(usuario) + ".json");
    }

    public String leer(String usuario) throws IOException {
        Path p = ruta(usuario);
        return Files.exists(p) ? Files.readString(p) : "{}";
    }

    public void guardar(String usuario, String json) throws IOException {
        Files.writeString(ruta(usuario), json);
    }
}
