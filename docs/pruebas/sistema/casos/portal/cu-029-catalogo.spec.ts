import { caso } from "../../apoyo/caso.ts";
import { esperarCifrasVencidas, RUTA_DE_LAS_CIFRAS, TOTALES_PUBLICOS } from "../../apoyo/cifras.ts";
import { crearClub, crearCurso, crearIntegrante, periodoVigente } from "../../apoyo/datos.ts";
import { horaDe } from "../../apoyo/fechas.ts";
import type { Ventana } from "../../apoyo/portal/ventana.ts";

caso("CU-029-EE-3-PP-1", async (e) => {
  const respuesta = await e.paso(1, "nadia", "GET", "/api/catalogo/clubes", {});
  e.igual("contenido de la respuesta", respuesta.bytes.length, 0);

  await e.enPantalla(2, "nadia", async (v) => {
    await v.ir("/portal/catalogo");
    await v.pagina.waitForURL((direccion) => direccion.pathname === "/login");
    await v.muestra("pantalla de ingreso", v.pagina.getByRole("heading", { level: 1, name: "Acceso al portal", exact: true }));
    await v.noMuestra("clubes", v.pagina.getByText(/Club de /));
  });
});

caso("CU-029-EE-4-PP-1", async (e) => {
  const nombre = e.nombre("Club de ensayo CP 029-4-1");
  const nombreDelLleno = `${nombre} lleno`;
  const club = await crearClub(e, nombre, { cupoMaximo: 2 });
  const integrante = await crearIntegrante(e, club, "Carlota", "Lara Aguayo");
  const curso = await crearCurso(e, club, e.nombre("Curso de ensayo CP 029-4-1"), { cupoMaximo: 2 });
  await crearIntegrante(e, await crearClub(e, nombreDelLleno, { cupoMaximo: 1 }), "Damián", "Coronel Dávila");
  const { id: periodoId } = await periodoVigente(e, "diego");

  const buscado = nombre.replace("Club de ensayo ", "");

  await e.enPantalla(1, "diego", async (v) => {
    await v.abrirDelMenu("Catálogo de clubes");
    await v.buscar("Buscar club o institución", buscado);
    await v.filtrar("Período", `${e.ensayo.periodo} (vigente)`);
    await e.laApiResponde("GET", "/api/catalogo/clubes", () => v.filtrar("Cupos", "Con cupos libres"));
    await v.muestra("club con cupos", v.contenido.getByRole("heading", { name: nombre, exact: true }));
    await v.noMuestra("club lleno", v.contenido.getByText(nombreDelLleno));
  });

  const { datos } = await e.paso(2, "diego", "GET", "/api/catalogo/clubes", {
    consulta: { q: buscado, periodoId, conCupo: true },
  });
  e.igual("página y total", [datos.pagina, datos.totalElementos], [0, 1]);
  e.igual("club y cupos disponibles", datos.contenido?.map(({ id, cuposDisponibles }) => [id, cuposDisponibles]), [[club.id, 1]]);

  await e.enPantalla(3, "diego", async (v) => {
    await v.navegar(v.enlace(`Ver ficha de ${nombre}`));
    const cursos = v.pagina.getByRole("region", { name: "Cursos del club" });
    await v.muestra("curso", cursos.getByRole("heading", { name: curso.nombre, exact: true }));
    await v.muestra("horario del curso", cursos.getByRole("listitem").filter({ hasText: /^Lunes 08:00–09:00$/ }));
    for (const dato of [integrante.apellidos, integrante.nombres, integrante.codigo]) {
      await v.noMuestra(`dato de la integrante ${dato}`, v.pagina.getByText(dato));
    }
    await v.noMuestra("lista de integrantes", v.pagina.getByRole("table"));
  });
});

caso(
  "CU-029-EE-1-PP-1",
  async (e) => {
    await esperarCifrasVencidas(e);

    const cifras = await e.paso(1, "nadia", "GET", RUTA_DE_LAS_CIFRAS, {});
    e.contiene("cabecera Cache-Control", cifras.cabeceras["cache-control"], "max-age=300");
    e.igual("campos de la respuesta", Object.keys(cifras.datos).sort(), ["actualizadoEn", "periodoActivo", ...TOTALES_PUBLICOS].sort());
    e.igual("período activo", cifras.datos.periodoActivo, e.ensayo.periodo);
    e.igual("totales que no son números", TOTALES_PUBLICOS.filter((total) => typeof cifras.datos[total] !== "number"), []);

    await e.enPantalla(2, "nadia", async (v) => {
      await v.ir("/");
      const seccion = v.pagina.getByRole("region", { name: "Las cifras del proyecto hoy" });
      await seccion.scrollIntoViewIfNeeded();
      const total = (campo: (typeof TOTALES_PUBLICOS)[number]) => new Intl.NumberFormat("es-EC").format(cifras.datos[campo] ?? 0);
      const grupos = {
        Instituciones: `Instituciones ${total("instituciones")} adheridas al proyecto Con clubes en marcha ${total("institucionesConClubes")}`,
        Clubes: `Clubes ${total("clubes")} registrados Activos ${total("clubesActivos")} Docentes activos ${total("docentesActivos")}`,
        Sesiones: `Sesiones ${total("sesionesEjecutadas")} ejecutadas Horas de trabajo ${total("horasEjecutadas")} Estudiantes participantes ${total("estudiantesParticipantes")}`,
        Evidencias: `Evidencias ${total("evidenciasRegistradas")} registradas Proyectos de estudiantes ${total("proyectos")} Certificados emitidos ${total("certificadosEmitidos")}`,
      };
      for (const [grupo, texto] of Object.entries(grupos)) {
        await v.texto(`«${grupo}»`, seccion.getByRole("region", { name: grupo, exact: true }), texto);
      }
      const hora = horaDe(new Date(cifras.datos.actualizadoEn ?? "")).slice(0, 5);
      await v.texto("período y hora del cálculo", seccion.getByRole("status"), `Período académico ${e.ensayo.periodo}. Calculadas a las ${hora}.`);
    });
  },
  10,
);

caso(
  "CU-029-EE-1-PP-2",
  async (e) => {
    const sinCifras = "No pudimos leer las cifras en este momento. Vuelve a intentarlo en unos minutos.";
    const { datos: antes } = await e.consultar("marina", "GET", "/api/clubes", { consulta: { tamano: 1 } });
    e.alTerminar("Iniciar otra vez el backend", () => e.contenedores.restablecer());
    await e.contenedores.detener("backend");

    const revisar = async (v: Ventana, conCifras: boolean) => {
      const seccion = v.pagina.getByRole("region", { name: "Las cifras del proyecto hoy", exact: true });
      await v.muestra("sección de las cifras", seccion);
      await seccion.scrollIntoViewIfNeeded();
      const valores = await seccion.locator(".cifras").allInnerTexts();
      e.igual("cifras de la página", valores.length, TOTALES_PUBLICOS.length);
      e.igual("cifras que se muestran con «—»", valores.filter((valor) => valor.trim() === "—").length, conCifras ? 0 : TOTALES_PUBLICOS.length);
    };

    await e.enPantalla(1, "nadia", async (v) => {
      const respuesta = await v.pagina.goto(`${e.ensayo.portal}/`);
      e.igual("código de la página", respuesta?.status(), 200);
      await v.muestra("encabezado", v.contenido.getByRole("heading", { level: 1 }));
      await v.muestra("pie de la página", v.pagina.getByRole("contentinfo"));
      await v.aviso(sinCifras);
      await revisar(v, false);
    });

    await e.pasoManual(2, async () => {
      await e.contenedores.compose(["start", "backend"]);
      await e.contenedores.esperarApi();
    });

    await e.enPantalla(3, "nadia", async (v) => {
      await v.pagina.reload();
      await v.muestra("período y hora de las cifras", v.pagina.getByRole("status").filter({ hasText: `Período académico ${e.ensayo.periodo}.` }));
      await v.noMuestra("aviso de que no hay cifras", v.pagina.getByText(sinCifras));
      await revisar(v, true);
    });

    const { datos: despues } = await e.consultar("marina", "GET", "/api/clubes", { consulta: { tamano: 1 } });
    e.igual("clubes registrados", despues.totalElementos, antes.totalElementos);
  },
  6,
);
