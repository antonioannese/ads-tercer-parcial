package edu.computodistribuido.ads.servidor;

import edu.computodistribuido.ads.comun.Args;
import edu.computodistribuido.ads.comun.EnlaceCelula;
import edu.computodistribuido.ads.comun.EstiloUI;
import edu.computodistribuido.ads.comun.Huella;
import edu.computodistribuido.ads.protocolo.Mensaje;
import edu.computodistribuido.ads.protocolo.Servicio;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.atomic.AtomicBoolean;

/** Célula servidora. Arranca sin lógica aritmética y carga los genes que le pidan. */
public final class ServidorApp extends JFrame {
    private final Args args;
    private final String id;
    private final String huella = Huella.nueva();
    private final Path genesDir;
    private final String nodoDial;
    private final EnlaceCelula enlace = new EnlaceCelula();
    private final AtomicBoolean conectando = new AtomicBoolean(false);
    private final JLabel estado = EstiloUI.texto("Detenida", true);
    private final JLabel disponibilidad = EstiloUI.texto("Sin genes", true);
    private final JButton botonIniciar;
    private final JButton botonDetener;
    private final JCheckBox silencio = new JCheckBox("Silenciar ACK");
    private final EstiloUI.Bitacora bitacora;
    private final NucleoServidor nucleo;
    private volatile boolean querer;

    private ServidorApp(Args args) {
        super("Célula");
        this.args = args;
        this.id = args.obtener("id", "celula-1");
        this.genesDir = Paths.get(args.obtener("genes-dir", "genes")).toAbsolutePath();
        this.nodoDial = args.obtener("nodo", "");
        this.bitacora = new EstiloUI.Bitacora(id);
        Color color = new Color(47, 74, 110);
        this.botonIniciar = EstiloUI.boton("Iniciar", color);
        this.botonDetener = EstiloUI.boton("Detener", new Color(90, 98, 110));
        this.nucleo = new NucleoServidor(
                id,
                huella,
                genesDir,
                nodoDial,
                args.entero("meta", 4),
                args.entero("gracia", 8000),
                salida(),
                new Clonador()::lanzar);
        try {
            nucleo.cargarInicial(args.obtener("genes", ""));
        } catch (RuntimeException ex) {
            JOptionPane.showMessageDialog(null, ex.getMessage(), "Gen", JOptionPane.ERROR_MESSAGE);
        }

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        getContentPane().setBackground(EstiloUI.FONDO);
        setLayout(new BorderLayout());
        ((JPanel) getContentPane()).setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 0, 8, 0));
        refrescarTitulo();

        JPanel norte = new JPanel(new BorderLayout(0, 4));
        norte.setOpaque(false);
        String marca = args.tiene("clon") ? "CLON" : "CÉLULA";
        norte.add(EstiloUI.banner(marca, id + "  ·  huella " + huella, color), BorderLayout.NORTH);
        disponibilidad.setBorder(javax.swing.BorderFactory.createEmptyBorder(2, 10, 0, 10));
        estado.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 10, 2, 10));
        JPanel lineas = new JPanel(new BorderLayout());
        lineas.setOpaque(false);
        lineas.add(disponibilidad, BorderLayout.NORTH);
        lineas.add(estado, BorderLayout.SOUTH);
        norte.add(lineas, BorderLayout.SOUTH);
        add(norte, BorderLayout.NORTH);
        add(EstiloUI.scroll(bitacora.getArea()), BorderLayout.CENTER);

        JPanel sur = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        sur.setOpaque(false);
        botonDetener.setEnabled(false);
        silencio.setOpaque(false);
        silencio.addActionListener(e -> nucleo.setSilenciarAck(silencio.isSelected()));
        sur.add(silencio);
        sur.add(botonIniciar);
        sur.add(botonDetener);
        JButton salir = EstiloUI.boton("Salir", new Color(70, 76, 86));
        sur.add(salir);
        add(sur, BorderLayout.SOUTH);

        botonIniciar.addActionListener(e -> iniciar());
        botonDetener.addActionListener(e -> detener());
        salir.addActionListener(e -> {
            detener();
            dispose();
            System.exit(0);
        });
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                detener();
            }
        });
        EstiloUI.geometria(this, args, 360, 250);
        disponibilidad.setText(textoDisponibilidadInicial());

        if (args.tiene("nodo")) {
            SwingUtilities.invokeLater(this::iniciar);
        }
    }

    private NucleoServidor.Salida salida() {
        return new NucleoServidor.Salida() {
            @Override
            public void enviar(Mensaje mensaje) {
                try {
                    enlace.enviar(mensaje);
                } catch (RuntimeException ex) {
                    bitacora.agregar("No pude publicar: " + ex.getMessage());
                }
            }

            @Override
            public void nota(String texto) {
                bitacora.agregar(texto);
            }

            @Override
            public void estado(String texto) {
                SwingUtilities.invokeLater(() -> ServidorApp.this.estado.setText(texto));
            }

            @Override
            public void disponibilidad(String texto) {
                SwingUtilities.invokeLater(() -> {
                    disponibilidad.setText(texto);
                    refrescarTitulo();
                });
            }
        };
    }

    private void refrescarTitulo() {
        String genes = nucleo.resumenGenes();
        String lema = "SIN GENES";
        if (!genes.isEmpty()) {
            String primero = genes.split(",")[0];
            String nombre = primero.split(":")[0];
            Servicio servicio = Servicio.porNombre(nombre);
            lema = servicio == null ? nombre : servicio.getLema();
        }
        String prefijo = args.tiene("clon") ? "CLON · " : "";
        setTitle(prefijo + lema + " · " + id);
    }

    private String textoDisponibilidadInicial() {
        String genes = nucleo.resumenGenes();
        if (genes.isEmpty()) {
            return "Sin genes. Esperando al gestor.";
        }
        return genes.replace(",", "   ");
    }

    private void iniciar() {
        if (!conectando.compareAndSet(false, true)) {
            return;
        }
        querer = true;
        botonIniciar.setEnabled(false);
        botonDetener.setEnabled(true);
        String nodo = nodoDial;
        int separador = nodo.lastIndexOf(':');
        if (separador <= 0) {
            conectando.set(false);
            botonIniciar.setEnabled(true);
            botonDetener.setEnabled(false);
            JOptionPane.showMessageDialog(this, "Indique --nodo host:puerto", "Célula", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String host = nodo.substring(0, separador);
        int puerto;
        try {
            puerto = Integer.parseInt(nodo.substring(separador + 1));
        } catch (NumberFormatException ex) {
            conectando.set(false);
            JOptionPane.showMessageDialog(this, "Puerto inválido.", "Célula", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Thread hilo = new Thread(() -> {
            while (querer && !enlace.estaListo()) {
                try {
                    enlace.conectar(host, puerto, hello(), new EnlaceCelula.Oyente() {
                        @Override
                        public void alListo(String nodoId) {
                            nucleo.alConectar(nodoId);
                        }

                        @Override
                        public void alDato(Mensaje mensaje) {
                            nucleo.alDato(mensaje);
                        }

                        @Override
                        public void alCierre(String motivo) {
                            bitacora.agregar("Enlace cerrado: " + motivo);
                            SwingUtilities.invokeLater(() -> {
                                if (!enlace.estaListo()) {
                                    estado.setText("Desconectada");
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
        String genes = nucleo.resumenGenes();
        return new Mensaje(Mensaje.HELLO)
                .con("entidad", "CELULA")
                .con("rol", genes.isEmpty() ? "LIBRE" : "SERVIDOR")
                .con("id", id)
                .con("huella", huella)
                .con("servicio", genes);
    }

    private void detener() {
        querer = false;
        enlace.close();
        nucleo.cerrar();
        conectando.set(false);
        botonIniciar.setEnabled(true);
        botonDetener.setEnabled(false);
        estado.setText("Detenida");
    }

    private static void dormir() {
        try {
            Thread.sleep(600);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    public static void main(String[] args) {
        EstiloUI.aplicarLookAndFeel();
        Args argumentos = new Args(args);
        SwingUtilities.invokeLater(() -> new ServidorApp(argumentos).setVisible(true));
    }
}
