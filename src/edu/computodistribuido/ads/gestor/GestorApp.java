package edu.computodistribuido.ads.gestor;

import edu.computodistribuido.ads.comun.Args;
import edu.computodistribuido.ads.comun.EnlaceCelula;
import edu.computodistribuido.ads.comun.EstiloUI;
import edu.computodistribuido.ads.comun.Huella;
import edu.computodistribuido.ads.genes.CargadorGenes;
import edu.computodistribuido.ads.protocolo.CodigoContenido;
import edu.computodistribuido.ads.protocolo.Fabrica;
import edu.computodistribuido.ads.protocolo.Mensaje;

import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Administración de genes. Se puede cerrar y el Campo de Datos sigue calculando.
 * Solo envía alta, baja o modificación; no ejecuta las operaciones.
 */
public final class GestorApp extends JFrame {
    private static final long VIDA_MS = 8000L;

    private final Args args;
    private final String id;
    private final String huella = Huella.nueva();
    private final Path genesDir;
    private final EnlaceCelula enlace = new EnlaceCelula();
    private final AtomicBoolean conectando = new AtomicBoolean(false);
    private final Object topo = new Object();
    private final Map<String, NodoVisto> nodos = new LinkedHashMap<String, NodoVisto>();
    private final Map<String, CelulaVista> celulas = new LinkedHashMap<String, CelulaVista>();
    private final List<CargadorGenes.Entrada> catalogo = new ArrayList<CargadorGenes.Entrada>();
    private final JTextArea topologia = EstiloUI.area();
    private final JLabel estado = EstiloUI.texto("Desconectado", true);
    private final JComboBox<String> comboCelula = new JComboBox<String>();
    private final JComboBox<String> comboServicio = new JComboBox<String>();
    private final JComboBox<String> comboVersion = new JComboBox<String>();
    private final EstiloUI.Bitacora bitacora;
    private final JButton botonIniciar;
    private final JButton botonDetener;
    private volatile boolean querer;
    private volatile String nodoId = "";

    private GestorApp(Args args) {
        super("Gestor de servicios");
        this.args = args;
        this.id = args.obtener("id", "gestor-1");
        this.genesDir = Paths.get(args.obtener("genes-dir", "genes")).toAbsolutePath();
        this.bitacora = new EstiloUI.Bitacora(id);
        Color color = new Color(72, 52, 120);
        this.botonIniciar = EstiloUI.boton("Iniciar", color);
        this.botonDetener = EstiloUI.boton("Detener", new Color(90, 98, 110));
        cargarCatalogo();

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setTitle("GESTOR · " + id);
        getContentPane().setBackground(EstiloUI.FONDO);
        setLayout(new BorderLayout());
        ((JPanel) getContentPane()).setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 0, 8, 0));

        JPanel norte = new JPanel(new BorderLayout());
        norte.setOpaque(false);
        norte.add(EstiloUI.banner("GESTOR DE SERVICIOS",
                id + "  ·  huella " + huella + "  ·  no calcula", color), BorderLayout.NORTH);
        estado.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 10, 4, 10));
        norte.add(estado, BorderLayout.SOUTH);
        add(norte, BorderLayout.NORTH);

        topologia.setRows(14);
        JScrollPane scrollTopo = EstiloUI.scroll(topologia);
        add(scrollTopo, BorderLayout.CENTER);

        JPanel sur = new JPanel(new BorderLayout(0, 6));
        sur.setOpaque(false);
        JPanel forma = new JPanel(new GridLayout(2, 1, 0, 4));
        forma.setOpaque(false);
        JPanel combos = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        combos.setOpaque(false);
        combos.add(etiqueta("Célula"));
        combos.add(comboCelula);
        combos.add(etiqueta("Servicio"));
        combos.add(comboServicio);
        combos.add(etiqueta("Versión"));
        combos.add(comboVersion);
        JPanel accionesGen = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        accionesGen.setOpaque(false);
        JButton alta = EstiloUI.boton("Alta", new Color(36, 140, 86));
        JButton baja = EstiloUI.boton("Baja", new Color(176, 42, 42));
        JButton modificar = EstiloUI.boton("Modificar", new Color(184, 122, 20));
        accionesGen.add(alta);
        accionesGen.add(baja);
        accionesGen.add(modificar);
        forma.add(combos);
        forma.add(accionesGen);
        sur.add(forma, BorderLayout.NORTH);
        bitacora.getArea().setRows(6);
        sur.add(EstiloUI.scroll(bitacora.getArea()), BorderLayout.CENTER);
        JPanel acciones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        acciones.setOpaque(false);
        botonDetener.setEnabled(false);
        JButton salir = EstiloUI.boton("Salir", new Color(70, 76, 86));
        acciones.add(botonIniciar);
        acciones.add(botonDetener);
        acciones.add(salir);
        sur.add(acciones, BorderLayout.SOUTH);
        add(sur, BorderLayout.SOUTH);

        comboServicio.addActionListener(e -> llenarVersiones());
        alta.addActionListener(e -> ordenar(CodigoContenido.GENE_ALTA));
        baja.addActionListener(e -> ordenar(CodigoContenido.GENE_BAJA));
        modificar.addActionListener(e -> ordenar(CodigoContenido.GENE_MOD));
        botonIniciar.addActionListener(e -> iniciar());
        botonDetener.addActionListener(e -> detener());
        salir.addActionListener(e -> {
            detener();
            dispose();
            System.exit(0);
        });
        comboCelula.setPrototypeDisplayValue("multiplicacion-00");
        pintarTopologia();
        EstiloUI.geometria(this, args, 640, 620);

        javax.swing.Timer refresco = new javax.swing.Timer(1000, e -> pintarTopologia());
        refresco.start();

        if (args.tiene("nodo")) {
            SwingUtilities.invokeLater(this::iniciar);
        }
    }

    private static JLabel etiqueta(String texto) {
        return EstiloUI.texto(texto, true);
    }

    private void cargarCatalogo() {
        catalogo.clear();
        try {
            catalogo.addAll(CargadorGenes.leerCatalogo(genesDir));
        } catch (Exception ex) {
            bitacora.agregar(ex.getMessage());
        }
        TreeSet<String> servicios = new TreeSet<String>();
        for (CargadorGenes.Entrada entrada : catalogo) {
            servicios.add(entrada.servicio);
        }
        comboServicio.setModel(new DefaultComboBoxModel<String>(servicios.toArray(new String[0])));
        llenarVersiones();
    }

    private void llenarVersiones() {
        String servicio = (String) comboServicio.getSelectedItem();
        List<String> versiones = new ArrayList<String>();
        for (CargadorGenes.Entrada entrada : catalogo) {
            if (entrada.servicio.equals(servicio)) {
                versiones.add(entrada.version);
            }
        }
        comboVersion.setModel(new DefaultComboBoxModel<String>(versiones.toArray(new String[0])));
    }

    private void iniciar() {
        if (!conectando.compareAndSet(false, true)) {
            return;
        }
        querer = true;
        botonIniciar.setEnabled(false);
        botonDetener.setEnabled(true);
        String nodo = args.obtener("nodo", "");
        int separador = nodo.lastIndexOf(':');
        if (separador <= 0) {
            conectando.set(false);
            botonIniciar.setEnabled(true);
            botonDetener.setEnabled(false);
            JOptionPane.showMessageDialog(this, "Indique --nodo host:puerto", "Gestor", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String host = nodo.substring(0, separador);
        int puerto;
        try {
            puerto = Integer.parseInt(nodo.substring(separador + 1));
        } catch (NumberFormatException ex) {
            conectando.set(false);
            JOptionPane.showMessageDialog(this, "Puerto inválido.", "Gestor", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Thread hilo = new Thread(() -> {
            while (querer && !enlace.estaListo()) {
                try {
                    enlace.conectar(host, puerto, hello(), new EnlaceCelula.Oyente() {
                        @Override
                        public void alListo(String nodoConectado) {
                            nodoId = nodoConectado;
                            SwingUtilities.invokeLater(() -> estado.setText("Conectado al nodo " + nodoConectado
                                    + ". El sistema no depende de esta ventana."));
                            bitacora.agregar("Escucho la topología por el nodo " + nodoConectado + ".");
                        }

                        @Override
                        public void alDato(Mensaje mensaje) {
                            absorber(mensaje);
                            SwingUtilities.invokeLater(GestorApp.this::pintarTopologia);
                        }

                        @Override
                        public void alCierre(String motivo) {
                            bitacora.agregar("Enlace cerrado: " + motivo);
                            SwingUtilities.invokeLater(() -> {
                                if (!enlace.estaListo()) {
                                    estado.setText("Desconectado");
                                }
                            });
                        }
                    });
                } catch (Exception ex) {
                    if (querer) {
                        bitacora.agregar(ex.getMessage() + " Reintento.");
                        dormir();
                    }
                }
            }
            conectando.set(false);
        }, "conexion-" + id);
        hilo.setDaemon(true);
        hilo.start();
    }

    private Mensaje hello() {
        return new Mensaje(Mensaje.HELLO)
                .con("entidad", "CELULA")
                .con("rol", "GESTOR")
                .con("id", id)
                .con("huella", huella)
                .con("servicio", "");
    }

    private void absorber(Mensaje mensaje) {
        synchronized (topo) {
            absorberDentro(mensaje);
        }
    }

    private void absorberDentro(Mensaje mensaje) {
        CodigoContenido codigo = CodigoContenido.desde(mensaje.get("cc"));
        if (codigo == null) {
            return;
        }
        long ahora = System.currentTimeMillis();
        if (codigo == CodigoContenido.NODE_BEACON) {
            NodoVisto nodo = nodos.get(mensaje.get("origen"));
            if (nodo == null) {
                nodo = new NodoVisto(mensaje.get("origen"));
                nodos.put(nodo.id, nodo);
            }
            nodo.puerto = mensaje.get("puerto");
            nodo.detalle = mensaje.get("detalle");
            nodo.cuando = ahora;
            return;
        }
        if (codigo == CodigoContenido.PRESENCE) {
            if (mensaje.get("origen").isEmpty() || "NODO".equals(mensaje.get("rol"))) {
                return;
            }
            CelulaVista celula = celulas.get(mensaje.get("origen"));
            if (celula == null) {
                celula = new CelulaVista(mensaje.get("origen"));
                celulas.put(celula.id, celula);
            }
            celula.rol = mensaje.get("rol");
            celula.servicios = mensaje.get("servicio");
            celula.huella = mensaje.get("huella");
            celula.nodo = mensaje.get("nodo");
            celula.cuando = ahora;
            return;
        }
        if (codigo == CodigoContenido.WITHDRAW) {
            celulas.remove(mensaje.get("origen"));
            return;
        }
        if (codigo == CodigoContenido.GENE_OK && (id.equals(mensaje.get("destino")) || mensaje.get("destino").isEmpty())) {
            bitacora.agregar(mensaje.get("origen") + " " + mensaje.get("estado") + " "
                    + mensaje.get("servicio") + " " + mensaje.get("gen")
                    + " · folio " + mensaje.get("folio") + " · " + mensaje.get("detalle"));
        }
    }

    private void pintarTopologia() {
        synchronized (topo) {
            pintarDentro();
        }
    }

    private void pintarDentro() {
        long ahora = System.currentTimeMillis();
        nodos.values().removeIf(nodo -> ahora - nodo.cuando > VIDA_MS);
        celulas.values().removeIf(celula -> ahora - celula.cuando > VIDA_MS);
        StringBuilder sb = new StringBuilder();
        sb.append("NODOS\n");
        if (nodos.isEmpty()) {
            sb.append("  (todavía no llega ninguna baliza)\n");
        }
        for (NodoVisto nodo : nodos.values()) {
            sb.append("  ").append(nodo.id);
            if (!nodo.puerto.isEmpty()) {
                sb.append("  puerto ").append(nodo.puerto);
            }
            if (!nodo.detalle.isEmpty()) {
                sb.append("  pares ").append(nodo.detalle);
            }
            sb.append('\n');
        }
        sb.append("\nCÉLULAS\n");
        if (celulas.isEmpty()) {
            sb.append("  (ninguna presencia todavía)\n");
        }
        List<String> instalables = new ArrayList<String>();
        for (CelulaVista celula : celulas.values()) {
            String servicios = celula.servicios == null || celula.servicios.isEmpty() ? "(sin genes)" : celula.servicios;
            sb.append("  ").append(celula.id);
            sb.append("  ").append(celula.rol.isEmpty() ? "-" : celula.rol);
            sb.append("  nodo ").append(celula.nodo.isEmpty() ? "-" : celula.nodo);
            sb.append("  ").append(servicios);
            sb.append("  huella ").append(celula.huella.isEmpty() ? "-" : celula.huella);
            sb.append('\n');
            if ("SERVIDOR".equals(celula.rol) || "LIBRE".equals(celula.rol)) {
                instalables.add(celula.id);
            }
        }
        topologia.setText(sb.toString());
        topologia.setCaretPosition(0);
        List<String> actuales = new ArrayList<String>();
        for (int i = 0; i < comboCelula.getItemCount(); i++) {
            actuales.add(comboCelula.getItemAt(i));
        }
        if (!actuales.equals(instalables)) {
            String seleccion = (String) comboCelula.getSelectedItem();
            comboCelula.setModel(new DefaultComboBoxModel<String>(instalables.toArray(new String[0])));
            if (seleccion != null && instalables.contains(seleccion)) {
                comboCelula.setSelectedItem(seleccion);
            }
        }
    }

    private void ordenar(CodigoContenido codigo) {
        if (!enlace.estaListo()) {
            JOptionPane.showMessageDialog(this, "Conecte el gestor a un nodo.", "Gestor", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String destino = (String) comboCelula.getSelectedItem();
        String servicio = (String) comboServicio.getSelectedItem();
        String version = (String) comboVersion.getSelectedItem();
        if (destino == null || destino.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Elija una célula de la topología.", "Gestor", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (servicio == null || servicio.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Elija un servicio del catálogo.", "Gestor", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String folio = "G" + Huella.nuevoMensaje().substring(0, 8);
        Mensaje orden = Fabrica.dato(codigo.name())
                .con("origen", id)
                .con("huella", huella)
                .con("destino", destino)
                .con("servicio", servicio)
                .con("gen", version == null ? "" : version)
                .con("folio", folio)
                .con("fase", "INICIO")
                .con("rol", "GESTOR")
                .con("nodo", nodoId);
        try {
            enlace.enviar(orden);
        } catch (RuntimeException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Gestor", JOptionPane.ERROR_MESSAGE);
            return;
        }
        bitacora.agregar(codigo.name() + " " + servicio + " " + (version == null ? "" : version)
                + " → " + destino + " · folio " + folio);
    }

    private void detener() {
        querer = false;
        enlace.close();
        conectando.set(false);
        botonIniciar.setEnabled(true);
        botonDetener.setEnabled(false);
        estado.setText("Desconectado");
    }

    private static void dormir() {
        try {
            Thread.sleep(600);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class NodoVisto {
        final String id;
        String puerto = "";
        String detalle = "";
        long cuando;

        NodoVisto(String id) {
            this.id = id;
        }
    }

    private static final class CelulaVista {
        final String id;
        String rol = "";
        String servicios = "";
        String huella = "";
        String nodo = "";
        long cuando;

        CelulaVista(String id) {
            this.id = id;
        }
    }

    public static void main(String[] args) {
        EstiloUI.aplicarLookAndFeel();
        SwingUtilities.invokeLater(() -> new GestorApp(new Args(args)).setVisible(true));
    }
}
