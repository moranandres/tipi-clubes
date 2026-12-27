import { hojasDelXlsx, textoDelPdf } from "../../apoyo/archivos.ts";
import { caso } from "../../apoyo/caso.ts";
import { clubDePractica, crearClub, crearIntegrante, periodoVigente } from "../../apoyo/datos.ts";
import { enTexto, hoy } from "../../apoyo/fechas.ts";
import { unaLinea } from "../../apoyo/portal/ventana.ts";

const MATRICULA = "Matrícula y cupos";
const DESCARGAR_MATRICULA = "Descargar el reporte de matrícula y cupos";
const CLUB_DE_ROBOTICA = "Club de robótica Práctica 01";
const CLUBES_EN_LA_LISTA = 50;

caso("CU-027-EE-1-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 027-1-1"), { cupoMaximo: 3 });
  const integrantes = [
    await crearIntegrante(e, club, "Violeta", "Wong Merchán"),
    await crearIntegrante(e, club, "Wilmer", "Carpio Pazmiño"),
  ];
  const { id: periodoId } = await periodoVigente(e, "tomas");
  const desde = new Date();

  await e.enPantalla(1, "tomas", async (v) => {
    await v.abrirDelMenu("Reportes");
    await v.filtrar("Período", e.ensayo.periodo);
  });

  let archivo = "";
  await e.enPantalla(2, "tomas", async (v) => {
    const formulario = v.contenido.getByRole("form", { name: MATRICULA });
    await v.mano.marcar(v.opcion("PDF", formulario));
    await e.laApiResponde("GET", "/api/reportes/matricula", async () => {
      const { nombre, contenido } = await v.descargar(() => v.pulsar(v.boton(DESCARGAR_MATRICULA, formulario)));
      archivo = nombre;
      e.empieza("nombre del archivo", nombre, "matricula_");
      e.igual("extensión del archivo", nombre.slice(-4), ".pdf");
      const texto = unaLinea(await textoDelPdf(contenido));
      const inicio = texto.indexOf(club.nombre);
      e.comprobar("fila del club", inicio >= 0, club.nombre, inicio >= 0 ? club.nombre : "no aparece");
      const fila = texto.slice(inicio + club.nombre.length, inicio + club.nombre.length + 80);
      e.contiene("cupos, integrantes, disponibles y ocupación", fila, "3 2 1 66,7 %");
      e.contiene("fecha y usuario que lo generó", texto, enTexto(hoy()), e.usuarioDe("tomas"));
      const personales = integrantes.flatMap(({ nombres, apellidos, codigo }) => [nombres, apellidos, codigo]);
      e.igual("datos de estudiantes en el PDF", personales.filter((dato) => texto.includes(dato)), []);
    });
  });

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "REPORTE_EXPORTADO", usuario: e.usuarioDe("tomas"), desde: hoy(), hasta: hoy(), tamano: 100 },
  });
  e.auditoriaDelPortal(
    e.deEsteCaso(auditoria, desde),
    "REPORTE_EXPORTADO",
    "tomas",
    "reporte=MATRICULA_RESUMEN",
    "formato=PDF",
    `periodoId=${periodoId}`,
    `archivo=${archivo}`,
  );
});

caso("CU-027-EE-2-PP-1", async (e) => {
  const clubId = await clubDePractica(e, CLUB_DE_ROBOTICA);
  const { opciones = [] } = await e.previo("lucia", "GET", "/api/opciones/clubes", { consulta: { limite: CLUBES_EN_LA_LISTA } });
  e.exigir(
    opciones.some(({ id }) => id === clubId),
    `el ${CLUB_DE_ROBOTICA} está entre los primeros ${CLUBES_EN_LA_LISTA} clubes de Lucía, que son los que ofrece «Reportes». Monte otra vez el ensayo antes de este caso`,
  );

  let contenido: Buffer = Buffer.alloc(0);
  await e.enPantalla(1, "lucia", async (v) => {
    await v.abrirDelMenu("Reportes");
    const formulario = v.contenido.getByRole("form", { name: MATRICULA });
    await v.elegir(v.campo("Club", formulario), CLUB_DE_ROBOTICA);
    await v.elegir(v.campo("Estado de la inscripción", formulario), "Activas");
    await v.mano.marcar(v.opcion("Hoja de cálculo (.xlsx)", formulario));
    await e.laApiResponde("GET", `/api/reportes/matricula/clubes/${clubId}`, async () => {
      const descarga = await v.descargar(() => v.pulsar(v.boton(DESCARGAR_MATRICULA, formulario)));
      contenido = descarga.contenido;
      e.empieza("nombre del archivo", descarga.nombre, "nomina-club_");
      e.igual("extensión del archivo", descarga.nombre.slice(-5), ".xlsx");
    });
  });

  await e.enPantalla(2, "lucia", async (v) => {
    const hojas = hojasDelXlsx(contenido);
    const inscritos = hojas.find(({ nombre }) => nombre === "Inscritos")?.filas ?? [];
    const inicio = inscritos.findIndex((fila) => fila[0] === "Código");
    const titulos = inscritos[inicio] ?? [];
    const filas = inscritos.slice(inicio + 1);
    e.igual("estudiantes de la hoja", filas.length, 12);
    for (const columna of ["Apellidos", "Nombres"]) {
      const posicion = titulos.indexOf(columna);
      e.igual(`filas con la columna ${columna}`, filas.filter((fila) => posicion >= 0 && Boolean(fila[posicion])).length, 12);
    }
    const cupos = new Map((hojas.find(({ nombre }) => nombre === "Cupos del club")?.filas ?? []).map(([indicador = "", valor = ""]) => [indicador, valor]));
    e.igual("cupos y disponibles de la hoja", [Number(cupos.get("Cupo máximo")), Number(cupos.get("Cupos disponibles"))], [25, 13]);

    await v.abrirDelMenu("Mis clubes");
    await v.buscar("Buscar por nombre", CLUB_DE_ROBOTICA);
    const fila = v.fila(CLUB_DE_ROBOTICA);
    await v.muestra("fila del club", fila);
    const [, integrantes = "", cupoMaximo = ""] = /(\d+) de (\d+)/.exec(unaLinea(await fila.innerText())) ?? [];
    e.igual("integrantes, cupos y disponibles de la página", [Number(integrantes), Number(cupoMaximo), Number(cupoMaximo) - Number(integrantes)], [12, 25, 13]);
  });
});
