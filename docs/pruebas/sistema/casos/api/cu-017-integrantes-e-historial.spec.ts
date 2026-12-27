import { hojasDelXlsx } from "../../apoyo/archivos.ts";
import { caso, type Caso } from "../../apoyo/caso.ts";
import { clubDePractica, estudianteDePractica, institucionDe, reunir } from "../../apoyo/datos.ts";

const CLUB_DE_ROBOTICA = "Club de robótica Práctica 01";
const CLUB_DE_PROGRAMACION = "Club de programación Práctica 01";
const VALERIA = { nombres: "Valeria Sofía", apellidos: "Quiñónez Vera" };
const ESTUDIANTES_DE_LA_CARGA = 20;
const CAMPOS_PERSONALES = /"(nombres|apellidos|estudianteNombres|estudianteApellidos|representante\w*)"\s*:/g;

function numeroDeValeria(e: Caso): Promise<number> {
  return estudianteDePractica(e, 1, VALERIA.nombres, VALERIA.apellidos);
}

caso("CU-017-EE-1-PP-1", async (e) => {
  const robotica = await clubDePractica(e, CLUB_DE_ROBOTICA);
  const programacion = await clubDePractica(e, CLUB_DE_PROGRAMACION);
  const comun = { estado: "ACTIVA", pagina: 0, tamano: 20 } as const;

  const { datos } = await e.paso(1, "lucia", "GET", "/api/inscripciones", { consulta: { ...comun, clubId: robotica } });
  const integrantes = datos.contenido ?? [];
  e.igual("integrantes", [datos.totalElementos, integrantes.length], [12, 12]);
  e.igual(
    "integrantes sin fecha de ingreso o sin sus cursos",
    integrantes.filter(({ fechaIngreso, cursos }) => fechaIngreso === undefined || cursos === undefined).length,
    0,
  );
  e.igual(
    "integrantes en Robótica con mBot",
    integrantes.filter(({ cursos }) => cursos?.some(({ cursoNombre, estado }) => cursoNombre === "Robótica con mBot" && estado === "ACTIVA")).length,
    8,
  );

  const ajenos = await e.paso(2, "lucia", "GET", "/api/inscripciones", { consulta: { ...comun, clubId: programacion } });
  e.igual("integrantes del club de Ismael", [ajenos.datos.totalElementos, ajenos.datos.contenido], [0, []]);
});

caso("CU-017-EE-1-PP-2", async (e) => {
  const comun = { estado: "ACTIVA", tamano: 100 } as const;
  const clubes = [
    { paso: 2, nombre: CLUB_DE_ROBOTICA, integrantes: 12 },
    { paso: 3, nombre: CLUB_DE_PROGRAMACION, integrantes: 6 },
  ];

  const { datos } = await e.paso(1, "elena", "GET", "/api/inscripciones", { consulta: comun });
  const integrantes = datos.contenido ?? [];
  e.igual(
    "instituciones de los integrantes",
    [...new Set(integrantes.map(({ institucionNombre }) => institucionNombre))],
    ["Unidad Educativa Fiscal de Práctica 01"],
  );
  e.comprobar("total de integrantes", (datos.totalElementos ?? 0) >= 18, "18 o más", datos.totalElementos);

  for (const { paso, nombre, integrantes: esperados } of clubes) {
    const clubId = await clubDePractica(e, nombre);
    const delClub = await e.paso(paso, "elena", "GET", "/api/inscripciones", { consulta: { ...comun, clubId } });
    e.igual(`integrantes del ${nombre}`, delClub.datos.totalElementos, esperados);
    e.igual("clubes de los integrantes", [...new Set(delClub.datos.contenido?.map((inscripcion) => inscripcion.clubId))], [clubId]);
  }
});

caso("CU-017-EE-3-PP-1", async (e) => {
  const id = await numeroDeValeria(e);
  const { codigoInterno } = await e.previo("marina", "GET", "/api/estudiantes/{id}", { ruta: { id } });
  const autorizaciones = await e.previo("elena", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", { ruta: { estudianteId: id } });
  const { nombres = "", apellidos = "" } = autorizaciones.find(({ tipo }) => tipo === "PARTICIPACION")?.representante ?? {};
  e.exigir(nombres !== "" && apellidos !== "", "Valeria tiene un representante registrado");

  const historial = await e.paso(1, "tomas", "GET", "/api/estudiantes/{id}/historial", { ruta: { id } });
  const { alcance, estudiante, clubes } = historial.datos;
  e.igual("alcance", alcance, "VISTA_MINIMA");
  e.igual("código interno", [estudiante?.id, estudiante?.codigoInterno], [id, codigoInterno]);
  e.igual("curso educativo", estudiante?.cursoEtiqueta, "6.º EGB");
  e.igual("clubes y estados", clubes?.map(({ clubNombre, estado }) => [clubNombre, estado]), [[CLUB_DE_ROBOTICA, "ACTIVA"]]);
  e.igual("fechas de ingreso vacías", clubes?.filter(({ fechaIngreso }) => fechaIngreso === undefined).length, 0);
  const texto = historial.bytes.toString("utf8");
  e.igual("nombres en la respuesta", ["Valeria", "Quiñónez", nombres, apellidos].filter((nombre) => texto.includes(nombre)), []);
  e.igual("campos personales en la respuesta", texto.match(CAMPOS_PERSONALES) ?? [], []);
});

caso("CU-017-EE-3-PP-2", async (e) => {
  const id = await numeroDeValeria(e);

  const deDiego = await e.paso(1, "diego", "GET", "/api/estudiantes/{id}/historial", { ruta: { id } });
  e.igual("alcance", deDiego.datos.alcance, "VISTA_MINIMA");
  const texto = deDiego.bytes.toString("utf8");
  e.igual("nombres en la respuesta", ["Valeria", "Quiñónez"].filter((nombre) => texto.includes(nombre)), []);
  e.igual("campos personales en la respuesta", texto.match(CAMPOS_PERSONALES) ?? [], []);

  const deTomas = await e.paso(2, "tomas", "GET", "/api/estudiantes/{id}/historial", { ruta: { id } });
  e.igual("respuesta de Tomás", deTomas.datos, deDiego.datos);
});

async function historialRechazado(e: Caso, quien: "oscar" | "lucia", id: number, nombres: string[]): Promise<void> {
  const historial = await e.paso(1, quien, "GET", "/api/estudiantes/{id}/historial", { ruta: { id } });
  e.mensaje(historial, "No tiene permisos sobre esta institución.");
  const { estudiante, clubes, resumen } = historial.datos;
  e.igual("datos del historial", [estudiante, clubes, resumen], [undefined, undefined, undefined]);
  const texto = historial.bytes.toString("utf8");
  e.igual("nombres en la respuesta", nombres.filter((nombre) => texto.includes(nombre)), []);
}

caso("CU-017-EE-4-PP-1", async (e) => {
  await historialRechazado(e, "oscar", await numeroDeValeria(e), ["Valeria", "Quiñónez"]);
});

caso("CU-017-EE-4-PP-2", async (e) => {
  await historialRechazado(e, "lucia", await estudianteDePractica(e, 2, "Mateo Andrés", "Villacrés Mora"), ["Mateo", "Villacrés"]);
});

async function nombresDeLaCarga(e: Caso, institucionId: number): Promise<string[]> {
  const estudiantes = (await reunir(e, "marina", "/api/estudiantes", { institucionId }))
    .toSorted((uno, otro) => (uno.id ?? 0) - (otro.id ?? 0))
    .slice(0, ESTUDIANTES_DE_LA_CARGA);
  const nombres = estudiantes.flatMap((estudiante) =>
    "apellidos" in estudiante && estudiante.nombres && estudiante.apellidos ? [estudiante.nombres, estudiante.apellidos] : [],
  );
  e.exigir(
    nombres.length === 2 * ESTUDIANTES_DE_LA_CARGA && nombres.includes(VALERIA.apellidos),
    "Marina tiene la lista de los 20 estudiantes de la Práctica 01",
  );
  return nombres;
}

caso("CU-017-EE-3-PP-3", async (e) => {
  const institucionId = await institucionDe(e);
  const nombres = await nombresDeLaCarga(e, institucionId);
  const palabras = [...new Set(nombres.flatMap((nombre) => nombre.split(" ")))];
  const clubId = await clubDePractica(e, CLUB_DE_ROBOTICA);
  const consulta = { institucionId, tamano: 100 };
  const nomina = { ruta: { clubId }, consulta: { formato: "XLSX" } } as const;

  const estudiantes = await e.paso(1, "tomas", "GET", "/api/estudiantes", { consulta });
  const inscripciones = await e.paso(2, "tomas", "GET", "/api/inscripciones", { consulta });
  const asistencias = await e.paso(3, "tomas", "GET", "/api/asistencias", { consulta });
  const reporte = await e.paso(4, "tomas", "GET", "/api/reportes/matricula/clubes/{clubId}", nomina);

  const deDiego = await e.paso(5, "diego", "GET", "/api/estudiantes", { consulta });
  const inscripcionesDeDiego = await e.consultar("diego", "GET", "/api/inscripciones", { consulta });
  const asistenciasDeDiego = await e.consultar("diego", "GET", "/api/asistencias", { consulta });
  const reporteDeDiego = await e.consultar("diego", "GET", "/api/reportes/matricula/clubes/{clubId}", nomina);
  e.igual("códigos de las demás consultas de Diego", [inscripcionesDeDiego, asistenciasDeDiego, reporteDeDiego].map(({ codigo }) => codigo), [200, 200, 200]);

  await e.pasoManual(6, async () => {
    const consultas = [
      { valor: "Tomás, estudiantes", respuesta: estudiantes },
      { valor: "Tomás, inscripciones", respuesta: inscripciones },
      { valor: "Tomás, asistencias", respuesta: asistencias },
      { valor: "Diego, estudiantes", respuesta: deDiego },
      { valor: "Diego, inscripciones", respuesta: inscripcionesDeDiego },
      { valor: "Diego, asistencias", respuesta: asistenciasDeDiego },
    ];
    for (const { valor, respuesta } of consultas) {
      await e.variante(valor, async () => {
        const texto = respuesta.bytes.toString("utf8");
        e.comprobar("registros en la respuesta", (respuesta.datos.contenido?.length ?? 0) > 0, "1 o más", respuesta.datos.contenido?.length);
        e.igual("campos con nombres de estudiantes", texto.match(CAMPOS_PERSONALES) ?? [], []);
        e.igual("nombres de estudiantes", nombres.filter((nombre) => texto.includes(nombre)), []);
        e.igual("código interno en su lugar", /"(codigoInterno|estudianteCodigo)":"[^"]+"/.test(texto), true);
      });
    }
    for (const { valor, contenido } of [
      { valor: "Tomás, reporte", contenido: reporte.bytes },
      { valor: "Diego, reporte", contenido: reporteDeDiego.bytes },
    ]) {
      await e.variante(valor, async () => {
        const inscritos = hojasDelXlsx(contenido).find(({ nombre }) => nombre === "Inscritos")?.filas ?? [];
        const inicio = inscritos.findIndex((fila) => fila[0] === "Código");
        const celdas = inscritos.slice(inicio).flat().flatMap((celda) => celda.split(/\s+/));
        e.comprobar("código interno en su lugar", inicio >= 0, "columna Código", inscritos[0]);
        e.igual("nombres de estudiantes", palabras.filter((palabra) => celdas.includes(palabra)), []);
      });
    }
  });
});
