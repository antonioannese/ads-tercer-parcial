package edu.computodistribuido.ads.servidor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/** Arranca otra JVM con la célula de reemplazo. La decisión de clonar no pasa por aquí. */
public final class Clonador {
    public static final class Pedido {
        public final String idNuevo;
        public final String genes;
        public final String nodo;
        public final int meta;
        public final Path genesDir;
        public final Path directorio;
        public final int x;
        public final int y;

        public Pedido(String idNuevo, String genes, String nodo, int meta, Path genesDir, Path directorio, int x, int y) {
            this.idNuevo = idNuevo;
            this.genes = genes;
            this.nodo = nodo;
            this.meta = meta;
            this.genesDir = genesDir;
            this.directorio = directorio;
            this.x = x;
            this.y = y;
        }
    }

    public void lanzar(Pedido pedido) throws IOException {
        List<String> comando = comando(pedido);
        Path log = pedido.directorio.resolve("logs").resolve(pedido.idNuevo + ".log");
        Files.createDirectories(log.getParent());
        ProcessBuilder proceso = new ProcessBuilder(comando);
        proceso.directory(pedido.directorio.toFile());
        proceso.redirectOutput(log.toFile());
        proceso.redirectError(ProcessBuilder.Redirect.appendTo(log.toFile()));
        proceso.start();
    }

    public static List<String> comando(Pedido pedido) {
        Path java = Paths.get(System.getProperty("java.home"), "bin", "java");
        List<String> comando = new ArrayList<String>();
        comando.add(java.toString());
        comando.add("-Xms24m");
        comando.add("-Xmx96m");
        comando.add("-cp");
        comando.add(System.getProperty("java.class.path"));
        comando.add("edu.computodistribuido.ads.servidor.ServidorApp");
        comando.add("--id");
        comando.add(pedido.idNuevo);
        comando.add("--genes");
        comando.add(pedido.genes);
        comando.add("--nodo");
        comando.add(pedido.nodo);
        comando.add("--meta");
        comando.add(Integer.toString(pedido.meta));
        comando.add("--genes-dir");
        comando.add(pedido.genesDir.toAbsolutePath().toString());
        comando.add("--clon");
        comando.add("si");
        comando.add("--x");
        comando.add(Integer.toString(pedido.x));
        comando.add("--y");
        comando.add(Integer.toString(pedido.y));
        comando.add("--ancho");
        comando.add("340");
        comando.add("--alto");
        comando.add("250");
        return comando;
    }
}
