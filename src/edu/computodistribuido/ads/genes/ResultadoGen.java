package edu.computodistribuido.ads.genes;

/** Lo que un gen devuelve después de calcular. El programa base no sabe la operación. */
public final class ResultadoGen {
    public final boolean exito;
    public final String valor;
    public final String detalle;

    private ResultadoGen(boolean exito, String valor, String detalle) {
        this.exito = exito;
        this.valor = valor == null ? "" : valor;
        this.detalle = detalle == null ? "" : detalle;
    }

    public static ResultadoGen ok(String valor, String detalle) {
        return new ResultadoGen(true, valor, detalle);
    }

    public static ResultadoGen error(String detalle) {
        return new ResultadoGen(false, "", detalle);
    }
}
