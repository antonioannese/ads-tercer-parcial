package edu.computodistribuido.ads.cliente;

import edu.computodistribuido.ads.comun.Args;
import edu.computodistribuido.ads.comun.EnlaceCelula;
import edu.computodistribuido.ads.comun.EstiloUI;
import edu.computodistribuido.ads.comun.Huella;
import edu.computodistribuido.ads.comun.Numeros;
import edu.computodistribuido.ads.protocolo.CodigoContenido;
import edu.computodistribuido.ads.protocolo.Fabrica;
import edu.computodistribuido.ads.protocolo.Mensaje;
import edu.computodistribuido.ads.protocolo.Servicio;

import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** Célula GUI. Publica el folio y solo pinta la respuesta de sus propios eventos. */
public final class ClienteApp extends JFrame {
    private final Args args;
    private final String id;
    private final String huella = Huella.nueva();
    private final EnlaceCelula enlace = new EnlaceCelula();
    private final AtomicBoolean conectando = new AtomicBoolean(false);
    private final AtomicInteger vistos = new AtomicInteger();
    private final AtomicInteger ajenos = new AtomicInteger();
    private final Map<String, Evento> eventos = new ConcurrentHashMap<String, Evento>();
    private final Map<String, Set<String>> proveedores = new ConcurrentHashMap<String, Set<String>>();
    private final ScheduledExecutorService reloj = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread hilo = new Thread(r, "ads-gui-tiempo");
        hilo.setDaemon(true);
        return hilo;
    });

    private final JTextField op1 = EstiloUI.campo(6);
    private final JTextField op2 = EstiloUI.campo(6);
    private final JSpinner minAck = new JSpinner(new SpinnerNumberModel(2, 1, 8, 1));
    private final JLabel resultado = EstiloUI.cifra("—", EstiloUI.ACIERTO, 36);
    private final JLabel expresion = EstiloUI.texto("Esperando una operación", true);
    private final JLabel folioLabel = EstiloUI.texto("Folio —", false);
    private final JLabel ackLabel = EstiloUI.texto("ACK —", true);
    private final JLabel ajenosLabel = EstiloUI.texto("Folios ajenos ignorados: 0", true);
    private final JLabel vistosLabel = EstiloUI.cifra("0", EstiloUI.NODO, 18);
    private final JLabel estado = EstiloUI.texto("Desconectada", true);
    private final EstiloUI.Bitacora bitacora;
    private final JButton botonIniciar;
    private final JButton botonDetener;
    private final JButton[] operaciones;
    private volatile boolean querer;
    private volatile String folioVisible = "";
    private volatile String nodoId = "";

    private ClienteApp(Args args) {
        super("Cliente");
        this.args = args;
        this.id = args.obtener("id", "gui-1");
        this.bitacora = new EstiloUI.Bitacora(id);
        Color azul = new Color(31, 78, 121);
        this.botonIniciar = EstiloUI.boton("Iniciar", azul);
        this.botonDetener = EstiloUI.boton("Detener", new Color(90, 98, 110));
        this.operaciones = new JButton[]{
                EstiloUI.boton("+", azul),
                EstiloUI.boton("−", azul),
                EstiloUI.boton("×", azul),
                EstiloUI.boton("÷", azul)
        };
        minAck.setFont(new Font("SansSerif", Font.BOLD, 14));

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setTitle("CLIENTE · " + id);
        getContentPane().setBackground(EstiloUI.FONDO);
        setLayout(new BorderLayout());
        ((JPanel) getContentPane()).setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 0, 8, 0));

        JPanel norte = new JPanel(new BorderLayout());
        norte.setOpaque(false);
        norte.add(EstiloUI.banner("CLIENTE", id + "  ·  huella " + huella, azul), BorderLayout.NORTH);
        add(norte, BorderLayout.NORTH);

        JPanel centro = new JPanel(new BorderLayout(0, 2));
        centro.setOpaque(false);
        centro.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 10, 4, 10));

        JPanel filaVistos = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        filaVistos.setOpaque(false);
        filaVistos.add(EstiloUI.texto("Mensajes vistos", true));
        filaVistos.add(vistosLabel);
        centro.add(filaVistos, BorderLayout.NORTH);

        JPanel cuerpo = new JPanel(new BorderLayout(0, 2));
        cuerpo.setOpaque(false);
        folioLabel.setHorizontalAlignment(JLabel.CENTER);
        ackLabel.setHorizontalAlignment(JLabel.CENTER);
        expresion.setHorizontalAlignment(JLabel.CENTER);
        resultado.setHorizontalAlignment(JLabel.CENTER);
        JPanel fases = new JPanel(new BorderLayout());
        fases.setOpaque(false);
        fases.add(folioLabel, BorderLayout.NORTH);
        fases.add(ackLabel, BorderLayout.CENTER);
        fases.add(expresion, BorderLayout.SOUTH);
        cuerpo.add(fases, BorderLayout.NORTH);
        cuerpo.add(resultado, BorderLayout.CENTER);

        JPanel operandos = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 2));
        operandos.setOpaque(false);
        op1.setText("9");
        op2.setText("4");
        operandos.add(op1);
        operandos.add(op2);
        operandos.add(EstiloUI.texto("Mín. ACK", true));
        operandos.add(minAck);
        cuerpo.add(operandos, BorderLayout.SOUTH);
        centro.add(cuerpo, BorderLayout.CENTER);

        JPanel botones = new JPanel(new BorderLayout());
        botones.setOpaque(false);
        JPanel ops = new JPanel(new FlowLayout(FlowLayout.CENTER, 6, 2));
        ops.setOpaque(false);
        ops.add(operaciones[0]);
        ops.add(operaciones[1]);
        ops.add(operaciones[2]);
        ops.add(operaciones[3]);
        botones.add(ops, BorderLayout.NORTH);
        ajenosLabel.setHorizontalAlignment(JLabel.CENTER);
        botones.add(ajenosLabel, BorderLayout.SOUTH);
        centro.add(botones, BorderLayout.SOUTH);
        add(centro, BorderLayout.CENTER);

        bitacora.getArea().setRows(5);
        JPanel sur = new JPanel(new BorderLayout(0, 4));
        sur.setOpaque(false);
        sur.add(EstiloUI.scroll(bitacora.getArea()), BorderLayout.CENTER);
        estado.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 10, 0, 10));
        sur.add(estado, BorderLayout.NORTH);
        JPanel acciones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        acciones.setOpaque(false);
        botonDetener.setEnabled(false);
        JButton salir = EstiloUI.boton("Salir", new Color(70, 76, 86));
        acciones.add(botonIniciar);
        acciones.add(botonDetener);
        acciones.add(salir);
        sur.add(acciones, BorderLayout.SOUTH);
        add(sur, BorderLayout.SOUTH);

        operaciones[0].addActionListener(e -> enviar(Servicio.SUMA));
        operaciones[1].addActionListener(e -> enviar(Servicio.RESTA));
        operaciones[2].addActionListener(e -> enviar(Servicio.MULTIPLICACION));
        operaciones[3].addActionListener(e -> enviar(Servicio.DIVISION));
        botonIniciar.addActionListener(e -> iniciar());
        botonDetener.addActionListener(e -> detener());
        salir.addActionListener(e -> {
            detener();
            dispose();
            System.exit(0);
        });
        habilitarOperaciones(false);
        EstiloUI.geometria(this, args, 380, 470);
        expresion.setFont(new Font("SansSerif", Font.PLAIN, 13));

        if (args.tiene("nodo")) {
            SwingUtilities.invokeLater(this::iniciar);
        }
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
            JOptionPane.showMessageDialog(this, "Indique --nodo host:puerto", "Cliente", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String host = nodo.substring(0, separador);
        int puerto;
        try {
            puerto = Integer.parseInt(nodo.substring(separador + 1));
        } catch (NumberFormatException ex) {
            conectando.set(false);
            JOptionPane.showMessageDialog(this, "Puerto inválido.", "Cliente", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Thread hilo = new Thread(() -> {
            while (querer && !enlace.estaListo()) {
                try {
                    enlace.conectar(host, puerto, hello(), new EnlaceCelula.Oyente() {
                        @Override
                        public void alListo(String nodo) {
                            nodoId = nodo;
                            SwingUtilities.invokeLater(() -> {
                                estado.setText("Conectada al nodo " + nodo);
                                habilitarOperaciones(true);
                            });
                            bitacora.agregar("En el Campo de Datos del nodo " + nodo + ". Huella " + huella + ".");
                            anunciar();
                            reloj.scheduleAtFixedRate(ClienteApp.this::anunciar, 2, 2, TimeUnit.SECONDS);
                        }

                        @Override
                        public void alDato(Mensaje mensaje) {
                            SwingUtilities.invokeLater(() -> recibir(mensaje));
                        }

                        @Override
                        public void alCierre(String motivo) {
                            bitacora.agregar("Enlace cerrado: " + motivo);
                            SwingUtilities.invokeLater(() -> {
                                if (!enlace.estaListo()) {
                                    estado.setText("Desconectada");
                                    habilitarOperaciones(false);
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
                .con("rol", "GUI")
                .con("id", id)
                .con("huella", huella)
                .con("servicio", "");
    }

    private void anunciar() {
        if (!enlace.estaListo()) {
            return;
        }
        try {
            enlace.enviar(Fabrica.dato(CodigoContenido.PRESENCE.name())
                    .con("origen", id)
                    .con("huella", huella)
                    .con("rol", "GUI")
                    .con("nodo", nodoId)
                    .con("servicio", ""));
        } catch (RuntimeException ignorada) {
            // El siguiente anuncio reintenta.
        }
    }

    private void enviar(Servicio servicio) {
        if (!enlace.estaListo()) {
            JOptionPane.showMessageDialog(this, "Inicie la conexión con el nodo.", "Cliente", JOptionPane.WARNING_MESSAGE);
            return;
        }
        final double a;
        final double b;
        try {
            a = Numeros.parsear(op1.getText());
            b = Numeros.parsear(op2.getText());
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Los operandos deben ser numéricos.", "Cliente", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int minimo = ((Number) minAck.getValue()).intValue();
        String idSolicitud = Huella.nuevoMensaje();
        String folio = "F" + idSolicitud.substring(0, 8);
        Evento evento = new Evento(folio, servicio, minimo, idSolicitud);
        eventos.put(folio, evento);
        folioVisible = folio;
        Mensaje solicitud = Fabrica.dato(servicio.solicitud().name())
                .con("id", idSolicitud)
                .con("folio", folio)
                .con("fase", "INICIO")
                .con("origen", id)
                .con("huella", huella)
                .con("trayectoria", huella)
                .con("servicio", servicio.name())
                .con("rol", "GUI")
                .con("nodo", nodoId)
                .con("op1", Numeros.formatear(a))
                .con("op2", Numeros.formatear(b))
                .con("minack", Integer.toString(minimo));
        try {
            enlace.enviar(solicitud);
        } catch (RuntimeException ex) {
            eventos.remove(folio);
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Cliente", JOptionPane.ERROR_MESSAGE);
            return;
        }
        String texto = Numeros.formatear(a) + " " + servicio.getSimbolo() + " " + Numeros.formatear(b);
        expresion.setText(texto);
        resultado.setForeground(new Color(168, 110, 8));
        resultado.setText("…");
        folioLabel.setText("Inicio · folio " + folio + " · " + servicio.solicitud().name());
        ackLabel.setText("ACK 0 / mín " + minimo + " · huella " + huella);
        bitacora.agregar("EVENTO " + folio + " INICIO " + servicio.solicitud().name()
                + " " + texto + " · mín. ACK " + minimo + " · huella " + huella);
        evento.espera = reloj.schedule(() -> SwingUtilities.invokeLater(() -> vencer(folio)), 6, TimeUnit.SECONDS);
    }

    private void recibir(Mensaje mensaje) {
        vistosLabel.setText(Integer.toString(vistos.incrementAndGet()));
        CodigoContenido codigo = CodigoContenido.desde(mensaje.get("cc"));
        if (codigo == null) {
            return;
        }
        if (codigo == CodigoContenido.PRESENCE) {
            anotarProveedor(mensaje);
            return;
        }
        if (codigo == CodigoContenido.WITHDRAW) {
            for (Set<String> conjunto : proveedores.values()) {
                conjunto.remove(mensaje.get("origen"));
            }
            return;
        }
        boolean mio = FiltroFolio.esMio(eventos.keySet(), mensaje);
        if (!mio) {
            if (codigo.esRespuesta() && !mensaje.get("folio").isEmpty()) {
                int total = ajenos.incrementAndGet();
                ajenosLabel.setText("Folio ajeno ignorado: " + mensaje.get("folio") + "  ·  total " + total);
                bitacora.agregar("Ignoro el folio " + mensaje.get("folio") + ". No es mío.");
            }
            return;
        }
        Evento evento = eventos.get(mensaje.get("folio"));
        if (evento == null) {
            return;
        }
        if (codigo.esAck()) {
            if (!mensaje.get("origen").isEmpty()) {
                evento.acks.add(mensaje.get("origen"));
            }
            if (!mensaje.get("huella").isEmpty()) {
                evento.huellasAck.add(mensaje.get("huella"));
            }
            if (mensaje.get("folio").equals(folioVisible)) {
                pintarAck(evento, "Confirmación");
            }
            bitacora.agregar("EVENTO " + evento.folio + " ACK de " + mensaje.get("origen")
                    + " · huella " + mensaje.get("huella") + " · " + evento.acks.size() + "/" + evento.minAck);
            if (evento.acks.size() >= evento.minAck && evento.respuestaPendiente != null) {
                aceptar(evento, evento.respuestaPendiente);
            }
            return;
        }
        if (codigo.esRespuesta()) {
            if (evento.acks.size() < evento.minAck) {
                evento.respuestaPendiente = mensaje;
                bitacora.agregar("Llegó " + codigo.name() + " del folio " + evento.folio
                        + " antes del mínimo. La guardo.");
                return;
            }
            aceptar(evento, mensaje);
        }
    }

    private void aceptar(Evento evento, Mensaje mensaje) {
        if (!evento.cerrado.compareAndSet(false, true)) {
            bitacora.agregar("Descarto otra respuesta del folio " + evento.folio + ".");
            return;
        }
        if (evento.espera != null) {
            evento.espera.cancel(false);
        }
        evento.respuestaPendiente = null;
        if (evento.folio.equals(folioVisible)) {
            folioLabel.setText("Finalizado · folio " + evento.folio);
            pintarAck(evento, "Finalizado");
            if ("OK".equals(mensaje.get("estado"))) {
                resultado.setForeground(EstiloUI.ACIERTO);
                resultado.setText(mensaje.get("res"));
                expresion.setText(mensaje.get("op1") + " " + evento.servicio.getSimbolo() + " " + mensaje.get("op2")
                        + " = " + mensaje.get("res"));
            } else {
                resultado.setForeground(EstiloUI.ERROR);
                resultado.setText("error");
                expresion.setText(mensaje.get("detalle"));
            }
        }
        bitacora.agregar("EVENTO " + evento.folio + " FINALIZADO "
                + ("OK".equals(mensaje.get("estado")) ? "= " + mensaje.get("res") : mensaje.get("detalle"))
                + " · " + mensaje.get("detalle")
                + " · trayectoria " + mensaje.get("trayectoria")
                + " · ACK " + evento.acks.size() + "/" + evento.minAck);
        try {
            enlace.enviar(Fabrica.dato(CodigoContenido.EVENT_FIN.name())
                    .con("origen", id)
                    .con("huella", huella)
                    .con("folio", evento.folio)
                    .con("fase", "FIN")
                    .con("ref", evento.idSolicitud)
                    .con("servicio", evento.servicio.name())
                    .con("rol", "GUI")
                    .con("nodo", nodoId)
                    .con("estado", mensaje.get("estado"))
                    .con("res", mensaje.get("res"))
                    .con("detalle", "finalizado"));
        } catch (RuntimeException ignorada) {
            bitacora.agregar("No pude publicar el fin del folio " + evento.folio + ".");
        }
    }

    private void vencer(String folio) {
        Evento evento = eventos.get(folio);
        if (evento == null || !evento.cerrado.compareAndSet(false, true)) {
            return;
        }
        if (evento.acks.size() >= evento.minAck && evento.respuestaPendiente != null) {
            evento.cerrado.set(false);
            aceptar(evento, evento.respuestaPendiente);
            return;
        }
        if (!folio.equals(folioVisible)) {
            bitacora.agregar("EVENTO " + folio + " no aceptado. ACK " + evento.acks.size() + "/" + evento.minAck + ".");
            return;
        }
        resultado.setForeground(EstiloUI.ERROR);
        if (evento.acks.size() >= evento.minAck) {
            resultado.setText("sin resp.");
            folioLabel.setText("Finalizado · folio " + folio + " · sin respuesta");
            bitacora.agregar("EVENTO " + folio + " confirmado con ACK " + evento.acks.size()
                    + "/" + evento.minAck + ", pero nadie calculó.");
        } else {
            resultado.setText("no aceptado");
            folioLabel.setText("No aceptado · folio " + folio);
            bitacora.agregar("EVENTO " + folio + " no aceptado. ACK " + evento.acks.size()
                    + "/" + evento.minAck + ". " + textoAusentes(evento));
        }
        pintarAck(evento, evento.acks.size() >= evento.minAck ? "Finalizado" : "No aceptado");
    }

    private void pintarAck(Evento evento, String fase) {
        String camino = huella;
        if (!evento.huellasAck.isEmpty()) {
            camino = huella + ">" + String.join(">", evento.huellasAck);
        }
        ackLabel.setText(fase + " · ACK " + evento.acks.size() + " / mín " + evento.minAck
                + " · " + textoAusentes(evento));
        if (camino.length() > 42) {
            camino = camino.substring(0, 42) + "…";
        }
        ajenosLabel.setText("Trayectoria " + camino);
    }

    private String textoAusentes(Evento evento) {
        Set<String> esperados = proveedores.get(evento.servicio.name());
        if (esperados == null || esperados.isEmpty()) {
            return "sin ausentes conocidos";
        }
        TreeSet<String> faltan = new TreeSet<String>(esperados);
        faltan.removeAll(evento.acks);
        if (faltan.isEmpty()) {
            return "sin ausentes";
        }
        return "ausente " + String.join(", ", faltan);
    }

    private void anotarProveedor(Mensaje mensaje) {
        if (!"SERVIDOR".equals(mensaje.get("rol")) && !"LIBRE".equals(mensaje.get("rol"))) {
            return;
        }
        String origen = mensaje.get("origen");
        if (origen.isEmpty()) {
            return;
        }
        for (Set<String> conjunto : proveedores.values()) {
            conjunto.remove(origen);
        }
        for (String parte : mensaje.get("servicio").split(",")) {
            String nombre = parte.trim();
            int separador = nombre.indexOf(':');
            if (separador >= 0) {
                nombre = nombre.substring(0, separador).trim();
            }
            if (nombre.isEmpty()) {
                continue;
            }
            Set<String> conjunto = proveedores.get(nombre);
            if (conjunto == null) {
                conjunto = ConcurrentHashMap.newKeySet();
                proveedores.put(nombre, conjunto);
            }
            conjunto.add(origen);
        }
    }

    private void habilitarOperaciones(boolean valor) {
        for (JButton boton : operaciones) {
            boton.setEnabled(valor);
        }
        op1.setEnabled(valor);
        op2.setEnabled(valor);
        minAck.setEnabled(valor);
    }

    private void detener() {
        querer = false;
        enlace.close();
        conectando.set(false);
        botonIniciar.setEnabled(true);
        botonDetener.setEnabled(false);
        habilitarOperaciones(false);
        estado.setText("Desconectada");
    }

    private static void dormir() {
        try {
            Thread.sleep(600);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class Evento {
        final String folio;
        final Servicio servicio;
        final int minAck;
        final String idSolicitud;
        final Set<String> acks = ConcurrentHashMap.newKeySet();
        final Set<String> huellasAck = ConcurrentHashMap.newKeySet();
        final AtomicBoolean cerrado = new AtomicBoolean(false);
        volatile Mensaje respuestaPendiente;
        volatile ScheduledFuture<?> espera;

        Evento(String folio, Servicio servicio, int minAck, String idSolicitud) {
            this.folio = folio;
            this.servicio = servicio;
            this.minAck = minAck;
            this.idSolicitud = idSolicitud;
        }
    }

    public static void main(String[] args) {
        EstiloUI.aplicarLookAndFeel();
        SwingUtilities.invokeLater(() -> new ClienteApp(new Args(args)).setVisible(true));
    }
}
