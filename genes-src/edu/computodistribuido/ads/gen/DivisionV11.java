package edu.computodistribuido.ads.gen;

import edu.computodistribuido.ads.comun.Numeros;
import edu.computodistribuido.ads.genes.GenActivo;
import edu.computodistribuido.ads.genes.ResultadoGen;

public final class DivisionV11 implements GenActivo {
    @Override
    public String servicio() {
        return "DIVISION";
    }

    @Override
    public String version() {
        return "1.1";
    }

    @Override
    public ResultadoGen calcular(String op1, String op2) {
        double a = Numeros.parsear(op1);
        double b = Numeros.parsear(op2);
        if (b == 0.0d) {
            return ResultadoGen.error("División entre cero.");
        }
        return ResultadoGen.ok(Numeros.formatear(a / b), "gen DIVISION 1.1");
    }
}
