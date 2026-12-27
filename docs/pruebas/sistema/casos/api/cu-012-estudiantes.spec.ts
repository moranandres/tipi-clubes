import type { Esquemas } from "../../apoyo/api.ts";
import { caso, type Caso } from "../../apoyo/caso.ts";
import { crearClub, crearEstudiante, crearIntegrante, institucionDe, institucionDePractica } from "../../apoyo/datos.ts";

const PETICIONES_CON_NOMBRES_VACIOS = 10;

caso("CU-012-EE-1-PP-1", async (e) => {
  const apellidos = e.apellidos("Zurita Arteaga");
  const previos = await e.previo("lucia", "GET", "/api/estudiantes", { consulta: { q: apellidos } });
  e.exigir(previos.totalElementos === 0, `no existe ningún estudiante llamado Zoe ${apellidos}`);

  const registro = await e.paso(1, "lucia", "POST", "/api/estudiantes", {
    cuerpo: { institucionId: await institucionDe(e), nombres: "Zoe", apellidos, curso: "EGB_8" },
  });
  const id = e.creado(registro, "/api/estudiantes");
  const codigo = registro.datos.codigoInterno ?? "";
  e.comprobar("código interno", codigo !== "", "con un valor", codigo);

  const { datos } = await e.paso(2, "lucia", "GET", "/api/estudiantes", { consulta: { q: apellidos } });
  e.igual("estudiantes encontrados", datos.totalElementos, 1);
  const estudiante = datos.contenido?.[0];
  e.igual("número y código", [estudiante?.id, estudiante?.codigoInterno], [id, codigo]);
  e.igual("curso", [estudiante?.curso, estudiante?.cursoEtiqueta], ["EGB_8", "8.º EGB"]);
  e.igual("estado", estudiante?.estado, "ACTIVO");

  const autorizaciones = await e.paso(3, "lucia", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", {
    ruta: { estudianteId: id },
  });
  e.igual("autorizaciones", autorizaciones.datos.map(({ tipo, estado }) => `${tipo} ${estado}`).sort(), [
    "PARTICIPACION PENDIENTE",
    "USO_IMAGEN PENDIENTE",
  ]);

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "ESTUDIANTE_CREADO", entidadId: id },
  });
  const asiento = e.auditoria(auditoria, "ESTUDIANTE_CREADO", "lucia", codigo);
  e.igual("nombres o apellidos en el registro", /Zoe|Zurita|Arteaga/i.test(asiento?.detalle ?? ""), false);

  const inscripciones = await e.consultar("lucia", "GET", "/api/inscripciones", { consulta: { estudianteId: id } });
  e.igual("inscripciones", inscripciones.datos.totalElementos, 0);
});

caso("CU-012-EE-1-PP-2", async (e) => {
  const apellidos = e.apellidos("Erazo Jácome");
  const previos = await e.previo("lucia", "GET", "/api/estudiantes", { consulta: { q: apellidos } });
  e.exigir(previos.totalElementos === 0, `no existe ningún estudiante de apellidos ${apellidos}`);
  const institucionId = await institucionDe(e);
  const deCienCaracteres = `A${"b".repeat(99)}`;
  const soloLetras = "Solo se admiten letras, tildes, espacios, apóstrofo, punto y guion";
  const obligatorios = "Los nombres son obligatorios";

  await e.variante("Vacíos", async () => {
    const otros: string[] = [];
    for (let numero = 1; numero <= PETICIONES_CON_NOMBRES_VACIOS; numero += 1) {
      const registro = await e.paso(1, "lucia", "POST", "/api/estudiantes", {
        cuerpo: { institucionId, nombres: "", apellidos, curso: "EGB_8" },
      });
      e.igual("detalle", registro.problema.detail, "Datos inválidos.");
      const mensaje = registro.problema.errores?.["nombres"] ?? "ninguno";
      if (mensaje !== obligatorios) {
        otros.push(mensaje);
      }
    }
    const correctos = PETICIONES_CON_NOMBRES_VACIOS - otros.length;
    e.comprobar(
      "mensaje del campo nombres",
      otros.length === 0,
      `${PETICIONES_CON_NOMBRES_VACIOS} de ${PETICIONES_CON_NOMBRES_VACIOS} peticiones con: ${obligatorios}`,
      otros.length === 0
        ? `${correctos} de ${PETICIONES_CON_NOMBRES_VACIOS} peticiones con: ${obligatorios}`
        : `${correctos} de ${PETICIONES_CON_NOMBRES_VACIOS}; otro mensaje en ${otros.length}: ${[...new Set(otros)].join(" / ")}`,
    );
  });

  const intentos = [
    { paso: 2, valor: "Con números", nombres: "Ana 2", mensaje: soloLetras },
    { paso: 3, valor: "Con etiquetas HTML", nombres: "<b>Ana</b>", mensaje: soloLetras },
    { paso: 4, valor: "De 100 caracteres", nombres: deCienCaracteres, mensaje: null },
    { paso: 5, valor: "De 101 caracteres", nombres: `A${"b".repeat(100)}`, mensaje: "Máximo 100 caracteres" },
  ];
  for (const { paso, valor, nombres, mensaje } of intentos) {
    await e.variante(valor, async () => {
      const registro = await e.paso(paso, "lucia", "POST", "/api/estudiantes", {
        cuerpo: { institucionId, nombres, apellidos, curso: "EGB_8" },
      });
      if (mensaje) {
        e.campoInvalido(registro, "nombres", mensaje);
      } else {
        e.creado(registro, "/api/estudiantes");
      }
    });
  }

  const { datos } = await e.paso(6, "lucia", "GET", "/api/estudiantes", { consulta: { q: apellidos } });
  e.igual("estudiantes guardados", datos.totalElementos, 1);
  e.igual("nombres del estudiante", datos.contenido?.[0]?.nombres, deCienCaracteres);
});

caso("CU-012-EE-3-PP-1", async (e) => {
  const existente = await crearEstudiante(e, "Yadira", "Freire Ordóñez", "EGB_9");

  const repeticion = await e.paso(1, "lucia", "POST", "/api/estudiantes", {
    cuerpo: {
      institucionId: await institucionDe(e),
      nombres: existente.nombres.toLocaleUpperCase("es"),
      apellidos: existente.apellidos.toLocaleUpperCase("es"),
      curso: "EGB_9",
    },
  });
  e.mensaje(
    repeticion,
    "Ya existe un estudiante con los mismos nombres y apellidos en esta institución. Verifique que no sea la misma persona; si se trata de otro estudiante, confirme el registro.",
  );

  const { datos } = await e.paso(2, "lucia", "GET", "/api/estudiantes", { consulta: { q: existente.apellidos } });
  e.igual("estudiantes con esos apellidos", datos.contenido?.map(({ id }) => id), [existente.id]);
});

caso("CU-012-EE-3-PP-2", async (e) => {
  const existente = await crearEstudiante(e, "Quetzal", "Loor Bermeo", "EGB_9");

  const registro = await e.paso(1, "lucia", "POST", "/api/estudiantes", {
    cuerpo: {
      institucionId: await institucionDe(e),
      nombres: existente.nombres,
      apellidos: existente.apellidos,
      curso: "EGB_10",
      confirmarHomonimo: true,
    },
  });
  const id = e.creado(registro, "/api/estudiantes");
  const codigo = registro.datos.codigoInterno;
  e.comprobar("código interno", codigo !== undefined && codigo !== existente.codigo, `distinto de ${existente.codigo}`, codigo);

  const { datos } = await e.paso(2, "lucia", "GET", "/api/estudiantes", { consulta: { q: existente.apellidos } });
  e.igual("total de estudiantes", datos.totalElementos, 2);
  e.igual("números de los estudiantes", new Set(datos.contenido?.map((estudiante) => estudiante.id)), new Set([existente.id, id]));
});

caso("CU-012-EE-4-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 012-4-1"));
  const integrante = await crearIntegrante(e, club, "Itzel", "Quimí Herdoíza");

  const eliminacion = await e.paso(1, "elena", "DELETE", "/api/estudiantes/{id}", { ruta: { id: integrante.id } });
  e.mensaje(
    eliminacion,
    "El estudiante tiene registros vinculados (inscripciones, solicitudes, participaciones o certificados). No se puede eliminar; cambie su estado a Retirado o Egresado, o anonimice sus datos personales.",
  );

  const { datos } = await e.paso(2, "elena", "GET", "/api/inscripciones", { consulta: { estudianteId: integrante.id } });
  e.igual("inscripciones", datos.contenido?.map(({ id, estado }) => [id, estado]), [[integrante.inscripcionId, "ACTIVA"]]);
  const ficha = await e.consultar("elena", "GET", "/api/estudiantes/{id}", { ruta: { id: integrante.id } });
  e.igual("código al abrir el registro", ficha.codigo, 200);
});

async function rechazarEnOtraInstitucion(
  e: Caso,
  quien: "lucia" | "elena",
  datosDelEstudiante: Pick<Esquemas["EstudianteCrearRequest"], "nombres" | "apellidos" | "curso">,
): Promise<void> {
  const { id: institucionId } = await institucionDePractica(e, 2);
  const apellidos = e.apellidos(datosDelEstudiante.apellidos);

  const registro = await e.paso(1, quien, "POST", "/api/estudiantes", { cuerpo: { ...datosDelEstudiante, apellidos, institucionId } });
  e.mensaje(registro, "No tiene permisos sobre esta institución.");

  const { datos } = await e.paso(2, "marina", "GET", "/api/estudiantes", { consulta: { q: apellidos } });
  e.igual("estudiantes guardados", datos.totalElementos, 0);
}

caso("CU-012-EE-2-PP-1", (e) => rechazarEnOtraInstitucion(e, "lucia", { nombres: "Jeremías", apellidos: "Jurado Santana", curso: "EGB_8" }));

caso("CU-012-EE-2-PP-2", (e) => rechazarEnOtraInstitucion(e, "elena", { nombres: "Bastián", apellidos: "Barzola Estrella", curso: "BGU_1" }));
