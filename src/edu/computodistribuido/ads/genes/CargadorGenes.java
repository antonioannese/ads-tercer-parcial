package edu.computodistribuido.ads.genes;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Localiza un gen en el catálogo, comprueba que el .class esté en disco,
 * lo carga en un class loader propio y valida servicio y versión.
 */
public final class CargadorGenes {
    public static final class Entrada {
        public final String servicio;
        public final String version;
        public final String clase;

        public Entrada(String servicio, String version, String clase) {
            this.servicio = servicio;
            this.version = version;
            this.clase = clase;
        }
    }

    public static final class GenCargado {
        public final GenActivo gen;
        public final URLClassLoader loader;
        public final String clase;
        public final String servicio;
        public final String version;

        GenCargado(GenActivo gen, URLClassLoader loader, String clase, String servicio, String version) {
            this.gen = gen;
            this.loader = loader;
            this.clase = clase;
            this.servicio = servicio;
            this.version = version;
        }

        public void cerrar() {
            try {
                loader.close();
            } catch (IOException ignorada) {
                // La célula ya soltó la referencia. El gen deja de usarse.
            }
        }
    }

    private CargadorGenes() {
    }

    public static List<Entrada> leerCatalogo(Path dir) throws IOException {
        Path catalogo = dir.resolve("catalogo.txt");
        if (!Files.isRegularFile(catalogo)) {
            throw new IOException("No está el catálogo: " + catalogo.toAbsolutePath());
        }
        List<Entrada> entradas = new ArrayList<Entrada>();
        for (String linea : Files.readAllLines(catalogo, StandardCharsets.UTF_8)) {
            String limpia = linea.trim();
            if (limpia.isEmpty() || limpia.startsWith("#")) {
                continue;
            }
            String[] partes = limpia.split("\\|");
            if (partes.length != 3) {
                throw new IOException("Línea de catálogo mal formada: " + limpia);
            }
            entradas.add(new Entrada(partes[0].trim(), partes[1].trim(), partes[2].trim()));
        }
        return entradas;
    }

    public static GenCargado cargar(Path dir, String servicio, String version) throws IOException {
        if (servicio == null || servicio.trim().isEmpty() || version == null || version.trim().isEmpty()) {
            throw new IOException("Servicio o versión vacíos.");
        }
        String buscado = servicio.trim().toUpperCase();
        String ver = version.trim();
        Entrada entrada = null;
        for (Entrada candidata : leerCatalogo(dir)) {
            if (candidata.servicio.equalsIgnoreCase(buscado) && candidata.version.equals(ver)) {
                entrada = candidata;
                break;
            }
        }
        if (entrada == null) {
            throw new IOException("El catálogo no tiene " + buscado + " " + ver + ".");
        }
        Path clases = dir.resolve("clases");
        Path archivo = clases.resolve(entrada.clase.replace('.', '/') + ".class");
        if (!Files.isRegularFile(archivo)) {
            throw new IOException("El gen no está en disco: " + archivo.toAbsolutePath());
        }
        URLClassLoader loader = new URLClassLoader(new URL[]{clases.toUri().toURL()}, GenActivo.class.getClassLoader());
        try {
            Class<?> tipo = Class.forName(entrada.clase, true, loader);
            if (!GenActivo.class.isAssignableFrom(tipo)) {
                throw new IOException(entrada.clase + " no implementa GenActivo.");
            }
            GenActivo gen = (GenActivo) tipo.getDeclaredConstructor().newInstance();
            if (gen.servicio() == null || !buscado.equalsIgnoreCase(gen.servicio())) {
                throw new IOException("El gen dice ser " + gen.servicio() + " y el catálogo pide " + buscado + ".");
            }
            if (gen.version() == null || !ver.equals(gen.version())) {
                throw new IOException("El gen es versión " + gen.version() + " y se pidió " + ver + ".");
            }
            return new GenCargado(gen, loader, entrada.clase, buscado, ver);
        } catch (IOException ex) {
            loader.close();
            throw ex;
        } catch (ReflectiveOperationException ex) {
            loader.close();
            throw new IOException("No pude instanciar " + entrada.clase + ": " + ex.getMessage(), ex);
        }
    }
}
