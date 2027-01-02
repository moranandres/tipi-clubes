# TIPI 3.0 · Sistema de gestión de clubes de robótica y programación

[![Integración continua](https://github.com/moranandres/tipi-clubes/actions/workflows/integracion-continua.yml/badge.svg?branch=main)](https://github.com/moranandres/tipi-clubes/actions/workflows/integracion-continua.yml?query=branch%3Amain)

**Título oficial del proyecto:** Diseño e implementación de un sistema web multiinstitucional para la gestión administrativa de clubes de robótica y programación del proyecto TIPI 3.0

Sistema web multiinstitucional para administrar, monitorear y evaluar los clubes de robótica y programación de las instituciones educativas fiscales de la Zona 8 adheridas al proyecto de vinculación TIPI 3.0.

## Estructura del repositorio

| Carpeta | Contenido |
| --- | --- |
| `backend/` | API REST con Java 17, Spring Boot 4, Spring Security (JWT), Flyway y PostgreSQL. |
| `web/` | Frontend oficial con Next.js 16 (App Router, Cache Components) y Tailwind CSS 4. Es el único frontend del sistema. |
| `herramientas/tipos-api/` | Descarga el documento OpenAPI del backend y genera `web/src/lib/api/tipos-api.d.ts`. |
| `herramientas/diagramas/` | Valida los diagramas de `docs/diagramas/` y los exporta a SVG y PNG con PlantUML. |
| `docs/` | Diagnóstico inicial, diagramas de arquitectura y de diseño detallado en PlantUML y catálogo de casos de uso (`docs/diagramas/`), scripts SQL de pruebas, el plan de carga (`docs/pruebas/carga/`), los planes de escaneo de seguridad (`docs/pruebas/seguridad/`), los guiones de prueba de sistema (`docs/pruebas/sistema/`) y los datos ficticios de demostración. |

El antiguo frontend estático (`frontend/`, HTML + Bootstrap servido en el puerto 5500) se retiró en el Paso 4. Sus flujos de contraseña (cambio obligatorio de la clave temporal, recuperación y restablecimiento) viven ahora en `web/` en `/cambiar-clave`, `/recuperar` y `/restablecer`. Los enlaces antiguos `verificar-certificado.html` y `restablecer.html` redirigen a `/verificar` y `/restablecer`.

## Desarrollo local

Requisitos: JDK 17 o superior, Node.js 20.9 o superior y PostgreSQL 15 o superior.

1. Crear la base de datos local `tipi_clubes` en PostgreSQL.
2. Backend (perfil `dev` por defecto, aplica las migraciones y los datos semilla de desarrollo):

   ```powershell
   cd backend
   ./mvnw spring-boot:run
   ```

   La API queda en `http://localhost:8080` y la documentación en `http://localhost:8080/swagger-ui.html`. Los valores locales se pueden ajustar copiando `backend/.env.example` a `backend/.env`.

3. Frontend:

   ```powershell
   cd web
   npm install
   npm run dev
   ```

   El portal queda en `http://localhost:3000`. Si el backend corre en otra dirección, crear `web/.env.local` a partir de `web/.env.example`.

4. Tras cambiar DTOs del backend, regenerar los tipos con `npm run api:tipos` desde `web/` (con el backend levantado).

5. Correo en desarrollo (opcional): el perfil `dev` envía a `localhost:1025` sin autenticación ni cifrado. Para ver los correos de recuperación, de prueba y de avisos sin enviarlos a nadie, levante Mailpit con Docker:

   ```powershell
   docker run -d --name tipi-mailpit -p 127.0.0.1:1025:1025 -p 127.0.0.1:8025:8025 axllent/mailpit:v1.34.1@sha256:1c0beb8db617aa61841cfcbb166529a6c246f606059038e3b0bf08d609fbfb3d
   ```

   Los mensajes quedan en el buzón web `http://localhost:8025`. Para detenerlo y borrarlo: `docker rm -f tipi-mailpit`. Mailpit solo sirve en desarrollo: con el perfil `prod` el backend rechaza `MAIL_HOST` igual a `localhost` o `mailpit`.

### Verificaciones

Las pruebas automatizadas corren aisladas sobre la base `tipi_clubes_test` con el perfil `test` (`backend/src/main/resources/application-test.yml`), sin variables de entorno y sin tocar la base real `tipi_clubes`. Basta crear la base una sola vez; Flyway la migra desde cero en la primera ejecución:

```powershell
& (Get-ChildItem "C:\Program Files\PostgreSQL\*\bin\createdb.exe" | Sort-Object { [int]$_.Directory.Parent.Name } | Select-Object -Last 1).FullName -h localhost -U postgres -E UTF8 -T template0 tipi_clubes_test
```

```powershell
cd backend
./mvnw verify
```

`./mvnw verify` ejecuta las pruebas, genera el reporte de cobertura y detiene la construcción si algo de esto no se cumple:

| Control | Qué exige | Dónde queda el reporte |
| --- | --- | --- |
| Pruebas (JUnit) | Ninguna prueba fallida. | `backend/target/surefire-reports/` |
| Cobertura (JaCoCo) | En todo el backend, sin clases excluidas: 80 % de instrucciones y 60 % de ramas. | `backend/target/site/jacoco/index.html` |
| Análisis estático (SpotBugs) | Ningún aviso de prioridad media o alta fuera de `backend/spotbugs-exclusiones.xml`. | `backend/target/spotbugsXml.xml` |
| Capas (ArchUnit) | Las reglas de `ArquitecturaTest`, que corren con las demás pruebas. | Mensaje de la prueba en la consola |
| Diagramas | Que `docs/diagramas/` coincida con el código y con la base (ver «Diagramas»). | Mensaje de la prueba en la consola |

Reglas de capas:

- Un repositorio no depende de servicios ni de controladores, y nadie depende de un controlador.
- Un controlador no usa repositorios: pasa por un servicio.
- Un servicio no depende de `jakarta.servlet` ni de `org.springframework.web.bind`.
- Un DTO no depende de repositorios ni de servicios.
- Un controlador no devuelve entidades, tampoco dentro de listas o páginas, y su nombre termina en `Controller`.

Los umbrales se comprueban solo en `verify`. Para el trabajo diario siguen disponibles:

```powershell
./mvnw test
./mvnw -DskipTests package
```

`./mvnw test` corre las pruebas (incluidas las reglas de capas) y genera el reporte de cobertura sin exigir el umbral. `./mvnw -DskipTests package` produce el `.jar` sin ejecutar ningún control; es lo que usa `backend/Dockerfile`.

- 44 archivos de prueba levantan el contexto de Spring Boot con `@SpringBootTest`. Todos usan `@ActiveProfiles("test")`, salvo `ArranqueProduccionTest`, que comprueba el arranque con el perfil `prod` sobre la misma base `tipi_clubes_test`. `OrdenDelArranqueProduccionTest` arranca la aplicación por su cuenta con una configuración de producción no válida y comprueba que no llega a crear su esquema temporal en esa base. Las demás pruebas no necesitan la base de datos.
- Si SpotBugs no consigue analizar una clase, la construcción no falla: queda anotado en la línea `<Errors ... errors='0'>` de `spotbugsXml.xml`, que debe seguir en 0.
- El perfil `test` fija la URL `jdbc:postgresql://localhost:5432/tipi_clubes_test`. El usuario y la clave toman `postgres` y la clave local por defecto, ajustables con `TIPI_TEST_DB_USERNAME` y `TIPI_TEST_DB_PASSWORD`.
- `ProteccionBaseDePruebas` detiene cualquier contexto de prueba cuya base no termine en `_test`, incluso si alguien define `SPRING_DATASOURCE_URL` en la consola, antes de abrir la conexión.
- Los archivos subidos durante las pruebas se guardan en `backend/target/uploads-test`.

```powershell
cd web
npx next typegen
npm run lint
npm run tipos
npm run build
```

### Flujo de trabajo e integración continua

Nadie sube cambios directamente a `main`: cada cambio sale de una rama corta y vuelve por pull request.

1. Actualizar `main` y crear la rama. Un bloque de trabajo usa `paso6/bNN-descripcion`; la corrección de un defecto, `defecto/N-descripcion`, donde `N` es el número del issue:

   ```powershell
   git switch main
   git pull --ff-only
   git switch -c paso6/bNN-descripcion
   ```

2. Hacer commits con el formato «Paso 6 (Bnn): descripción» y una línea `Refs #N` con el issue que los origina:

   ```powershell
   git commit -m "Paso 6 (Bnn): descripción" -m "Refs #N"
   ```

3. Subir la rama y abrir el pull request con la plantilla. Cada issue que resuelve va en su propia línea `Closes #N`: GitHub solo reconoce la palabra en inglés y lo cierra al unir.
4. Unir con merge commit cuando los cuatro controles estén en verde y la rama esté al día con `main`.
5. Una versión que se va a publicar cambia antes su número en `backend/pom.xml` y en `web/package.json` (con `npm version X.Y.Z --no-git-tag-version`, que también actualiza `web/package-lock.json`). La etiqueta `vX.Y.Z` se crea después, sobre el commit de unión desplegado.

Los defectos se registran con el formulario «Defecto» de GitHub. El repositorio es público: ni el issue ni el pull request llevan claves, datos de estudiantes o detalles de una vulnerabilidad sin corregir.

`.github/workflows/integracion-continua.yml` ejecuta los controles en cada pull request hacia `main`, en cada cambio de `main` y a mano desde la pestaña Actions. No usa secretos, no publica imágenes y no despliega.

| Control | Qué comprueba | Equivalente en el equipo local |
| --- | --- | --- |
| Backend | `./mvnw verify` con Java 17 y una base PostgreSQL 16.16 nueva, sin pruebas omitidas y con `errors='0'` en `spotbugsXml.xml`. | `./mvnw verify` en `backend/` |
| Web | Que `tipos-api.d.ts` corresponda a `openapi.json`, lint, tipos y build, con la versión de Node de `web/Dockerfile`. También los tipos y la lista de los guiones de prueba de sistema, sin ejecutarlos. | `npm run generar` en `herramientas/tipos-api/`, los cuatro comandos de `web/` de la sección anterior y `npm run tipos` y `npm run listar` en `docs/pruebas/sistema/` |
| Imágenes | Que `backend/Dockerfile` y `web/Dockerfile` se construyan desde cero. | `docker build backend` y `docker build web` |
| Diagramas | Que los `.puml` no tengan errores de sintaxis y se puedan exportar a SVG y PNG. | `node herramientas/diagramas/generar.mjs --comprobar` |

La regla de `main` depende de los nombres Backend, Web, Imágenes y Diagramas: si uno cambia en el flujo, hay que cambiarlo también en la regla. El resumen de cada ejecución muestra el número de pruebas y la cobertura, y los reportes del backend y las imágenes de los diagramas se pueden descargar durante 14 días.

### Diagramas

`docs/diagramas/` contiene en PlantUML los diagramas del Documento de Arquitectura del Software (`DAS-`) y los del Diseño Detallado de Software (`DDS-`). Las imágenes no se guardan en Git: se generan.

| Archivos | Qué muestran |
| --- | --- |
| `DAS-infraestructura.puml` | Servidor, contenedores, puertos, volúmenes y servicios externos. |
| `DAS-arquitectura-sistema.puml` | Portal, backend, base de datos, proxy y sus conexiones. |
| `DAS-arquitectura-backend.puml` | Componentes ARQ-02 a ARQ-10 y sus dependencias reales. |
| `DAS-arquitectura-ARQ-*.puml` | Interior de los seis componentes principales. |
| `DAS-er-general.puml` y `DAS-er-*.puml` | Las 44 tablas en una vista general y con sus columnas en seis áreas. |
| `DAS-estados-*.puml` | Estados y transiciones de diez entidades. |
| `DAS-control-de-acceso.puml` | Recorrido de una petición y código HTTP de cada rechazo. |
| `DAS-condiciones-frontera*.puml` | Arranque y apagado, sesión y manejo de errores. |
| `DDS-casos-de-uso.csv` | Catálogo de los 31 casos de uso: requerimientos, actores, componentes, escenarios, resultado y diagrama de secuencia de cada uno. |
| `DDS-casos-de-uso-ARQ-*.puml` | Casos de uso y actores de cada componente. |
| `DDS-clases-ARQ-*-dominio*.puml` | Entidades y enum de cada componente, con sus atributos y relaciones. |
| `DDS-clases-ARQ-*.puml` (los demás) | Controladores, servicios y repositorios, con sus métodos públicos y dependencias. |
| `DDS-secuencia-CU-*-EE-*.puml` | Escenario principal de cada caso de uso y los de error de mayor riesgo. |

El catálogo está en UTF-8 y separado por punto y coma, así que Excel lo abre directamente. Tiene una fila por escenario: `EE-1` es el éxito principal.

El generador necesita Node.js y Java 17 o superior. La primera vez descarga PlantUML y comprueba su SHA-256; los diagramas no salen del equipo:

```powershell
node herramientas/diagramas/generar.mjs --comprobar
node herramientas/diagramas/generar.mjs --salida herramientas/diagramas/salida
```

`./mvnw verify` falla si un diagrama deja de coincidir con el sistema, y el mensaje dice qué archivo cambiar:

| Cambio | Diagrama que se actualiza | Prueba que avisa |
| --- | --- | --- |
| Migración con tablas, columnas o claves | `DAS-er-*.puml` del área y, si cambia una tabla o una relación, `DAS-er-general.puml` | `DiagramaEntidadRelacionTest` |
| Módulo nuevo o dependencia nueva entre componentes | `DAS-arquitectura-backend.puml` | `DiagramaDeArquitecturaTest` |
| Estado nuevo, o transición nueva de un club o un curso | `DAS-estados-*.puml` | `DiagramasDeEstadosTest` |
| Atributo de una entidad, valor de un enum, método público o dependencia entre clases | `DDS-clases-ARQ-*.puml` del componente | `DiagramasDeDisenoTest` |
| Ruta, permiso, transacción o llamada que aparece en una secuencia | `DDS-secuencia-CU-*.puml` y, si cambian los actores, `DDS-casos-de-uso.csv` | `DiagramasDeDisenoTest` |
| Requerimiento, caso de uso, actor o escenario | `DDS-casos-de-uso.csv` y `DDS-casos-de-uso-ARQ-*.puml` | `DiagramasDeDisenoTest` |

`DiagramasDeDisenoTest` no comprueba las notas, las respuestas ni los mensajes hacia PostgreSQL de una secuencia, salvo el nombre de los disparadores y las restricciones. Los demás diagramas no tienen prueba: revíselos al cambiar el despliegue, la seguridad, el manejo de errores, las transiciones de las otras entidades o las clases de un componente.

### Deuda técnica conocida

Medido el 24 de diciembre de 2026, en la versión 1.3.0, con `./mvnw verify` (Java 17, PostgreSQL 16.16 y una base de pruebas recién creada): 786 pruebas, 84,42 % de instrucciones, 83,99 % de líneas y 67,42 % de ramas. Los avisos de SpotBugs que siguen se midieron el 23 de diciembre de 2026 y los ciclos entre módulos, el 1 de enero de 2027.

**Ciclos entre módulos.** ArchUnit encuentra 61 ciclos entre los 33 módulos de `ec.edu.ups.tipi`. Los que participan en más ciclos son `clubes` (53), `proyectos` (48), `certificados` (44), `estudiantes` (44) y `cursos` (28). Solo están medidos: ninguna regla los prohíbe todavía.

**Avisos de SpotBugs excluidos.** Son 156. Salvo el primero, cada exclusión nombra la clase y el patrón exactos, de modo que un caso nuevo en otra clase sí detiene la construcción.

| Patrón | Clases | Motivo |
| --- | --- | --- |
| `EI_EXPOSE_REP` y `EI_EXPOSE_REP2` (140) | Todo el backend | Entidades JPA, DTO y servicios que comparten referencias por diseño de Spring e Hibernate. Copiar cada una no aporta seguridad. |
| `CT_CONSTRUCTOR_THROW` (7) | `AlmacenamientoArchivos`, `ConfiguracionCorreo`, `CifradoRespaldo`, `DirectorioRespaldos`, `BaseDestinoJdbc`, `JwtService` | El constructor rechaza una configuración inválida para que el programa no arranque con ella. |
| `UWF_UNWRITTEN_FIELD` (5) | `CatalogoInstitucion`, `EventoHistorial` | Entidades de solo lectura: Hibernate asigna los campos por reflexión. |
| `VA_FORMAT_STRING_USES_NEWLINE` (3) | `PlantillaAviso`, `BaseDestinoJdbc` | El texto (HTML del correo y SQL) debe llevar siempre `\n`, sin depender del sistema operativo. |
| `SE_BAD_FIELD` (1) | `UsuarioPrincipal` | La sesión es sin estado (JWT) y el objeto nunca se serializa. |

**Clases con menos cobertura.** Porcentaje de líneas:

| Clase | Líneas | Qué falta |
| --- | --- | --- |
| `EjecutorPgRestoreLocal` | 0 % | Ejecuta `pg_restore` de verdad. Se verifica en los ensayos de restauración, no en la suite. |
| `RedaccionCertificado` | 40,0 % | Los textos del certificado de competencia. |
| `CatalogoService` | 53,2 % | Los filtros del catálogo público de clubes e instituciones. |
| `ResultadoCursoService` | 58,1 % | El registro del resultado de un curso y sus rechazos. |
| `VerificacionSolicitudService` | 60,0 % | Parte de las comprobaciones de `verificar`. |
| `SaneamientoArchivos` | 64,0 % | La orientación EXIF, la reducción de imágenes y algunos rechazos de PDF. |
| `EjecutorPgDump` | 66,7 % | La ejecución real de `pg_dump` y el resumen de sus errores. |
| `AvanceService` | 71,3 % | Los filtros del listado y las validaciones de fecha y de sujeto. |
| `RespaldoService` | 71,3 % | La limpieza al arrancar, la retención y los fallos al verificar. |

## Despliegue en producción

El despliegue recomendado usa `docker-compose.prod.yml`, que levanta cuatro servicios con volúmenes persistentes:

| Servicio | Imagen | Detalle |
| --- | --- | --- |
| `db` | `postgres:16.16-alpine3.25` con digest | Datos en el volumen `tipi_db`. No publica puertos. |
| `backend` | `backend/Dockerfile` | Perfil `prod`, Flyway valida y migra el esquema (`ddl-auto=validate`). Archivos subidos en el volumen `tipi_archivos`. Solo accesible dentro de la red de Docker. |
| `web` | `web/Dockerfile` | Servidor `standalone` de Next.js en el puerto 3000. Solo accesible dentro de la red de Docker. |
| `proxy` | `caddy:2.11.9-alpine` con digest | Proxy inverso con HTTPS (`herramientas/proxy/Caddyfile`) hacia `web:3000`. Único servicio publicado: `TIPI_PUERTO_HTTP` (80) redirige a HTTPS y `TIPI_PUERTO_HTTPS` (443) atiende el sitio `TIPI_SITIO`. Certificados en los volúmenes `caddy_datos` y `caddy_config`. |

Pasos:

1. Copiar `.env.example` a `.env` en la raíz y completar los valores (ver la tabla siguiente). Para generar el secreto JWT:

   ```powershell
   openssl rand -base64 48
   ```

2. Construir y levantar:

   ```powershell
   docker compose -f docker-compose.prod.yml --env-file .env up -d --build
   ```

3. HTTPS: el servicio `proxy` (Caddy 2) ya viene incluido. Con un dominio real en `TIPI_SITIO` (por ejemplo `clubes.ejemplo.ec`), con su DNS apuntando al servidor y los puertos 80 y 443 abiertos, Caddy obtiene y renueva solo el certificado de Let's Encrypt (avisos de vencimiento a `TIPI_CORREO_ACME`); en ese caso `TIPI_PUERTO_HTTP` y `TIPI_PUERTO_HTTPS` deben quedar en 80 y 443. Con `TIPI_SITIO=localhost:8443` usa su CA interna, útil para ensayos. `FRONTEND_BASE_URL` y `CORS_ALLOWED_ORIGINS` deben ser `https://` seguido del valor de `TIPI_SITIO`. Caddy descarta el `X-Forwarded-For` que envíe el navegador y reenvía a `web` solo la IP real de la conexión; `web` la valida y la pasa al backend, que solo la acepta si la petición viene de un proxy de `TIPI_PROXIES_INTERNOS`. Ni `web` ni el backend se publican en el host.

   Para usar un proxy propio del servidor (por ejemplo Nginx) en lugar de Caddy, publique `web` solo en `127.0.0.1:3000` con un archivo de Compose adicional fuera del repositorio que agregue a `web` la clave `ports` con `"127.0.0.1:3000:3000"`, y levante solo `db`, `backend` y `web` (`docker compose -f docker-compose.prod.yml -f <su-archivo>.yml up -d db backend web`; `TIPI_SITIO` y `TIPI_CORREO_ACME` siguen siendo obligatorias en el `.env`). Ese proxy debe reemplazar `X-Forwarded-For` por la IP de la conexión, nunca agregarla a la que trae el cliente: en Nginx, `proxy_set_header X-Forwarded-For $remote_addr;` y no `$proxy_add_x_forwarded_for`, además de `proxy_set_header Host $host;` y `proxy_set_header X-Forwarded-Proto $scheme;`.
4. En el primer arranque, si la base está vacía, se crea el usuario `admin` con `ADMIN_INITIAL_PASSWORD`; el sistema obliga a cambiarla en el primer acceso. Si la base está vacía y `ADMIN_INITIAL_PASSWORD` no tiene valor, el backend no arranca. Una vez creado el `admin`, conviene dejar la variable vacía en el `.env`.
5. Respaldos: el backend genera cada día, a las 02:30 de Guayaquil (`RESPALDO_CRON`), un único archivo cifrado `tipi-respaldo-AAAAMMDD-HHmmss.tipibak` con el `pg_dump` de la base y todo el contenido de `tipi_archivos` (los PDF e imágenes de autorizaciones, evidencias, certificados y documentos de adhesión de las instituciones; en PostgreSQL solo quedan sus metadatos y rutas). Los guarda en el volumen `tipi_respaldos`, conserva `RESPALDO_RETENCION_DIAS` días y nunca borra los 3 más recientes. Un administrador puede lanzar uno manual y ver su estado en `/api/respaldos`; ningún endpoint descarga un respaldo. Genere `RESPALDO_CLAVE` una sola vez y guárdela **fuera del servidor** (gestor de contraseñas o sobre sellado): sin esa clave ningún respaldo se puede descifrar, y quien la tenga junto con el volumen puede leer datos personales de menores de edad. El volumen `tipi_respaldos` está en el mismo servidor que la base: la copia fuera de él se explica en «Copia externa de los respaldos». Para verificar o restaurar un respaldo use `herramientas/respaldos/restaurar.sh verificar|restaurar` o, en Windows con Docker Desktop, `herramientas\respaldos\restaurar.ps1 verificar|restaurar -Compose`, con los mismos requisitos: lee el `.tipibak` del volumen `tipi_respaldos` en solo lectura, toma la clave y la contraseña del `.env` y solo restaura sobre una base y un volumen de archivos vacíos, con el `backend` detenido y `db` en ejecución. Sin `-Compose`, `restaurar.ps1` restaura contra un PostgreSQL y una carpeta del propio equipo. Restaurar deshace las anonimizaciones posteriores al respaldo: antes de hacerlo siga «Anonimizaciones y restauración».

   ```powershell
   $b = New-Object byte[] 32; [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
   ```

   ```bash
   openssl rand -base64 32
   ```

El backend se niega a arrancar con el perfil `prod` si `JWT_SECRET` tiene menos de 64 bytes (64 caracteres ASCII, como la salida de `openssl rand -base64 48`) o parece una clave de ejemplo, si falta `FRONTEND_BASE_URL` o no usa `https://`, si `ADMIN_INITIAL_PASSWORD` tiene valor y no cumple la regla de contraseñas (10 a 64 caracteres con mayúscula, minúscula y número, y hasta 72 bytes), si `CORS_ALLOWED_ORIGINS` está vacío o usa comodines, o si con `RESPALDO_HABILITADO=true` falta `RESPALDO_CLAVE`, no son 32 bytes en Base64 o parece una clave de ejemplo. También se niega con un correo que no sirve en producción: si `MAIL_HOST` está vacío o es un servidor de desarrollo (`localhost`, `127.0.0.1`, `::1` o `mailpit`); si `MAIL_FROM` está vacío, no es una dirección válida o usa un dominio de ejemplo (`tipi.local`, `ejemplo.ec`, `example.com` o sus subdominios); si `MAIL_SMTP_AUTH=true` y falta `MAIL_USERNAME` o `MAIL_PASSWORD`; o si el correo va sin cifrar (`MAIL_SSL` y `MAIL_STARTTLS` en `false`) o pide las dos cosas a la vez (`MAIL_SSL` y `MAIL_STARTTLS` en `true`, rechazado en cualquier perfil). El certificado del servidor SMTP siempre se valida contra su nombre (`checkserveridentity`), así que `MAIL_HOST` debe ser el nombre que figura en ese certificado. En cualquier perfil se niega a arrancar si `RESPALDO_DIR` y `APP_STORAGE_DIR` son la misma carpeta o una está dentro de la otra.

Requisitos mínimos del servidor, medidos en un ensayo completo con `docker-compose.prod.yml` (sin carga sintética): en reposo el backend usa entre 0,6 y 0,9 GB de memoria, PostgreSQL unos 70 MB, `web` entre 60 y 150 MB y Caddy unos 20 MB; el backend arranca en unos 8 a 10 s y la CPU solo sube durante la navegación, el respaldo y el arranque. Para las siete instituciones se recomiendan 2 vCPU, 4 GB de RAM y un disco SSD de 120 GB: las imágenes ocupan unos 1,5 GB y cada respaldo diario copia todos los archivos subidos, así que con la retención de 14 días el volumen `tipi_respaldos` llega a unas 17 veces el tamaño de `tipi_archivos`. `docker-compose.prod.yml` limita la memoria de cada servicio con `mem_limit`: backend 1536m (con `-XX:MaxRAMPercentage=75` queda un heap máximo de 1,1 GB), db 512m, web 768m y proxy 128m, 2,9 GB en total. Con 50 usuarios concurrentes los picos medidos fueron unos 610 MB del backend, 190 MB de PostgreSQL, 200 MB de `web` y 30 MB de Caddy; con 100 usuarios `web` llegó a unos 225 MB, así que 768m le deja margen. Los límites de CPU dependen del servidor y no van en el archivo.

La prueba de carga con JMeter está en `docs/pruebas/carga/tipi-carga.jmx` y los datos sintéticos en `docs/pruebas/datos_prueba_carga.sql`, que como todos los `docs/pruebas/datos_prueba_*.sql` solo se carga con `psql -v base_confirmada=<nombre de la base de ensayo>` y se niega a ejecutarse sobre `tipi_clubes` y `tipi_clubes_test` (la única excepción son los datos ficticios de demostración de la sección siguiente, que aceptan `tipi_clubes` solo con una confirmación explícita); el CSV de credenciales se genera con `docs/pruebas/carga/generar_credenciales.sql` y el plan se ejecuta en modo CLI (`jmeter -n -t tipi-carga.jmx -Jescenario=portal|api -Jcsv.dir=<carpeta del CSV> -l resultados.jtl -e -o informe`), siempre contra un proyecto de Compose de ensayo y nunca contra la base de producción.

Los guiones de prueba de sistema están en `docs/pruebas/sistema/`: son los 261 casos del Plan de Pruebas que usan Playwright, uno por caso. Unos llaman a la API y otros recorren el portal con el Google Chrome y el Microsoft Edge instalados en el equipo, y también revisan la accesibilidad con axe-core. Se ejecutan contra un ensayo desechable que monta `preparar-ensayo.ps1` con Docker y sus propios puertos (8443, 8088, 18080 y 18025), y se niegan a correr si la API, el portal o el buzón de pruebas no son locales: nunca se usan contra producción. Por defecto el ensayo es de la versión 1.3.0; `-Version` y `-Commit`, juntos, montan otra y construyen sus imágenes desde ese commit, sin necesidad de una etiqueta: `.\preparar-ensayo.ps1 montar -Version 1.3.1 -Commit <commit>`. La versión y el commit quedan en `cuentas.json` y en cada evidencia. Las claves del ensayo se generan al azar y quedan solo en su carpeta, fuera del repositorio.

```powershell
cd docs/pruebas/sistema
npm ci
powershell -NoProfile -ExecutionPolicy Bypass -File .\preparar-ensayo.ps1 montar
npm run jornada -- 2026-12-30
powershell -NoProfile -ExecutionPolicy Bypass -File .\preparar-ensayo.ps1 retirar
```

`npm run jornada -- <fecha>` ejecuta los casos que el plan pone en ese día y al final dice cuáles faltan y con qué comando se corren; también acepta una lista de casos, como `npm run jornada -- CU-009-EE-1-PP-1 CU-020-EE-1-PP-1`, para repetirlos en otra carpeta. Los casos que faltan van en grupos aparte, y cada comando admite la fecha:

| Comando | Qué ejecuta |
| --- | --- |
| `npm run esperas` | Los que esperan de verdad 15 o 31 minutos. Corren a la vez, y el comando no empieza si terminarían después de las 23:30. |
| `npm run contenedores` | Los que detienen un servicio o arrancan el backend con otra configuración. Van solos y dejan el ensayo como estaba, también si fallan. |
| `npm run nocturno` | El respaldo automático de las 02:30. Se corre por la mañana, con el equipo encendido y el ensayo montado desde antes de esa hora. |
| `npm run produccion` | El caso que revisa producción: solo lo deja Pendiente. Se ejecuta a mano con `comprobar-https.ps1`, que recibe la dirección y no cambia nada. |
| `npm run defectos` | Las pruebas de los defectos corregidos, en `defectos/`, que no son casos del plan. La última detiene el backend y lo restablece. Su evidencia va por defecto a `Documents\TIPI-evidencias-abet\defectos\<fecha y hora>`. |
| `npm run funciones` | Las pruebas de las funciones que no estaban en el plan, en `funciones/`, con el número de su requerimiento, como `GP-RF-30-N01`. Una detiene el backend y lo restablece. Su evidencia va por defecto a `Documents\TIPI-evidencias-abet\funciones\<fecha y hora>`. |

`npm run casos` y `npm run exclusivos` ejecutan los demás de todas las fechas: los que pueden ir seguidos y los que cambian datos comunes, como el período vigente, y los restauran. `npx playwright test --grep "@ARQ-05"`, `--grep "@dia-2026-12-30"` o `--grep "CU-009-EE-1-PP-1"` elige un componente, un día o un caso. Cada caso deja su evidencia en JSON, con sus capturas, y la corrida, un `resultados.csv` y un `resumen.csv`, en `Documents\TIPI-evidencias-abet\pp\<fecha y hora>`; `TIPI_EVIDENCIAS` cambia esa carpeta y permite que varios comandos compartan la misma. No se ejecutan entre las 23:30 y las 00:30, porque las fechas se calculan desde el día actual.

El escaneo de seguridad con OWASP ZAP está en `docs/pruebas/seguridad/`: `zap-portal-publico.yaml` recorre el portal sin sesión, `zap-portal.yaml` el portal con la cuenta de un rol y `zap-api.yaml` la API con el contrato de `herramientas/tipos-api/openapi.json`. La cuenta, la clave, los destinos y los identificadores de ejemplo llegan en un archivo de variables guardado fuera del repositorio (`ZAP_USUARIO`, `ZAP_CLAVE`, `ZAP_PORTAL`, `ZAP_API`, `ZAP_CUENTAS_PROTEGIDAS` y los demás de la sección `vars` de cada plan); para escanear con otro rol solo cambia ese archivo. La dirección con la que ZAP comprueba la sesión (`pollUrl`) está escrita en el plan, porque ese campo no admite variables. El Caddyfile del ensayo añade `default_sni localhost`, ya que Java no envía el nombre del servidor cuando es `localhost`. ZAP entra en la red del contenedor `proxy` del ensayo, así que ve `https://localhost:8443` y `http://backend:8080` sin publicar más puertos:

```powershell
docker run --rm --network "container:<contenedor proxy del ensayo>" --env-file "<archivo de variables>" -v "${PWD}/docs/pruebas/seguridad:/zap/planes:ro" -v "${PWD}/herramientas/tipos-api:/zap/api:ro" -v "<carpeta de informes>:/zap/wrk" ghcr.io/zaproxy/zaproxy:2.17.1@sha256:d0fa70b1d435b883ed66ab97f8b50a5406dc75e9fbaeef80a8884293c8f9437c zap.sh -cmd -silent -port 8090 -autorun /zap/planes/zap-api.yaml
```

El escaneo crea, cambia y borra datos: se ejecuta solo contra un proyecto de Compose de ensayo con una base desechable y nunca contra producción. Los planes excluyen lo que dejaría el escaneo sin sesión o no se puede deshacer: cierre de sesión, cambio y restablecimiento de contraseña, las cuentas del propio escaneo, anonimización de estudiantes y creación de respaldos. Si la cuenta no está dentro al empezar o al terminar, el plan acaba con error y ese escaneo no vale.

### Copia externa de los respaldos

`herramientas/respaldos/copia-externa.sh` sube cada `.tipibak` a un bucket privado de Oracle Object Storage, fuera del servidor. El archivo ya sale cifrado y `RESPALDO_CLAVE` nunca viaja con él.

- El temporizador `tipi-copia-externa.timer` lo ejecuta cada hora, en el minuto 10. Así también se copian los respaldos manuales y un envío fallido se reintenta solo.
- Cada envío lleva MD5 y SHA-256, que Object Storage comprueba al recibirlo, e `If-None-Match: *`, que impide reemplazar un archivo existente. El script nunca modifica ni borra respaldos.
- El bucket tiene una regla de retención de 30 días: durante ese plazo nadie puede borrar ni cambiar una copia mientras la regla exista. No está bloqueada, así que un administrador de la cuenta de Oracle sí podría quitar la regla. Un ciclo de vida borra cada copia a los 31 días.
- El servidor solo tiene una solicitud preautenticada (PAR) de escritura: con ella no se puede listar, leer ni borrar.
- Todo se mantiene dentro de lo gratuito de Oracle, con dos topes. El script no envía un respaldo si, con él, pasa de `TIPI_COPIA_TOPE_BYTES` (8 000 000 000 bytes) lo enviado en los últimos `TIPI_COPIA_DIAS` (33 días). Aparte, una cuota de la cuenta limita Object Storage a 9 000 000 000 bytes; los gratuitos son 10 GB. Un presupuesto de 1 USD avisa por correo si el gasto deja de ser 0, pero no lo detiene.
- Dos alarmas de Oracle avisan por correo:
  - «sin copia externa del respaldo»: pasan unas 24 horas sin que el servidor intente enviar nada, por ejemplo si está apagado, sin red o en el tope. A los 3 días deja de avisar y Oracle envía un mensaje de restablecimiento, aunque el problema siga: ese mensaje no significa que la copia volvió a funcionar.
  - «envíos rechazados»: Oracle rechazó un envío en las últimas 2 horas, por ejemplo porque la PAR venció o se llegó a la cuota. Hace falta porque Oracle cuenta también los envíos rechazados y, mientras el servidor siga intentándolo cada hora, la primera alarma no se activa.

Instalación en el servidor, desde `/opt/tipi`. El servicio usa una copia de root, no el archivo del repositorio; hay que repetir el primer comando y `daemon-reload` cuando cambie alguno de los tres archivos:

```bash
sudo install -o root -g root -m 755 herramientas/respaldos/copia-externa.sh /usr/local/sbin/tipi-copia-externa
sudo install -o root -g root -m 644 herramientas/respaldos/tipi-copia-externa.service herramientas/respaldos/tipi-copia-externa.timer /etc/systemd/system/
sudo systemctl daemon-reload
```

La configuración es `/etc/tipi/copia-externa.env`, de root y con permisos 600. La URL de la PAR es un secreto; este comando la pide sin mostrarla y no la deja en el historial:

```bash
sudo bash -c 'umask 077; mkdir -p /etc/tipi; origen="$(docker volume inspect tipi-clubes_tipi_respaldos --format "{{.Mountpoint}}")"; read -rs -p "URL de la PAR: " url; echo; printf "TIPI_COPIA_ORIGEN=%s\nTIPI_COPIA_URL=%s\n" "$origen" "$url" > /etc/tipi/copia-externa.env; chmod 600 /etc/tipi/copia-externa.env'
sudo systemctl start tipi-copia-externa.service
sudo tipi-copia-externa estado
sudo systemctl enable --now tipi-copia-externa.timer
```

`estado` no usa la red: dice cuántos respaldos hay, cuántos se enviaron, cuáles faltan, cuándo fue el último envío y qué porcentaje del tope se usó. El detalle queda en `/var/lib/tipi-copia-externa/enviados.tsv` y en `journalctl -u tipi-copia-externa`. «ya estaba» indica que el bucket ya tenía un archivo con ese nombre y que su contenido no se comprobó.

Si se llega al tope, `enviar` termina con el código 6 y los respaldos nuevos quedan sin copia externa. Se acorta la retención; **nunca se sube el tope**, y el script rechaza un valor mayor que 8 000 000 000. Por ejemplo, para pasar a 14 días:

1. En la consola de Oracle, cambiar la regla de retención del bucket a 14 días y después el ciclo de vida a 15 días. Oracle borra las copias más viejas en uno o dos días.
2. Cuando ya no estén, agregar `TIPI_COPIA_DIAS=17` a `/etc/tipi/copia-externa.env`: los 15 días que dura cada copia y 2 de margen. Sin este cambio el script seguiría contando copias que ya no existen.
3. Ejecutar `sudo systemctl start tipi-copia-externa.service` y comprobar con `estado`.

Conviene hacerlo cuando `estado` pase del 80 %. Mientras tanto, el respaldo diario sigue guardándose en el servidor.

Renovación de la PAR: vence a los 12 meses y no se puede prorrogar. Un mes antes, cree otra de tipo «permitir escrituras de objetos» sobre el bucket, sin listado, repita el comando de la configuración (y `TIPI_COPIA_DIAS`, si lo había cambiado), ejecute el servicio, compruebe `estado` después del siguiente respaldo y borre la PAR anterior. La PAR también deja de servir si el usuario que la creó pierde sus permisos.

Recuperación desde cero, con solo la copia y la clave:

1. Descargar el `.tipibak` más reciente del bucket desde la consola de Oracle y tener a mano `RESPALDO_CLAVE`.
2. En el servidor nuevo, clonar el repositorio en `/opt/tipi`, crear el `.env` con la misma `RESPALDO_CLAVE` y construir con `docker compose -f docker-compose.prod.yml --env-file .env build --pull`.
3. Levantar solo la base con `docker compose -f docker-compose.prod.yml --env-file .env up -d db`. No arrancar `backend` todavía: Flyway crearía el esquema.
4. Copiar el archivo al volumen de respaldos:

   ```bash
   docker compose -f docker-compose.prod.yml --env-file .env run --rm --no-deps -T --entrypoint sh backend -c 'cat > /var/lib/tipi/respaldos/<archivo>.tipibak' < <archivo>.tipibak
   ```

5. Verificar y restaurar con `herramientas/respaldos/restaurar.sh verificar --archivo <archivo>.tipibak` y `herramientas/respaldos/restaurar.sh restaurar --archivo <archivo>.tipibak --base tipi_clubes --confirmar tipi_clubes`.
6. Revisar las anonimizaciones (sección siguiente), levantar todo con `up -d`, apuntar el dominio al servidor nuevo y volver a instalar la copia externa.

En Windows, sin servidor, el mismo archivo se verifica y restaura con `restaurar.ps1` sin `-Compose`.

### Anonimizaciones y restauración

Restaurar un respaldo devuelve los datos de los estudiantes anonimizados después de esa copia. Antes de restaurar, si la base actual todavía se puede leer, guarde la lista de códigos ya anonimizados con su fecha. No lleva nombres:

```bash
docker compose -f docker-compose.prod.yml --env-file .env exec -T db sh -c 'psql -X -A -t -F, -U "$POSTGRES_USER" -d "$POSTGRES_DB"' > anonimizados-antes.csv <<'SQL'
SELECT codigo_interno, to_char(fecha_anonimizacion AT TIME ZONE 'America/Guayaquil', 'YYYY-MM-DD HH24:MI:SS')
FROM estudiantes
WHERE anonimizado
ORDER BY codigo_interno;
SQL
```

Después de restaurar, repita la consulta hacia `anonimizados-despues.csv` y obtenga los códigos que faltan:

```bash
comm -23 <(cut -d, -f1 anonimizados-antes.csv | sort) <(cut -d, -f1 anonimizados-despues.csv | sort)
```

Anonimice otra vez esos estudiantes antes de abrir el sitio. Levante `db`, `backend` y `web` con el `proxy` detenido (`docker compose -f docker-compose.prod.yml --env-file .env up -d db backend web`) y entre al portal como administrador por un túnel SSH a la IP interna del contenedor `web`, que se obtiene con `docker compose -f docker-compose.prod.yml --env-file .env exec web hostname -i` (`ssh -L 3300:<ip de web>:3000 <servidor>` y `http://localhost:3300`). Un código que no existe en la base restaurada no necesita nada: ese estudiante se registró después del respaldo. Al terminar, levante el `proxy` y lance un respaldo manual.

Si la base actual ya no se puede leer, no hay de dónde sacar esa lista. Por eso conviene lanzar un respaldo manual después de cada anonimización: queda copiado fuera del servidor en menos de una hora. Las copias anteriores a una anonimización conservan los datos hasta que se borran, a los 31 días o al plazo que esté configurado.

### Revisión mensual de versiones

Todas las imágenes tienen versión y digest fijos: no cambian hasta que alguien edita el archivo. La primera semana de cada mes, y cuando se anuncie un fallo grave, revise:

| Componente | Dónde está fijado | Dónde mirar |
| --- | --- | --- |
| PostgreSQL 16 y Caddy 2 | `image` en `docker-compose.prod.yml`; la de PostgreSQL, también en `.github/workflows/integracion-continua.yml` | Docker Hub y las notas de cada versión |
| Node.js 24 | `IMAGEN_NODE` en `web/Dockerfile` | Docker Hub y el blog de Node.js |
| Acciones de GitHub | SHA de cada `uses` en `.github/workflows/integracion-continua.yml`, con la versión en el nombre del paso | Las versiones publicadas de cada acción y `git ls-remote --tags` |
| Java 17 | `IMAGEN_JDK` e `IMAGEN_JRE` en `backend/Dockerfile` | Docker Hub (`eclipse-temurin`) |
| PlantUML | `VERSION` y `SUMA_ESPERADA` en `herramientas/diagramas/generar.mjs` | Las versiones publicadas de PlantUML en GitHub |
| Playwright, axe-core y Mailpit de los guiones de prueba | `docs/pruebas/sistema/package.json` y `$ImagenCorreo` en `docs/pruebas/sistema/preparar-ensayo.ps1` | Las versiones publicadas de cada uno en GitHub y `npm audit` en `docs/pruebas/sistema/` |
| OWASP ZAP | Versión y digest del comando de escaneo en este README | Las versiones publicadas de ZAP en GitHub; se actualiza antes de cada escaneo, no cada mes |
| `pg_dump` 16 | `PG_DUMP_MINIMO` en `backend/Dockerfile` | La misma versión que `db` |
| Next.js y React | `web/package.json` | `npm audit` y `npm outdated` en `web/` y `herramientas/tipos-api/` |
| Spring Boot y librerías de Java | `backend/pom.xml` | Notas de Spring Boot y [osv.dev](https://osv.dev) |
| Gasto de Oracle | Presupuesto y cuotas `tipi-costo-cero` | Cost Analysis (debe ser 0) y `sudo tipi-copia-externa estado` |
| Ubuntu del servidor | `unattended-upgrades` | `systemctl is-active unattended-upgrades` y `ls /var/run/reboot-required` |

`postgresql-client-16` no tiene versión menor fija porque el repositorio de PostgreSQL retira las anteriores y la construcción se rompería. En su lugar, la construcción falla si `pg_dump` es menor que `PG_DUMP_MINIMO`; súbalo junto con la imagen de `db`.

1. Ver el digest actual de una etiqueta. Debe incluir `linux/arm64` y `linux/amd64`:

   ```bash
   docker buildx imagetools inspect postgres:16.16-alpine3.25
   ```

2. Cambiar la etiqueta y el digest en su archivo, siempre dentro de la misma versión mayor, y probar en local.
3. En el servidor, anotar el commit en uso (`git rev-parse --short HEAD`) y el valor de `TIPI_VERSION`, tener un respaldo manual COMPLETADO, actualizar el código, poner en `TIPI_VERSION` el commit nuevo y construir antes de detener nada:

   ```bash
   git pull --ff-only
   docker compose -f docker-compose.prod.yml --env-file .env build --pull --no-cache
   docker compose -f docker-compose.prod.yml --env-file .env up -d
   ```

4. Para volver atrás, si no hubo una migración nueva o en el caso comprobado que se indica al final de este paso: `git switch --detach <commit anterior>`, poner en `TIPI_VERSION` el valor anterior y ejecutar `docker compose -f docker-compose.prod.yml --env-file .env up -d --no-build`. Las imágenes anteriores siguen en el servidor mientras no se borren. Al resolver el problema, `git switch main`. PostgreSQL puede volver a una versión menor anterior de la 16, salvo que sus notas digan lo contrario. Caso comprobado: la 1.3.0 (commit `8cb50be`) arranca sobre una base que ya tiene la V29 y la V30, avisa en el registro de que el esquema es más nuevo, responde a las consultas, descarga evidencias y restaura un respaldo hecho con la V30; los documentos de adhesión y los recursos quedan guardados, pero no se ven hasta volver a la versión nueva. Con cualquier otra migración nueva, no vuelva atrás sin haberlo probado antes en una copia.

### Datos ficticios de demostración

Para demostraciones y sesiones de usabilidad, `docs/pruebas/datos_ficticios.sql` carga un volumen realista de datos inventados: 12 instituciones, 24 clubes, 36 docentes, 480 estudiantes, unas 12 semanas de sesiones con asistencia y correcciones, solicitudes, evidencias, proyectos, avances, tres competencias y unos 30 certificados. Todo se reconoce a simple vista:

- instituciones con AMIE `99D90001` a `99D90012` y nombre «Unidad Educativa Demostración NN (datos ficticios)», y el período «Período de demostración (datos ficticios)»;
- usuarios que terminan en `.demo` o `.demoNN`, con correo en `demo.tipi.test`;
- clubes, cursos y sesiones con «(demo NN)» o «(demo)» en el nombre, y competencias que terminan en «(datos ficticios)»;
- estudiantes sin cédula, correo ni teléfono; representantes con nombres inventados, teléfonos `02000xxxx` y la cédula ficticia `3059999999` (con `TIPI_CEDULAS=por_representante` cada uno recibe una del bloque `305999xxx`);
- documentos, fotografías y certificados generados en la carga y subidos por la API: figuras con el texto «Documento ficticio» o «Evidencia ficticia», nunca fotos de personas. Ninguna fila apunta a un archivo inexistente.

Solo seis cuentas reciben contraseña: `coord.demo` (coordinador), `consulta.demo` (consulta), `resp.demo01` y `resp.demo02` (responsables de las instituciones 01 y 02) y `doc.demo01` y `doc.demo02` (docentes de un club de esas instituciones). Ninguna es administradora; las demás cuentas ficticias no pueden iniciar sesión. La carga no envía correos, no modifica filas reales y no exige una base vacía, pero se niega si ya hay datos ficticios o si hay otro período activo.

Los scripts piden `-v base_confirmada=<base conectada>` y se niegan sobre `tipi_clubes_test`. Sobre `tipi_clubes` la carga exige además `-v confirmar_produccion=CARGAR_DATOS_FICTICIOS` y la limpieza `-v confirmar_limpieza=BORRAR_DATOS_FICTICIOS`. Los pasos con archivos usan `cargar_archivos_ficticios.sh` (Git Bash en Windows), con `TIPI_API_URL` apuntando al backend y, para revisar o borrar archivos, `TIPI_DIR_ARCHIVOS` (la carpeta `APP_STORAGE_DIR`) o `TIPI_COMPOSE` (por ejemplo `docker compose -f docker-compose.prod.yml --env-file .env`, que trabaja dentro del contenedor `backend`). En producción el backend no se publica: se llega a él con un túnel SSH a la IP interna del contenedor, que se cierra al terminar.

Carga, en este orden:

1. Generar siete claves aleatorias y sus hashes con el mismo codificador BCrypt del backend, en un archivo temporal fuera del repositorio. La clave `CARGA` solo sirve durante la carga; las otras seis son las de las cuentas.

   ```bash
   ./backend/mvnw -q -f backend/pom.xml dependency:build-classpath -Dmdep.outputFile="$TEMP/cp-claves.txt" -DincludeArtifactIds=spring-security-crypto,spring-core,commons-logging
   (umask 077; java -cp "$(cat "$TEMP/cp-claves.txt")" docs/pruebas/ficticios/ClavesFicticias.java > "$TEMP/claves-demo.env")
   set -a; . "$TEMP/claves-demo.env"; set +a
   ```

2. Etapa 1 (instituciones, cuentas, docentes, clubes, cursos y estudiantes) y autorizaciones con sus documentos:

   ```bash
   psql -v base_confirmada=<base> -v etapa=1 -v hash_carga="$HASH_CARGA" -f docs/pruebas/datos_ficticios.sql > plan1.txt
   TIPI_CLAVE_CARGA="$CLAVE_CARGA" bash docs/pruebas/ficticios/cargar_archivos_ficticios.sh autorizaciones plan1.txt
   ```

3. Etapa 2 (inscripciones, solicitudes, sesiones, asistencia, competencias, proyectos y avances), y evidencias y certificados:

   ```bash
   psql -v base_confirmada=<base> -v etapa=2 -f docs/pruebas/datos_ficticios.sql > plan2.txt
   TIPI_CLAVE_CARGA="$CLAVE_CARGA" bash docs/pruebas/ficticios/cargar_archivos_ficticios.sh evidencias plan2.txt
   ```

4. Etapa 3, que deja las claves de las seis cuentas y retira la temporal:

   ```bash
   psql -v base_confirmada=<base> -v etapa=3 -v hash_coord="$HASH_COORD" -v hash_consulta="$HASH_CONSULTA" -v hash_resp01="$HASH_RESP01" -v hash_resp02="$HASH_RESP02" -v hash_doc01="$HASH_DOC01" -v hash_doc02="$HASH_DOC02" -f docs/pruebas/datos_ficticios.sql
   ```

5. Entregar las seis claves y borrar `$TEMP/claves-demo.env`, `$TEMP/cp-claves.txt` y los planes.

En producción cada `psql` va por la entrada estándar: `docker compose -f docker-compose.prod.yml --env-file .env exec -T db psql -U <usuario> -d tipi_clubes -v base_confirmada=tipi_clubes -v confirmar_produccion=CARGAR_DATOS_FICTICIOS ... -f - < docs/pruebas/datos_ficticios.sql`.

Comprobación, de solo lectura: `psql -v base_confirmada=<base> -f docs/pruebas/comprobaciones_datos_ficticios.sql > comprobacion.txt` muestra por tabla las filas ficticias y reales, los conteos de cada pantalla, los archivos ficticios y las filas reales que apuntan a datos ficticios (deben ser 0); `cargar_archivos_ficticios.sh comprobar-archivos comprobacion.txt` confirma que cada archivo existe y conserva su hash.

Los datos ficticios se borran antes de cargar los datos reales de la Zona 8. Los respaldos tomados mientras estén cargados los contienen: restaurar uno de ellos los devuelve y habría que borrarlos otra vez. Para borrarlos:

1. Lanzar un respaldo manual y esperar a que quede COMPLETADO.
2. `psql -v base_confirmada=<base> [-v confirmar_limpieza=BORRAR_DATOS_FICTICIOS] -f docs/pruebas/limpiar_datos_ficticios.sql > limpieza.txt`. Primero lista los archivos ficticios y después borra todo en una sola transacción. Si alguna fila real apunta a datos ficticios, se detiene sin borrar nada y la muestra. Desactiva solo sus propios disparadores dentro de la transacción y los reactiva antes de confirmar. Borra la auditoría de las cuentas y entidades ficticias, conserva la de las cuentas reales e informa cuántas de esas filas mencionan ids ficticios.
3. `cargar_archivos_ficticios.sh borrar-archivos limpieza.txt` y después `cargar_archivos_ficticios.sh quedan-archivos limpieza.txt`, que debe indicar 0 presentes. Solo borra las rutas listadas que tienen la forma de las rutas del sistema y dentro de `APP_STORAGE_DIR`.
4. Repetir la comprobación: todas las filas ficticias deben quedar en 0.

### Variables de entorno del backend

| Variable | Obligatoria en prod | Valor por defecto (dev) | Descripción |
| --- | --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | Sí (`prod`) | `dev` | `dev` carga datos semilla y Swagger; `prod` solo migraciones y validaciones estrictas. |
| `SERVER_PORT` | No | `8080` | Puerto HTTP del backend. |
| `SPRING_DATASOURCE_URL` | Sí | `jdbc:postgresql://localhost:5432/tipi_clubes` | URL JDBC de PostgreSQL. |
| `SPRING_DATASOURCE_USERNAME` | Sí | `postgres` | Usuario de la base. |
| `SPRING_DATASOURCE_PASSWORD` | Sí | Clave local de desarrollo | Contraseña de la base. |
| `DB_POOL_MAX` | No | `10` | Conexiones máximas del pool en producción. |
| `JWT_SECRET` | Sí | Clave de desarrollo | Secreto HMAC del JWT; en prod mínimo 64 bytes aleatorios (64 caracteres ASCII, por ejemplo la salida de `openssl rand -base64 48`). |
| `JWT_EXPIRATION_MINUTES` | No | `30` | Vigencia de la sesión en minutos. |
| `TOKENS_LIMPIEZA_CRON` | No | `0 0 3 * * *` | Cron de limpieza de tokens revocados y de recuperación. |
| `FRONTEND_BASE_URL` | Sí | `http://localhost:3000` | URL pública de `web/`; arma los enlaces y QR de certificados (`/verificar`) y de recuperación (`/restablecer`). |
| `CORS_ALLOWED_ORIGINS` | Sí | `http://localhost:3000,http://127.0.0.1:3000` | Orígenes permitidos separados por comas, sin comodines. |
| `APP_STORAGE_DIR` | Sí | `./uploads` | Carpeta de archivos subidos; en prod debe ser un volumen persistente. Acepta también el nombre antiguo `STORAGE_DIR`. |
| `RESPALDO_HABILITADO` | No | `false` en dev y pruebas, `true` en prod | Activa el respaldo diario programado y el manual de `POST /api/respaldos`. |
| `RESPALDO_CLAVE` | Sí, si los respaldos están habilitados | Vacía | 32 bytes aleatorios en Base64 para cifrar los respaldos con AES-256-GCM. Solo se lee de la variable de entorno; guárdela fuera del servidor. |
| `RESPALDO_DIR` | No | `./respaldos` en dev, `/var/lib/tipi/respaldos` en prod | Carpeta de los archivos `.tipibak`; no puede coincidir con `APP_STORAGE_DIR` ni estar dentro de ella. En Docker es el volumen `tipi_respaldos`. |
| `RESPALDO_CRON` | No | `0 30 2 * * *` | Hora del respaldo diario (cron de seis campos, zona America/Guayaquil). |
| `RESPALDO_RETENCION_DIAS` | No | `14` | Días que se conservan los respaldos completados; los 3 más recientes nunca se borran. |
| `RESPALDO_PG_DUMP` | No | `pg_dump` | Ruta de `pg_dump`, de la misma versión mayor que el servidor o superior. En Windows suele ser `C:\Program Files\PostgreSQL\<versión>\bin\pg_dump.exe`; en la imagen Docker es `/usr/lib/postgresql/16/bin/pg_dump`. |
| `RESPALDO_PG_RESTORE` | No | `pg_restore` | Ruta de `pg_restore` que usa la herramienta de restauración; su versión mayor debe ser igual o superior a la del `pg_dump` que creó el respaldo. En la imagen Docker es `/usr/lib/postgresql/16/bin/pg_restore`. |
| `RESPALDO_TIEMPO_MAXIMO_MINUTOS` | No | `30` | Tiempo máximo de `pg_dump` y, en la herramienta de restauración, de `pg_restore`; si se supera, el proceso se detiene: el respaldo queda FALLIDO o la restauración se revierte. |
| `ADMIN_INITIAL_PASSWORD` | Solo con base vacía | `Cambiar#2026` | Clave temporal del usuario `admin` inicial. En prod no tiene valor por defecto y, si tiene valor, debe cumplir la regla de contraseñas. |
| `MAIL_HOST` | Sí | `localhost` en dev; sin valor en el compose de prod | Servidor SMTP de la recuperación de contraseñas y de los avisos. En prod no puede ser `localhost`, `127.0.0.1`, `::1` ni `mailpit`, y debe coincidir con el nombre del certificado del servidor. |
| `MAIL_PORT` | No | `1025` en dev; `587` en el compose de prod | Puerto SMTP: `587` con STARTTLS o `465` con `MAIL_SSL=true`. |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | Sí, si `MAIL_SMTP_AUTH=true` | Vacíos | Credenciales SMTP. Nunca aparecen en los registros ni en los mensajes de error. |
| `MAIL_SMTP_AUTH` | No | `false` en dev; `true` en el compose de prod | Autenticación SMTP. |
| `MAIL_STARTTLS` | No | `false` en dev; `true` en el compose de prod | STARTTLS obligatorio (si el servidor no lo ofrece, el envío falla). |
| `MAIL_SSL` | No | `false` | TLS directo (puerto 465). No se combina con `MAIL_STARTTLS`; en prod debe estar activo uno de los dos. |
| `MAIL_TIEMPO_ESPERA_MS` | No | `5000` en dev; `10000` en prod | Tiempo máximo de conexión, lectura y escritura con el servidor SMTP. |
| `MAIL_FROM` | Sí | `TIPI 3.0 <no-responder@tipi.local>` en dev; sin valor en el compose de prod | Remitente de los correos. En prod debe ser válido y no usar `tipi.local`, `ejemplo.ec` ni `example.com`. |
| `TIPI_CORREO_AVISOS` | No | Vacía | Direcciones adicionales, separadas por comas, que reciben los avisos de respaldos fallidos, verificaciones fallidas, falta de un respaldo reciente, y de certificados alterados o sin PDF. Los administradores activos los reciben siempre. |
| `AVISO_RESPALDOS_CRON` | No | `0 0 8 * * *` | Hora en que se revisa si hay un respaldo completado en las últimas 26 horas (cron de seis campos, zona America/Guayaquil). |
| `RECUPERACION_MINUTOS_VALIDEZ` | No | `30` | Vigencia del enlace de recuperación. |
| `OPENAPI_ENABLED` | No | `true` en dev, `false` en prod | Publica `/v3/api-docs` y Swagger UI. |
| `PUBLIC_STATS_CACHE_SECONDS` | No | `300` | Caché de las estadísticas públicas. |
| `LIMITE_LOGIN_FALLIDOS_POR_IP`, `LIMITE_LOGIN_VENTANA_MINUTOS` | No | `30`, `15` | Intentos fallidos de inicio de sesión desde una misma conexión, contra cualquier cuenta, antes de responder 429 durante la ventana. |
| `LIMITE_VERIFICACION_CONSULTAS_POR_IP`, `LIMITE_VERIFICACION_VENTANA_MINUTOS` | No | `30`, `1` | Consultas a la verificación pública de certificados desde una misma conexión antes de responder 429 durante la ventana. |
| `LIMITE_LOGIN_ALERTA_POR_CUENTA`, `LIMITE_LOGIN_ALERTA_VENTANA_MINUTOS` | No | `50`, `60` | Intentos fallidos contra una misma cuenta, desde cualquier conexión, que registran una sola alerta `CUENTA_ATACADA` por ventana. No bloquean la cuenta: el bloqueo de 15 minutos tras 5 fallos es solo para esa cuenta desde esa conexión. |
| `TIPI_PROXIES_INTERNOS` | No | `10.0.0.0/8,172.16.0.0/12,192.168.0.0/16,169.254.0.0/16,100.64.0.0/10,127.0.0.0/8,::1/128,fe80::/10,fc00::/7` | Proxies de confianza (CIDR separados por comas, o una expresión regular) para el `RemoteIpValve` de Tomcat: el backend solo toma la IP del cliente de `X-Forwarded-For` si la conexión llega desde una de estas redes, y en una cadena toma el primer valor no confiable desde la derecha. El valor por defecto es el mismo de Tomcat 11 (redes privadas y loopback). Vacía en el `.env` usa ese valor por defecto. |

### Variables de entorno de `web/`

| Variable | Obligatoria en prod | Valor por defecto | Descripción |
| --- | --- | --- | --- |
| `API_URL` | Sí | `http://localhost:8080` | URL del backend vista desde el servidor de Next.js (en Docker, `http://backend:8080`). Se lee al arrancar, no al compilar. `NEXT_PUBLIC_API_URL` se acepta como respaldo. |
| `FRONTEND_BASE_URL` | Sí | `http://localhost:3000` | URL pública del sitio; arma la dirección oficial (`canonical`), `og:url` y `og:image`. Se usa dos veces y debe valer lo mismo en ambas: al construir, para las páginas estáticas, y al arrancar, para las que se dibujan en cada petición (por ejemplo, `/` y `/verificar`). |
| `SESION_COOKIE_SEGURA` | No | Automático | Las cookies `tipi_sesion` (la sesión) y `tipi_aviso_sesion` (sin datos, dura 12 horas y solo sirve para avisar de que la sesión terminó) son `httpOnly` y `SameSite=Lax`, y llevan `Secure` cuando `NODE_ENV=production`. `true` o `false` fuerzan el valor (por ejemplo `false` para probar el build en HTTP fuera de `localhost`). |
| `PORT`, `HOSTNAME` | No | `3000`, `0.0.0.0` | Dirección del servidor `standalone`. |

### Variables del `docker-compose.prod.yml`

Además de las anteriores, el archivo `.env` de la raíz define `POSTGRES_DB`, `POSTGRES_USER` y `POSTGRES_PASSWORD` (usadas por `db` y por el backend), `TIPI_VERSION` (etiqueta de las imágenes), `SESION_COOKIE_SEGURA` (para `web`) y las del proxy. `FRONTEND_BASE_URL` llega al backend y a `web`; en `web`, como argumento de construcción y como variable de arranque. Son obligatorias, y Compose se detiene si faltan: `POSTGRES_PASSWORD`, `JWT_SECRET`, `FRONTEND_BASE_URL`, `CORS_ALLOWED_ORIGINS`, `MAIL_HOST`, `MAIL_FROM`, `RESPALDO_CLAVE`, `TIPI_SITIO` y `TIPI_CORREO_ACME`.

El compose fija en el backend `SPRING_PROFILES_ACTIVE=prod`, `SERVER_PORT=8080`, `OPENAPI_ENABLED=false`, `LOGGING_LEVEL_ORG_APACHE_PDFBOX_COS=OFF`, `RESPALDO_HABILITADO=true`, `APP_STORAGE_DIR=/var/lib/tipi/archivos` y `RESPALDO_DIR=/var/lib/tipi/respaldos`, y solo reenvía desde el `.env` `JWT_EXPIRATION_MINUTES`, `FRONTEND_BASE_URL`, `CORS_ALLOWED_ORIGINS`, `ADMIN_INITIAL_PASSWORD`, las `MAIL_*`, `TIPI_CORREO_AVISOS`, `AVISO_RESPALDOS_CRON`, `RESPALDO_CLAVE`, `RESPALDO_CRON`, `RESPALDO_RETENCION_DIAS` y `TIPI_PROXIES_INTERNOS`. Las demás variables del backend (`DB_POOL_MAX`, `TOKENS_LIMPIEZA_CRON`, `RECUPERACION_MINUTOS_VALIDEZ`, `PUBLIC_STATS_CACHE_SECONDS`, `RESPALDO_TIEMPO_MAXIMO_MINUTOS` y las `LIMITE_*`) toman en Docker su valor por defecto aunque se escriban en el `.env`. `LOGGING_LEVEL_ORG_APACHE_PDFBOX_COS=OFF` calla solo el registro de `org.apache.pdfbox.cos`: sin él, cada PDF rechazado por anidamiento escribe una traza de decenas de KB que no aporta nada, porque la aplicación ya responde 400 con el motivo; los demás errores se registran igual. Los cuatro servicios rotan sus registros (`json-file`, 5 archivos de 10 MB como máximo por servicio).

| Variable | Obligatoria | Valor por defecto | Descripción |
| --- | --- | --- | --- |
| `TIPI_SITIO` | Sí | Ninguno | Dirección del sitio en Caddy: el dominio público (`clubes.ejemplo.ec`) o `localhost:8443` para un ensayo local. |
| `TIPI_CORREO_ACME` | Sí | Ninguno | Correo de la cuenta de Let's Encrypt para los avisos del certificado. |
| `TIPI_PUERTO_HTTP` | No | `80` | Puerto del host que redirige a HTTPS. |
| `TIPI_PUERTO_HTTPS` | No | `443` | Puerto HTTPS del host y del sitio dentro de Caddy; si no es 443, `TIPI_SITIO` debe llevar ese mismo puerto. |
