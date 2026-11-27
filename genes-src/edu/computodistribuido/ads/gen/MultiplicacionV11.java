package edu.computodistribuido.ads.gen;

import edu.computodistribuido.ads.comun.Numeros;
import edu.computodistribuido.ads.genes.GenActivo;
import edu.computodistribuido.ads.genes.ResultadoGen;

public final class MultiplicacionV11 implements GenActivo {
    @Override
    public String servicio() {
        return "MULTIPLICACION";
    }

    @Override
    public String version() {
        return "1.1";
    }

    @Override
    public ResultadoGen calcular(String op1, String op2) {
        double a = Numeros.parsear(op1);
        double b = Numeros.parsear(op2);
        return ResultadoGen.ok(Numeros.formatear(a * b), "gen MULTIPLICACION 1.1");
    }
}
