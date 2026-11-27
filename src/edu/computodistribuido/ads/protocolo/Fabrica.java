package edu.computodistribuido.ads.protocolo;

import edu.computodistribuido.ads.comun.Huella;
import edu.computodistribuido.ads.comun.Reloj;

/** Arma un DATO con todos los campos del protocolo, vacíos si nadie los llena. */
public final class Fabrica {
    private Fabrica() {
    }

    public static Mensaje dato(String codigo) {
        return new Mensaje(Mensaje.DATO)
                .con("id", Huella.nuevoMensaje())
                .con("ref", "")
                .con("cc", codigo)
                .con("folio", "")
                .con("fase", "")
                .con("origen", "")
                .con("huella", "")
                .con("trayectoria", "")
                .con("servicio", "")
                .con("gen", "")
                .con("rol", "")
                .con("nodo", "")
                .con("destino", "")
                .con("op1", "")
                .con("op2", "")
                .con("res", "")
                .con("estado", "")
                .con("detalle", "")
                .con("minack", "")
                .con("puerto", "")
                .con("hops", "0")
                .con("ts", Reloj.ahora());
    }
}
