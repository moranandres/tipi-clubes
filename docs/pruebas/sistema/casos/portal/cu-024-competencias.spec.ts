import { caso } from "../../apoyo/caso.ts";
import { crearCatalogo, crearClub, crearIntegrante } from "../../apoyo/datos.ts";
import { anioDeHoy, hoy } from "../../apoyo/fechas.ts";

caso("CU-024-EE-1-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 024-1-1"));
  const integrante = await crearIntegrante(e, club, "Violeta", "Yépez Estrella");
  const competencia = e.nombre("Competencia de ensayo CP 024-1-1");
  const edicion = e.nombre("Edición 024-1-1");
  const { competenciaId } = await crearCatalogo(e, competencia, edicion);
  const equipo = "Circuito Nueve 024-1-1";

  await e.enPantalla(1, "lucia", async (v) => {
    await v.abrirDelMenu("Competencias");
    await v.navegar(v.enlace("Registrar participación", v.contenido));
  });

  await e.enPantalla(2, "lucia", async (v) => {
    const formulario = v.pagina.getByRole("form", { name: "Datos de la participación" });
    await v.elegir(v.campo("Club", formulario), club.nombre);
    await v.elegirQueEmpieza(v.campo("Integrante", formulario), `${integrante.apellidos} ${integrante.nombres}`);
    await v.elegir(v.campo("Competencia", formulario), competencia);
    await v.elegirQueEmpieza(v.campo("Edición", formulario), edicion);
    await v.elegirQueEmpieza(v.campo("Categoría", formulario), "Seguidor de línea");
    await v.escribir(v.campo("Equipo (opcional)", formulario), equipo);
    await e.laApiResponde("POST", "/api/participaciones-competencia", () => v.pulsar(v.boton("Registrar participación", formulario)));
    await v.aviso(`El equipo «${equipo}» queda registrado con su primer integrante en esta categoría.`);
  });

  const { datos } = await e.paso(3, "lucia", "GET", "/api/participaciones-competencia", { consulta: { competenciaId } });
  e.igual("participaciones", datos.totalElementos, 1);
  const [participacion] = datos.contenido ?? [];
  const guardada = participacion && "id" in participacion ? participacion : undefined;
  e.igual("estudiante, equipo y puesto", [guardada?.estudianteId, guardada?.equipoNombre, guardada?.puesto], [integrante.id, equipo, undefined]);

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "PARTICIPACION_COMPETENCIA_REGISTRADA", ...(guardada?.id === undefined ? {} : { entidadId: guardada.id }) },
  });
  e.auditoriaDelPortal(auditoria, "PARTICIPACION_COMPETENCIA_REGISTRADA", "lucia");
});

caso("CU-024-EE-5-PP-1", async (e) => {
  const nombre = e.nombre("Competencia de ensayo CP 024-5-1");
  let id = 0;

  await e.enPantalla(1, "marina", async (v) => {
    await v.abrirDelMenu("Competencias");
    await v.navegar(v.enlace("Catálogo de competencias", v.contenido));
    const formulario = v.pagina.getByRole("form", { name: "Datos de la nueva competencia" });
    await v.escribir(v.campo("Nombre", formulario), nombre);
    await v.escribir(v.campo("Organizador (opcional)", formulario), "Proyecto TIPI 3.0");
    await e.laApiResponde("POST", "/api/competencias", () => v.pulsar(v.boton("Agregar competencia", formulario)));
    await v.aviso("La competencia quedó en el catálogo. Agrega ahora sus ediciones y categorías.");
  });

  await e.enPantalla(2, "marina", async (v) => {
    await v.abrirDelMenu("Competencias");
    await v.navegar(v.enlace("Catálogo de competencias", v.contenido));
    await v.navegar(v.enlace(`Gestionar de ${nombre}`, v.contenido));
    id = Number(/catalogo\/(\d+)/.exec(v.pagina.url())?.[1]);
    const formulario = v.pagina.getByRole("form", { name: "Datos de la nueva edición" });
    await v.escribir(v.campo("Nombre de la edición", formulario), "Edición 024-5-1");
    await v.escribir(v.campo("Año", formulario), String(anioDeHoy()));
    await v.escribir(v.campo("Fecha de inicio (opcional)", formulario), hoy());
    await v.escribir(v.campo("Fecha de fin (opcional)", formulario), hoy());
    await v.escribir(v.campo("Sede (opcional)", formulario), "Coliseo de ensayo");
    await e.laApiResponde("POST", `/api/competencias/${id}/ediciones`, () => v.pulsar(v.boton("Agregar edición", formulario)));
    await v.aviso("La edición se agregó a la competencia.");
  });

  await e.enPantalla(3, "marina", async (v) => {
    const formulario = v.pagina.getByRole("form", { name: "Datos de la nueva categoría" });
    await v.escribir(v.campo("Nombre de la categoría", formulario), "Seguidor de línea");
    await v.elegir(v.campo("Nivel", formulario), "Básica");
    await e.laApiResponde("POST", `/api/competencias/${id}/categorias`, () => v.pulsar(v.boton("Agregar categoría", formulario)));
    await v.aviso("La categoría se agregó a la competencia.");
  });

  const ruta = { competenciaId: id };
  const { datos: competencia } = await e.consultar("marina", "GET", "/api/competencias/{id}", { ruta: { id } });
  e.igual("competencia guardada", [competencia.nombre, competencia.organizador, competencia.activa], [nombre, "Proyecto TIPI 3.0", true]);
  const { datos: ediciones } = await e.consultar("marina", "GET", "/api/competencias/{competenciaId}/ediciones", { ruta });
  e.igual(
    "edición guardada",
    ediciones.map((edicion) => [edicion.nombre, edicion.anio, edicion.fechaInicio, edicion.fechaFin, edicion.sede, edicion.activa]),
    [["Edición 024-5-1", anioDeHoy(), hoy(), hoy(), "Coliseo de ensayo", true]],
  );
  const { datos: categorias } = await e.consultar("marina", "GET", "/api/competencias/{competenciaId}/categorias", { ruta });
  e.igual("categoría guardada", categorias.map((categoria) => [categoria.nombre, categoria.nivel, categoria.activa]), [["Seguidor de línea", "BASICA", true]]);

  const creados: [accion: string, entidadId: number | undefined][] = [
    ["COMPETENCIA_CREADA", id],
    ["EDICION_COMPETENCIA_CREADA", ediciones[0]?.id],
    ["CATEGORIA_COMPETENCIA_CREADA", categorias[0]?.id],
  ];
  for (const [accion, entidadId] of creados) {
    await e.variante(accion, async () => {
      const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", { consulta: { accion, ...(entidadId === undefined ? {} : { entidadId }) } });
      e.auditoriaDelPortal(auditoria, accion, "marina");
    });
  }
});
