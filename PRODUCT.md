# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

- **Administrador (`ADMIN`):** administra todo el sistema: usuarios, instituciones, períodos académicos, catálogos y auditoría.
- **Coordinador TIPI 3.0 (`COORDINADOR`):** supervisa los clubes de todas las instituciones y revisa sus resultados, con una vista mínima de los estudiantes identificados solo por su código `EST-`.
- **Responsable Institucional (`RESP_INSTITUCIONAL`):** gestiona únicamente su institución: clubes, cursos, aprobaciones de inscripciones y retiros, y certificados.
- **Docente Coordinador (`DOCENTE`):** trabaja solo en sus clubes: planifica actividades y sesiones, pasa asistencia, carga evidencias y registra proyectos y avances.
- **Consulta (`CONSULTA`):** consulta información y reportes en solo lectura, con datos mínimos.

Los usuarios del portal son docentes y personal administrativo de colegios fiscales, con equipos y conexiones modestos y uso frecuente desde el teléfono.

Audiencias públicas: representantes, estudiantes, instituciones y cualquier persona que valida un certificado con su código o con el QR impreso.

## Product Purpose

TIPI 3.0 es un sistema web multiinstitucional que centraliza la gestión administrativa de los clubes de robótica y programación de las 7 unidades educativas fiscales de la Zona 8 (Guayaquil, Ecuador) adheridas al proyecto TIPI 3.0, en el período lectivo 2026-2027. Es el proyecto técnico de integración curricular de la carrera de Ingeniería en Computación de la Universidad Politécnica Salesiana, sede Guayaquil.

Problema que resuelve: la información de clubes, inscripciones, asistencia, evidencias y certificados se lleva hoy de forma manual y dispersa en cada institución.

Éxito: cada rol completa sus tareas sin depender de hojas sueltas, la coordinación ve el estado de todos los clubes en un solo lugar y los resultados del proyecto quedan respaldados con reportes exportables en PDF y hoja de cálculo. La tesis evalúa la usabilidad con SUS mayor o igual a 68 por perfil (responsables y docentes), ISO 9241-11 e ISO/IEC 25010.

## Positioning

Un solo registro para todas las instituciones del proyecto con aislamiento estricto entre ellas: cada responsable y cada docente ve solo lo suyo, la coordinación ve el conjunto, y los datos de menores se muestran al mínimo que cada rol necesita.

## Operating Context

Superficies y el trabajo de quien las visita:

- **Portal** (`/portal`, un módulo por carpeta, menú por rol en `web/src/lib/portal/menu.ts`): completar tareas administrativas y de aula con rapidez; densidad, filas compactas y tarjetas en móvil.
- **Landing pública** (`/`): presentar el proyecto y orientar a representantes, estudiantes e instituciones.
- **Acceso** (`/login`, `/cambiar-clave`, `/recuperar`, `/restablecer`): entrar, cambiar la clave temporal obligatoria y recuperar el acceso.
- **Verificación pública de certificados** (`/verificar`): confirmar en segundos si un certificado es válido a partir de su código o QR, con lectura muy breve.

Modos confirmados por el responsable del proyecto para los briefs de superficie: portal Operate, landing Persuade, verificación de certificados Operate con lectura muy breve.

Flujos del portal: instituciones, clubes, docentes, períodos académicos, estudiantes e historial, autorizaciones de representantes, solicitudes de inscripción y de retiro, cursos y horarios, competencias, certificados, actividades y sesiones, asistencia, evidencias, proyectos de estudiantes, avances y resultados, seguimiento de actividades, reportes exportables, usuarios, catálogo de contenidos y auditoría.

## Capabilities and Constraints

- Control de acceso por rol en cada pantalla y filtro por institución: ninguna pantalla mezcla datos de dos instituciones y un docente nunca consulta ni modifica estudiantes de otra institución.
- Quien registra una solicitud no la aprueba.
- Datos sensibles: los estudiantes son menores de edad. Rige la LOPDP de Ecuador y su Reglamento: datos mínimos por rol, anonimización ya implementada, fotos solo con autorización de uso de imagen otorgada, y la verificación pública nunca muestra el nombre del estudiante.
- Evidencias, autorizaciones y certificados se guardan como archivos; la descarga siempre es autenticada.
- Sesión solo con cookie httpOnly y Content Security Policy activa: sin scripts ni estilos de terceros en línea.
- Movimiento: sin animaciones en tablas, filtros ni tareas repetitivas; animaciones cortas (menos de 300 ms, ease-out) y respeto a `prefers-reduced-motion`.
- Estados de carga, vacío y error en cada vista de datos.
- Stack existente: Next.js 16 con App Router, React 19 y Tailwind CSS 4 en `web/`; API REST con Spring Boot en `backend/`. Web responsiva; no hay app nativa.
- Terminología del dominio: institución, club, curso, sesión, asistencia, evidencia, autorización, solicitud de inscripción, retiro, certificado, período académico, código `EST-` del estudiante.

## Brand Commitments

- Identidad TIPI 3.0 sobria y técnica, ya definida en los tokens OKLCH de `web/src/app/globals.css`, con tema oscuro y claro según el sistema y acento azul. No se cambia de paleta.
- Tipografías fijas: Instrument Sans para el texto y DM Mono para cifras y códigos. No se cambian.
- Nombre corto: TIPI 3.0. Título oficial en `web/src/lib/proyecto.ts`.
- Voz: español de Ecuador, claro, cercano y formal, con tuteo en la interfaz. Los mensajes de error dicen qué pasó y qué hacer.
- Antirreferencias: plantillas genéricas de panel administrativo, degradados y brillos decorativos, ilustraciones infantiles y cualquier recurso visual que exponga fotos o nombres de menores.

## Evidence on Hand

- El repositorio no contiene fotografías, logotipos institucionales, testimonios ni cifras reales publicadas; no se deben inventar.
- La landing muestra piezas de la propia interfaz con códigos anónimos `EST-` en lugar de fotos de estudiantes.
- Las evidencias fotográficas reales viven en el almacenamiento del sistema y solo se muestran dentro del portal, a roles autorizados y con autorización de uso de imagen otorgada.

## Product Principles

1. Lo de cada institución se queda en su institución: el aislamiento entre instituciones es visible y nunca se rompe por comodidad.
2. Mínimo dato necesario: cada rol ve lo justo para su tarea, y lo público nunca identifica a un menor.
3. La tarea primero: el portal se mide por lo rápido que un docente o responsable termina su trámite, también desde el teléfono y con conexión modesta.
4. Claridad sobre adorno: la marca vive en la precisión, no en la decoración.
5. Cada resultado se puede respaldar: lo que se registra debe poder reportarse y exportarse.

## Accessibility & Inclusion

- Contraste WCAG AA en tema claro y oscuro.
- Objetivos táctiles usables en móvil.
- Respeto a `prefers-reduced-motion`.
- Usabilidad evaluada con SUS (meta mayor o igual a 68 por perfil), ISO 9241-11 e ISO/IEC 25010.
