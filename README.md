# Nexacreon - conector QR BNB + simulador del banco

Una pasarela Spring Boot (Java 21, Maven) que sirve la API **y** el panel web (Vue 3 + Vite) desde
un solo puerto, mas un BNB simulado para probar sin credenciales:

| Modulo              | Puerto | Que es                                                                           |
|---------------------|--------|----------------------------------------------------------------------------------|
| `nexacreon-gateway` | 8080   | La pasarela: panel, API para comercios, `BnbQrProvider`, webhook, liquidaciones  |
| `nexacreon-web`     | (8080) | Codigo del panel; compilado se empaqueta dentro de la pasarela                   |
| `bnb-simulator`     | 8090   | BNB falso con las mismas rutas (interno: el panel lo usa a traves de la pasarela) |

Cuando el BNB entregue credenciales de pruebas, solo se cambia la configuracion:
`BNB_ENVIRONMENT=TEST` + `BNB_ACCOUNT_ID` + `BNB_AUTHORIZATION_ID`. El codigo no cambia.

## Estructura

```
nexacreon-gateway/src/main/java/bo/nexacreon/gateway/
  provider/                 contrato comun para cualquier banco
    PaymentProvider.java      createQr / getStatus / cancel
    QrChargeRequest, QrCharge, QrChargeStatus, ProviderQrState, ProviderException
    bnb/
      BnbQrProvider.java      conector BNB (token con cache, reintento en 401, mapeo de estados)
      BnbProperties.java      configuracion nexacreon.bnb.*
      BnbEnvironment.java     SIMULATOR / TEST / PROD
      BnbPaths.java           rutas de la API del BNB
      BnbConfig.java          RestClient con timeouts
  payment/                  dominio Nexacreon: pagos, comision 1%, idempotencia
  api/
    PaymentController.java    API para comercios  /api/v1/payments
    BnbWebhookController.java notificacion del banco  /webhooks/bnb
    PanelController, AdminController, AuthController   API del panel
    SimulatorProxyController.java  reenvia /sim/... al simulador (solo en SIMULATOR)
  web/SpaConfig.java        sirve el panel compilado desde el mismo puerto
  bootstrap/                administrador inicial y migraciones de datos al arrancar
    ApiErrorHandler.java

bnb-simulator/src/main/java/bo/nexacreon/bnbsim/
  BnbApiController.java     rutas tipo BNB (token, generar, estado, anular)
  SimControlController.java controles de prueba: pagar, vencer, reenviar webhook
  SimBank.java              estado en memoria + imagen QR real (ZXing) + numeros de QR/comprobante
  resources/application.properties   configuracion del simulador (sim.ids.* = numeros aleatorios o secuenciales)
```

## Ejecutar

```bash
./iniciar.sh                  # compila lo que cambio y levanta todo: http://localhost:8080
./iniciar.sh --sin-compilar   # arranca mas rapido con lo ya compilado
./iniciar.sh --solo-errores   # en pantalla solo advertencias y errores
./iniciar.sh --ayuda
```

El script revisa Java 21, Maven y Node 20, compila el panel (solo si cambio) y la pasarela, levanta
el simulador BNB y la pasarela, y espera a que respondan. **Todo corre mientras la terminal este
abierta: Ctrl+C (o cerrar la terminal) apaga todo**; no queda nada en segundo plano. Los registros
quedan en `logs/pasarela.log` y `logs/simulador.log`.

**Registros en vivo.** Una vez listo, la terminal muestra lo que van registrando la pasarela y el
simulador con el formato de la consola de Spring Boot: hora, nivel en color (INFO verde, WARN amarillo,
ERROR rojo), servicio, hilo, clase y mensaje. En los errores se ven la excepcion, los `Caused by` y las
lineas de nuestro codigo (`bo.nexacreon...`, con archivo y numero de linea); las de Spring/Java se resumen
en "... N lineas ocultas" y quedan completas en `logs/`. Al apagar se informa cuantos errores y
advertencias hubo. Los archivos de `logs/` no llevan colores. Requiere `tail` de GNU (Linux); sin el,
los registros solo quedan en `logs/`.

| Variable                    | Defecto     | Para que                                                    |
|-----------------------------|-------------|-------------------------------------------------------------|
| `PUERTO`                    | `8080`      | puerto del panel y la API                                   |
| `PERFIL`                    | `local`     | perfil de Spring (`local` = `application-local.properties`) |
| `BNB_ENVIRONMENT`           | `SIMULATOR` | `TEST` o `PROD`: usa el BNB real y no levanta el simulador  |

La primera vez, si falta `nexacreon-gateway/src/main/resources/application-local.properties`, el script
lo crea a partir del `.example` y pide completarlo (base de datos y administrador inicial). Ese archivo
esta en `.gitignore`.

Otras formas de trabajar:

```bash
mvn clean verify                     # compila y corre los tests

# desarrollo del panel con recarga en caliente (con ./iniciar.sh corriendo en otra terminal)
cd nexacreon-web && npm run dev      # http://localhost:5173 (llama a /api y /sim de la pasarela en 8080)

# solo la pasarela con H2 en memoria, sin Postgres
mvn -pl nexacreon-gateway spring-boot:run -Dspring-boot.run.profiles=default
```

## Panel web

**Ingreso.** La primera vez que se abre en una pestana, el gato de Nexacreon se arma por pixeles,
se desplaza y aparece el formulario (tocar la pantalla o una tecla lo salta; con "reducir movimiento"
del sistema se muestra quieto). Se adapta a escritorio, tablet y celular (vertical y acostado).

**Primer ingreso.** Al arrancar con la base vacia de usuarios, la pasarela crea el administrador con
`nexacreon.admin.username` / `nexacreon.admin.password` / `nexacreon.admin.full-name` de
`application-local.properties` (el ejemplo trae `admin` / `CAMBIAR`; solo se crea si todavia no
existe ningun administrador). Cambie la contrasena en *Mi cuenta*
despues de entrar: el archivo solo se usa la primera vez.

**Roles.**

| Rol           | Ve                                                                                  |
|---------------|-------------------------------------------------------------------------------------|
| Administrador | Todos los comercios, sus cobros y liquidaciones; alta y edicion de comercios; simulador |
| Comercio      | Solo sus cobros y liquidaciones; datos de su comercio (lectura) y su API key        |

**A donde va el dinero** (se elige por comercio, en su ficha):

- **Recauda Nexacreon** (`COLLECTED`): los QR se generan con la cuenta BNB de Nexacreon. En cada liquidacion
  Nexacreon le transfiere el neto (cobrado menos comision) a la cuenta bancaria registrada del comercio.
- **Cuenta directa** (`DIRECT`): los QR se generan con las credenciales BNB del propio comercio (se
  guardan cifradas con AES-GCM) y el banco le deposita directo. La liquidacion es un *cobro de comision*:
  el comercio le paga a Nexacreon.

**Flujo para asociar un comercio.** Comercios -> *Agregar comercio* -> en su ficha cargar la cuenta
bancaria (o las credenciales BNB si es cuenta directa) -> pestana *Accesos*: generar la API key para su
sistema y crear los usuarios que entraran al panel. Desde *Liquidaciones* se genera la liquidacion por
fecha de corte, se registra la transferencia y se descarga el comprobante en PDF.

## Probar el flujo completo

Lo mismo se puede hacer desde el panel (Cobros -> *Nuevo cobro QR* -> *Simular pago*). Por la API, el
sistema del comercio se identifica con su API key (panel: Comercios -> ficha -> Accesos -> *Generar API key*):

```bash
API_KEY=nxc_...        # se muestra una sola vez al generarla

# 1. Un comercio crea un cobro de Bs 150
curl -s -X POST localhost:8080/api/v1/payments/qr \
  -H "X-Api-Key: $API_KEY" -H 'Content-Type: application/json' \
  -d '{"externalReference":"orden-001","amount":150.00,"description":"Pedido 001"}'
# -> status PENDING, commission 1.50, netAmount 148.50, providerQrId (aleatorio, ej. 382261924), qrImageBase64

# 2. Simular que el cliente paga el QR (el simulador llama al webhook); <QR> = providerQrId del paso 1
curl -s -X POST localhost:8090/sim/qr/<QR>/pay -H 'Content-Type: application/json' -d '{}'

# 3. Ver el pago (reemplazar <ID> por el id del paso 1)
curl -s localhost:8080/api/v1/payments/<ID> -H "X-Api-Key: $API_KEY"
# -> status PAID, voucherId, paidAt
```

Otros casos utiles:

```bash
# (en la terminal se puede llamar al simulador directo en 8090; el panel pasa por la pasarela)
curl -s localhost:8090/sim/qr                                     # QR del simulador
curl -s -X POST localhost:8090/sim/qr/<QR>/resend-webhook       # webhook repetido (se ignora)
curl -s -X POST localhost:8090/sim/qr/<QR>/expire               # vencer un QR
curl -s -X POST localhost:8090/sim/tokens/revoke                  # forzar 401 -> el gateway renueva token
curl -s "localhost:8080/api/v1/payments/<ID>?refresh=true" -H "X-Api-Key: $API_KEY"   # consulta al banco
curl -s -X POST localhost:8080/api/v1/payments/<ID>/cancel -H "X-Api-Key: $API_KEY"
```

Para ver la imagen del QR: copiar `qrImageBase64` y abrir `data:image/png;base64,<valor>` en el navegador.

## Duracion del QR y avisos automaticos al comercio

**Duracion del QR.** Cada comercio tiene su duracion (5 minutos a 1 dia, por defecto 1 dia). Se elige al
registrarlo y se cambia en la ficha (Datos o Integracion) o en *Mi cuenta*. Un cobro puede pedir otra con
`expiresInMinutes` (1 a 1440). Al vencer, un proceso cada 30 s consulta al banco: si ya se pago, lo marca
pagado; si no, anula el QR en el banco y el cobro queda `EXPIRED`. Si el banco no responde, reintenta en la
siguiente vuelta. (El BNB solo recibe la fecha de vencimiento; la hora exacta la controla la pasarela.)

**Avisos (webhook saliente).** Si el comercio registra una direccion de aviso (ficha -> Integracion o
*Mi cuenta*), la pasarela le envia un `POST` JSON cada vez que un cobro cambia:

| Evento              | Cuando                          |
|---------------------|---------------------------------|
| `payment.paid`      | el cliente pago                 |
| `payment.expired`   | vencio sin pagarse              |
| `payment.cancelled` | se anulo                        |
| `payment.failed`    | el banco lo rechazo             |
| `test.ping`         | boton *Enviar prueba*           |

Cuerpo: `{"id": "<id del aviso>", "event": "...", "createdAt": "...", "data": { ...cobro... }}`.
Cabeceras: `X-Nexacreon-Event`, `X-Nexacreon-Delivery`, `X-Nexacreon-Timestamp` (segundos) y
`X-Nexacreon-Signature: v1=hex(HMAC-SHA256(secreto, timestamp + "." + cuerpo))`.

El sistema del comercio debe recalcular la firma con el cuerpo crudo, rechazar timestamps de mas de
5 minutos, responder 2xx rapido y usar `id` para no procesar dos veces el mismo aviso. El secreto
(`whsec_...`) se muestra una sola vez, con ejemplos en Node, Python y PHP. Si no responde 2xx se reintenta a
los 30 s, 2 min, 10 min, 30 min, 1 h, 3 h, 6 h y 12 h; despues queda `FAILED` y se puede reenviar a mano.
El aviso se guarda en la misma transaccion que el cambio del cobro (no se pierde si la pasarela se cae).

Proteccion SSRF: solo `https`, sin usuario/contrasena en la URL, sin redirecciones, y el dominio no puede
resolver a direcciones internas (localhost, 10/8, 172.16/12, 192.168/16, 169.254/16, 100.64/10, fc00::/7...).
Se revisa al guardar y antes de cada envio. Con `BNB_ENVIRONMENT=SIMULATOR` se permiten `http` y localhost.

**TIENDA 2 (prueba).** Con el simulador se crea sola (si no existe el id `tienda-2`): cobra en su propia
cuenta BNB (`tienda2-sim-account`), QR de 30 minutos y avisos al receptor del simulador. Los avisos que
"recibe" se ven en *Simulador BNB -> Avisos recibidos por las tiendas de prueba*.

Propiedades: `nexacreon.jobs.enabled` (true), `nexacreon.jobs.expiry-ms` (30000),
`nexacreon.webhooks.poll-ms` (5000), `nexacreon.demo-data` (true).

## Decisiones de diseno

- **No se confia en el webhook.** Cuando llega una notificacion, el gateway consulta el estado real al
  banco antes de marcar el pago como pagado. Un webhook falso o repetido no puede marcar nada como pagado.
- **Idempotencia.** Si un comercio repite `externalReference`, se devuelve el mismo cobro y no se genera otro QR.
- **Comision.** `commission = amount * nexacreon.commission-rate` (0.01), redondeo a centavos (HALF_UP);
  `netAmount` es lo que se le debe liquidar al comercio.
- **Multi-banco.** El resto del sistema solo conoce `PaymentProvider`. BCP o Red Enlace serian
  otras implementaciones de la misma interfaz.
- **Bloqueo optimista** (`@Version`) por si el webhook y una consulta llegan al mismo tiempo.

## Seguridad

- **Arranque bloqueado si la configuracion es insegura.** Con `BNB_ENVIRONMENT=TEST` o `PROD` la pasarela
  no arranca si `NEXACREON_SECRET` falta, es el de ejemplo o tiene menos de 32 caracteres (con la clave de
  desarrollo, que esta en el codigo, cualquiera podria fabricarse una sesion de administrador). En `PROD`
  la URL del BNB tiene que ser HTTPS. Si falta `BNB_WEBHOOK_SECRET` solo se avisa en el registro.
- **Sesiones del panel revocables.** Cada token lleva una version de sesion que se confirma contra la base
  en cada peticion. Deshabilitar un usuario, cambiar o restablecer su contrasena o dar de baja su comercio
  lo saca del panel al instante. Al cambiar la contrasena propia se cierran las demas sesiones y la actual
  recibe un token nuevo.
- **Bloqueo por intentos fallidos.** 5 contrasenas incorrectas seguidas bloquean ese usuario 15 minutos;
  20 fallos desde una misma IP bloquean la IP 15 minutos (HTTP 429). El tiempo de respuesta es el mismo
  exista o no el usuario.
- **Idempotencia estricta.** Repetir `externalReference` con el mismo monto y moneda devuelve el mismo
  cobro; con otro monto o moneda responde 422 (no se devuelve un cobro distinto al pedido).
- **Cabeceras.** CSP estricta (solo scripts del propio servidor), sin iframes, HSTS por HTTPS, sin
  Referer hacia otros sitios y sin camara/microfono/ubicacion.
- API keys: 40 caracteres al azar (~238 bits); en la base solo queda su SHA-256. Credenciales BNB de los
  comercios cifradas con AES-256-GCM. Contrasenas con BCrypt.

## Configuracion (variables de entorno)

| Variable                     | Defecto                   | Nota                                 |
|------------------------------|---------------------------|--------------------------------------|
| `BNB_ENVIRONMENT`            | `SIMULATOR`               | `SIMULATOR`, `TEST`, `PROD`          |
| `BNB_BASE_URL`               | (segun ambiente)          | para apuntar a otra URL              |
| `BNB_ACCOUNT_ID`             | `nexacreon-sim-account`      | credencial del BNB                   |
| `BNB_AUTHORIZATION_ID`       | `nexacreon-sim-secret`       | credencial del BNB                   |
| `BNB_DESTINATION_ACCOUNT_ID` | `1`                       | `1` o `2`, segun indique el banco    |
| `BNB_WEBHOOK_SECRET`         | (vacio)                   | si se define, el webhook lo exige    |

El secreto del webhook debe coincidir con `SIM_WEBHOOK_SECRET` del simulador.

## Pendiente antes de produccion

1. **Verificar el contrato con el BNB.** Rutas, campos y codigos de estado (1 pendiente, 2 pagado,
   3 vencido, 4 error) vienen de una integracion de codigo abierto, no de documentacion oficial.
   Confirmar tambien como autentica el BNB su webhook (IP, firma o secreto) y su formato exacto.
2. **Migraciones** con Flyway y `ddl-auto: validate`.
3. **Conciliacion diaria con el banco** (las liquidaciones se registran a mano con el numero de transferencia).
4. **Credenciales** (`nexacreon.security.secret`, base de datos) en un gestor de secretos, nunca en el repositorio.
   Si cambia `nexacreon.security.secret`, las credenciales BNB guardadas de los comercios ya no se pueden descifrar.
5. **Avisos con varias instancias:** el envio de avisos y el vencimiento de QR corren en cada instancia; con mas
   de una hay que dejarlos activos en una sola (`nexacreon.jobs.enabled=false` en las demas) o usar un bloqueo
   compartido (ShedLock).
6. **Detras de un proxy (Nginx, balanceador):** configurar `server.forward-headers-strategy` para que el bloqueo
   por IP vea la IP real del cliente, y limitar la tasa de peticiones de `/api/v1` y `/webhooks` en el proxy.
   El bloqueo de ingresos vive en memoria: con varias instancias hay que llevarlo a Redis o a la base.
7. **Sesion del panel en cookie httpOnly** en vez de `localStorage` (hoy la CSP reduce el riesgo de que un
   script ajeno la lea, pero una cookie httpOnly lo elimina).
8. **En produccion** usar `BNB_ENVIRONMENT=PROD`: la pasarela deja de reenviar `/sim/` y el simulador
   no se levanta. El jar de la pasarela ya trae el panel; basta publicar el puerto 8080 detras de HTTPS.
