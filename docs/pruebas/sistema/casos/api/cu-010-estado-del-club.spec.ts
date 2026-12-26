import { caso } from "../../apoyo/caso.ts";
import { cambiarEstadoDeClub, crearClub } from "../../apoyo/datos.ts";
import { fechaDe, hoy } from "../../apoyo/fechas.ts";

caso("CU-010-EE-1-PP-1", async (e) => {
  const { id } = await crearClub(e, e.nombre("Club de ensayo CP 010-1-1"), { estado: "PLANIFICADO" });

  const activacion = await e.paso(1, "elena", "PATCH", "/api/clubes/{id}/estado", { ruta: { id }, cuerpo: { estado: "ACTIVO" } });
  e.igual("estado", activacion.datos.estado, "ACTIVO");

  const { datos: historial } = await e.paso(2, "elena", "GET", "/api/clubes/{id}/historial-estado", { ruta: { id } });
  const ultimo = historial.toSorted((uno, otro) => (otro.id ?? 0) - (uno.id ?? 0))[0];
  e.igual("último cambio", [ultimo?.estadoAnterior, ultimo?.estadoNuevo], ["PLANIFICADO", "ACTIVO"]);
  e.igual("fecha del cambio", fechaDe(new Date(ultimo?.fecha ?? 0)), hoy());
  e.contiene("persona del cambio", ultimo?.registradoPorNombre, "Elena", "Cárdenas");

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "CLUB_ESTADO_CAMBIADO", entidadId: id },
  });
  e.auditoria(auditoria, "CLUB_ESTADO_CAMBIADO", "elena");
});

caso("CU-010-EE-2-PP-1", async (e) => {
  const { id } = await crearClub(e, e.nombre("Club de ensayo CP 010-2-1"));
  const previos = await e.previo("elena", "GET", "/api/clubes/{id}/historial-estado", { ruta: { id } });

  const cambio = await e.paso(1, "elena", "PATCH", "/api/clubes/{id}/estado", { ruta: { id }, cuerpo: { estado: "PLANIFICADO" } });
  e.mensaje(cambio, "Transición de estado no permitida: ACTIVO -> PLANIFICADO.");

  const historial = await e.paso(2, "elena", "GET", "/api/clubes/{id}/historial-estado", { ruta: { id } });
  e.igual("historial de estados", historial.datos, previos);
  const { datos } = await e.consultar("elena", "GET", "/api/clubes/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "ACTIVO");
});

caso("CU-010-EE-2-PP-2", async (e) => {
  const { id } = await crearClub(e, e.nombre("Club de ensayo CP 010-2-2"));
  const previos = await e.previo("elena", "GET", "/api/clubes/{id}/historial-estado", { ruta: { id } });

  const cambio = await e.paso(1, "elena", "PATCH", "/api/clubes/{id}/estado", { ruta: { id }, cuerpo: { estado: "ACTIVO" } });
  e.mensaje(cambio, "El club ya se encuentra en el estado indicado.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/clubes/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "ACTIVO");
  const historial = await e.consultar("elena", "GET", "/api/clubes/{id}/historial-estado", { ruta: { id } });
  e.igual("historial de estados", historial.datos, previos);
});

caso("CU-010-EE-3-PP-2", async (e) => {
  const { id } = await crearClub(e, e.nombre("Club de ensayo CP 010-3-2"));

  const cierre = await e.paso(1, "elena", "PATCH", "/api/clubes/{id}/estado", {
    ruta: { id },
    cuerpo: { estado: "CERRADO", motivo: "   " },
  });
  e.mensaje(cierre, "Debe indicar el motivo del cambio de estado.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/clubes/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "ACTIVO");
});

caso("CU-010-EE-5-PP-1", async (e) => {
  const { id } = await crearClub(e, e.nombre("Club de ensayo CP 010-5-1"));
  await cambiarEstadoDeClub(e, id, "CERRADO", "Cierre de ensayo");

  const reapertura = await e.paso(1, "elena", "PATCH", "/api/clubes/{id}/estado", {
    ruta: { id },
    cuerpo: { estado: "ACTIVO", motivo: "Volver a trabajar en el club" },
  });
  e.mensaje(reapertura, "Solo un administrador puede reabrir un club cerrado.");

  const { datos } = await e.paso(2, "elena", "GET", "/api/clubes/{id}", { ruta: { id } });
  e.igual("estado", datos.estado, "CERRADO");
});
