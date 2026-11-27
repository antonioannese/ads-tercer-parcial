package edu.computodistribuido.ads.cliente;

import edu.computodistribuido.ads.protocolo.Mensaje;

import java.util.Set;

/** Una GUI solo acepta ACK, respuestas y cierres cuyo folio ella misma creó. */
public final class FiltroFolio {
    private FiltroFolio() {
    }

    public static boolean esMio(Set<String> folios, Mensaje mensaje) {
        if (folios == null || mensaje == null) {
            return false;
        }
        String folio = mensaje.get("folio");
        return folio != null && !folio.isEmpty() && folios.contains(folio);
    }
}
