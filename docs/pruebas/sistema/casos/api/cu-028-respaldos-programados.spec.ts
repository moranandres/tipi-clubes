import { basename } from "node:path";
import { Buzon } from "../../apoyo/buzon.ts";
import { caso } from "../../apoyo/caso.ts";
import { Contenedores, esperarHasta } from "../../apoyo/contenedores.ts";
import { carpetaDeEvidencias } from "../../apoyo/corrida.ts";
import { correosDeAdministradores, solo } from "../../apoyo/datos.ts";
import { montarEnsayoVacio } from "../../apoyo/ensayo-vacio.ts";
import { fechaDe, horaDe, hoy } from "../../apoyo/fechas.ts";
import { asuntoDeFallo, ERROR_DE_PG_DUMP, PG_DUMP_QUE_NO_EXISTE, sinTrabajoEnCurso, ultimoRespaldo } from "../../apoyo/respaldos.ts";
import { estuvoSuspendido } from "../../apoyo/suspension.ts";

const MINUTO = 60_000;
const HORA_PROGRAMADA = "02:30";
const MARGEN_DEL_RESPALDO = 15 * MINUTO;
const CARPETA_DE_PRUEBA = "prueba-del-guion";
const SIN_COPIA_RECIENTE = "TIPI 3.0: no hay un respaldo completado en las últimas 26 horas";
const COPIA_DE_HACE_26_HORAS =
  "INSERT INTO respaldos (nombre_archivo, origen, estado, inicio, fin, tamano_bytes, sha256, version_esquema, cantidad_archivos, huella_clave) VALUES ('tipi-respaldo-20260101-000000.tipibak', 'PROGRAMADO', 'COMPLETADO', now() - interval '25 hours 57 minutes', now() - interval '25 hours 56 minutes', 1, repeat('0', 64), '28', 0, repeat('0', 16)) RETURNING (extract(epoch FROM inicio) * 1000)::bigint";
const FORMATO_DE_LA_COPIA = new Intl.DateTimeFormat("es-EC", {
  day: "numeric",
  month: "long",
  year: "numeric",
  timeZone: "America/Guayaquil",
});

function horaDelRespaldo(): string {
  const adelantada = process.env["TIPI_HORA_DEL_RESPALDO"];
  if (adelantada === undefined) {
    return HORA_PROGRAMADA;
  }
  if (!/^([01]\d|2[0-3]):[0-5]\d$/.test(adelantada) || !basename(carpetaDeEvidencias()).startsWith(CARPETA_DE_PRUEBA)) {
    throw new Error(`TIPI_HORA_DEL_RESPALDO solo sirve para probar el guion, con la hora HH:MM y una carpeta de evidencias que empiece con ${CARPETA_DE_PRUEBA}.`);
  }
  return adelantada;
}

caso("CU-028-EE-3-PP-1", async (e) => {
  const hora = horaDelRespaldo();
  const programada = new Date(`${hoy()}T${hora}:00-05:00`);
  const limite = new Date(programada.getTime() + MARGEN_DEL_RESPALDO);
  if (hora !== HORA_PROGRAMADA) {
    e.anotarHecho(`Prueba del guion con el respaldo programado a las ${hora}. No es la ejecución del caso.`);
  }

  const { contenido = [] } = await e.previo("marina", "GET", "/api/respaldos", { consulta: { pagina: 0, tamano: 100 } });
  const aLaHora = contenido.find(({ origen, inicio }) => {
    const instante = Date.parse(inicio ?? "");
    return origen === "PROGRAMADO" && instante >= programada.getTime() && instante < limite.getTime();
  });
  if (!aLaHora) {
    const encendido = await e.contenedores.encendidoDesde("backend", "db");
    const motivo =
      Date.now() < limite.getTime()
        ? `todavía no son las ${horaDe(limite).slice(0, 5)}`
        : encendido > programada
          ? `el ensayo se inició el ${fechaDe(encendido)} a las ${horaDe(encendido).slice(0, 5)}`
          : (await estuvoSuspendido(programada, limite))
            ? "el PC se suspendió o se apagó a esa hora"
            : null;
    if (motivo !== null) {
      e.dejarPendiente(
        `No hay un respaldo de hoy a las ${hora} porque ${motivo}. Falta dejar el PC encendido y sin suspenderse, con el ensayo montado desde antes de las ${hora} hasta las ${horaDe(limite).slice(0, 5)}.`,
      );
      return;
    }
  }

  await e.pasoManual(1, async () => {
    e.anotarHecho(`El ensayo está encendido desde las ${horaDe(await e.contenedores.encendidoDesde("backend", "db"))}.`);
  });

  const { datos } = await e.paso(2, "marina", "GET", "/api/respaldos", { consulta: { pagina: 0, tamano: 100 } });
  const respaldo = datos.contenido?.find(({ id }) => id === aLaHora?.id);
  e.comprobar(`respaldo de hoy a las ${hora}`, respaldo !== undefined, "presente", respaldo?.inicio ?? "no hay ninguno");
  e.igual("origen y solicitante", [respaldo?.origen, respaldo?.solicitadoPor ?? null], ["PROGRAMADO", null]);
  e.igual("estado y verificación", [respaldo?.estado, respaldo?.verificacion], ["COMPLETADO", "CORRECTA"]);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "RESPALDO_COMPLETADO", entidadId: respaldo?.id ?? 0 },
  });
  e.igual("registros RESPALDO_COMPLETADO", auditoria.datos.totalElementos, 1);
  e.igual("persona del registro", auditoria.datos.contenido?.map(({ identificador, usuarioId }) => [identificador, usuarioId ?? null]), [["sistema", null]]);
});

caso(
  "CU-028-EE-3-PP-2",
  async (e) => {
    await sinTrabajoEnCurso(e);
    const anterior = (await ultimoRespaldo(e))?.id;
    const administradores = await correosDeAdministradores(e);
    const programada = new Date(Math.ceil((Date.now() + 5 * MINUTO) / MINUTO) * MINUTO);
    const [hora, minuto] = horaDe(programada).split(":").map(Number);
    const desde = new Date();
    e.alTerminar("Reiniciar el backend sin el archivo adicional", () => e.contenedores.restablecer());
    await e.contenedores.arrancarCon({ RESPALDO_PG_DUMP: PG_DUMP_QUE_NO_EXISTE, RESPALDO_CRON: `0 ${minuto} ${hora} * * *` });
    e.exigir(new Date() < programada, "el backend se inició antes de la hora programada");

    await e.pasoManual(1, async () => {
      await esperarHasta(programada.getTime() + 5_000);
      await sinTrabajoEnCurso(e);
    });

    const { datos } = await e.paso(2, "marina", "GET", "/api/respaldos", {});
    const fallido = datos.contenido?.[0];
    e.comprobar("respaldo nuevo", fallido?.id !== undefined && fallido.id !== anterior, "distinto del anterior", fallido?.id);
    e.igual("origen y estado", [fallido?.origen, fallido?.estado], ["PROGRAMADO", "FALLIDO"]);
    e.igual("error", fallido?.mensajeError, ERROR_DE_PG_DUMP);

    await e.pasoManual(3, async () => {
      for (const direccion of administradores) {
        await e.variante(direccion, async () => {
          const correos = await e.buzon.esperar(direccion, asuntoDeFallo(fallido ?? {}), desde);
          e.igual("correos", correos.length, 1);
          e.contiene("texto del correo", correos[0]?.texto, "Programado", ERROR_DE_PG_DUMP);
        });
      }
    });
  },
  12,
);

caso(
  "CU-028-EE-3-PP-3",
  async (e) => {
    const { ensayo, carpeta } = await montarEnsayoVacio(e);
    const contenedores = new Contenedores(ensayo, carpeta);
    const buzon = new Buzon(ensayo);
    e.exigir((await contenedores.sql("SELECT count(*) FROM respaldos"))[0] === "0", "el ensayo vacío no tiene respaldos");
    e.exigir((await buzon.total()) <= 1, "el buzón del ensayo vacío no tiene otros correos");
    const anteriores = await buzon.total();
    let registrada = 0;
    let ultimaCopia = new Date(0);

    await e.pasoManual(1, async () => {
      e.anotarHecho(COPIA_DE_HACE_26_HORAS);
      ultimaCopia = new Date(Number(solo(await contenedores.sql(COPIA_DE_HACE_26_HORAS), "una copia")));
      registrada = Date.now();
    });

    await e.pasoManual(2, async () => {
      await esperarHasta(registrada + 2 * MINUTO);
      e.igual("correos del buzón", (await buzon.total()) - anteriores, 0);
    });

    await e.pasoManual(3, async () => {
      await esperarHasta(registrada + 4 * MINUTO + 5_000);
      e.igual("correos del buzón", (await buzon.total()) - anteriores, 1);
      const correos = await buzon.correos("admin@tipi.local", SIN_COPIA_RECIENTE, new Date(registrada));
      e.igual("asunto del correo", correos.map(({ asunto }) => asunto), [SIN_COPIA_RECIENTE]);
      e.contiene("fecha de la última copia", correos[0]?.texto, `${FORMATO_DE_LA_COPIA.format(ultimaCopia)}, ${horaDe(ultimaCopia).slice(0, 5)}`);
    });

    await e.pasoManual(4, async () => {
      await esperarHasta(registrada + 6 * MINUTO + 5_000);
      e.igual("correos del buzón", (await buzon.total()) - anteriores, 1);
    });
  },
  15,
);
