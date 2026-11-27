package edu.computodistribuido.ads.protocolo;

/**
 * Códigos de Contenido que circulan por el Campo de Datos.
 * El nodo no los interpreta: solo los transporta. Cada célula decide
 * con el código y con el folio si el mensaje le corresponde.
 */
public enum CodigoContenido {
    SUM_REQ, SUM_ACK, SUM_RES,
    SUB_REQ, SUB_ACK, SUB_RES,
    MUL_REQ, MUL_ACK, MUL_RES,
    DIV_REQ, DIV_ACK, DIV_RES,
    PRESENCE,
    WITHDRAW,
    NODE_BEACON,
    GENE_ALTA,
    GENE_BAJA,
    GENE_MOD,
    GENE_OK,
    CLONE_AVISO,
    EVENT_FIN;

    public boolean esSolicitud() {
        return name().endsWith("_REQ");
    }

    public boolean esAck() {
        return name().endsWith("_ACK");
    }

    public boolean esRespuesta() {
        return name().endsWith("_RES");
    }

    public boolean esOperacion() {
        return esSolicitud() || esAck() || esRespuesta();
    }

    /** SUMA, RESTA, MULTIPLICACION o DIVISION. Vacío si el código no es aritmético. */
    public String servicio() {
        if (name().startsWith("SUM")) {
            return "SUMA";
        }
        if (name().startsWith("SUB")) {
            return "RESTA";
        }
        if (name().startsWith("MUL")) {
            return "MULTIPLICACION";
        }
        if (name().startsWith("DIV")) {
            return "DIVISION";
        }
        return "";
    }

    public static CodigoContenido desde(String texto) {
        if (texto == null || texto.trim().isEmpty()) {
            return null;
        }
        try {
            return CodigoContenido.valueOf(texto.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
