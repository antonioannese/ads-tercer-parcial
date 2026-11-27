#!/bin/zsh
set -euo pipefail
source "$(dirname "$0")/entorno.sh"
cd "$ROOT"

mkdir -p "$ROOT/out" "$ROOT/genes/clases"
find src -name "*.java" | sort > "$ROOT/out/fuentes.txt"
"$JAVAC" -encoding UTF-8 --release 11 -d "$ROOT/out" @"$ROOT/out/fuentes.txt"

find genes-src -name "*.java" | sort > "$ROOT/out/genes.txt"
"$JAVAC" -encoding UTF-8 --release 11 -cp "$ROOT/out" -d "$ROOT/genes/clases" @"$ROOT/out/genes.txt"

echo "Compilación correcta."
echo "Programa base:  $ROOT/out"
echo "Genes en disco: $ROOT/genes/clases"
echo
echo "Demostración:                     scripts/demo.sh"
echo "Prueba sin ventanas:              scripts/probar.sh"
