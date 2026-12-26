import { caso } from "../../apoyo/caso.ts";
import { crearClub, crearCuenta, crearDocente, docenteDe, institucionDe, periodoVigente, solo } from "../../apoyo/datos.ts";
import { ayer, dentroDe, hoy } from "../../apoyo/fechas.ts";

caso("CU-008-EE-1-PP-1", async (e) => {
  const cuenta = await crearCuenta(e, "ivan", e.usuario("iarboleda.cp008-1-1"));
  const institucionId = await institucionDe(e);
  const apellidos = e.nombre("Arboleda 008-1-1");

  const cuentas = await e.paso(1, "elena", "GET", "/api/docentes/cuentas-disponibles", { consulta: { institucionId } });
  e.igual(
    "cuenta disponible",
    cuentas.datos.filter(({ username }) => username === cuenta.usuario).map(({ id }) => id),
    [cuenta.id],
  );

  const registro = await e.paso(2, "elena", "POST", "/api/docentes", {
    cuerpo: { institucionId, nombres: "Iván", apellidos, usuarioId: cuenta.id },
  });
  const id = e.creado(registro, "/api/docentes");

  const { datos } = await e.paso(3, "elena", "GET", "/api/docentes", { consulta: { q: apellidos } });
  e.igual("docentes encontrados", datos.totalElementos, 1);
  const docente = datos.contenido?.[0];
  e.igual("número del docente", docente?.id, id);
  e.igual("docente activo", docente?.activo, true);
  e.igual("cuenta vinculada", docente?.usuarioId, cuenta.id);
});

caso("CU-008-EE-2-PP-1", async (e) => {
  const apellidos = e.nombre("008-2-1");
  const id = await crearDocente(e, apellidos);
  const { id: usuarioId } = await e.previo("lucia", "GET", "/api/auth/me", {});
  const docenteDeLucia = await docenteDe(e, "lucia");

  const vinculo = await e.paso(1, "elena", "PUT", "/api/docentes/{id}", {
    ruta: { id },
    cuerpo: { nombres: "Docente", apellidos, usuarioId },
  });
  e.mensaje(vinculo, "El usuario ya está vinculado a otro docente.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/docentes/{id}", { ruta: { id } });
  e.igual("cuenta del docente", datos.usuarioId ?? null, null);
  const lucia = await e.consultar("elena", "GET", "/api/docentes/{id}", { ruta: { id: docenteDeLucia } });
  e.igual("cuenta de Lucía", lucia.datos.usuarioId, usuarioId);
});

caso("CU-008-EE-3-PP-1", async (e) => {
  const id = await crearDocente(e, e.nombre("008-3-1"));
  const club = await crearClub(e, e.nombre("Club de ensayo CP 008-3-1"), { docenteId: id });

  const cambio = await e.paso(1, "elena", "PATCH", "/api/docentes/{id}/estado", { ruta: { id }, cuerpo: { activo: false } });
  e.mensaje(cambio, "El docente es responsable de clubes que no están cerrados. Reasigne o cierre esos clubes primero.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/docentes/{id}", { ruta: { id } });
  e.igual("docente activo", datos.activo, true);
  const conservado = await e.consultar("elena", "GET", "/api/clubes/{id}", { ruta: { id: club.id } });
  e.igual("coordinador del club", conservado.datos.docenteId, id);
});

caso("CU-008-EE-4-PP-1", async (e) => {
  const vigente = await periodoVigente(e, "marina");
  const previos = await e.previo("marina", "GET", "/api/periodos", {});
  e.exigir(previos.filter(({ activo }) => activo).length === 1, `el ${e.ensayo.periodo} es el único período activo`);
  const nombre = e.nombre("Período de ensayo CP 008-4-1");
  const { id = 0, activo } = await e.previo("marina", "POST", "/api/periodos", {
    cuerpo: { nombre, fechaInicio: dentroDe(1), fechaFin: dentroDe(100) },
  });
  e.exigir(activo === false, `el ${nombre} está inactivo`);
  e.alTerminar("Volver a activar el período anterior", async () => {
    await e.previo("marina", "PATCH", "/api/periodos/{id}/activar", { ruta: { id: vigente.id } });
    const periodos = await e.previo("marina", "GET", "/api/periodos", {});
    e.igual("períodos activos", periodos.filter((periodo) => periodo.activo).map((periodo) => periodo.nombre), [e.ensayo.periodo]);
  });

  const activacion = await e.paso(1, "marina", "PATCH", "/api/periodos/{id}/activar", { ruta: { id } });
  e.igual("activo", activacion.datos.activo, true);

  const { datos: periodos } = await e.paso(2, "marina", "GET", "/api/periodos", {});
  e.igual("períodos activos", periodos.filter((periodo) => periodo.activo).map((periodo) => periodo.nombre), [nombre]);
  e.igual(`${e.ensayo.periodo} activo`, periodos.find((periodo) => periodo.id === vigente.id)?.activo, false);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "PERIODO_ACTIVADO", entidadId: id },
  });
  e.auditoria(auditoria, "PERIODO_ACTIVADO", "marina");
});

caso("CU-008-EE-5-PP-1", async (e) => {
  const previos = await e.previo("marina", "GET", "/api/periodos", {});
  solo(
    previos.filter(({ nombre }) => nombre === "Período de práctica SUS"),
    "un Período de práctica SUS",
  );
  const intentos = [
    { paso: 1, valor: "Mismo nombre", nombre: "Período de práctica SUS" },
    { paso: 2, valor: "Con otras mayúsculas", nombre: "PERÍODO DE PRÁCTICA SUS" },
  ];
  for (const { paso, valor, nombre } of intentos) {
    await e.variante(valor, async () => {
      const registro = await e.paso(paso, "marina", "POST", "/api/periodos", {
        cuerpo: { nombre, fechaInicio: hoy(), fechaFin: dentroDe(90) },
      });
      e.mensaje(registro, "Ya existe un período con ese nombre.");
    });
  }

  const { datos } = await e.paso(3, "marina", "GET", "/api/periodos", {});
  e.igual("períodos registrados", datos, previos);
});

caso("CU-008-EE-5-PP-2", async (e) => {
  const nombre = e.nombre("Período de ensayo CP 008-5-2");
  const intentos = [
    { paso: 1, valor: "Fin igual al inicio", fechaFin: hoy() },
    { paso: 2, valor: "Fin anterior al inicio", fechaFin: ayer() },
  ];
  for (const { paso, valor, fechaFin } of intentos) {
    await e.variante(valor, async () => {
      const registro = await e.paso(paso, "marina", "POST", "/api/periodos", {
        cuerpo: { nombre, fechaInicio: hoy(), fechaFin },
      });
      e.mensaje(registro, "La fecha de fin debe ser posterior a la fecha de inicio.");
    });
  }

  const { datos } = await e.paso(3, "marina", "GET", "/api/periodos", {});
  e.igual("períodos con ese nombre", datos.filter((periodo) => periodo.nombre === nombre).length, 0);
});
