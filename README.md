# Nexacreon - Pasarela de cobros QR

Una pasarela Spring Boot (Java 21, Maven, proyecto raiz `nexacreon-cobros`) que sirve la API **y** el
panel web (Vue 3 + Vite) desde un solo puerto, con un **Simulador de cobros** integrado para probar sin
credenciales del banco:

| Modulo              | Puerto | Que es                                                                           |
|---------------------|--------|----------------------------------------------------------------------------------|
| `nexacreon-gateway` | 8080   | La pasarela: panel, API para comercios, `BankQrProvider`, webhook, liquidaciones y simulador (paquete `simulator/`) |
| `nexacreon-web`     | (8080) | Codigo del panel; compilado se empaqueta dentro de la pasarela                   |

El simulador corre en el mismo puerto (8080) y solo existe con `BANK_ENVIRONMENT=SIMULATOR`: el banco
simulado atiende en `/sim/bank/**` y sus controles en `/sim/**`. Cuando el banco entregue credenciales y
URL de pruebas, solo se cambia la configuracion: `BANK_ENVIRONMENT=TEST` + `BANK_BASE_URL` +
`BANK_ACCOUNT_ID` + `BANK_AUTHORIZATION_ID`. El codigo no cambia.

## Estructura

```
nexacreon-gateway/src/main/java/bo/nexacreon/gateway/
  provider/                 contrato comun para cualquier banco
    PaymentProvider.java      createQr / getStatus / cancel
    QrChargeRequest, QrCharge, QrChargeStatus, ProviderQrState, ProviderException
    bank/
      BankQrProvider.java     conector del banco (token con cache, reintento en 401, mapeo de estados; codigo "QR")
      BankProperties.java     configuracion nexacreon.bank.*
      BankEnvironment.java    SIMULATOR / TEST / PROD (sin URLs: la URL del banco viene de BANK_BASE_URL)
      BankPaths.java          rutas de la API del banco
      BankConfig.java         RestClient con timeouts
  payment/                  dominio Nexacreon: pagos, comision 1%, idempotencia
  api/
    PaymentController.java    API para comercios  /api/v1/payments
    BankWebhookController.java notificacion del banco  /webhooks/bank
    PanelController, AdminController, AuthController   API del panel
    ApiErrorHandler.java
  web/SpaConfig.java        sirve el panel compilado desde el mismo puerto
  bootstrap/                administrador inicial y migraciones de datos al arrancar (BankRenameMigration)
  simulator/                Simulador de cobros (solo con BANK_ENVIRONMENT=SIMULATOR)
    SimulatedBankController.java  API del banco simulado /sim/bank (token, generar, estado, anular)
    SimControlController.java     controles de prueba /sim: pagar, vencer, reenviar webhook
    MerchantHookController.java   receptor de avisos de las tiendas de prueba POST /sim/merchant-hooks/{tag}
    SimBank.java                  estado en memoria + imagen QR real (ZXing) + numeros de QR/comprobante
    SimProperties.java            configuracion nexacreon.simulator.* (ids.* = numeros aleatorios o secuenciales)
    SimulatorSecurityConfig, SimulatorRequestMatchers, SimulatorEnvironmentPostProcessor, SimulatorStartupCheck
                                  seguridad del simulador (ver "Seguridad")
```

## Ejecutar

```bash
./iniciar.sh                  # compila lo que cambio y levanta todo: http://localhost:8080
./iniciar.sh --sin-compilar   # arranca mas rapido con lo ya compilado
./iniciar.sh --solo-errores   # en pantalla solo advertencias y errores
./iniciar.sh --ayuda
```

El script revisa Java 21, Maven y Node 20, compila el panel (solo si cambio) y la pasarela, levanta
la pasarela (con el simulador de cobros integrado en el mismo puerto) y espera a que responda. **Todo
corre mientras la terminal este abierta: Ctrl+C (o cerrar la terminal) apaga todo**; no queda nada en
segundo plano. Los registros quedan en `logs/pasarela.log` (ya no existe `logs/simulador.log`).

**Registros en vivo.** Una vez listo, la terminal muestra lo que va registrando la pasarela con el
formato de la consola de Spring Boot: hora, nivel en color (INFO verde, WARN amarillo, ERROR rojo),
servicio (las lineas del simulador se etiquetan `simulador`), hilo, clase y mensaje. En los errores se ven la excepcion, los `Caused by` y las
lineas de nuestro codigo (`bo.nexacreon...`, con archivo y numero de linea); las de Spring/Java se resumen
en "... N lineas ocultas" y quedan completas en `logs/`. Al apagar se informa cuantos errores y
advertencias hubo. Los archivos de `logs/` no llevan colores. Requiere `tail` de GNU (Linux); sin el,
los registros solo quedan en `logs/`.

| Variable                    | Defecto     | Para que                                                    |
|-----------------------------|-------------|-------------------------------------------------------------|
| `PUERTO`                    | `8080`      | puerto del panel y la API                                   |
| `PERFIL`                    | `local`     | perfil de Spring (`local` = `application-local.properties`) |
| `BANK_ENVIRONMENT`          | `SIMULATOR` | `TEST` o `PROD`: usa el banco (exige `BANK_BASE_URL`) y no hay simulador |

La primera vez, si falta `nexacreon-gateway/src/main/resources/application-local.properties`, el script
lo crea a partir del `.example` y pide completarlo (base de datos y administrador inicial). Ese archivo
esta en `.gitignore`. El jar NO incluye ese archivo: `iniciar.sh` lo pasa con
`--spring.config.additional-location=optional:file:.../application-local.properties`; quien arranque el
jar a mano con el perfil `local` debe pasar ese mismo argumento.

Otras formas de trabajar:

```bash
mvn clean verify                     # compila y corre los tests (pasarela con el simulador integrado)
mvn -pl nexacreon-gateway test -Dtest='bo.nexacreon.gateway.simulator.*Test'   # solo los tests del simulador

# desarrollo del panel con recarga en caliente (con ./iniciar.sh corriendo en otra terminal)
cd nexacreon-web && npm run dev      # http://localhost:5173 (llama a /api y /sim de la pasarela en 8080)

# solo la pasarela con H2 en memoria, sin Postgres
BANK_ENVIRONMENT=SIMULATOR mvn -pl nexacreon-gateway spring-boot:run -Dspring-boot.run.profiles=default
```

`BANK_ENVIRONMENT` es obligatoria (sin ella la pasarela no arranca); `iniciar.sh` la pone en `SIMULATOR`.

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
| Administrador | Todos los comercios, sus cobros y liquidaciones; alta y edicion de comercios; Simulador de cobros |
| Comercio      | Solo sus cobros y liquidaciones; datos de su comercio (lectura) y su API key        |

**A donde va el dinero** (se elige por comercio, en su ficha):

- **Recauda Nexacreon** (`COLLECTED`): los QR se generan con la cuenta del banco de Nexacreon. En cada liquidacion
  Nexacreon le transfiere el neto (cobrado menos comision) a la cuenta bancaria registrada del comercio.
- **Cuenta directa** (`DIRECT`): los QR se generan con las credenciales del banco del propio comercio
  (pestana *Credenciales del banco*, `PUT /api/admin/merchants/{id}/bank-credentials`, JSON `bankCredentials`;
  se guardan cifradas con AES-GCM) y el banco le deposita directo. La liquidacion es un *cobro de comision*:
  el comercio le paga a Nexacreon.

**Flujo para asociar un comercio.** Comercios -> *Agregar comercio* -> en su ficha cargar la cuenta
bancaria (o las credenciales del banco si es cuenta directa) -> pestana *Accesos*: generar la API key para su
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
#    Los /sim/... piden sesion del panel: login y luego Authorization: Bearer
TOKEN=$(curl -s -X POST localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"<su contrasena>"}' | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')
curl -s -X POST localhost:8080/sim/qr/<QR>/pay -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{}'

# 3. Ver el pago (reemplazar <ID> por el id del paso 1)
curl -s localhost:8080/api/v1/payments/<ID> -H "X-Api-Key: $API_KEY"
# -> status PAID, voucherId, paidAt
```

Otros casos utiles:

```bash
# (controles del simulador en 8080, solo con BANK_ENVIRONMENT=SIMULATOR; usan $TOKEN del paso 2, solo ADMIN)
H="Authorization: Bearer $TOKEN"
curl -s localhost:8080/sim/qr -H "$H"                                      # QR del simulador
curl -s -X POST localhost:8080/sim/qr/<QR>/resend-webhook -H "$H"        # webhook repetido (se ignora)
curl -s -X POST localhost:8080/sim/qr/<QR>/expire -H "$H"                # vencer un QR
curl -s -X POST localhost:8080/sim/tokens/revoke -H "$H"                   # forzar 401 -> el gateway renueva token
curl -s "localhost:8080/api/v1/payments/<ID>?refresh=true" -H "X-Api-Key: $API_KEY"   # consulta al banco
curl -s -X POST localhost:8080/api/v1/payments/<ID>/cancel -H "X-Api-Key: $API_KEY"
```

Para ver la imagen del QR: copiar `qrImageBase64` y abrir `data:image/png;base64,<valor>` en el navegador.

## Duracion del QR y avisos automaticos al comercio

**Duracion del QR.** Cada comercio tiene su duracion (5 minutos a 1 dia, por defecto 1 dia). Se elige al
registrarlo y se cambia en la ficha (Datos o Integracion) o en *Mi cuenta*. Un cobro puede pedir otra con
`expiresInMinutes` (1 a 1440). Al vencer, un proceso cada 30 s consulta al banco: si ya se pago, lo marca
pagado; si no, anula el QR en el banco y el cobro queda `EXPIRED`. Si el banco no responde, reintenta en la
siguiente vuelta. (El banco solo recibe la fecha de vencimiento; la hora exacta la controla la pasarela.)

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
Se revisa al guardar y antes de cada envio. Con `BANK_ENVIRONMENT=SIMULATOR` se permiten `http` y localhost.

**Codigo de proveedor.** En los cobros y en los avisos el campo `provider` vale `"QR"` (cambio de contrato
visible para los comercios: antes llevaba otro codigo; hay que ajustar lo que lo compare).

**TIENDA 2 (prueba).** Con el simulador se crea sola (si no existe el id `tienda-2`): cobra en su propia
cuenta del banco simulado (`tienda2-sim-account`), QR de 30 minutos y avisos al receptor del simulador
(`POST /sim/merchant-hooks/{tag}`). Los avisos que "recibe" se ven en *Simulador de cobros -> Avisos
recibidos por las tiendas de prueba*. Si la pasarela arranca en otro puerto, la direccion de aviso de las
tiendas de prueba se corrige sola.

Propiedades: `nexacreon.jobs.enabled` (true), `nexacreon.jobs.expiry-ms` (30000),
`nexacreon.webhooks.poll-ms` (5000), `nexacreon.demo-data` (true).

## Decisiones de diseno

- **No se confia en el webhook.** Cuando llega una notificacion, el gateway consulta el estado real al
  banco antes de marcar el pago como pagado. Un webhook falso o repetido no puede marcar nada como pagado.
- **Idempotencia.** Si un comercio repite `externalReference`, se devuelve el mismo cobro y no se genera otro QR.
- **Comision.** `commission = amount * nexacreon.commission-rate` (0.01), redondeo a centavos (HALF_UP);
  `netAmount` es lo que se le debe liquidar al comercio.
- **Multi-banco.** El resto del sistema solo conoce `PaymentProvider`. BCP o Red Enlace serian
  otras implementaciones de la misma interfaz (con otro codigo de proveedor; el actual es `"QR"`).
- **Simulador aislado.** `simulator/` no importa nada del resto de la pasarela y nada fuera de el lo importa
  (salvo `security/ProductionGuard`): el conector le habla por HTTP (`/sim/bank`) como a un banco real.
- **Bloqueo optimista** (`@Version`) por si el webhook y una consulta llegan al mismo tiempo.

## Seguridad

- **Arranque bloqueado si la configuracion es insegura.** Con `BANK_ENVIRONMENT=TEST` o `PROD` la pasarela
  no arranca si `NEXACREON_SECRET` falta, es el de ejemplo o tiene menos de 32 caracteres (con la clave de
  desarrollo, que esta en el codigo, cualquiera podria fabricarse una sesion de administrador). Tampoco
  arranca sin `BANK_BASE_URL`, y en `PROD` la URL tiene que ser HTTPS y las credenciales `BANK_ACCOUNT_ID` /
  `BANK_AUTHORIZATION_ID` deben existir y no ser las publicas del simulador (en TEST solo se avisa). Si falta
  `BANK_WEBHOOK_SECRET` solo se avisa en el registro. Sin `BANK_ENVIRONMENT` no arranca.
- **Simulador acotado.** Solo existe con `BANK_ENVIRONMENT=SIMULATOR`; en TEST/PROD `ProductionGuard`
  bloquea el arranque si estuviera activo. `/sim/bank/**` solo responde a la misma maquina (origen loopback,
  sin cabeceras de proxy, Host local) y con una clave interna aleatoria por arranque (cabecera
  `X-Nexacreon-Sim-Key`, `SimulatorEnvironmentPostProcessor`). El receptor `POST /sim/merchant-hooks/{tag}`
  exige loopback, JSON y Host local. Los controles `/sim/**` piden sesion del panel (ADMIN; pagar un QR,
  ADMIN o MERCHANT). La pasarela no arranca con el simulador si `server.forward-headers-strategy` o
  `server.tomcat.remoteip.*` estan configurados (`SimulatorStartupCheck`).
- **Sesiones del panel revocables.** Cada token lleva una version de sesion que se confirma contra la base
  en cada peticion. Deshabilitar un usuario, cambiar o restablecer su contrasena o dar de baja su comercio
  lo saca del panel al instante. Al cambiar la contrasena propia se cierran las demas sesiones y la actual
  recibe un token nuevo.
- **Pantallas del panel solo con sesion.** Escribir la URL de una pantalla (`/cobros`, `/comercios`...) no
  alcanza: el router exige sesion en todas salvo `/login`, la confirma con el servidor (`GET /api/auth/me`)
  la primera vez en cada pestana y revisa vencimiento e inactividad en cada cambio de pantalla. La
  inactividad (2 horas) se guarda y cuenta aunque la pestana se haya cerrado; cerrar sesion en una pestana
  la cierra en las demas. Los datos igual los protege la API: sin token valido responde 401.
- **Bloqueo por intentos fallidos.** 5 contrasenas incorrectas seguidas bloquean ese usuario 15 minutos;
  20 fallos desde una misma IP bloquean la IP 15 minutos (HTTP 429). El tiempo de respuesta es el mismo
  exista o no el usuario.
- **Idempotencia estricta.** Repetir `externalReference` con el mismo monto y moneda devuelve el mismo
  cobro; con otro monto o moneda responde 422 (no se devuelve un cobro distinto al pedido).
- **Cabeceras.** CSP estricta (solo scripts del propio servidor), sin iframes, HSTS por HTTPS, sin
  Referer hacia otros sitios y sin camara/microfono/ubicacion.
- API keys: 40 caracteres al azar (~238 bits); en la base solo queda su SHA-256. Credenciales del banco de los
  comercios cifradas con AES-256-GCM. Contrasenas con BCrypt.

## Configuracion (variables de entorno)

| Variable                     | Defecto                   | Nota                                                   |
|------------------------------|---------------------------|--------------------------------------------------------|
| `BANK_ENVIRONMENT`           | (sin defecto, OBLIGATORIA) | `SIMULATOR`, `TEST`, `PROD`; sin ella no arranca (`iniciar.sh` pone `SIMULATOR`) |
| `BANK_BASE_URL`              | (vacio)                   | obligatoria en TEST/PROD (las URLs del banco no estan en el codigo); PROD exige HTTPS |
| `BANK_ACCOUNT_ID`            | (sin defecto)             | credencial de Nexacreon en el banco; en SIMULATOR se usa la del simulador |
| `BANK_AUTHORIZATION_ID`      | (sin defecto)             | idem; en PROD bloquea si falta o es la publica del simulador, en TEST avisa |
| `BANK_DESTINATION_ACCOUNT_ID`| `1`                       | `1` o `2`, segun indique el banco                      |
| `BANK_WEBHOOK_SECRET`        | (vacio)                   | si se define, el webhook lo exige; el simulador usa el mismo secreto |
| `SIM_ACCOUNT_ID`             | `nexacreon-sim-account`   | cuenta del simulador (solo SIMULATOR)                  |
| `SIM_AUTHORIZATION_ID`       | `nexacreon-sim-secret`    | clave del simulador (solo SIMULATOR)                   |
| `SIM_WEBHOOK_URL`            | `http://localhost:<puerto>/webhooks/bank` | a donde avisa el simulador; vacio = no avisa |
| `SIM_IDS_MODE`               | `RANDOM`                  | `RANDOM` o `SEQUENTIAL` (numeros de QR y comprobante)  |

Propiedades: `nexacreon.bank.*` (pasarela) y `nexacreon.simulator.*` (ver `application.properties`).

**Base de datos al actualizar.** Al arrancar, `bootstrap/BankRenameMigration` (solo Postgres, idempotente)
renombra las columnas de credenciales de los comercios a `provider_*` y cambia el codigo de proveedor de los
cobros y avisos guardados a `QR`. No hay vuelta atras salvo un respaldo: hacer `pg_dump` antes de actualizar.

## Pendiente antes de produccion

1. **Verificar el contrato con el banco.** Rutas, campos y codigos de estado (1 pendiente, 2 pagado,
   3 vencido, 4 error) vienen de una integracion de codigo abierto, no de documentacion oficial.
   Confirmar tambien como autentica el banco su webhook (IP, firma o secreto) y su formato exacto.
2. **Migraciones** con Flyway y `ddl-auto: validate`.
3. **Conciliacion diaria con el banco** (las liquidaciones se registran a mano con el numero de transferencia).
4. **Credenciales** (`nexacreon.security.secret`, base de datos) en un gestor de secretos, nunca en el repositorio.
   Si cambia `nexacreon.security.secret`, las credenciales del banco guardadas de los comercios ya no se pueden descifrar.
5. **Avisos con varias instancias:** el envio de avisos y el vencimiento de QR corren en cada instancia; con mas
   de una hay que dejarlos activos en una sola (`nexacreon.jobs.enabled=false` en las demas) o usar un bloqueo
   compartido (ShedLock).
6. **Detras de un proxy (Nginx, balanceador):** en TEST/PROD configurar `server.forward-headers-strategy` para
   que el bloqueo por IP vea la IP real del cliente (es incompatible con el simulador: con el simulador activo
   la pasarela no arranca si esa propiedad o `server.tomcat.remoteip.*` estan configuradas), y limitar la tasa de peticiones de `/api/v1` y `/webhooks` en el proxy.
   El bloqueo de ingresos vive en memoria: con varias instancias hay que llevarlo a Redis o a la base.
7. **Sesion del panel en cookie httpOnly** en vez de `localStorage` (hoy la CSP reduce el riesgo de que un
   script ajeno la lea, pero una cookie httpOnly lo elimina).
8. **En produccion** usar `BANK_ENVIRONMENT=PROD` con `BANK_BASE_URL` (HTTPS): el simulador de cobros no
   existe en TEST/PROD y `ProductionGuard` bloquea el arranque si estuviera activo. El jar de la pasarela ya trae el panel; basta publicar el puerto 8080 detras de HTTPS.
