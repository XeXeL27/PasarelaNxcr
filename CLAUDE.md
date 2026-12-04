# CLAUDE.md - Nexacreon (Pasarela de cobros QR)

Contexto para Claude Code. El detalle funcional esta en
[README.md](README.md); aca van las reglas de trabajo. Si algo de aca contradice al README, gana el
codigo y se corrige el documento.

## Modulos

| Modulo              | Stack                                        | Codigo                                    |
|---------------------|----------------------------------------------|-------------------------------------------|
| `nexacreon-gateway` | Java 21, Spring Boot 3.4, JPA, Security, H2/Postgres, ZXing | `src/main/java/bo/nexacreon/gateway/` |
| `nexacreon-web`     | Vue 3 + TypeScript + Vite + Pinia, lucide-vue-next | `src/` (se empaqueta en la pasarela desde `dist/`) |

Proyecto Maven raiz: `nexacreon-cobros` (un solo modulo Java, `nexacreon-gateway`). El simulador esta
integrado en la pasarela (paquete `simulator/`), mismo puerto 8080.

Paquetes de la pasarela: `api/` (controladores y `dto/`), `payment/`, `merchant/`, `settlement/`,
`notify/` (avisos salientes), `provider/` (contrato `PaymentProvider`) y `provider/bank/` (conector
`BankQrProvider`), `simulator/` (Simulador de cobros: banco simulado `/sim/bank/**`, controles `/sim/**`),
`security/`, `common/`, `bootstrap/` (arranque y migraciones de datos), `config/`, `web/`.

## Compilar y probar

```bash
mvn clean verify                                        # todo: compila y corre los tests de Java
mvn -pl nexacreon-gateway test -Dtest=PaymentFlowTest   # una clase de la pasarela
mvn -pl nexacreon-gateway test -Dtest='PaymentFlowTest#validaElRequest'   # un test
mvn -pl nexacreon-gateway test -Dtest='bo.nexacreon.gateway.simulator.*Test'   # tests del simulador
cd nexacreon-web && npm run typecheck                   # tipos del panel (no hay tests del panel)
cd nexacreon-web && npm run build                       # vue-tsc + vite build -> dist/
./iniciar.sh                                            # compila lo que cambio y levanta todo en 8080
```

- Los tests usan H2 en memoria y `src/test/resources/config/application.properties`
  (`nexacreon.jobs.enabled=false`, `nexacreon.demo-data=false`): las tareas periodicas se llaman a mano.
- Tests de la pasarela: `@SpringBootTest` + `MockMvc`, el banco reemplazado con `@MockitoBean BankQrProvider`.
  Nombres de metodo en espanol y camelCase que describen la regla (`webhookSoloMarcaPagadoSiElBancoLoConfirma`).
- El ambiente es obligatorio: `nexacreon.bank.environment` (`BANK_ENVIRONMENT`) no tiene defecto; los tests lo
  fijan en SIMULATOR en `src/test/resources/config/application.properties` e `iniciar.sh` tambien.
- `mvn -pl nexacreon-gateway spring-boot:run` funciona; el jar ya no incluye `application-local.properties`
  (`iniciar.sh` lo pasa con `--spring.config.additional-location=optional:file:...`).

## Reglas que no se discuten

### Datos sensibles
- **Nunca leer, mostrar ni subir** `nexacreon-gateway/src/main/resources/application-local.properties`
  (credenciales reales; esta en `.gitignore`). Para ver que claves existen usar el `.example`.
- Ningun secreto, contrasena o clave en el codigo ni en el repositorio. Los valores `nexacreon-sim-*`
  son del simulador y son publicos.
- No registrar en logs API keys, contrasenas, secretos ni credenciales del banco (como mucho el prefijo).

### Dinero y pagos (README, "Decisiones de diseno")
- Montos siempre `BigDecimal`, escala 2, `RoundingMode.HALF_UP`. Nunca `double`/`float`.
- Comision: `PaymentService.commissionFor(amount, rate)`; `netAmount = amount - commission`.
- **No se confia en el webhook**: un pago solo pasa a `PAID` despues de consultar el estado real al banco.
- Idempotencia por `externalReference`: mismo monto y moneda devuelve el mismo cobro; distinto -> 422.
- Entidades con `@Version` (bloqueo optimista). Antes de anular o vencer un QR se consulta al banco.
- El resto del sistema solo conoce `PaymentProvider`; nada fuera de `provider/bank/` habla con el banco.
- Simulador: nada fuera de `simulator/` importa ese paquete, salvo `security/ProductionGuard`; `simulator/`
  no importa del resto de la pasarela y el conector le habla por HTTP (`/sim/bank`) como a un banco real.
  Solo existe con `nexacreon.bank.environment=SIMULATOR`; en TEST/PROD `ProductionGuard` bloquea si esta activo.
- La hora se obtiene con el `Clock` inyectado (`Instant.now(clock)`), no con `Instant.now()`.

### Seguridad (README, "Seguridad")
- API de comercios autenticada con `X-Api-Key` (solo se guarda su SHA-256); panel con JWT y version de sesion.
- Cada consulta filtra por el comercio del `Actor.current()`; un comercio nunca ve datos de otro.
- Credenciales del banco de comercios (`provider_*`, API `bankCredentials`) cifradas con `SecretCrypto` (AES-256-GCM); contrasenas con BCrypt.
- Avisos salientes: firma HMAC (`WebhookSigner`) y URL validada con `WebhookUrlPolicy` (anti SSRF).
- CSP estricta `script-src 'self'`: el panel no carga scripts, fuentes ni estilos de otros dominios.
- `ProductionGuard` impide arrancar en TEST/PROD con configuracion insegura: no debilitarlo.

### Convenciones de codigo
- Identificadores en ingles; comentarios, mensajes al usuario, logs y nombres de tests en espanol
  **sin tildes ni enie** (ASCII: "accion", "dueno"). Excepcion: las expresiones regulares de datos
  (`common/Patterns.java`, `lib/rules.ts`) que aceptan tildes y Ñ.
- Java: inyeccion por constructor (sin `@Autowired` en campos), `record` para comandos y respuestas,
  `@Transactional` en los servicios, logs `slf4j` con `clave={}`.
- Errores: `BusinessRuleException` (422, con campo opcional), `NotFoundException` (404); los traduce
  `api/ApiErrorHandler` al formato `{"error","message","fields"}`. No lanzar `RuntimeException` generica.
- Entidades JPA: `@Table(name = "snake_case")` y `@Column(name = "snake_case")`. El esquema lo genera
  Hibernate (`ddl-auto=update`); no hay Flyway. Cambios de datos en bases existentes: migracion
  idempotente en `bootstrap/` (ver `BrandRenameMigration` y `BankRenameMigration`).
- Textos guardados: normalizar con `common/Texts` (nombres en MAYUSCULAS). Validacion igual en
  servidor (`Patterns.java`) y panel (`lib/rules.ts`): si cambia una, cambia la otra.
- Panel: `<script setup lang="ts">`, componentes `components/ui/Nx*`, colores y sombras solo desde
  `styles/tokens.css` (`var(--...)`), HTTP solo con `lib/api.ts`, confirmaciones con `dialog` de
  `composables/useDialog`, etiquetas de valores de la API en `lib/labels.ts`, alias `@/`.

## Documentacion

- `README.md`: unica documentacion funcional. Al cerrar un cambio visible (API, panel, configuracion,
  seguridad, pendientes) se actualiza la seccion que corresponda.
- `README.md` -> "Pendiente antes de produccion": lista de lo que falta; tachar o quitar al resolver.

## Prohibido en codigo nuevo (revisar antes de dar un cambio por terminado)

Pasarela (`.java`, `.properties`):
- `System.out`/`System.err`/`printStackTrace` (usar slf4j); `@Autowired` en campos.
- `BigDecimal.equals` para comparar montos (usar `compareTo`); `setScale(2)` sin `RoundingMode.HALF_UP`.
- `Instant.now()`/`LocalDate.now()` sin `clock` en `src/main`; `throw new RuntimeException(`.
- SQL armado con concatenacion (`JdbcTemplate`/`@Query` solo con `?` o `:param`).
- Clientes HTTP (`RestClient`, `RestTemplate`, `WebClient`) fuera de `provider/`, `notify/` y `simulator/`.
- Columna nueva `nullable = false` en tabla existente sin valor por defecto (rompe bases con datos);
  columnas con precision y longitud explicitas (montos `precision = 14, scale = 2`).
- Endpoint nuevo sin cubrir en `SecurityConfig` con su rol; credenciales del banco devueltas en un DTO.
- Secretos comparados sin tiempo constante (webhook del banco); `WebhookUrlPolicy` se aplica al guardar
  la URL y al enviar el aviso.

Panel (`.vue`, `.ts`, `.css`):
- Colores o sombras literales fuera de `styles/tokens.css`; atributo `style="` en plantillas.
- `fetch`/`axios` fuera de `lib/api.ts`; `alert`/`confirm`/`prompt` nativos; `v-html`.
- URLs externas en recursos (CSP); `localStorage`/`sessionStorage` fuera de `stores/session.ts`.
- Imports `'../../`; `: any`/`as any` (tipos en `lib/types.ts`); `<button>`/`<input>` nativos en `views/`
  (usar `Nx*`; dentro de `components/ui/` si se permite).
- Estados de la API (`'PAID'`, ...) mostrados sin `lib/labels.ts`. Errores de formulario con
  `useFormErrors().fromApi`.

## Forma de trabajar

- Antes de crear un archivo, copiar la forma del vecino mas parecido: servicio `payment/PaymentService.java`,
  controlador `api/PaymentController.java` + `api/dto/`, pantalla `views/merchants/MerchantCreateWindow.vue`
  + `merchantForm.ts`, tests `PaymentFlowTest.java` (API de comercios) y `PanelAdminTest.java` (panel).
- Cada cambio de comportamiento lleva su test. Correr solo lo afectado: Java -> `-Dtest=<Clases>`;
  `simulator/` -> tests del simulador; panel -> `npm run typecheck`; `pom.xml`, `security/`, `config/`,
  entidades o `application*.properties` -> `mvn clean verify`. No dar por bueno sin ver la salida real.
- No marcar tests `@Disabled` ni aflojar asserts para que pasen: diagnosticar.
- Si el cambio toca dinero, sesiones, API keys, credenciales, webhooks o CSP: repasar "Seguridad" del README.
- No hacer commit ni push salvo que el usuario lo pida.
