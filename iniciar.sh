#!/usr/bin/env bash
# Nexacreon: levanta el panel y la API en UN solo puerto (por defecto http://localhost:8080).
# Con BNB_ENVIRONMENT=SIMULATOR (el defecto) levanta tambien el banco de prueba, interno en 8090.
# Todo corre mientras este script este abierto: Ctrl+C (o cerrar la terminal) apaga todo.
#
#   ./iniciar.sh                  compila lo que cambio y levanta
#   ./iniciar.sh --sin-compilar   usa lo ya compilado (arranca mas rapido)
#   ./iniciar.sh --ayuda
#
# Variables opcionales:
#   PUERTO=9090 ./iniciar.sh                    otro puerto para el panel y la API
#   PERFIL=postgres ./iniciar.sh                otro perfil de Spring (defecto: local)
#   BNB_ENVIRONMENT=TEST ./iniciar.sh           BNB real de pruebas: no levanta el simulador

set -euo pipefail

RAIZ="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
WEB="$RAIZ/nexacreon-web"
PASARELA="$RAIZ/nexacreon-gateway"
SIMULADOR="$RAIZ/bnb-simulator"
LOGS="$RAIZ/logs"
PUERTO="${PUERTO:-8080}"
PUERTO_SIM=8090
PERFIL="${PERFIL:-local}"
export BNB_ENVIRONMENT="${BNB_ENVIRONMENT:-SIMULATOR}"
COMPILAR=1

if [[ -t 1 ]]; then
  ROJO=$'\e[31m'; VERDE=$'\e[32m'; AMARILLO=$'\e[33m'; NEGRITA=$'\e[1m'; TENUE=$'\e[2m'; FIN=$'\e[0m'
else
  ROJO=""; VERDE=""; AMARILLO=""; NEGRITA=""; TENUE=""; FIN=""
fi

paso()  { printf '%s>%s %s\n' "$NEGRITA" "$FIN" "$*"; }
aviso() { printf '%s!%s %s\n' "$AMARILLO" "$FIN" "$*"; }
falla() { printf '%sx %s%s\n' "$ROJO" "$*" "$FIN" >&2; exit 1; }

for arg in "$@"; do
  case "$arg" in
    --sin-compilar) COMPILAR=0 ;;
    -h|--ayuda|--help) sed -n '2,15p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) falla "Opcion desconocida: $arg (use --ayuda)" ;;
  esac
done

# ---------------------------------------------------------------- requisitos
command -v java >/dev/null || falla "Falta Java 21 (java)."
command -v mvn  >/dev/null || falla "Falta Maven (mvn)."
command -v node >/dev/null || falla "Falta Node.js 20 o superior (node)."
command -v npm  >/dev/null || falla "Falta npm."
command -v curl >/dev/null || falla "Falta curl."

JAVA_VER="$(java -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1)"
[[ "${JAVA_VER:-0}" -ge 21 ]] || falla "Se necesita Java 21 o superior (hay ${JAVA_VER:-desconocido})."
NODE_VER="$(node -p 'process.versions.node.split(".")[0]')"
[[ "$NODE_VER" -ge 20 ]] || falla "Se necesita Node.js 20 o superior (hay $NODE_VER)."

if [[ "$PERFIL" == "local" && ! -f "$PASARELA/src/main/resources/application-local.properties" ]]; then
  cp "$PASARELA/src/main/resources/application-local.properties.example" \
     "$PASARELA/src/main/resources/application-local.properties"
  falla "Se creo nexacreon-gateway/src/main/resources/application-local.properties a partir del ejemplo.
  Complete los datos de su base de datos y el administrador inicial, y vuelva a ejecutar ./iniciar.sh"
fi

puerto_ocupado() { (exec 3<>"/dev/tcp/127.0.0.1/$1") 2>/dev/null; }
puerto_ocupado "$PUERTO" && falla "El puerto $PUERTO ya esta en uso (otra instancia de Nexacreon?). Use PUERTO=otro ./iniciar.sh"
if [[ "$BNB_ENVIRONMENT" == "SIMULATOR" ]] && puerto_ocupado "$PUERTO_SIM"; then
  falla "El puerto $PUERTO_SIM del simulador ya esta en uso."
fi

mkdir -p "$LOGS"

# ---------------------------------------------------------------- compilar
if [[ "$COMPILAR" == 1 ]]; then
  if [[ ! -d "$WEB/node_modules" || "$WEB/package-lock.json" -nt "$WEB/node_modules/.package-lock.json" ]]; then
    paso "Instalando dependencias del panel (solo la primera vez)..."
    (cd "$WEB" && npm ci --no-audit --no-fund) >"$LOGS/compilacion.log" 2>&1 \
      || { tail -n 30 "$LOGS/compilacion.log"; falla "No se pudieron instalar las dependencias del panel."; }
  fi

  if [[ ! -f "$WEB/dist/index.html" ]] || \
     [[ -n "$(find "$WEB/src" "$WEB/public" "$WEB/index.html" "$WEB/vite.config.ts" "$WEB/package.json" -newer "$WEB/dist/index.html" -print -quit)" ]]; then
    paso "Compilando el panel..."
    (cd "$WEB" && npm run build) >"$LOGS/compilacion.log" 2>&1 \
      || { tail -n 30 "$LOGS/compilacion.log"; falla "El panel no compila (detalle en logs/compilacion.log)."; }
  else
    printf '%s  panel sin cambios%s\n' "$TENUE" "$FIN"
  fi

  paso "Compilando la pasarela y el simulador..."
  rm -rf "$PASARELA/target/classes/static"   # que no queden en el jar archivos de compilaciones viejas del panel
  (cd "$RAIZ" && mvn -q -DskipTests package) >"$LOGS/compilacion.log" 2>&1 \
    || { tail -n 40 "$LOGS/compilacion.log"; falla "La pasarela no compila (detalle en logs/compilacion.log)."; }
fi

JAR_PASARELA="$(ls "$PASARELA"/target/nexacreon-gateway-*.jar 2>/dev/null | grep -v '\.original$' | head -1 || true)"
JAR_SIM="$(ls "$SIMULADOR"/target/bnb-simulator-*.jar 2>/dev/null | grep -v '\.original$' | head -1 || true)"
[[ -n "$JAR_PASARELA" ]] || falla "No esta compilada la pasarela: ejecute ./iniciar.sh sin --sin-compilar."
if command -v unzip >/dev/null && ! unzip -l "$JAR_PASARELA" 2>/dev/null | grep "BOOT-INF/classes/static/index.html" >/dev/null; then
  aviso "El jar no trae el panel: ejecute ./iniciar.sh sin --sin-compilar."
fi

# ---------------------------------------------------------------- arrancar
PIDS=()
apagar() {
  trap - EXIT INT TERM HUP
  if [[ ${#PIDS[@]} -gt 0 ]]; then
    printf '\n'
    paso "Apagando Nexacreon..."
    kill "${PIDS[@]}" 2>/dev/null || true
    wait "${PIDS[@]}" 2>/dev/null || true
    printf '%sListo, no queda nada corriendo.%s\n' "$VERDE" "$FIN"
  fi
}
trap apagar EXIT
trap 'exit 130' INT TERM HUP

esperar() { # esperar <pid> <url> <nombre> <log>
  local pid=$1 url=$2 nombre=$3 log=$4
  for _ in $(seq 1 120); do
    kill -0 "$pid" 2>/dev/null || { tail -n 40 "$log"; falla "$nombre se detuvo al arrancar (detalle en ${log#"$RAIZ"/})."; }
    curl -s -o /dev/null --max-time 2 "$url" && return 0
    sleep 0.5
  done
  tail -n 40 "$log"
  falla "$nombre no respondio en 60 segundos (detalle en ${log#"$RAIZ"/})."
}

if [[ "$BNB_ENVIRONMENT" == "SIMULATOR" ]]; then
  [[ -n "$JAR_SIM" ]] || falla "No esta compilado el simulador: ejecute ./iniciar.sh sin --sin-compilar."
  paso "Levantando el simulador BNB (interno, puerto $PUERTO_SIM)..."
  java -jar "$JAR_SIM" --sim.webhook-url="http://localhost:$PUERTO/webhooks/bnb" >"$LOGS/simulador.log" 2>&1 &
  PIDS+=($!)
  esperar "${PIDS[-1]}" "http://localhost:$PUERTO_SIM/sim/qr" "El simulador" "$LOGS/simulador.log"
fi

paso "Levantando la pasarela y el panel (perfil $PERFIL, BNB $BNB_ENVIRONMENT)..."
java -jar "$JAR_PASARELA" --spring.profiles.active="$PERFIL" --server.port="$PUERTO" >"$LOGS/pasarela.log" 2>&1 &
PIDS+=($!)
esperar "${PIDS[-1]}" "http://localhost:$PUERTO/" "La pasarela" "$LOGS/pasarela.log"

cat <<EOF

${VERDE}${NEGRITA}Nexacreon esta listo${FIN}
  Panel y API:  ${NEGRITA}http://localhost:$PUERTO${FIN}
  Banco:        BNB $BNB_ENVIRONMENT
  Registros:    logs/pasarela.log$( [[ "$BNB_ENVIRONMENT" == "SIMULATOR" ]] && printf ', logs/simulador.log' )

  ${TENUE}Ctrl+C para apagar todo.${FIN}
EOF

# Si alguno se cae, se apaga el otro y se avisa.
while true; do
  for pid in "${PIDS[@]}"; do
    if ! kill -0 "$pid" 2>/dev/null; then
      aviso "Un proceso se detuvo solo. Ultimas lineas de logs/pasarela.log:"
      tail -n 20 "$LOGS/pasarela.log" || true
      exit 1
    fi
  done
  sleep 2
done
