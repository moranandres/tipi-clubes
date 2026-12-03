# TIPI 3.0 · Sistema de gestión de clubes de robótica y programación

**Título oficial del proyecto:** Diseño e implementación de un sistema web multiinstitucional para la gestión administrativa de clubes de robótica y programación del proyecto TIPI 3.0

Sistema web multiinstitucional para administrar, monitorear y evaluar los clubes de robótica y programación de las instituciones educativas fiscales de la Zona 8 adheridas al proyecto de vinculación TIPI 3.0.

## Estructura del repositorio

| Carpeta | Contenido |
| --- | --- |
| `backend/` | API REST con Java 17, Spring Boot 4, Spring Security (JWT), Flyway y PostgreSQL. |
| `web/` | Frontend oficial con Next.js 16 (App Router, Cache Components) y Tailwind CSS 4. Es el único frontend del sistema. |
| `herramientas/tipos-api/` | Descarga el documento OpenAPI del backend y genera `web/src/lib/api/tipos-api.d.ts`. |
| `docs/` | Diagnóstico inicial, modelo entidad-relación y scripts SQL de pruebas. |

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

### Verificaciones

Las pruebas automatizadas corren aisladas sobre la base `tipi_clubes_test` con el perfil `test` (`backend/src/main/resources/application-test.yml`), sin variables de entorno y sin tocar la base real `tipi_clubes`. Basta crear la base una sola vez; Flyway la migra desde cero en la primera ejecución:

```powershell
& "C:\Program Files\PostgreSQL\15\bin\createdb.exe" -h localhost -U postgres -E UTF8 -T template0 tipi_clubes_test
```

```powershell
cd backend
./mvnw test
./mvnw -DskipTests package
```

- Las clases que levantan el contexto de Spring Boot (`TipiBackendApplicationTests` y `OpenApiDocumentoTest`) usan `@ActiveProfiles("test")`.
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

## Despliegue en producción

El despliegue recomendado usa `docker-compose.prod.yml`, que levanta cuatro servicios con volúmenes persistentes:

| Servicio | Imagen | Detalle |
| --- | --- | --- |
| `db` | `postgres:16-alpine` | Datos en el volumen `tipi_db`. No publica puertos. |
| `backend` | `backend/Dockerfile` | Perfil `prod`, Flyway valida y migra el esquema (`ddl-auto=validate`). Archivos subidos en el volumen `tipi_archivos`. Solo accesible dentro de la red de Docker. |
| `web` | `web/Dockerfile` | Servidor `standalone` de Next.js en el puerto 3000. Solo accesible dentro de la red de Docker. |
| `proxy` | `caddy:2.11.9-alpine` | Proxy inverso con HTTPS (`herramientas/proxy/Caddyfile`) hacia `web:3000`. Único servicio publicado: `TIPI_PUERTO_HTTP` (80) redirige a HTTPS y `TIPI_PUERTO_HTTPS` (443) atiende el sitio `TIPI_SITIO`. Certificados en los volúmenes `caddy_datos` y `caddy_config`. |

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
4. En el primer arranque, si la base está vacía, se crea el usuario `admin` con `ADMIN_INITIAL_PASSWORD`; el sistema obliga a cambiarla en el primer acceso.
5. Respaldos: el backend genera cada día, a las 02:30 de Guayaquil (`RESPALDO_CRON`), un único archivo cifrado `tipi-respaldo-AAAAMMDD-HHmmss.tipibak` con el `pg_dump` de la base y todo el contenido de `tipi_archivos` (los PDF e imágenes de autorizaciones, evidencias y certificados; en PostgreSQL solo quedan sus metadatos y rutas). Los guarda en el volumen `tipi_respaldos`, conserva `RESPALDO_RETENCION_DIAS` días y nunca borra los 3 más recientes. Un administrador puede lanzar uno manual y ver su estado en `/api/respaldos`; ningún endpoint descarga un respaldo. Genere `RESPALDO_CLAVE` una sola vez y guárdela **fuera del servidor** (gestor de contraseñas o sobre sellado): sin esa clave ningún respaldo se puede descifrar, y quien la tenga junto con el volumen puede leer datos personales de menores de edad. Para guardar copias en otro equipo, copie los `.tipibak` del volumen `tipi_respaldos`; viajan cifrados. Para verificar o restaurar un respaldo use `herramientas/respaldos/restaurar.sh verificar|restaurar` (o `restaurar.ps1` en Windows): solo restaura sobre una base y un volumen de archivos vacíos, con el `backend` detenido.

   ```powershell
   $b = New-Object byte[] 32; [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
   ```

   ```bash
   openssl rand -base64 32
   ```

El backend se niega a arrancar con el perfil `prod` si `JWT_SECRET` tiene menos de 64 caracteres o parece una clave de ejemplo, si falta `FRONTEND_BASE_URL`, si `CORS_ALLOWED_ORIGINS` está vacío o usa comodines, o si con `RESPALDO_HABILITADO=true` falta `RESPALDO_CLAVE`, no son 32 bytes en Base64 o parece una clave de ejemplo. En cualquier perfil se niega a arrancar si `RESPALDO_DIR` y `APP_STORAGE_DIR` son la misma carpeta o una está dentro de la otra.

### Variables de entorno del backend

| Variable | Obligatoria en prod | Valor por defecto (dev) | Descripción |
| --- | --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | Sí (`prod`) | `dev` | `dev` carga datos semilla y Swagger; `prod` solo migraciones y validaciones estrictas. |
| `SERVER_PORT` | No | `8080` | Puerto HTTP del backend. |
| `SPRING_DATASOURCE_URL` | Sí | `jdbc:postgresql://localhost:5432/tipi_clubes` | URL JDBC de PostgreSQL. |
| `SPRING_DATASOURCE_USERNAME` | Sí | `postgres` | Usuario de la base. |
| `SPRING_DATASOURCE_PASSWORD` | Sí | Clave local de desarrollo | Contraseña de la base. |
| `DB_POOL_MAX` | No | `10` | Conexiones máximas del pool en producción. |
| `JWT_SECRET` | Sí | Clave de desarrollo | Secreto HMAC del JWT; en prod mínimo 64 caracteres aleatorios. |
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
| `ADMIN_INITIAL_PASSWORD` | Solo con base vacía | `Cambiar#2026` | Clave temporal del usuario `admin` inicial. En prod no tiene valor por defecto. |
| `MAIL_HOST`, `MAIL_PORT` | Sí, para recuperar contraseñas | `localhost`, `1025` | Servidor SMTP. |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | Según el SMTP | Vacíos | Credenciales SMTP. |
| `MAIL_SMTP_AUTH`, `MAIL_STARTTLS` | Según el SMTP | `false`, `false` | Autenticación y STARTTLS. |
| `MAIL_FROM` | No | `TIPI 3.0 <no-responder@tipi.local>` | Remitente de los correos. |
| `RECUPERACION_MINUTOS_VALIDEZ` | No | `30` | Vigencia del enlace de recuperación. |
| `OPENAPI_ENABLED` | No | `true` en dev, `false` en prod | Publica `/v3/api-docs` y Swagger UI. |
| `PUBLIC_STATS_CACHE_SECONDS` | No | `300` | Caché de las estadísticas públicas. |
| `TIPI_PROXIES_INTERNOS` | No | `10.0.0.0/8,172.16.0.0/12,192.168.0.0/16,169.254.0.0/16,100.64.0.0/10,127.0.0.0/8,::1/128,fe80::/10,fc00::/7` | Proxies de confianza (CIDR separados por comas, o una expresión regular) para el `RemoteIpValve` de Tomcat: el backend solo toma la IP del cliente de `X-Forwarded-For` si la conexión llega desde una de estas redes, y en una cadena toma el primer valor no confiable desde la derecha. El valor por defecto es el mismo de Tomcat 11 (redes privadas y loopback). Vacía en el `.env` usa ese valor por defecto. |

### Variables de entorno de `web/`

| Variable | Obligatoria en prod | Valor por defecto | Descripción |
| --- | --- | --- | --- |
| `API_URL` | Sí | `http://localhost:8080` | URL del backend vista desde el servidor de Next.js (en Docker, `http://backend:8080`). Se lee al arrancar, no al compilar. `NEXT_PUBLIC_API_URL` se acepta como respaldo. |
| `SESION_COOKIE_SEGURA` | No | Automático | La cookie `tipi_sesion` es `httpOnly` y `SameSite=Lax`, y lleva `Secure` cuando `NODE_ENV=production`. `true` o `false` fuerzan el valor (por ejemplo `false` para probar el build en HTTP fuera de `localhost`). |
| `PORT`, `HOSTNAME` | No | `3000`, `0.0.0.0` | Dirección del servidor `standalone`. |

### Variables del `docker-compose.prod.yml`

Además de las anteriores, el archivo `.env` de la raíz define `POSTGRES_DB`, `POSTGRES_USER` y `POSTGRES_PASSWORD` (usadas por `db` y por el backend), `TIPI_VERSION` (etiqueta de las imágenes) y las del proxy:

| Variable | Obligatoria | Valor por defecto | Descripción |
| --- | --- | --- | --- |
| `TIPI_SITIO` | Sí | Ninguno | Dirección del sitio en Caddy: el dominio público (`clubes.ejemplo.ec`) o `localhost:8443` para un ensayo local. |
| `TIPI_CORREO_ACME` | Sí | Ninguno | Correo de la cuenta de Let's Encrypt para los avisos del certificado. |
| `TIPI_PUERTO_HTTP` | No | `80` | Puerto del host que redirige a HTTPS. |
| `TIPI_PUERTO_HTTPS` | No | `443` | Puerto HTTPS del host y del sitio dentro de Caddy; si no es 443, `TIPI_SITIO` debe llevar ese mismo puerto. |
