package edu.computodistribuido.ads.servidor;

import edu.computodistribuido.ads.genes.CargadorGenes;
import edu.computodistribuido.ads.genes.ResultadoGen;
import edu.computodistribuido.ads.protocolo.CodigoContenido;
import edu.computodistribuido.ads.protocolo.Fabrica;
import edu.computodistribuido.ads.protocolo.Mensaje;
import edu.computodistribuido.ads.protocolo.Servicio;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Atiende un folio solo si tiene el gen de ese Código de Contenido.
 * El ACK confirma participación. Calcula la huella menor cuando se
 * alcanza el mínimo. Si una compañera desaparece, la de huella menor
 * clona hasta recuperar la disponibilidad observada, sin pasar la meta.
 */
public final class NucleoServidor {
    static final long ACK_MS = 40L;
    static final long DECISION_MS = 500L;
    static final long RESPALDO_MS = 2200L;
    static final long PRESENCIA_MS = 1500L;
    static final long VIDA_MS = 5000L;
    static final long EVAL_MS = 400L;
    static final long CLON_MS = 700L;
    static final long RESERVA_MS = 8000L;
    static final long BARRIDO_MS = 2000L;

    public interface Salida {
        void enviar(Mensaje mensaje);

        void nota(String texto);

        void estado(String texto);

        void disponibilidad(String texto);
    }

    public interface Lanzador {
        void lanzar(Clonador.Pedido pedido) throws Exception;
    }

    private static final class GenGuardado {
        final CargadorGenes.GenCargado cargado;

        GenGuardado(CargadorGenes.GenCargado cargado) {
            this.cargado = cargado;
        }
    }

    private static final class Caso {
        final Mensaje solicitud;
        final String folio;
        final String servicio;
        final int minAck;
        final TreeSet<String> huellas = new TreeSet<String>();
        final Set<String> origenes = ConcurrentHashMap.newKeySet();
        boolean yoParticipe;
        boolean cerrado;
        ScheduledFuture<?> decision;
        ScheduledFuture<?> respaldo;

        Caso(Mensaje solicitud, String folio, String servicio, int minAck) {
            this.solicitud = solicitud;
            this.folio = folio;
            this.servicio = servicio;
            this.minAck = minAck;
        }
    }

    private static final class Par {
        final String id;
        String huella = "";
        String servicios = "";
        String rol = "";
        long cuando;

        Par(String id) {
            this.id = id;
        }
    }

    private final String id;
    private final String huella;
    private final Path genesDir;
    private final String nodoDial;
    private final int meta;
    private final long graciaMs;
    private final long inicio = System.currentTimeMillis();
    private final Salida salida;
    private final Lanzador lanzador;
    private final Object candado = new Object();
    private final Map<String, GenGuardado> genes = new LinkedHashMap<String, GenGuardado>();
    private final Map<String, Caso> casos = new LinkedHashMap<String, Caso>();
    private final Map<String, Par> pares = new LinkedHashMap<String, Par>();
    private final Map<String, Integer> nivel = new LinkedHashMap<String, Integer>();
    private final Map<String, Long> reservaHasta = new LinkedHashMap<String, Long>();
    private final Map<String, String> clonEsperado = new LinkedHashMap<String, String>();
    private final Map<String, String> ultimoAviso = new LinkedHashMap<String, String>();
    private final Set<String> cederClon = ConcurrentHashMap.newKeySet();
    private final Set<String> conocidos = ConcurrentHashMap.newKeySet();
    private final AtomicInteger vistas = new AtomicInteger();
    private final AtomicInteger acks = new AtomicInteger();
    private final AtomicInteger respuestas = new AtomicInteger();
    private final AtomicInteger cedidas = new AtomicInteger();
    private final AtomicInteger calculos = new AtomicInteger();
    private final ScheduledExecutorService reloj;
    private volatile boolean silenciarAck;
    private volatile String nodoId = "";
    private int turnoClon;

    public NucleoServidor(String id, String huella, Path genesDir, String nodoDial, int meta, long graciaMs,
                          Salida salida, Lanzador lanzador) {
        this.id = id;
        this.huella = huella;
        this.genesDir = genesDir == null ? Paths.get("genes") : genesDir;
        this.nodoDial = nodoDial == null ? "" : nodoDial;
        this.meta = meta < 1 ? 1 : meta;
        this.graciaMs = Math.max(0L, graciaMs);
        this.salida = salida;
        this.lanzador = lanzador;
        this.reloj = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread hilo = new Thread(r, "ads-gen-" + id);
            hilo.setDaemon(true);
            return hilo;
        });
    }

    public int getSolicitudesVistas() {
        return vistas.get();
    }

    public int getAcksEmitidos() {
        return acks.get();
    }

    public int getRespuestasEmitidas() {
        return respuestas.get();
    }

    public int getCedidas() {
        return cedidas.get();
    }

    public int getCalculos() {
        return calculos.get();
    }

    public void setSilenciarAck(boolean valor) {
        this.silenciarAck = valor;
        pintarDisponibilidad();
        salida.nota(valor ? "ACK en silencio. Esta célula no entra a los eventos." : "Vuelvo a confirmar eventos.");
    }

    public boolean isSilenciarAck() {
        return silenciarAck;
    }

    public String resumenGenes() {
        synchronized (candado) {
            return textoGenes();
        }
    }

    public String versionDe(String servicio) {
        synchronized (candado) {
            GenGuardado guardado = genes.get(servicio);
            return guardado == null ? "" : guardado.cargado.version;
        }
    }

    public void cargarInicial(String spec) {
        if (spec == null || spec.trim().isEmpty()) {
            return;
        }
        for (String parte : spec.split(",")) {
            String limpio = parte.trim();
            if (limpio.isEmpty()) {
                continue;
            }
            int separador = limpio.indexOf(':');
            if (separador <= 0 || separador == limpio.length() - 1) {
                throw new IllegalArgumentException("Gen mal formado: " + limpio + ". Use SUMA:1.0");
            }
            String servicio = limpio.substring(0, separador).trim().toUpperCase();
            String version = limpio.substring(separador + 1).trim();
            try {
                altaLocal(servicio, version, "", false);
            } catch (Exception ex) {
                throw new IllegalStateException(ex.getMessage(), ex);
            }
        }
    }

    public void alConectar(String nodo) {
        this.nodoId = nodo == null ? "" : nodo;
        salida.estado("Conectada a " + this.nodoId + ".");
        salida.nota("Huella " + huella + " · nodo " + this.nodoId + " · genes " + resumenOVacio());
        anunciar();
        pintarDisponibilidad();
        reloj.scheduleAtFixedRate(this::anunciar, PRESENCIA_MS, PRESENCIA_MS, TimeUnit.MILLISECONDS);
        reloj.scheduleAtFixedRate(this::barrer, BARRIDO_MS, BARRIDO_MS, TimeUnit.MILLISECONDS);
    }

    public void alDato(Mensaje mensaje) {
        CodigoContenido codigo = CodigoContenido.desde(mensaje.get("cc"));
        if (codigo == null) {
            return;
        }
        if (codigo == CodigoContenido.PRESENCE) {
            anotarPresencia(mensaje);
            return;
        }
        if (codigo == CodigoContenido.WITHDRAW) {
            retirar(mensaje);
            return;
        }
        if (codigo == CodigoContenido.NODE_BEACON) {
            return;
        }
        if (codigo == CodigoContenido.GENE_ALTA || codigo == CodigoContenido.GENE_BAJA
                || codigo == CodigoContenido.GENE_MOD) {
            if (id.equals(mensaje.get("destino"))) {
                aplicarGen(codigo, mensaje);
            }
            return;
        }
        if (codigo == CodigoContenido.CLONE_AVISO) {
            verClonAjeno(mensaje);
            return;
        }
        if (codigo == CodigoContenido.EVENT_FIN) {
            if (!mensaje.get("folio").isEmpty() && !id.equals(mensaje.get("origen"))) {
                salida.nota("EVENTO " + mensaje.get("folio") + " " + mensaje.get("fase")
                        + " por " + mensaje.get("origen") + ".");
            }
            return;
        }
        if (!codigo.esOperacion()) {
            return;
        }
        String servicio = codigo.servicio();
        if (!tengo(servicio)) {
            if (codigo.esSolicitud()) {
                salida.nota("Ignoro " + codigo.name() + " folio " + mensaje.get("folio") + "; no tengo ese gen.");
            }
            return;
        }
        if (codigo.esSolicitud()) {
            vistas.incrementAndGet();
            abrir(mensaje, servicio);
            return;
        }
        if (codigo.esAck()) {
            anotarAck(mensaje);
            return;
        }
        if (codigo.esRespuesta()) {
            cerrarPorRespuesta(mensaje);
        }
    }

    public void forzarEvaluacion() {
        List<String> servicios;
        synchronized (candado) {
            servicios = new ArrayList<String>(genes.keySet());
        }
        for (String servicio : servicios) {
            considerar(servicio);
        }
    }

    public void cerrar() {
        reloj.shutdownNow();
        synchronized (candado) {
            for (GenGuardado guardado : genes.values()) {
                guardado.cargado.cerrar();
            }
            genes.clear();
        }
    }

    private void abrir(Mensaje solicitud, String servicio) {
        String folio = solicitud.get("folio");
        if (folio.isEmpty()) {
            salida.nota("Ignoro " + solicitud.get("cc") + " sin folio.");
            return;
        }
        if (silenciarAck) {
            salida.nota("ACK silenciado. No participo en el folio " + folio + ".");
            return;
        }
        int minAck = solicitud.getEntero("minack", 1);
        if (minAck < 1) {
            minAck = 1;
        }
        synchronized (candado) {
            if (casos.containsKey(folio)) {
                return;
            }
            Caso caso = new Caso(solicitud, folio, servicio, minAck);
            casos.put(folio, caso);
            salida.nota("EVENTO " + folio + " INICIO " + solicitud.get("cc")
                    + " " + solicitud.get("op1") + " , " + solicitud.get("op2")
                    + " · mín. ACK " + minAck + " · huella origen " + solicitud.get("huella"));
            salida.estado("Vi el folio " + folio + ". Preparo ACK.");
            final String folioFinal = folio;
            reloj.schedule(() -> confirmar(folioFinal), ACK_MS, TimeUnit.MILLISECONDS);
        }
    }

    private void confirmar(String folio) {
        Caso caso;
        Mensaje ack;
        synchronized (candado) {
            caso = casos.get(folio);
            if (caso == null || caso.cerrado || caso.yoParticipe) {
                return;
            }
            caso.yoParticipe = true;
            caso.huellas.add(huella);
            caso.origenes.add(id);
            ack = base(ackDe(caso.servicio), caso);
            ack.con("fase", "ACK");
            ack.con("trayectoria", camino(caso.solicitud.get("trayectoria"), huella));
            caso.decision = reloj.schedule(() -> decidir(folio), DECISION_MS, TimeUnit.MILLISECONDS);
        }
        acks.incrementAndGet();
        salida.nota("EVENTO " + folio + " ACK · huella " + huella + ".");
        salida.enviar(ack);
    }

    private void anotarAck(Mensaje mensaje) {
        String folio = mensaje.get("folio");
        String huellaAjena = mensaje.get("huella");
        if (folio.isEmpty() || huellaAjena.isEmpty() || huella.equals(huellaAjena)) {
            return;
        }
        synchronized (candado) {
            Caso caso = casos.get(folio);
            if (caso == null || caso.cerrado) {
                return;
            }
            caso.huellas.add(huellaAjena);
            if (!mensaje.get("origen").isEmpty()) {
                caso.origenes.add(mensaje.get("origen"));
            }
        }
        salida.nota(mensaje.get("origen") + " confirmó el folio " + folio + " (huella " + huellaAjena + ").");
    }

    private void decidir(String folio) {
        Mensaje respuesta = null;
        String texto = null;
        boolean ceder = false;
        synchronized (candado) {
            Caso caso = casos.get(folio);
            if (caso == null || caso.cerrado) {
                return;
            }
            if (caso.huellas.size() < caso.minAck) {
                caso.cerrado = true;
                salida.nota("EVENTO " + folio + " no aceptado. ACK " + caso.huellas.size()
                        + "/" + caso.minAck + ". No calculo.");
                salida.estado("Folio " + folio + " sin mínimo de ACK.");
                return;
            }
            String ganadora = caso.huellas.first();
            if (!huella.equals(ganadora)) {
                ceder = true;
                cedidas.incrementAndGet();
                salida.nota("No calculo el folio " + folio + ": atiende la huella " + ganadora + ".");
                salida.estado("Cedí el folio " + folio + ".");
                programarRespaldo(caso);
                return;
            }
            caso.cerrado = true;
            respuesta = construir(caso);
            texto = describir(caso.solicitud, respuesta);
        }
        if (ceder || respuesta == null) {
            return;
        }
        salida.enviar(respuesta);
        respuestas.incrementAndGet();
        salida.nota("EVENTO " + folio + " PROCESAMIENTO " + texto);
        salida.estado(texto);
    }

    private void programarRespaldo(Caso caso) {
        List<String> orden = new ArrayList<String>(caso.huellas);
        int indice = orden.indexOf(huella);
        if (indice <= 0) {
            return;
        }
        long espera = RESPALDO_MS + (indice * 250L);
        String folio = caso.folio;
        caso.respaldo = reloj.schedule(() -> respaldar(folio), espera, TimeUnit.MILLISECONDS);
    }

    private void respaldar(String folio) {
        Mensaje respuesta;
        String texto;
        synchronized (candado) {
            Caso caso = casos.get(folio);
            if (caso == null || caso.cerrado) {
                return;
            }
            if (caso.huellas.size() < caso.minAck) {
                caso.cerrado = true;
                return;
            }
            caso.cerrado = true;
            respuesta = construir(caso);
            texto = describir(caso.solicitud, respuesta);
        }
        salida.enviar(respuesta);
        respuestas.incrementAndGet();
        salida.nota("EVENTO " + folio + " PROCESAMIENTO por respaldo. " + texto);
        salida.estado("Respaldo: " + texto);
    }

    private void cerrarPorRespuesta(Mensaje mensaje) {
        String folio = mensaje.get("folio");
        if (folio.isEmpty() || huella.equals(mensaje.get("huella"))) {
            return;
        }
        synchronized (candado) {
            Caso caso = casos.get(folio);
            if (caso == null) {
                return;
            }
            caso.cerrado = true;
            cancelar(caso.decision);
            cancelar(caso.respaldo);
        }
        salida.nota("Vi " + mensaje.get("cc") + " de " + mensaje.get("origen") + " para el folio " + folio + ".");
    }

    private Mensaje construir(Caso caso) {
        Mensaje respuesta = base(respuestaDe(caso.servicio), caso);
        respuesta.con("fase", "PROCESO");
        respuesta.con("trayectoria", camino(caso.solicitud.get("trayectoria"), huella));
        GenGuardado guardado;
        synchronized (candado) {
            guardado = genes.get(caso.servicio);
        }
        if (guardado == null) {
            return respuesta.con("res", "").con("estado", "ERROR").con("detalle", "El gen ya no está activo.");
        }
        try {
            calculos.incrementAndGet();
            ResultadoGen resultado = guardado.cargado.gen.calcular(caso.solicitud.get("op1"), caso.solicitud.get("op2"));
            respuesta.con("gen", guardado.cargado.version);
            if (resultado != null && resultado.exito) {
                respuesta.con("res", resultado.valor).con("estado", "OK").con("detalle", resultado.detalle);
            } else {
                String detalle = resultado == null ? "El gen no contestó." : resultado.detalle;
                respuesta.con("res", "").con("estado", "ERROR").con("detalle", detalle);
            }
        } catch (RuntimeException ex) {
            respuesta.con("res", "").con("estado", "ERROR").con("detalle", "El gen falló.");
        }
        return respuesta;
    }

    private static String describir(Mensaje solicitud, Mensaje respuesta) {
        String base = solicitud.get("op1") + " , " + solicitud.get("op2");
        if ("OK".equals(respuesta.get("estado"))) {
            return base + " = " + respuesta.get("res") + " · " + respuesta.get("detalle");
        }
        return base + " → " + respuesta.get("detalle");
    }

    private void aplicarGen(CodigoContenido codigo, Mensaje mensaje) {
        String servicio = mensaje.get("servicio").trim().toUpperCase();
        String version = mensaje.get("gen").trim();
        String folio = mensaje.get("folio");
        try {
            if (codigo == CodigoContenido.GENE_BAJA) {
                bajaLocal(servicio, folio);
            } else if (codigo == CodigoContenido.GENE_MOD || tengo(servicio)) {
                modLocal(servicio, version, folio);
            } else {
                altaLocal(servicio, version, folio, true);
            }
            responderGen(mensaje, "OK", "Gen actualizado.");
        } catch (Exception ex) {
            String detalle = ex.getMessage() == null ? "No pude cambiar el gen." : ex.getMessage();
            salida.nota(detalle);
            responderGen(mensaje, "ERROR", detalle);
        }
        anunciar();
        pintarDisponibilidad();
    }

    private void altaLocal(String servicio, String version, String folio, boolean anunciarNota) throws Exception {
        CargadorGenes.GenCargado cargado = CargadorGenes.cargar(genesDir, servicio, version);
        GenGuardado previo;
        synchronized (candado) {
            previo = genes.put(servicio, new GenGuardado(cargado));
        }
        if (previo != null) {
            previo.cargado.cerrar();
        }
        if (anunciarNota) {
            salida.nota("CARGUÉ " + servicio + " " + version + " desde disco (" + cargado.clase + ")"
                    + (folio.isEmpty() ? "." : " · folio " + folio + "."));
            salida.estado("Gen " + servicio + " " + version + " en memoria.");
        }
    }

    private void bajaLocal(String servicio, String folio) {
        GenGuardado previo;
        synchronized (candado) {
            previo = genes.remove(servicio);
        }
        if (previo == null) {
            throw new IllegalStateException("No tengo activo " + servicio + ".");
        }
        previo.cargado.cerrar();
        salida.nota("DESCARGUÉ " + servicio + (folio.isEmpty() ? "." : " · folio " + folio + "."));
        salida.estado("Sin el gen " + servicio + ".");
    }

    private void modLocal(String servicio, String version, String folio) throws Exception {
        GenGuardado previo;
        synchronized (candado) {
            previo = genes.get(servicio);
        }
        String anterior = previo == null ? "(ninguna)" : previo.cargado.version;
        if (previo != null) {
            bajaLocal(servicio, "");
        }
        altaLocal(servicio, version, "", false);
        salida.nota("SUSTITUÍ " + servicio + " " + anterior + " por " + version
                + " desde disco" + (folio.isEmpty() ? "." : " · folio " + folio + "."));
        salida.estado("Gen " + servicio + " " + version + " en memoria.");
    }

    private void responderGen(Mensaje pedido, String estado, String detalle) {
        Mensaje ok = Fabrica.dato(CodigoContenido.GENE_OK.name())
                .con("origen", id)
                .con("huella", huella)
                .con("destino", pedido.get("origen"))
                .con("folio", pedido.get("folio"))
                .con("fase", "FIN")
                .con("servicio", pedido.get("servicio"))
                .con("gen", pedido.get("gen"))
                .con("rol", rolActual())
                .con("nodo", nodoId)
                .con("estado", estado)
                .con("detalle", detalle);
        salida.enviar(ok);
    }

    private void anotarPresencia(Mensaje mensaje) {
        String origen = mensaje.get("origen");
        if (origen.isEmpty() || origen.equals(id)) {
            return;
        }
        List<String> serviciosClon = new ArrayList<String>();
        synchronized (candado) {
            Par par = pares.get(origen);
            if (par == null) {
                par = new Par(origen);
                pares.put(origen, par);
            }
            par.huella = mensaje.get("huella");
            par.servicios = mensaje.get("servicio");
            par.rol = mensaje.get("rol");
            par.cuando = System.currentTimeMillis();
            for (String servicio : new ArrayList<String>(genes.keySet())) {
                if (ofrece(par.servicios, servicio)) {
                    subirNivel(servicio, contar(servicio));
                }
            }
            if (clonEsperado.containsKey(origen)) {
                String servicioClon = clonEsperado.remove(origen);
                reservaHasta.remove(servicioClon);
                serviciosClon.add(servicioClon);
            }
        }
        for (String parte : mensaje.get("servicio").split(",")) {
            String nombre = nombreServicio(parte);
            if (!nombre.isEmpty() && !conocidos.contains(origen + "|" + nombre) && tengo(nombre)) {
                conocidos.add(origen + "|" + nombre);
                salida.nota("También está " + origen + " para " + nombre + ".");
            }
        }
        for (String servicio : serviciosClon) {
            int vivos = contarFuera(servicio);
            int techo = techo(servicio);
            avisar(servicio, servicio + " " + vivos + "/" + techo + " (meta " + meta + "). Detengo la clonación.");
            pintarDisponibilidad();
        }
    }

    private void retirar(Mensaje mensaje) {
        String origen = mensaje.get("origen");
        if (origen.isEmpty() || origen.equals(id)) {
            return;
        }
        List<String> afectados = new ArrayList<String>();
        synchronized (candado) {
            Par par = pares.remove(origen);
            if (par == null) {
                return;
            }
            for (String servicio : new ArrayList<String>(genes.keySet())) {
                if (ofrece(par.servicios, servicio) || ofrece(mensaje.get("servicio"), servicio)) {
                    afectados.add(servicio);
                }
            }
        }
        for (String servicio : serviciosDeTexto(mensaje.get("servicio") + "," + serviciosAfectados(afectados))) {
            conocidos.remove(origen + "|" + servicio);
        }
        if (!afectados.isEmpty()) {
            salida.nota(origen + " salió. Reviso la disponibilidad.");
        }
        for (String servicio : afectados) {
            reloj.schedule(() -> considerar(servicio), EVAL_MS, TimeUnit.MILLISECONDS);
        }
    }

    private static String serviciosAfectados(List<String> servicios) {
        StringBuilder sb = new StringBuilder();
        for (String servicio : servicios) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(servicio);
        }
        return sb.toString();
    }

    private void verClonAjeno(Mensaje mensaje) {
        if (id.equals(mensaje.get("origen"))) {
            return;
        }
        String servicio = mensaje.get("servicio");
        if (!tengo(servicio)) {
            return;
        }
        String huellaAjena = mensaje.get("huella");
        if (!huellaAjena.isEmpty() && huellaAjena.compareTo(huella) < 0) {
            cederClon.add(servicio);
            synchronized (candado) {
                reservaHasta.put(servicio, System.currentTimeMillis() + RESERVA_MS);
            }
            salida.nota(mensaje.get("origen") + " (huella menor) ya clona " + servicio + ".");
        }
    }

    private void barrer() {
        if (System.currentTimeMillis() - inicio < graciaMs) {
            return;
        }
        List<String> servicios;
        List<String> vencidos = new ArrayList<String>();
        synchronized (candado) {
            servicios = new ArrayList<String>(genes.keySet());
            long ahora = System.currentTimeMillis();
            List<String> muertos = new ArrayList<String>();
            for (Par par : pares.values()) {
                if (ahora - par.cuando > VIDA_MS) {
                    muertos.add(par.id);
                }
            }
            for (String muerto : muertos) {
                Par par = pares.remove(muerto);
                if (par != null) {
                    vencidos.add(par.servicios);
                }
            }
        }
        for (String servicio : servicios) {
            considerar(servicio);
        }
        if (!vencidos.isEmpty()) {
            salida.nota("Dejé de ver una presencia. Reviso si hay que reponer.");
        }
    }

    private void considerar(String servicio) {
        if (System.currentTimeMillis() - inicio < graciaMs || !tengo(servicio)) {
            return;
        }
        int vivos = contarFuera(servicio);
        int techo;
        boolean reservado;
        boolean menor;
        synchronized (candado) {
            subirNivel(servicio, vivos);
            techo = techo(servicio);
            reservado = reservaVigente(servicio);
            menor = soyLaMenor(servicio);
            if (vivos >= techo) {
                avisar(servicio, servicio + " " + vivos + "/" + techo + " (meta " + meta + "). No clono.");
                pintarDisponibilidad();
                return;
            }
            if (reservado || !menor) {
                pintarDisponibilidad();
                return;
            }
            reservaHasta.put(servicio, System.currentTimeMillis() + RESERVA_MS);
        }
        avisar(servicio, servicio + " bajó a " + vivos + "/" + techo + ". Falta capacidad. Preparo un clon.");
        String version = versionDe(servicio);
        String nuevoId = Servicio.prefijoId(servicio) + "-c" + ThreadLocalRandom.current().nextInt(1000, 10000);
        Mensaje aviso = Fabrica.dato(CodigoContenido.CLONE_AVISO.name())
                .con("origen", id)
                .con("huella", huella)
                .con("servicio", servicio)
                .con("gen", version)
                .con("rol", "SERVIDOR")
                .con("nodo", nodoId)
                .con("fase", "INICIO")
                .con("detalle", nuevoId)
                .con("folio", "C" + nuevoId);
        salida.enviar(aviso);
        reloj.schedule(() -> materializar(servicio, version, nuevoId, techo), CLON_MS, TimeUnit.MILLISECONDS);
    }

    private void materializar(String servicio, String version, String nuevoId, int techo) {
        boolean seguir;
        synchronized (candado) {
            if (cederClon.remove(servicio) || !tengo(servicio) || !soyLaMenor(servicio) || contar(servicio) >= techo) {
                reservaHasta.remove(servicio);
                avisar(servicio, servicio + " " + contar(servicio) + "/" + techo + ". Detengo la clonación.");
                seguir = false;
            } else {
                clonEsperado.put(nuevoId, servicio);
                reservaHasta.put(servicio, System.currentTimeMillis() + RESERVA_MS);
                seguir = true;
            }
        }
        if (!seguir) {
            pintarDisponibilidad();
            return;
        }
        int x = 80 + (turnoClon % 6) * 36;
        int y = 80 + (turnoClon % 8) * 28;
        turnoClon++;
        Clonador.Pedido pedido = new Clonador.Pedido(
                nuevoId,
                servicio + ":" + version,
                nodoDial,
                meta,
                genesDir.toAbsolutePath(),
                Paths.get("").toAbsolutePath(),
                x,
                y);
        try {
            lanzador.lanzar(pedido);
            salida.nota("CLONO " + nuevoId + " con gen " + servicio + " " + version + ".");
            salida.estado("Cloné " + nuevoId + ".");
        } catch (Exception ex) {
            synchronized (candado) {
                clonEsperado.remove(nuevoId);
                reservaHasta.remove(servicio);
            }
            String detalle = ex.getMessage() == null ? "No pude arrancar el clon." : ex.getMessage();
            salida.nota("No pude clonar " + servicio + ": " + detalle);
        }
        pintarDisponibilidad();
    }

    private void subirNivel(String servicio, int vivos) {
        int actual = nivel.containsKey(servicio) ? nivel.get(servicio) : 0;
        int siguiente = Math.min(meta, Math.max(actual, vivos));
        nivel.put(servicio, siguiente);
    }

    private int techo(String servicio) {
        Integer valor = nivel.get(servicio);
        if (valor == null || valor < 1) {
            return 1;
        }
        return valor;
    }

    private boolean reservaVigente(String servicio) {
        Long hasta = reservaHasta.get(servicio);
        return hasta != null && System.currentTimeMillis() < hasta;
    }

    private boolean soyLaMenor(String servicio) {
        String menor = huella;
        long ahora = System.currentTimeMillis();
        for (Par par : pares.values()) {
            if (ahora - par.cuando > VIDA_MS || !ofrece(par.servicios, servicio)) {
                continue;
            }
            if (!par.huella.isEmpty() && par.huella.compareTo(menor) < 0) {
                menor = par.huella;
            }
        }
        return huella.equals(menor);
    }

    private int contarFuera(String servicio) {
        synchronized (candado) {
            return contar(servicio);
        }
    }

    private int contar(String servicio) {
        int total = tengo(servicio) ? 1 : 0;
        long ahora = System.currentTimeMillis();
        for (Par par : pares.values()) {
            if (par.id.equals(id) || ahora - par.cuando > VIDA_MS) {
                continue;
            }
            if (ofrece(par.servicios, servicio)) {
                total++;
            }
        }
        return total;
    }

    private boolean tengo(String servicio) {
        synchronized (candado) {
            return genes.containsKey(servicio);
        }
    }

    static boolean ofrece(String texto, String servicio) {
        if (texto == null || servicio == null || servicio.isEmpty()) {
            return false;
        }
        for (String parte : texto.split(",")) {
            if (servicio.equalsIgnoreCase(nombreServicio(parte))) {
                return true;
            }
        }
        return false;
    }

    private static String nombreServicio(String parte) {
        if (parte == null) {
            return "";
        }
        String limpio = parte.trim();
        int separador = limpio.indexOf(':');
        if (separador >= 0) {
            limpio = limpio.substring(0, separador).trim();
        }
        return limpio.toUpperCase();
    }

    private static List<String> serviciosDeTexto(String texto) {
        List<String> lista = new ArrayList<String>();
        if (texto == null) {
            return lista;
        }
        for (String parte : texto.split(",")) {
            String nombre = nombreServicio(parte);
            if (!nombre.isEmpty() && !lista.contains(nombre)) {
                lista.add(nombre);
            }
        }
        return lista;
    }

    private void anunciar() {
        String servicios = resumenOVacio();
        if ("(ninguno)".equals(servicios)) {
            servicios = "";
        }
        Mensaje presencia = Fabrica.dato(CodigoContenido.PRESENCE.name())
                .con("origen", id)
                .con("huella", huella)
                .con("rol", rolActual())
                .con("servicio", servicios)
                .con("nodo", nodoId)
                .con("fase", "");
        try {
            salida.enviar(presencia);
        } catch (RuntimeException ex) {
            salida.nota("No pude anunciar presencia: " + ex.getMessage());
        }
    }

    private String rolActual() {
        synchronized (candado) {
            return genes.isEmpty() ? "LIBRE" : "SERVIDOR";
        }
    }

    private String resumenOVacio() {
        String texto = resumenGenes();
        return texto.isEmpty() ? "(ninguno)" : texto;
    }

    private String textoGenes() {
        StringBuilder sb = new StringBuilder();
        for (GenGuardado guardado : genes.values()) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(guardado.cargado.servicio).append(':').append(guardado.cargado.version);
        }
        return sb.toString();
    }

    private void pintarDisponibilidad() {
        StringBuilder sb = new StringBuilder();
        synchronized (candado) {
            if (genes.isEmpty()) {
                sb.append("Sin genes");
            }
            for (GenGuardado guardado : genes.values()) {
                if (sb.length() > 0) {
                    sb.append("   ");
                }
                String servicio = guardado.cargado.servicio;
                int vivos = contar(servicio);
                int techo = Math.max(techo(servicio), vivos);
                sb.append(servicio).append(' ').append(guardado.cargado.version);
                sb.append("  ·  disp ").append(vivos).append('/').append(techo);
            }
        }
        if (silenciarAck) {
            sb.append("  ·  ACK en silencio");
        }
        salida.disponibilidad(sb.toString());
    }

    private void avisar(String servicio, String texto) {
        boolean cambio;
        synchronized (candado) {
            cambio = !texto.equals(ultimoAviso.put(servicio, texto));
        }
        if (cambio) {
            salida.nota(texto);
        }
    }

    private Mensaje base(CodigoContenido codigo, Caso caso) {
        return Fabrica.dato(codigo.name())
                .con("ref", caso.solicitud.get("id"))
                .con("folio", caso.folio)
                .con("origen", id)
                .con("huella", huella)
                .con("servicio", caso.servicio)
                .con("gen", versionDe(caso.servicio))
                .con("rol", "SERVIDOR")
                .con("nodo", nodoId)
                .con("op1", caso.solicitud.get("op1"))
                .con("op2", caso.solicitud.get("op2"))
                .con("minack", Integer.toString(caso.minAck))
                .con("trayectoria", caso.solicitud.get("trayectoria"));
    }

    private static CodigoContenido ackDe(String servicio) {
        Servicio conocido = Servicio.porNombre(servicio);
        if (conocido == null) {
            throw new IllegalStateException("Servicio sin código: " + servicio);
        }
        return conocido.ack();
    }

    private static CodigoContenido respuestaDe(String servicio) {
        Servicio conocido = Servicio.porNombre(servicio);
        if (conocido == null) {
            throw new IllegalStateException("Servicio sin código: " + servicio);
        }
        return conocido.respuesta();
    }

    private static String camino(String previo, String paso) {
        if (previo == null || previo.isEmpty()) {
            return paso;
        }
        return previo + ">" + paso;
    }

    private static void cancelar(ScheduledFuture<?> futuro) {
        if (futuro != null) {
            futuro.cancel(false);
        }
    }
}
