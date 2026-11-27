package edu.computodistribuido.ads.prueba;

import edu.computodistribuido.ads.cliente.FiltroFolio;
import edu.computodistribuido.ads.comun.EnlaceCelula;
import edu.computodistribuido.ads.comun.Huella;
import edu.computodistribuido.ads.genes.CargadorGenes;
import edu.computodistribuido.ads.genes.ResultadoGen;
import edu.computodistribuido.ads.nodo.CampoDatos;
import edu.computodistribuido.ads.protocolo.Fabrica;
import edu.computodistribuido.ads.protocolo.Mensaje;
import edu.computodistribuido.ads.protocolo.Servicio;
import edu.computodistribuido.ads.servidor.Clonador;
import edu.computodistribuido.ads.servidor.NucleoServidor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Ejercita foliado, genes en disco, mínimo de ACK y el freno de la clonación. No abre ventanas. */
public final class PruebaParcial3 {
    public static void main(String[] args) throws Exception {
        int base = args.length > 0 ? Integer.parseInt(args[0]) : 21121;
        Path genes = Paths.get("genes").toAbsolutePath();
        List<CampoDatos> nodos = new ArrayList<CampoDatos>();
        List<Agente> sumas = new ArrayList<Agente>();
        List<Agente> otros = new ArrayList<Agente>();
        Cable gui = null;
        Cable otra = null;
        int fallos = 0;
        try {
            try {
                Class.forName("edu.computodistribuido.ads.gen.SumaV1");
                throw new AssertionError("SumaV1 no debe estar en el programa base.");
            } catch (ClassNotFoundException esperada) {
                System.out.println("El programa base no trae la clase del gen de suma.");
            }

            CargadorGenes.GenCargado suma = CargadorGenes.cargar(genes, "SUMA", "1.0");
            ResultadoGen nueveMasCuatro = suma.gen.calcular("9", "4");
            verificar(nueveMasCuatro.exito && "13".equals(nueveMasCuatro.valor), "el gen de suma no dio 13");
            verificar(nueveMasCuatro.detalle.contains("1.0"), "el detalle no identifica la versión 1.0");
            suma.cerrar();
            System.out.println("Gen SUMA 1.0 cargado desde disco: 9+4=13.");

            for (int i = 1; i <= 4; i++) {
                String id = "n" + i;
                CampoDatos campo = new CampoDatos(id, base + i - 1, pares(base, id), silencio());
                campo.iniciar();
                nodos.add(campo);
            }
            esperar(() -> paresDe(nodos) == 12, 8000, "la malla no se cerró: pares=" + paresDe(nodos));
            System.out.println("Malla completa: cada nodo ve a los otros tres.");

            for (int i = 0; i < 4; i++) {
                sumas.add(new Agente("suma-" + (i + 1), "SUMA:1.0", "127.0.0.1", base + i, genes));
            }
            otros.add(new Agente("multi-1", "MULTIPLICACION:1.0", "127.0.0.1", base, genes));
            otros.add(new Agente("div-1", "DIVISION:1.0", "127.0.0.1", base + 1, genes));
            Agente libre = new Agente("libre-1", "", "127.0.0.1", base, genes);
            otros.add(libre);
            esperar(() -> celulasDe(nodos) >= 7, 4000, "no se conectaron las células: " + celulasDe(nodos));

            gui = new Cable("gui-1", "127.0.0.1", base);
            otra = new Cable("gui-2", "127.0.0.1", base + 2);
            String folio = "F" + Huella.nuevoMensaje().substring(0, 8);
            String sumaId = Huella.nuevoMensaje();
            Mensaje pedido = solicitud(sumaId, folio, Servicio.SUMA, "9", "4", 2);
            gui.enviar(pedido);
            final Cable cliente = gui;
            final Cable segunda = otra;
            esperar(() -> contarFolio(cliente, folio, "SUM_RES") >= 1, 4000, "no llegó SUM_RES");
            esperar(() -> contarFolio(segunda, folio, "SUM_RES") >= 1, 2000, "la otra GUI no vio el broadcast");
            Thread.sleep(1200);
            verificar(contarFolio(cliente, folio, "SUM_RES") == 1, "llegó más de una SUM_RES");
            verificar(contarFolio(cliente, folio, "SUM_ACK") >= 2, "no hubo mínimo de ACK");
            Mensaje respuesta = primeraFolio(cliente, folio, "SUM_RES");
            verificar("13".equals(respuesta.get("res")), "9+4 debía ser 13 y fue " + respuesta.get("res"));
            verificar("OK".equals(respuesta.get("estado")), "estado distinto de OK");
            verificar(folio.equals(respuesta.get("folio")), "la respuesta no trae el folio");
            verificar("PROCESO".equals(respuesta.get("fase")), "la fase no es PROCESO");
            verificar(respuesta.get("detalle").contains("1.0"), "la respuesta no cita el gen");
            Set<String> mios = Collections.singleton(folio);
            verificar(FiltroFolio.esMio(mios, respuesta), "el filtro rechazó el folio propio");
            verificar(!FiltroFolio.esMio(Collections.singleton("FOTRA999"), respuesta), "un folio ajeno pasó el filtro");
            verificar(emitidas(sumas) == 1, "debía responder una sola célula, respondieron " + emitidas(sumas));
            System.out.println("Folio " + folio + " · 9+4=13 · ACK y una sola respuesta. La otra GUI recibe el mensaje y el filtro lo deja fuera.");

            int vistasAntes = sumas.get(0).nucleo.getSolicitudesVistas();
            int duplicadosAntes = duplicados(nodos);
            gui.enviar(pedido);
            Thread.sleep(400);
            verificar(sumas.get(0).nucleo.getSolicitudesVistas() == vistasAntes, "el mismo id se volvió a entregar");
            verificar(duplicados(nodos) > duplicadosAntes, "repetir el id no aumentó los ciclos evitados");
            System.out.println("El mismo id se descartó. Ciclos evitados=" + duplicados(nodos));

            String folioMul = "F" + Huella.nuevoMensaje().substring(0, 8);
            gui.enviar(solicitud(Huella.nuevoMensaje(), folioMul, Servicio.MULTIPLICACION, "8", "7", 1));
            esperar(() -> contarFolio(cliente, folioMul, "MUL_RES") == 1, 4000, "no llegó MUL_RES");
            verificar("56".equals(primeraFolio(cliente, folioMul, "MUL_RES").get("res")), "8×7 debía ser 56");
            System.out.println("Multiplicación 8×7=56 con su propio folio.");

            String folioDiv = "F" + Huella.nuevoMensaje().substring(0, 8);
            gui.enviar(solicitud(Huella.nuevoMensaje(), folioDiv, Servicio.DIVISION, "9", "0", 1));
            esperar(() -> contarFolio(cliente, folioDiv, "DIV_RES") == 1, 4000, "no llegó DIV_RES");
            Mensaje division = primeraFolio(cliente, folioDiv, "DIV_RES");
            verificar("ERROR".equals(division.get("estado")), "división entre cero debía ser ERROR");
            verificar(division.get("detalle").toLowerCase().contains("cero"), "faltó el detalle de división entre cero");
            System.out.println("División entre cero regresa error desde el gen.");

            int calculosAntes = calculos(sumas);
            String folioAlto = "F" + Huella.nuevoMensaje().substring(0, 8);
            gui.enviar(solicitud(Huella.nuevoMensaje(), folioAlto, Servicio.SUMA, "1", "1", 5));
            Thread.sleep(1500);
            verificar(contarFolio(cliente, folioAlto, "SUM_ACK") == 4, "con 4 células debían llegar 4 ACK y llegaron "
                    + contarFolio(cliente, folioAlto, "SUM_ACK"));
            verificar(contarFolio(cliente, folioAlto, "SUM_RES") == 0, "un evento bajo el mínimo no debía calcularse");
            verificar(calculos(sumas) == calculosAntes, "alguien calculó sin alcanzar el mínimo");
            System.out.println("Mínimo 5 con 4 ACK: el evento no se acepta.");

            sumas.get(0).nucleo.setSilenciarAck(true);
            int calculosSilencio = sumas.get(0).nucleo.getCalculos();
            String folioSilencio = "F" + Huella.nuevoMensaje().substring(0, 8);
            gui.enviar(solicitud(Huella.nuevoMensaje(), folioSilencio, Servicio.SUMA, "3", "4", 3));
            esperar(() -> contarFolio(cliente, folioSilencio, "SUM_RES") == 1, 4000, "con 3 ACK el evento debía seguir");
            Thread.sleep(800);
            verificar(contarFolio(cliente, folioSilencio, "SUM_ACK") == 3, "debían quedar 3 ACK, hay "
                    + contarFolio(cliente, folioSilencio, "SUM_ACK"));
            verificar("7".equals(primeraFolio(cliente, folioSilencio, "SUM_RES").get("res")), "3+4 debía ser 7");
            boolean silencioPresente = false;
            synchronized (cliente.datos) {
                for (Mensaje mensaje : cliente.datos) {
                    if ("SUM_ACK".equals(mensaje.get("cc")) && folioSilencio.equals(mensaje.get("folio"))
                            && "suma-1".equals(mensaje.get("origen"))) {
                        silencioPresente = true;
                    }
                }
            }
            verificar(!silencioPresente, "la célula silenciada no debía confirmar");
            verificar(sumas.get(0).nucleo.getCalculos() == calculosSilencio, "la célula en silencio calculó");
            System.out.println("Con suma-1 en silencio el mínimo 3 se cumple y el evento sigue. 3+4=7.");

            gui.enviar(orden("GENE_ALTA", "libre-1", "RESTA", "1.0"));
            esperar(() -> "1.0".equals(libre.nucleo.versionDe("RESTA")), 3000, "libre-1 no cargó RESTA 1.0");
            String folioResta = "F" + Huella.nuevoMensaje().substring(0, 8);
            gui.enviar(solicitud(Huella.nuevoMensaje(), folioResta, Servicio.RESTA, "9", "4", 1));
            esperar(() -> contarFolio(cliente, folioResta, "SUB_RES") == 1, 4000, "la célula que acaba de cargar no restó");
            Mensaje resta = primeraFolio(cliente, folioResta, "SUB_RES");
            verificar("5".equals(resta.get("res")), "9-4 debía ser 5");
            verificar(resta.get("detalle").contains("1.0"), "la resta no salió del gen 1.0");
            System.out.println("libre-1 cargó RESTA 1.0 en memoria y resolvió 9-4=5.");

            gui.enviar(orden("GENE_MOD", "libre-1", "RESTA", "1.1"));
            esperar(() -> "1.1".equals(libre.nucleo.versionDe("RESTA")), 3000, "no sustituyó por RESTA 1.1");
            String folioMod = "F" + Huella.nuevoMensaje().substring(0, 8);
            gui.enviar(solicitud(Huella.nuevoMensaje(), folioMod, Servicio.RESTA, "8", "1", 1));
            esperar(() -> contarFolio(cliente, folioMod, "SUB_RES") == 1, 4000, "no hubo respuesta con el gen 1.1");
            verificar(primeraFolio(cliente, folioMod, "SUB_RES").get("detalle").contains("1.1"), "el detalle no dice 1.1");
            System.out.println("El gen de resta pasó a 1.1 sin recompilar la célula.");

            gui.enviar(orden("GENE_BAJA", "libre-1", "RESTA", ""));
            esperar(() -> libre.nucleo.versionDe("RESTA").isEmpty(), 3000, "la baja no descargó el gen");
            String folioBaja = "F" + Huella.nuevoMensaje().substring(0, 8);
            gui.enviar(solicitud(Huella.nuevoMensaje(), folioBaja, Servicio.RESTA, "4", "1", 1));
            Thread.sleep(1500);
            verificar(contarFolio(cliente, folioBaja, "SUB_RES") == 0, "sin gen no debía haber resta");
            System.out.println("Después de la baja, libre-1 ya no atiende SUB_REQ.");

            probarRecuperacion(genes);
            probarComando(genes);
            System.out.println("PRUEBA_OK");
        } catch (Throwable ex) {
            fallos++;
            System.out.println("PRUEBA_FALLO: " + ex.getMessage());
            ex.printStackTrace(System.out);
        } finally {
            if (gui != null) {
                gui.cerrar();
            }
            if (otra != null) {
                otra.cerrar();
            }
            for (Agente agente : sumas) {
                agente.cerrar();
            }
            for (Agente agente : otros) {
                agente.cerrar();
            }
            for (CampoDatos nodo : nodos) {
                nodo.detener();
            }
        }
        System.exit(fallos == 0 ? 0 : 1);
    }

    private static void probarRecuperacion(Path genes) throws Exception {
        List<String> lanzados = Collections.synchronizedList(new ArrayList<String>());
        NucleoServidor nucleo = new NucleoServidor(
                "suma-a",
                "100000000",
                genes,
                "127.0.0.1:1",
                4,
                0L,
                new NucleoServidor.Salida() {
                    @Override
                    public void enviar(Mensaje mensaje) {
                    }

                    @Override
                    public void nota(String texto) {
                    }

                    @Override
                    public void estado(String texto) {
                    }

                    @Override
                    public void disponibilidad(String texto) {
                    }
                },
                pedido -> lanzados.add(pedido.idNuevo));
        nucleo.cargarInicial("SUMA:1.0");
        nucleo.alConectar("n9");
        nucleo.alDato(Fabrica.dato("PRESENCE")
                .con("origen", "suma-b")
                .con("huella", "900000000")
                .con("rol", "SERVIDOR")
                .con("servicio", "SUMA:1.0")
                .con("nodo", "n9"));
        nucleo.alDato(Fabrica.dato("WITHDRAW")
                .con("origen", "suma-b")
                .con("huella", "900000000")
                .con("rol", "SERVIDOR")
                .con("servicio", "SUMA:1.0"));
        esperar(() -> lanzados.size() == 1, 4000, "la célula sobreviviente no clonó: " + lanzados.size());
        String nuevo = lanzados.get(0);
        nucleo.alDato(Fabrica.dato("PRESENCE")
                .con("origen", nuevo)
                .con("huella", "300000000")
                .con("rol", "SERVIDOR")
                .con("servicio", "SUMA:1.0")
                .con("nodo", "n9"));
        nucleo.forzarEvaluacion();
        Thread.sleep(2500);
        verificar(lanzados.size() == 1, "siguió clonando después de recuperar la disponibilidad: " + lanzados.size());
        nucleo.cerrar();
        System.out.println("Autorrecuperación: un clon (" + nuevo + ") y después se detiene.");
    }

    private static void probarComando(Path genes) {
        Clonador.Pedido pedido = new Clonador.Pedido(
                "suma-c1000", "SUMA:1.0", "127.0.0.1:7401", 4, genes, Paths.get("").toAbsolutePath(), 12, 24);
        List<String> comando = Clonador.comando(pedido);
        verificar(comando.contains("edu.computodistribuido.ads.servidor.ServidorApp"), "el clon no arranca la célula base");
        verificar(comando.contains("SUMA:1.0"), "el clon no recibe el gen");
        verificar(Files.isExecutable(Paths.get(comando.get(0))), "no está el ejecutable de Java");
        System.out.println("El clon se arma como otro proceso con el gen que faltaba.");
    }

    private static List<CampoDatos.Par> pares(int base, String propio) {
        StringBuilder texto = new StringBuilder();
        for (int i = 1; i <= 4; i++) {
            String id = "n" + i;
            if (id.equals(propio)) {
                continue;
            }
            if (texto.length() > 0) {
                texto.append(',');
            }
            texto.append(id).append("=127.0.0.1:").append(base + i - 1);
        }
        return CampoDatos.parsearPares(texto.toString());
    }

    private static CampoDatos.Oyente silencio() {
        return new CampoDatos.Oyente() {
            @Override
            public void registro(String texto) {
            }

            @Override
            public void estado(int paresConectados, int paresEsperados, int celulas, int mensajes, int duplicados, String ultimo) {
            }
        };
    }

    private static Mensaje solicitud(String id, String folio, Servicio servicio, String a, String b, int minAck) {
        return Fabrica.dato(servicio.solicitud().name())
                .con("id", id)
                .con("folio", folio)
                .con("fase", "INICIO")
                .con("origen", "gui-1")
                .con("huella", "111111111")
                .con("trayectoria", "111111111")
                .con("servicio", servicio.name())
                .con("rol", "GUI")
                .con("op1", a)
                .con("op2", b)
                .con("minack", Integer.toString(minAck));
    }

    private static Mensaje orden(String codigo, String destino, String servicio, String version) {
        return Fabrica.dato(codigo)
                .con("origen", "gestor-1")
                .con("destino", destino)
                .con("servicio", servicio)
                .con("gen", version)
                .con("folio", "G" + Huella.nuevoMensaje().substring(0, 8))
                .con("fase", "INICIO")
                .con("rol", "GESTOR");
    }

    private static int paresDe(List<CampoDatos> nodos) {
        int total = 0;
        for (CampoDatos nodo : nodos) {
            total += nodo.getParesConectados();
        }
        return total;
    }

    private static int celulasDe(List<CampoDatos> nodos) {
        int total = 0;
        for (CampoDatos nodo : nodos) {
            total += nodo.getCelulas();
        }
        return total;
    }

    private static int duplicados(List<CampoDatos> nodos) {
        int total = 0;
        for (CampoDatos nodo : nodos) {
            total += nodo.getDuplicados();
        }
        return total;
    }

    private static int emitidas(List<Agente> agentes) {
        int total = 0;
        for (Agente agente : agentes) {
            total += agente.nucleo.getRespuestasEmitidas();
        }
        return total;
    }

    private static int calculos(List<Agente> agentes) {
        int total = 0;
        for (Agente agente : agentes) {
            total += agente.nucleo.getCalculos();
        }
        return total;
    }

    private static int contarFolio(Cable cable, String folio, String codigo) {
        int total = 0;
        synchronized (cable.datos) {
            for (Mensaje mensaje : cable.datos) {
                if (codigo.equals(mensaje.get("cc")) && folio.equals(mensaje.get("folio"))) {
                    total++;
                }
            }
        }
        return total;
    }

    private static Mensaje primeraFolio(Cable cable, String folio, String codigo) {
        synchronized (cable.datos) {
            for (Mensaje mensaje : cable.datos) {
                if (codigo.equals(mensaje.get("cc")) && folio.equals(mensaje.get("folio"))) {
                    return mensaje;
                }
            }
        }
        return null;
    }

    private static void verificar(boolean condicion, String mensaje) {
        if (!condicion) {
            throw new AssertionError(mensaje);
        }
    }

    private static void esperar(BooleanSupplier condicion, long ms, String detalle) throws InterruptedException {
        long fin = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < fin) {
            if (condicion.getAsBoolean()) {
                return;
            }
            Thread.sleep(25);
        }
        throw new AssertionError(detalle);
    }

    private static final class Agente {
        final String id;
        final NucleoServidor nucleo;
        final EnlaceCelula enlace = new EnlaceCelula();

        Agente(String id, String genes, String host, int puerto, Path dir) throws Exception {
            this.id = id;
            String huella = Huella.nueva();
            this.nucleo = new NucleoServidor(id, huella, dir, host + ":" + puerto, 4, 60_000L, new NucleoServidor.Salida() {
                @Override
                public void enviar(Mensaje mensaje) {
                    enlace.enviar(mensaje);
                }

                @Override
                public void nota(String texto) {
                }

                @Override
                public void estado(String texto) {
                }

                @Override
                public void disponibilidad(String texto) {
                }
            }, new Clonador()::lanzar);
            nucleo.cargarInicial(genes);
            Mensaje hello = new Mensaje(edu.computodistribuido.ads.protocolo.Mensaje.HELLO)
                    .con("entidad", "CELULA")
                    .con("rol", genes.isEmpty() ? "LIBRE" : "SERVIDOR")
                    .con("id", id)
                    .con("huella", huella)
                    .con("servicio", genes);
            enlace.conectar(host, puerto, hello, new EnlaceCelula.Oyente() {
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
                }
            });
        }

        void cerrar() {
            enlace.close();
            nucleo.cerrar();
        }
    }

    private static final class Cable {
        final List<Mensaje> datos = Collections.synchronizedList(new ArrayList<Mensaje>());
        final EnlaceCelula enlace = new EnlaceCelula();

        Cable(String id, String host, int puerto) throws Exception {
            Mensaje hello = new Mensaje(edu.computodistribuido.ads.protocolo.Mensaje.HELLO)
                    .con("entidad", "CELULA")
                    .con("rol", "GUI")
                    .con("id", id)
                    .con("huella", "222222222")
                    .con("servicio", "");
            enlace.conectar(host, puerto, hello, new EnlaceCelula.Oyente() {
                @Override
                public void alListo(String nodoId) {
                }

                @Override
                public void alDato(Mensaje mensaje) {
                    datos.add(mensaje);
                }

                @Override
                public void alCierre(String motivo) {
                }
            });
        }

        void enviar(Mensaje mensaje) {
            enlace.enviar(mensaje);
        }

        void cerrar() {
            enlace.close();
        }
    }
}
