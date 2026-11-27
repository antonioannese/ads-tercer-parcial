package edu.computodistribuido.ads.genes;

/**
 * Contrato de un microservicio. La clase que lo implementa vive en disco,
 * fuera del programa base, y entra a memoria con el cargador.
 */
public interface GenActivo {
    String servicio();

    String version();

    ResultadoGen calcular(String op1, String op2);
}
