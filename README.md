# Calculadora distribuida ADS — tercer parcial

Antonio Annese Caballero · ID 0266972  
Cómputo Distribuido · Proyecto del tercer parcial

El Campo de Datos del segundo parcial se conserva: cuatro nodos en malla, broadcast y células que deciden por Código de Contenido. Esta entrega agrega el folio de cada evento, la carga de microservicios desde disco, la autorrecuperación y el gestor de servicios.

La suma, la resta, la multiplicación y la división no están compiladas en el programa base. Viven en `genes-src` y, después de compilar, en `genes/clases`. Una célula las mete en memoria solo cuando arranca con un gen o cuando el gestor se lo instala.

## Qué hay que tener abierto

4 nodos, 4 clientes, 16 células con un gen, 1 célula sin genes (`libre-1`) y el gestor.

```bash
chmod +x scripts/*.sh
./scripts/demo.sh
```

Cuando un nodo diga **Malla completa · 3/3 pares**, ya se puede calcular. El gestor y `libre-1` quedan aparte de las cuatro columnas.

Para apagar todo:

```bash
./scripts/detener.sh
```

## Comprobar sin abrir ventanas

```bash
./scripts/probar.sh
```

Levanta la malla, carga el gen de suma desde disco, resuelve operaciones con folio y ACK, rechaza un evento que no llega al mínimo, carga y sustituye una resta en una célula vacía, y comprueba que la clonación se detiene al recuperar la disponibilidad.

## Arrancar una instancia suelta

```bash
./scripts/compilar.sh
./scripts/iniciar-nodo.sh n5 7410 n1=127.0.0.1:7401,n2=127.0.0.1:7402
./scripts/iniciar-cliente.sh gui-5 127.0.0.1:7410
./scripts/iniciar-servidor.sh suma-5 SUMA:1.0 127.0.0.1:7410
./scripts/iniciar-gestor.sh gestor-2 127.0.0.1:7410
```

Una célula sin el segundo argumento de genes arranca vacía:

```bash
./scripts/iniciar-servidor.sh libre-2 "" 127.0.0.1:7401
```

## Programas

| Programa | Clase |
|---|---|
| Nodo del Campo de Datos | `edu.computodistribuido.ads.nodo.NodoApp` |
| Célula cliente (GUI) | `edu.computodistribuido.ads.cliente.ClienteApp` |
| Célula servidora | `edu.computodistribuido.ads.servidor.ServidorApp` |
| Gestor de servicios | `edu.computodistribuido.ads.gestor.GestorApp` |

Los genes implementan `edu.computodistribuido.ads.genes.GenActivo` y se listan en `genes/catalogo.txt`.
