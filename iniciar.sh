#!/usr/bin/env bash
# Nexacreon: levanta el panel y la API en UN solo puerto (por defecto http://localhost:8080).
# Con BANK_ENVIRONMENT=SIMULATOR (el defecto) el simulador de cobros corre dentro de la pasarela, en el mismo puerto.
# Todo corre mientras este script este abierto: Ctrl+C (o cerrar la terminal) apaga todo.
#
#   ./iniciar.sh                  compila lo que cambio y levanta
#   ./iniciar.sh --sin-compilar   usa lo ya compilado (arranca mas rapido)
#   ./iniciar.sh --solo-errores   en los registros en vivo muestra solo advertencias y errores
#   ./iniciar.sh --ayuda
#
# Una vez listo, muestra en vivo los registros de la pasarela (los del simulador llevan la etiqueta
# "simulador") con formato tipo Spring Boot. El archivo completo queda en logs/pasarela.log.
#
# Variables opcionales:
#   PUERTO=9090 ./iniciar.sh                    otro puerto para el panel y la API
#   PERFIL=postgres ./iniciar.sh                otro perfil de Spring (defecto: local)
#   BANK_ENVIRONMENT=TEST BANK_BASE_URL=https://... ./iniciar.sh   banco real de pruebas: sin simulador

set -euo pipefail

RAIZ="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
WEB="$RAIZ/nexacreon-web"
PASARELA="$RAIZ/nexacreon-gateway"
LOGS="$RAIZ/logs"
PUERTO="${PUERTO:-8080}"
PERFIL="${PERFIL:-local}"
export BANK_ENVIRONMENT="${BANK_ENVIRONMENT:-SIMULATOR}"
COMPILAR=1
SOLO_ERRORES=0

if [[ -t 1 ]]; then
  ROJO=$'\e[31m'; VERDE=$'\e[32m'; AMARILLO=$'\e[33m'; NEGRITA=$'\e[1m'; TENUE=$'\e[2m'; FIN=$'\e[0m'
  AZUL=$'\e[34m'; MORADO=$'\e[35m'; CELESTE=$'\e[36m'
else
  ROJO=""; VERDE=""; AMARILLO=""; NEGRITA=""; TENUE=""; FIN=""
  AZUL=""; MORADO=""; CELESTE=""
fi

paso()  { printf '%s>%s %s\n' "$NEGRITA" "$FIN" "$*"; }
aviso() { printf '%s!%s %s\n' "$AMARILLO" "$FIN" "$*"; }
falla() { printf '%sx %s%s\n' "$ROJO" "$*" "$FIN" >&2; exit 1; }

for arg in "$@"; do
  case "$arg" in
    --sin-compilar) COMPILAR=0 ;;
    --solo-errores) SOLO_ERRORES=1 ;;
    -h|--ayuda|--help) sed -n '2,17p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) falla "Opcion desconocida: $arg (use --ayuda)" ;;
  esac
done

# ---------------------------------------------------------------- requisitos
command -v java >/dev/null || falla "Falta Java 21 (java)."
command -v mvn  >/dev/null || falla "Falta Maven (mvn)."
command -v node >/dev/null || falla "Falta Node.js 20 o superior (node)."
command -v npm  >/dev/null || falla "Falta npm."
command -v curl >/dev/null || falla "Falta curl."

case "$BANK_ENVIRONMENT" in
  SIMULATOR|TEST|PROD) ;;
  *) falla "BANK_ENVIRONMENT=$BANK_ENVIRONMENT no es valido: use SIMULATOR, TEST o PROD." ;;
esac
if [[ "$BANK_ENVIRONMENT" != "SIMULATOR" && -z "${BANK_BASE_URL:-}" ]]; then
  falla "Con BANK_ENVIRONMENT=$BANK_ENVIRONMENT hace falta BANK_BASE_URL (la URL que entrega el banco). Ej.: BANK_BASE_URL=https://... ./iniciar.sh"
fi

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

mkdir -p "$LOGS"
rm -f "$LOGS/simulador.log"   # el simulador ya no es un proceso aparte: sus registros van en pasarela.log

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

  paso "Compilando la pasarela..."
  rm -rf "$PASARELA/target/classes/static"   # que no queden en el jar archivos de compilaciones viejas del panel
  (cd "$RAIZ" && mvn -q -DskipTests package) >"$LOGS/compilacion.log" 2>&1 \
    || { tail -n 40 "$LOGS/compilacion.log"; falla "La pasarela no compila (detalle en logs/compilacion.log)."; }
fi

JAR_PASARELA="$(ls "$PASARELA"/target/nexacreon-gateway-*.jar 2>/dev/null | grep -v '\.original$' | head -1 || true)"
[[ -n "$JAR_PASARELA" ]] || falla "No esta compilada la pasarela: ejecute ./iniciar.sh sin --sin-compilar."
if command -v unzip >/dev/null && ! unzip -l "$JAR_PASARELA" 2>/dev/null | grep "BOOT-INF/classes/static/index.html" >/dev/null; then
  aviso "El jar no trae el panel: ejecute ./iniciar.sh sin --sin-compilar."
fi
if command -v unzip >/dev/null; then
  CLASES_JAR="$(unzip -l "$JAR_PASARELA" 2>/dev/null || true)"
  # Un jar compilado antes de los cambios de nombres (conector en provider/bank) o del simulador integrado no sirve.
  if ! grep "bo/nexacreon/gateway/provider/bank/BankQrProvider.class" <<<"$CLASES_JAR" >/dev/null; then
    falla "El jar es de una version anterior: ejecute ./iniciar.sh sin --sin-compilar."
  fi
  if [[ "$BANK_ENVIRONMENT" == "SIMULATOR" ]] && ! grep "bo/nexacreon/gateway/simulator/SimBank.class" <<<"$CLASES_JAR" >/dev/null; then
    falla "El jar es anterior al simulador integrado: ejecute ./iniciar.sh sin --sin-compilar."
  fi
fi

# ---------------------------------------------------------------- registros en vivo
# formatear <log>: lee lineas de log de Spring Boot por la entrada y las muestra como la
# consola de Spring (hora, nivel en color, servicio, hilo, clase, mensaje). El servicio es "simulador"
# (morado) si la clase es del paquete simulator o el mensaje empieza con "SIM:", y "pasarela" (azul)
# en los demas casos. En los errores muestra la
# excepcion, los "Caused by" y las lineas de nuestro codigo (bo.nexacreon); las de Spring/Java se
# resumen en "... N lineas ocultas" (en el archivo quedan completas).
formatear() {
  set +e
  local archivo=${1#"$RAIZ"/}
  local linea="" resto="" texto="" visible=1 ocultas=0 primera=0 rc col_srv col_nivel servicio
  local ultima_oculta="" pista=1
  local re_cabecera='^[0-9-]+T([0-9:.]+)[^ ]*[ ]+(ERROR|WARN|INFO|DEBUG|TRACE)[ ]+[0-9]+[ ]+---[ ]+(\[[^]]*\][ ]+)?\[[ ]*([^]]*)\][ ]+([^ ]+)[ ]+:[ ]?(.*)$'
  local re_marco='^[[:space:]]+at[[:space:]]'
  local re_propio='^[[:space:]]+at[[:space:]]+bo\.nexacreon\.'
  local re_omitidos='^[[:space:]]*\.\.\.[[:space:]]([0-9]+)[[:space:]]'
  local re_causa='^[[:space:]]*(Caused by:|Suppressed:)'
  local re_excepcion='^[a-z][a-zA-Z0-9_.$]*(Exception|Error|Throwable)(:|$)'

  ocultar() { ocultas=$((ocultas + ${1:-1})); ultima_oculta="$texto"; }

  vaciar() {
    if [[ $ocultas -eq 1 && -n "$ultima_oculta" ]]; then
      printf '   %s  %s%s\n' "$TENUE" "$ultima_oculta" "$FIN"     # una sola: se muestra tal cual
    elif [[ $ocultas -gt 0 ]]; then
      local nota=""
      if [[ $pista == 1 ]]; then nota=" (completas en $archivo)"; pista=0; fi
      printf '   %s  ... %d lineas de Spring/Java ocultas%s%s\n' "$TENUE" "$ocultas" "$nota" "$FIN"
    fi
    ocultas=0; ultima_oculta=""
  }

  procesar() {
    if [[ $linea =~ $re_cabecera ]]; then
      vaciar
      local hora=${BASH_REMATCH[1]} nivel=${BASH_REMATCH[2]} hilo=${BASH_REMATCH[4]}
      local clase=${BASH_REMATCH[5]} mensaje=${BASH_REMATCH[6]}
      primera=0; pista=1
      if [[ $clase == *simulator* || $mensaje == SIM:* ]]; then
        servicio=simulador; col_srv="$MORADO$NEGRITA"
      else
        servicio=pasarela; col_srv="$AZUL$NEGRITA"
      fi
      if [[ $SOLO_ERRORES == 1 && $nivel != ERROR && $nivel != WARN ]]; then visible=0; return; fi
      visible=1
      case $nivel in
        ERROR) col_nivel="$ROJO$NEGRITA" ;;
        WARN)  col_nivel="$AMARILLO" ;;
        *)     col_nivel="$VERDE" ;;
      esac
      printf '%s%s%s %s%5s%s %s%-9s%s %s[%-15.15s]%s %s%-40s%s : %s\n' \
        "$TENUE" "$hora" "$FIN" "$col_nivel" "$nivel" "$FIN" "$col_srv" "$servicio" "$FIN" \
        "$TENUE" "$hilo" "$FIN" "$CELESTE" "$clase" "$FIN" "$mensaje"
      return
    fi
    [[ $visible == 1 ]] || return
    texto="${linea#"${linea%%[![:space:]]*}"}"
    [[ -n "$texto" ]] || return                   # Spring deja una linea en blanco antes de la traza
    if [[ $linea =~ $re_marco ]]; then
      if [[ $linea == *'$$SpringCGLIB$$'* || $linea == *'<generated>'* ]]; then
        ocultar
      elif [[ $linea =~ $re_propio ]]; then
        vaciar; primera=0
        printf '   %s  %s%s\n' "$NEGRITA" "$texto" "$FIN"
      elif [[ $primera == 1 ]]; then
        primera=0                         # primer marco de cada excepcion: dice donde se lanzo
        printf '   %s  %s%s\n' "$TENUE" "$texto" "$FIN"
      else
        ocultar
      fi
    elif [[ $linea =~ $re_omitidos ]]; then
      ocultar "${BASH_REMATCH[1]}"; ultima_oculta=""
    elif [[ $linea =~ $re_causa || $linea =~ $re_excepcion ]]; then
      vaciar; primera=1
      printf '   %s%s%s\n' "$ROJO" "$texto" "$FIN"
    else
      vaciar
      printf '   %s\n' "$linea"
    fi
  }

  # read con espera: si el log se queda quieto, se muestra el resumen de lineas ocultas pendiente.
  while true; do
    if IFS= read -r -t 0.4 linea; then
      linea="$resto$linea"; resto=""
      procesar
    else
      rc=$?
      if [[ $rc -gt 128 ]]; then resto+="$linea"; vaciar; continue; fi
      if [[ -n "$resto$linea" ]]; then linea="$resto$linea"; procesar; fi
      vaciar
      break
    fi
  done
}

VISTAS=()        # procesos que muestran los registros en vivo
LOGS_ACTIVOS=()  # logs de los servicios levantados en esta sesion (para el resumen)

# ver_en_vivo <log> <pid>: sigue el log desde la linea actual hasta que el proceso termina.
ver_en_vivo() {
  local desde
  desde=$(( $(wc -l < "$1") + 1 ))
  tail -n +"$desde" -F --pid="$2" "$1" 2>/dev/null | formatear "$1" &
  VISTAS+=($!)
}

plural() { [[ $1 == 1 ]] && printf '1 %s' "$2" || printf '%d %s' "$1" "$3"; }

resumen() {
  local errores=0 avisos=0 n f
  for f in "${LOGS_ACTIVOS[@]}"; do
    [[ -f "$f" ]] || continue
    n=$(grep -cE '^[0-9-]+T[^ ]+ +ERROR ' "$f" || true); errores=$((errores + n))
    n=$(grep -cE '^[0-9-]+T[^ ]+ +WARN ' "$f" || true);  avisos=$((avisos + n))
  done
  if [[ $((errores + avisos)) -gt 0 ]]; then
    aviso "En esta sesion hubo $(plural "$errores" error errores) y $(plural "$avisos" advertencia advertencias) (ver arriba o en logs/)."
  else
    printf '%sSin errores ni advertencias en esta sesion.%s\n' "$TENUE" "$FIN"
  fi
}

# ---------------------------------------------------------------- arrancar
PIDS=()
apagar() {
  trap - EXIT INT TERM HUP
  if [[ ${#PIDS[@]} -gt 0 ]]; then
    printf '\n'
    paso "Apagando Nexacreon..."
    kill "${PIDS[@]}" 2>/dev/null || true
    wait "${PIDS[@]}" 2>/dev/null || true
    # tail --pid termina solo cuando se apaga su proceso; asi se ven los ultimos registros.
    [[ ${#VISTAS[@]} -gt 0 ]] && { wait "${VISTAS[@]}" 2>/dev/null || true; }
    [[ ${#LOGS_ACTIVOS[@]} -gt 0 ]] && resumen
    printf '%sListo, no queda nada corriendo.%s\n' "$VERDE" "$FIN"
  fi
}
trap apagar EXIT
trap 'exit 130' INT TERM HUP

esperar() { # esperar <pid> <url> <nombre> <log>
  local pid=$1 url=$2 nombre=$3 log=$4
  for _ in $(seq 1 120); do
    kill -0 "$pid" 2>/dev/null || { tail -n 40 "$log" | formatear "$log"; falla "$nombre se detuvo al arrancar (detalle en ${log#"$RAIZ"/})."; }
    curl -s -o /dev/null --max-time 2 "$url" && return 0
    sleep 0.5
  done
  tail -n 40 "$log" | formatear "$log"
  falla "$nombre no respondio en 60 segundos (detalle en ${log#"$RAIZ"/})."
}

if [[ "$BANK_ENVIRONMENT" == "SIMULATOR" ]]; then
  paso "Levantando la pasarela, el panel y el simulador de cobros (perfil $PERFIL, mismo puerto)..."
else
  paso "Levantando la pasarela y el panel (perfil $PERFIL, banco $BANK_ENVIRONMENT)..."
fi
# El jar NO trae application-local.properties (tiene credenciales): con el perfil local se pasa desde el
# disco. Como ubicacion adicional gana sobre application.properties; si el archivo falta, se ignora.
# --nexacreon.bank.environment va por linea de comandos para que BANK_ENVIRONMENT gane siempre sobre el archivo.
ARGS_JAVA=(--spring.profiles.active="$PERFIL" --server.port="$PUERTO" --nexacreon.bank.environment="$BANK_ENVIRONMENT")
if [[ "$PERFIL" == "local" ]]; then
  ARGS_JAVA+=(--spring.config.additional-location="optional:file:$PASARELA/src/main/resources/application-local.properties")
fi
java -jar "$JAR_PASARELA" "${ARGS_JAVA[@]}" >"$LOGS/pasarela.log" 2>&1 &
PIDS+=($!); PID_PASARELA=$!
LOGS_ACTIVOS+=("$LOGS/pasarela.log")
esperar "$PID_PASARELA" "http://localhost:$PUERTO/" "La pasarela" "$LOGS/pasarela.log"

if [[ $SOLO_ERRORES == 1 ]]; then MODO="solo advertencias y errores"; else MODO="todo (--solo-errores para ver solo los problemas)"; fi

if [[ "$BANK_ENVIRONMENT" == "SIMULATOR" ]]; then BANCO="Simulador de cobros (integrado)"; else BANCO="$BANK_ENVIRONMENT (${BANK_BASE_URL})"; fi

cat <<EOF

${VERDE}${NEGRITA}Nexacreon esta listo${FIN}
  Panel y API:  ${NEGRITA}http://localhost:$PUERTO${FIN}
  Banco:        $BANCO
  Registros:    logs/pasarela.log
  En pantalla:  $MODO

  ${TENUE}Ctrl+C para apagar todo.${FIN}

EOF

# Registros en vivo (necesita "tail --pid", de GNU coreutils; sin el, solo quedan en logs/).
if tail --pid=$$ -n 0 /dev/null 2>/dev/null; then
  if [[ "$BANK_ENVIRONMENT" == "SIMULATOR" ]]; then
    printf '%s──────────── registros en vivo: pasarela (con simulador integrado) ────────────%s\n' "$TENUE" "$FIN"
  else
    printf '%s─────────────────────────── registros en vivo: pasarela ───────────────────────────%s\n' "$TENUE" "$FIN"
  fi
  ver_en_vivo "$LOGS/pasarela.log" "$PID_PASARELA"
else
  aviso "Este sistema no tiene 'tail --pid': los registros no se muestran en vivo (estan en logs/)."
fi

# Si la pasarela se cae se avisa (sus ultimas lineas ya se vieron arriba).
while true; do
  for pid in "${PIDS[@]}"; do
    if ! kill -0 "$pid" 2>/dev/null; then
      sleep 1   # que la vista en vivo alcance a mostrar las ultimas lineas
      aviso "La pasarela se detuvo sola (detalle arriba y en logs/pasarela.log)."
      exit 1
    fi
  done
  sleep 2
done
