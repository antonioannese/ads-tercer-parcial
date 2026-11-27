#!/bin/zsh
# Abre la demostración: 4 nodos, 4 GUI, 16 células con gen, 1 célula libre y el gestor.
set -euo pipefail
source "$(dirname "$0")/entorno.sh"
cd "$ROOT"
setopt NO_HUP

"$ROOT/scripts/detener.sh" >/dev/null || true
for _ in {1..20}; do
  ocupado=0
  for puerto in 7401 7402 7403 7404; do
    if lsof -nP -iTCP:"$puerto" -sTCP:LISTEN >/dev/null 2>&1; then
      ocupado=1
    fi
  done
  if [[ "$ocupado" -eq 0 ]]; then
    break
  fi
  sleep 0.25
done

"$ROOT/scripts/compilar.sh"

echo "Calculando la posición de las ventanas..."
GEOMETRIA="$(python3 - <<'PY'
import subprocess
raw = subprocess.check_output(
    ["osascript", "-e", 'tell application "Finder" to get bounds of window of desktop'],
    text=True,
)
nums = [int(p.strip()) for p in raw.split(",")]
x0, y0, x1, y1 = nums
ancho = max(1100, x1 - x0)
alto = max(700, y1 - y0)
margen = 8
arriba = y0 + 28
abajo = y1 - 56
hueco = 6
extra = 360 if ancho >= 1500 else 0
usable = ancho - margen * 2 - (extra + hueco if extra else 0)
columnas = 4
cw = (usable - hueco * (columnas - 1)) // columnas
nh = 168
gh = 430
sy = arriba + nh + hueco + gh + hueco
libre_alto = max(150, abajo - sy)
cascade = 28 if libre_alto >= 230 else 22
sh = min(160, max(128, libre_alto - cascade * 3))
servicios = ("suma", "resta", "multi", "div")
for col in range(columnas):
    x = margen + col * (cw + hueco)
    print(f"nodo {x} {arriba} {cw} {nh}")
    print(f"gui {x} {arriba + nh + hueco} {cw} {gh}")
    for i, nombre in enumerate(servicios):
        print(f"{nombre} {x + i * 8} {sy + i * cascade} {max(240, cw - 20)} {sh}")
if extra:
    gx = margen + usable + hueco
    print(f"gestor {gx} {arriba} {extra - 8} {min(640, alto - 80)}")
    print(f"libre {gx} {arriba + min(640, alto - 80) + hueco} {extra - 8} 240")
else:
    print(f"gestor {margen} {max(arriba, abajo - 300)} {min(560, usable // 2)} 280")
    print(f"libre {margen + min(560, usable // 2) + hueco} {max(arriba, abajo - 300)} 340 240")
PY
)"

tipos=()
xs=()
ys=()
anchos=()
altos=()
gx=40; gy=40; gw=560; gh=620
lx=620; ly=40; lw=360; lh=240
while read -r tipo x y w h; do
  if [[ "$tipo" == "gestor" ]]; then
    gx="$x"; gy="$y"; gw="$w"; gh="$h"
  elif [[ "$tipo" == "libre" ]]; then
    lx="$x"; ly="$y"; lw="$w"; lh="$h"
  else
    tipos+=("$tipo")
    xs+=("$x")
    ys+=("$y")
    anchos+=("$w")
    altos+=("$h")
  fi
done <<< "$GEOMETRIA"

lanzar() {
  "$JAVA" -Xms24m -Xmx96m -cp "$ROOT/out" "$@" &
}

pares_de() {
  local yo="$1"
  local salida=""
  local i puerto
  for i in 1 2 3 4; do
    if [[ "n$i" == "$yo" ]]; then
      continue
    fi
    puerto=$((7400 + i))
    if [[ -n "$salida" ]]; then
      salida="${salida},"
    fi
    salida="${salida}n${i}=127.0.0.1:${puerto}"
  done
  echo "$salida"
}

echo "Abriendo 4 nodos..."
for i in 1 2 3 4; do
  n=$(( (i - 1) * 6 + 1 ))
  lanzar edu.computodistribuido.ads.nodo.NodoApp \
    --id "n$i" --puerto "$((7400 + i))" --pares "$(pares_de "n$i")" \
    --x "${xs[$n]}" --y "${ys[$n]}" --ancho "${anchos[$n]}" --alto "${altos[$n]}"
done

sleep 1.6
echo "Abriendo clientes, células y el gestor..."

for i in 1 2 3 4; do
  base=$(( (i - 1) * 6 ))
  nodo="127.0.0.1:$((7400 + i))"

  g=$((base + 2))
  lanzar edu.computodistribuido.ads.cliente.ClienteApp \
    --id "gui-$i" --nodo "$nodo" \
    --x "${xs[$g]}" --y "${ys[$g]}" --ancho "${anchos[$g]}" --alto "${altos[$g]}"

  s=$((base + 3))
  lanzar edu.computodistribuido.ads.servidor.ServidorApp \
    --id "suma-$i" --genes "SUMA:1.0" --nodo "$nodo" --meta 4 --genes-dir "$ROOT/genes" \
    --x "${xs[$s]}" --y "${ys[$s]}" --ancho "${anchos[$s]}" --alto "${altos[$s]}"

  r=$((base + 4))
  lanzar edu.computodistribuido.ads.servidor.ServidorApp \
    --id "resta-$i" --genes "RESTA:1.0" --nodo "$nodo" --meta 4 --genes-dir "$ROOT/genes" \
    --x "${xs[$r]}" --y "${ys[$r]}" --ancho "${anchos[$r]}" --alto "${altos[$r]}"

  m=$((base + 5))
  lanzar edu.computodistribuido.ads.servidor.ServidorApp \
    --id "multi-$i" --genes "MULTIPLICACION:1.0" --nodo "$nodo" --meta 4 --genes-dir "$ROOT/genes" \
    --x "${xs[$m]}" --y "${ys[$m]}" --ancho "${anchos[$m]}" --alto "${altos[$m]}"

  d=$((base + 6))
  lanzar edu.computodistribuido.ads.servidor.ServidorApp \
    --id "div-$i" --genes "DIVISION:1.0" --nodo "$nodo" --meta 4 --genes-dir "$ROOT/genes" \
    --x "${xs[$d]}" --y "${ys[$d]}" --ancho "${anchos[$d]}" --alto "${altos[$d]}"
done

lanzar edu.computodistribuido.ads.gestor.GestorApp \
  --id "gestor-1" --nodo "127.0.0.1:7401" --genes-dir "$ROOT/genes" \
  --x "$gx" --y "$gy" --ancho "$gw" --alto "$gh"

lanzar edu.computodistribuido.ads.servidor.ServidorApp \
  --id "libre-1" --nodo "127.0.0.1:7401" --meta 4 --genes-dir "$ROOT/genes" \
  --x "$lx" --y "$ly" --ancho "$lw" --alto "$lh"

echo
echo "Listo. Cuatro columnas, una por nodo."
echo "Arriba el nodo, luego el cliente, y abajo las células con su gen 1.0."
echo "Aparte quedan el gestor de servicios y la célula libre-1, que arranca sin genes."
echo "Cuando el nodo diga «Malla completa · 3/3 pares», ya se puede operar."
echo "Cierre esta terminal o ejecute scripts/detener.sh para apagar todo."
echo

wait
