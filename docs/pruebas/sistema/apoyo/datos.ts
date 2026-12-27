import { randomBytes } from "node:crypto";
import type { DatosDe, Esquemas, Leido, Operacion, RutaDe } from "./api.ts";
import { pdf, type ArchivoDePrueba } from "./archivos.ts";
import type { Caso, CuentaPropia } from "./caso.ts";
import type { Persona } from "./ensayo.ts";
import { anioDeHoy, dentroDe, hoy } from "./fechas.ts";
import { reservar } from "./reserva.ts";

export type Institucion = Leido<Esquemas["InstitucionResponse"]>;
export type Club = Leido<Esquemas["ClubResponse"]> & { id: number; nombre: string };
export type Curso = Leido<Esquemas["CursoResponse"]> & { id: number; nombre: string };
export type Actividad = Leido<Esquemas["ActividadResponse"]> & { id: number; tema: string };
export type Horario = Esquemas["HorarioRequest"];

export interface Estudiante {
  id: number;
  nombres: string;
  apellidos: string;
  codigo: string;
}

export interface Integrante extends Estudiante {
  inscripcionId: number;
  inscripcionCursoId: number | undefined;
}

export const REPRESENTANTE: Esquemas["RepresentanteRequest"] = {
  nombres: "Rosa",
  apellidos: "Vera Mora",
  parentesco: "MADRE",
  cedula: "3059999999",
  telefono: "0990000000",
};

export const LUNES_A_LAS_OCHO: Horario = { diaSemana: 1, horaInicio: "08:00", horaFin: "09:00", tipoSesion: "PRESENCIAL" };

const RUTA_DE_CLUBES = "/api/clubes";
const TAMANO_MAXIMO = 100;
const PRIMER_AMIE_DE_REPUESTO = 99_899;
const ULTIMO_AMIE_DE_REPUESTO = 90_000;

function conId<T extends { id?: number }>(registro: T | undefined, descripcion: string): T & { id: number } {
  if (registro?.id === undefined) {
    throw new Error(`No se encontró ${descripcion}.`);
  }
  return registro as T & { id: number };
}

export function claveAlAzar(): string {
  const clave = `Aa1${randomBytes(12).toString("hex")}`;
  reservar(clave);
  return clave;
}

export function solo<T>(lista: T[] | undefined, descripcion: string): T {
  if (lista?.length !== 1) {
    throw new Error(`Se esperaba ${descripcion} y hay ${lista?.length ?? 0}.`);
  }
  return lista[0] as T;
}

export async function reunir<R extends RutaDe<"GET">>(
  e: Caso,
  quien: Persona,
  ruta: R,
  consulta: Record<string, string | number | boolean>,
): Promise<NonNullable<DatosDe<Operacion<"GET", R>> extends { contenido?: infer C } ? C : never>> {
  const reunidos: unknown[] = [];
  for (let pagina = 0; ; pagina += 1) {
    const respuesta = (await e.previo(quien, "GET", ruta, {
      consulta: { ...consulta, pagina, tamano: TAMANO_MAXIMO },
    } as never)) as { contenido?: unknown[]; totalPaginas?: number };
    reunidos.push(...(respuesta.contenido ?? []));
    if (pagina + 1 >= (respuesta.totalPaginas ?? 0)) {
      return reunidos as never;
    }
  }
}

export async function institucionDe(e: Caso, persona: "elena" | "oscar" = "elena"): Promise<number> {
  const { institucionId } = await e.previo(persona, "GET", "/api/auth/me", {});
  if (institucionId === undefined) {
    throw new Error("La cuenta no tiene una institución.");
  }
  return institucionId;
}

export async function periodoVigente(e: Caso, quien: Persona = "elena") {
  const periodos = await e.previo(quien, "GET", "/api/periodos", {});
  const vigente = conId(
    periodos.find(({ nombre }) => nombre === e.ensayo.periodo),
    e.ensayo.periodo,
  );
  e.exigir(vigente.activo === true, `el ${e.ensayo.periodo} está activo`);
  return vigente;
}

export async function parametrosVigentes(e: Caso): Promise<Esquemas["ParametrosSeguimientoRequest"]> {
  const { diasGraciaRegistro = 0, umbralAdecuado = 0, umbralMinimo = 0 } = await e.previo("marina", "GET", "/api/seguimiento/parametros", {});
  return { diasGraciaRegistro, umbralAdecuado, umbralMinimo };
}

export async function anotarParametros(e: Caso): Promise<Esquemas["ParametrosSeguimientoRequest"]> {
  const vigentes = await parametrosVigentes(e);
  e.alTerminar("Restaurar los parámetros del seguimiento", async () => {
    await e.previo("marina", "PUT", "/api/seguimiento/parametros", { cuerpo: vigentes });
    e.igual("parámetros del seguimiento", await parametrosVigentes(e), vigentes);
  });
  return vigentes;
}

export async function docenteDe(e: Caso, persona: "lucia" | "ismael" | "ivan"): Promise<number> {
  const { id: usuarioId, apellidos } = await e.previo(persona, "GET", "/api/auth/me", {});
  const docentes = await e.previo("elena", "GET", "/api/docentes", {
    consulta: { q: apellidos, tamano: TAMANO_MAXIMO },
  });
  return conId(
    docentes.contenido?.find((docente) => docente.usuarioId === usuarioId && docente.activo),
    `el registro de docente de ${persona}`,
  ).id;
}

export async function crearDocente(e: Caso, apellidos: string, correo?: string): Promise<number> {
  const docente = await e.previo("elena", "POST", "/api/docentes", {
    cuerpo: { institucionId: await institucionDe(e), nombres: "Docente", apellidos, ...(correo === undefined ? {} : { correo }) },
  });
  return conId(docente, "el docente creado").id;
}

export interface CuentaCreada extends CuentaPropia {
  email: string;
  nombres: string;
  apellidos: string;
}

export async function abrirSesion(e: Caso, cuenta: Persona | CuentaPropia): Promise<string> {
  const { accessToken } = await e.previo(null, "POST", "/api/auth/login", {
    cuerpo: { identificador: e.usuarioDe(cuenta), password: e.claveDe(cuenta) },
  });
  return e.recordarSesion(e.usuarioDe(cuenta), accessToken);
}

const ROLES_SIN_INSTITUCION = new Set(["CONSULTA", "ADMIN"]);

export async function crearCuenta(
  e: Caso,
  persona: "lucia" | "ivan" | "diego" | "elena" | "oscar" | "marina",
  usuario: string,
  ajustes: { institucionId?: number; temporal?: string } = {},
): Promise<CuentaCreada> {
  const datos = {
    lucia: { nombres: "Lucía", apellidos: "Cordero", rolCodigo: "DOCENTE" },
    ivan: { nombres: "Iván", apellidos: "Arboleda", rolCodigo: "DOCENTE" },
    diego: { nombres: "Diego", apellidos: "Salvatierra", rolCodigo: "CONSULTA" },
    elena: { nombres: "Elena", apellidos: "Cárdenas", rolCodigo: "RESP_INSTITUCIONAL" },
    oscar: { nombres: "Óscar", apellidos: "Medina", rolCodigo: "RESP_INSTITUCIONAL" },
    marina: { nombres: "Marina", apellidos: "Ferrer", rolCodigo: "ADMIN" },
  }[persona];
  const temporal = ajustes.temporal ?? claveAlAzar();
  reservar(temporal);
  const definitiva = claveAlAzar();
  const email = `${usuario}@practica.tipi.test`;
  const creada = conId(
    await e.previo("marina", "POST", "/api/usuarios", {
      cuerpo: {
        username: usuario,
        email,
        ...datos,
        ...(ROLES_SIN_INSTITUCION.has(datos.rolCodigo) ? {} : { institucionId: ajustes.institucionId ?? (await institucionDe(e)) }),
        passwordTemporal: temporal,
      },
    }),
    `la cuenta ${usuario}`,
  );
  const cuenta = { id: creada.id, usuario, clave: temporal, rol: datos.rolCodigo };
  if (ajustes.temporal !== undefined) {
    return { ...cuenta, email, nombres: datos.nombres, apellidos: datos.apellidos };
  }
  const { accessToken } = await e.previo(cuenta, "POST", "/api/auth/cambiar-password", {
    cuerpo: { passwordActual: temporal, passwordNueva: definitiva },
  });
  e.recordarSesion(usuario, accessToken);
  return { ...cuenta, clave: definitiva, email, nombres: datos.nombres, apellidos: datos.apellidos };
}

export async function amieLibre(e: Caso, preferido: string): Promise<string> {
  const instituciones = await reunir(e, "marina", "/api/instituciones", { q: "09H9" });
  const ocupados = new Set(instituciones.map(({ codigoAmie }) => codigoAmie));
  if (!ocupados.has(preferido)) {
    return preferido;
  }
  for (let numero = PRIMER_AMIE_DE_REPUESTO; numero >= ULTIMO_AMIE_DE_REPUESTO; numero -= 1) {
    const codigo = `09H${numero}`;
    if (!ocupados.has(codigo)) {
      return codigo;
    }
  }
  throw new Error("No quedan códigos AMIE libres para los guiones. Retire el ensayo y vuelva a montarlo.");
}

export async function crearInstitucion(
  e: Caso,
  corto: string,
  amiePreferido: string,
  cambios: Partial<Esquemas["InstitucionRequest"]> = {},
): Promise<{ id: number; datos: Esquemas["InstitucionRequest"] }> {
  const datos = {
    codigoAmie: await amieLibre(e, amiePreferido),
    nombre: e.nombre(`Unidad Educativa de Ensayo CP ${corto}`),
    provincia: "Guayas",
    canton: "Guayaquil",
    ...cambios,
  };
  const institucion = conId(await e.previo("marina", "POST", "/api/instituciones", { cuerpo: datos }), "la institución creada");
  return { id: institucion.id, datos };
}

export async function institucionDePractica(e: Caso, numero: number): Promise<Institucion & { id: number }> {
  const nombre = `Unidad Educativa Fiscal de Práctica ${String(numero).padStart(2, "0")}`;
  const { contenido } = await e.previo("marina", "GET", "/api/instituciones", { consulta: { q: nombre } });
  return conId(contenido?.find((institucion) => institucion.nombre === nombre), nombre);
}

export async function datosDeClub(e: Caso, nombre: string): Promise<Esquemas["ClubCrearRequest"]> {
  return {
    institucionId: await institucionDe(e),
    periodoId: (await periodoVigente(e)).id,
    docenteId: await docenteDe(e, "lucia"),
    nombre,
    objetivo: "Practicar robótica",
    cupoMaximo: 25,
    lugar: "Laboratorio",
  };
}

export async function crearClub(
  e: Caso,
  nombre: string,
  cambios: { docenteId?: number; cupoMaximo?: number; estado?: "PLANIFICADO" | "ACTIVO" } = {},
): Promise<Club> {
  const { estado = "ACTIVO", ...campos } = cambios;
  const planificado = conId(
    await e.previo("elena", "POST", RUTA_DE_CLUBES, { cuerpo: { ...(await datosDeClub(e, nombre)), ...campos } }),
    `el club ${nombre}`,
  );
  if (estado === "PLANIFICADO") {
    return planificado as Club;
  }
  return (await cambiarEstadoDeClub(e, planificado.id, "ACTIVO")) as Club;
}

export function cambiarEstadoDeClub(e: Caso, id: number, estado: "ACTIVO" | "SUSPENDIDO" | "CERRADO", motivo?: string) {
  return e.previo("elena", "PATCH", "/api/clubes/{id}/estado", {
    ruta: { id },
    cuerpo: { estado, ...(motivo ? { motivo } : {}) },
  });
}

export function cuerpoDelClub(club: Club, cambios: Partial<Esquemas["ClubActualizarRequest"]>): Esquemas["ClubActualizarRequest"] {
  return {
    nombre: club.nombre,
    objetivo: club.objetivo ?? "",
    docenteId: club.docenteId ?? 0,
    cupoMaximo: club.cupoMaximo ?? 0,
    ...(club.lugar ? { lugar: club.lugar } : {}),
    ...cambios,
  };
}

export function datosDeCurso(clubId: number, nombre: string): Esquemas["CursoCrearRequest"] {
  return {
    clubId,
    nombre,
    nivel: "PRINCIPIANTE",
    modalidad: "PRESENCIAL",
    lugar: "Laboratorio",
    fechaInicio: hoy(),
    fechaFin: dentroDe(60),
    duracionHoras: 20,
    cupoMaximo: 15,
  };
}

export async function crearCurso(
  e: Caso,
  club: Club,
  nombre: string,
  cambios: { nivel?: Esquemas["CursoCrearRequest"]["nivel"]; cupoMaximo?: number; horario?: Horario | null; estado?: "PLANIFICADO" | "EN_CURSO" } = {},
): Promise<Curso> {
  const { horario = LUNES_A_LAS_OCHO, estado = "EN_CURSO", ...campos } = cambios;
  const curso = conId(
    await e.previo("elena", "POST", "/api/cursos", { cuerpo: { ...datosDeCurso(club.id, nombre), ...campos } }),
    `el curso ${nombre}`,
  );
  if (horario) {
    await e.previo("elena", "POST", "/api/cursos/{cursoId}/horarios", { ruta: { cursoId: curso.id }, cuerpo: horario });
  }
  if (estado === "EN_CURSO") {
    await cambiarEstadoDeCurso(e, curso.id, "EN_CURSO");
  }
  return curso as Curso;
}

export function cambiarEstadoDeCurso(e: Caso, id: number, estado: "EN_CURSO" | "FINALIZADO") {
  return e.previo("elena", "PATCH", "/api/cursos/{id}/estado", { ruta: { id }, cuerpo: { estado } });
}

export async function crearEstudiante(
  e: Caso,
  nombres: string,
  apellidos: string,
  curso: Esquemas["EstudianteCrearRequest"]["curso"] = "EGB_10",
): Promise<Estudiante> {
  const completos = e.apellidos(apellidos);
  const creado = conId(
    await e.previo("lucia", "POST", "/api/estudiantes", {
      cuerpo: { institucionId: await institucionDe(e), nombres, apellidos: completos, curso },
    }),
    `el estudiante ${nombres} ${completos}`,
  );
  return { id: creado.id, nombres, apellidos: completos, codigo: creado.codigoInterno ?? "" };
}

export async function otorgarAutorizacion(e: Caso, estudianteId: number, tipo: "PARTICIPACION" | "USO_IMAGEN"): Promise<void> {
  const ruta = { estudianteId, tipo };
  await e.previo("lucia", "POST", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}/documento", {
    ruta,
    formulario: {},
    archivo: pdf("informe-sesion.pdf", "Autorización de ensayo"),
  });
  await e.previo("lucia", "PUT", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}", {
    ruta,
    cuerpo: { estado: "OTORGADA", fechaRegistro: hoy(), representante: REPRESENTANTE },
  });
}

export function revocarParticipacion(e: Caso, quien: "lucia" | "elena", estudiante: Estudiante) {
  return e.previo(quien, "PUT", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}", {
    ruta: { estudianteId: estudiante.id, tipo: "PARTICIPACION" },
    cuerpo: { estado: "REVOCADA", observacion: "El representante retira el permiso", representante: REPRESENTANTE },
  });
}

export async function crearHabilitado(e: Caso, nombres: string, apellidos: string): Promise<Estudiante> {
  const estudiante = await crearEstudiante(e, nombres, apellidos);
  await otorgarAutorizacion(e, estudiante.id, "PARTICIPACION");
  return estudiante;
}

export async function solicitar(
  e: Caso,
  quien: "lucia" | "ismael" | "elena",
  estudiante: Estudiante,
  club: Club,
  cambios: { cursoId?: number; nivel?: Esquemas["SolicitudCrearRequest"]["nivel"]; conocimientos?: string } = {},
): Promise<number> {
  const solicitud = await e.previo(quien, "POST", "/api/solicitudes-inscripcion", {
    cuerpo: {
      estudianteId: estudiante.id,
      clubId: club.id,
      nivel: "PRINCIPIANTE",
      motivacion: "Quiere aprender a programar robots",
      ...cambios,
    },
  });
  return conId(solicitud, "la solicitud de inscripción").id;
}

export function tomarEnRevision(e: Caso, quien: "elena" | "marina", id: number) {
  return e.previo(quien, "PATCH", "/api/solicitudes-inscripcion/{id}/revision", { ruta: { id } });
}

export async function inscribir(
  e: Caso,
  club: Club,
  estudiante: Estudiante,
  curso?: Curso,
  solicitante: "lucia" | "ismael" = "lucia",
): Promise<Integrante> {
  const id = await solicitar(e, solicitante, estudiante, club, curso ? { cursoId: curso.id } : {});
  await tomarEnRevision(e, "elena", id);
  const aprobada = await e.previo("elena", "PATCH", "/api/solicitudes-inscripcion/{id}/aprobacion", {
    ruta: { id },
    cuerpo: { nivelAsignado: "PRINCIPIANTE", ...(curso ? { cursoId: curso.id } : {}) },
  });
  if (aprobada.inscripcionId === undefined) {
    throw new Error("La aprobación no dejó una inscripción.");
  }
  return { ...estudiante, inscripcionId: aprobada.inscripcionId, inscripcionCursoId: aprobada.inscripcionCursoId };
}

export async function crearIntegrante(e: Caso, club: Club, nombres: string, apellidos: string, curso?: Curso): Promise<Integrante> {
  return inscribir(e, club, await crearHabilitado(e, nombres, apellidos), curso);
}

export async function crearIntegrantes(e: Caso, club: Club, personas: [nombres: string, apellidos: string][]): Promise<Integrante[]> {
  const integrantes: Integrante[] = [];
  for (const [nombres, apellidos] of personas) {
    integrantes.push(await crearIntegrante(e, club, nombres, apellidos));
  }
  return integrantes;
}

export async function pedirRetiro(
  e: Caso,
  quien: "lucia" | "elena",
  integrante: Integrante,
  motivo = "Cambio de domicilio de la familia",
): Promise<number> {
  const solicitud = await e.previo(quien, "POST", "/api/solicitudes-retiro", {
    cuerpo: { inscripcionId: integrante.inscripcionId, motivo },
  });
  return conId(solicitud, "la solicitud de retiro").id;
}

export function marcarRetirado(e: Caso, estudiante: Estudiante) {
  return e.previo("elena", "PATCH", "/api/estudiantes/{id}/estado", { ruta: { id: estudiante.id }, cuerpo: { estado: "RETIRADO" } });
}

export async function retirar(e: Caso, integrante: Integrante): Promise<void> {
  const id = await pedirRetiro(e, "lucia", integrante);
  await e.previo("elena", "PATCH", "/api/solicitudes-retiro/{id}/aprobacion", { ruta: { id }, cuerpo: {} });
  await marcarRetirado(e, integrante);
}

export async function crearRetirado(e: Caso, nombreDelClub: string, nombres: string, apellidos: string): Promise<Integrante> {
  const integrante = await crearIntegrante(e, await crearClub(e, e.nombre(nombreDelClub)), nombres, apellidos);
  await retirar(e, integrante);
  return integrante;
}

export async function clubDePractica(e: Caso, nombre: string): Promise<number> {
  const { contenido } = await e.previo("elena", "GET", "/api/clubes", { consulta: { q: nombre } });
  return conId(contenido?.find((club) => club.nombre === nombre), `el ${nombre}`).id;
}

export async function estudianteDePractica(e: Caso, numero: number, nombres: string, apellidos: string): Promise<number> {
  const { id: institucionId } = await institucionDePractica(e, numero);
  const { contenido } = await e.previo("marina", "GET", "/api/estudiantes", { consulta: { q: apellidos, institucionId, tamano: TAMANO_MAXIMO } });
  return conId(
    contenido?.find((estudiante) => "apellidos" in estudiante && estudiante.nombres === nombres && estudiante.apellidos === apellidos),
    `${nombres} ${apellidos}`,
  ).id;
}

export async function dejarSinPeriodo(e: Caso): Promise<number> {
  const vigente = await periodoVigente(e, "marina");
  e.alTerminar(`Activar otra vez el ${vigente.nombre}`, async () => {
    await e.previo("marina", "PATCH", "/api/periodos/{id}/activar", { ruta: { id: vigente.id } });
    const periodos = await e.previo("marina", "GET", "/api/periodos", {});
    e.igual("períodos activos", periodos.filter(({ activo }) => activo).map(({ id }) => id), [vigente.id]);
  });
  await e.sql("UPDATE periodos_academicos SET activo = false WHERE activo");
  const periodos = await e.previo("marina", "GET", "/api/periodos", {});
  e.exigir(periodos.every(({ activo }) => !activo), "ningún período está activo");
  return vigente.id;
}

export async function contenidoLlamado(e: Caso, ...nombres: string[]): Promise<number[]> {
  const contenidos = await e.previo("lucia", "GET", "/api/contenidos", { consulta: { activo: true } });
  return nombres.map((nombre) => conId(contenidos.find((contenido) => contenido.nombre === nombre), `el contenido ${nombre}`).id);
}

export async function crearActividad(
  e: Caso,
  club: Club,
  tema: string,
  cambios: { fecha?: string; horaInicio?: string; horaFin?: string } = {},
): Promise<Actividad> {
  const responsableId = await crearDocente(e, e.nombre(e.corto));
  const actividad = await e.previo("lucia", "POST", "/api/actividades", {
    cuerpo: {
      clubId: club.id,
      responsableId,
      tema,
      objetivo: "Practicar robótica",
      fecha: hoy(),
      horaInicio: "08:00",
      horaFin: "09:00",
      ...cambios,
    },
  });
  return conId(actividad, `la actividad ${tema}`) as Actividad;
}

export async function crearEjecutada(e: Caso, club: Club, tema: string, fecha: string = hoy()): Promise<Actividad> {
  const { id } = await crearActividad(e, club, tema, { fecha });
  const ejecutada = await e.previo("lucia", "PUT", "/api/actividades/{id}/ejecucion", {
    ruta: { id },
    cuerpo: { resumen: "Sesión realizada", contenidoIds: await contenidoLlamado(e, "mBlock") },
  });
  return conId(ejecutada, `la actividad ${tema}`) as Actividad;
}

export function cancelarActividad(e: Caso, id: number, motivo: string) {
  return e.previo("lucia", "PATCH", "/api/actividades/{id}/cancelacion", { ruta: { id }, cuerpo: { motivo } });
}

export function registrarAsistencia(e: Caso, id: number, registros: Esquemas["RegistroEstudianteRequest"][]) {
  return e.previo("lucia", "PUT", "/api/actividades/{id}/asistencia", { ruta: { id }, cuerpo: { registros } });
}

export function crearEvidencia(
  e: Caso,
  actividadId: number,
  formulario: Esquemas["EvidenciaCrearRequest"],
  archivo?: ArchivoDePrueba,
) {
  return e.previo("lucia", "POST", "/api/actividades/{id}/evidencias", {
    ruta: { id: actividadId },
    formulario,
    ...(archivo ? { archivo } : {}),
  });
}

export async function terminarCurso(
  e: Caso,
  curso: Curso,
  integrante: Integrante,
  resultado?: "APROBADO" | "NO_APROBADO",
): Promise<number> {
  const id = inscripcionEnCurso(integrante);
  await cambiarEstadoDeCurso(e, curso.id, "FINALIZADO");
  if (resultado) {
    await e.previo("lucia", "PATCH", "/api/inscripciones-curso/{id}/resultado", { ruta: { id }, cuerpo: { resultado } });
  }
  return id;
}

export function inscripcionEnCurso(integrante: Integrante): number {
  if (integrante.inscripcionCursoId === undefined) {
    throw new Error(`${integrante.nombres} ${integrante.apellidos} no está en un curso.`);
  }
  return integrante.inscripcionCursoId;
}

export interface CursoTerminado {
  club: Club;
  curso: Curso;
  integrante: Integrante;
  inscripcionCursoId: number;
}

export async function crearCursoTerminado(
  e: Caso,
  corto: string,
  nombres: string,
  apellidos: string,
  resultado?: "APROBADO" | "NO_APROBADO",
): Promise<CursoTerminado> {
  const club = await crearClub(e, e.nombre(`Club de ensayo CP ${corto}`));
  const curso = await crearCurso(e, club, e.nombre(`Curso de ensayo CP ${corto}`));
  const integrante = await crearIntegrante(e, club, nombres, apellidos, curso);
  return { club, curso, integrante, inscripcionCursoId: await terminarCurso(e, curso, integrante, resultado) };
}

export async function emitirCertificadoDeCurso(e: Caso, tipo: "PARTICIPACION_CURSO" | "APROBACION_CURSO", inscripcionCursoId: number) {
  const certificado = conId(await e.previo("elena", "POST", "/api/certificados", { cuerpo: { tipo, inscripcionCursoId } }), "el certificado emitido");
  if (certificado.codigoVerificacion === undefined) {
    throw new Error("El certificado emitido no trae su código de verificación.");
  }
  return { ...certificado, codigoVerificacion: certificado.codigoVerificacion };
}

export async function rutaDelPdf(e: Caso, id: number): Promise<string> {
  const ruta = solo(await e.sql(`SELECT archivo_ruta FROM certificados WHERE id = ${id}`), "una ruta");
  if (!/^certificados\/[\w/-]+\.pdf$/.test(ruta)) {
    throw new Error("La ruta del PDF no tiene la forma esperada.");
  }
  return `/var/lib/tipi/archivos/${ruta}`;
}

export async function correosDeAdministradores(e: Caso): Promise<string[]> {
  const { contenido } = await e.previo("marina", "GET", "/api/usuarios", { consulta: { rol: "ADMIN", activo: true, tamano: TAMANO_MAXIMO } });
  const correos = (contenido ?? []).flatMap(({ email }) => (email ? [email] : []));
  e.exigir(correos.length > 0, "hay administradores activos");
  return correos;
}

export function anularCertificado(e: Caso, id: number, motivo: string) {
  return e.previo("elena", "PATCH", "/api/certificados/{id}/anulacion", { ruta: { id }, cuerpo: { motivo } });
}

export interface CatalogoDePrueba {
  competenciaId: number;
  edicionId: number;
  categoriaId: number;
}

export async function crearCompetencia(e: Caso, nombre: string): Promise<number> {
  return conId(await e.previo("marina", "POST", "/api/competencias", { cuerpo: { nombre } }), `la competencia ${nombre}`).id;
}

export async function crearCatalogo(e: Caso, competencia: string, edicion: string): Promise<CatalogoDePrueba> {
  const competenciaId = await crearCompetencia(e, competencia);
  const { id: edicionId } = conId(
    await e.previo("marina", "POST", "/api/competencias/{competenciaId}/ediciones", {
      ruta: { competenciaId },
      cuerpo: { nombre: edicion, anio: anioDeHoy(), fechaInicio: hoy(), fechaFin: dentroDe(1) },
    }),
    `la edición ${edicion}`,
  );
  const { id: categoriaId } = conId(
    await e.previo("marina", "POST", "/api/competencias/{competenciaId}/categorias", {
      ruta: { competenciaId },
      cuerpo: { nombre: "Seguidor de línea", nivel: "BASICA" },
    }),
    "la categoría Seguidor de línea",
  );
  return { competenciaId, edicionId, categoriaId };
}

export async function registrarParticipacion(
  e: Caso,
  { edicionId, categoriaId }: CatalogoDePrueba,
  integrante: Integrante,
  equipoNombre?: string,
): Promise<number> {
  const participacion = await e.previo("lucia", "POST", "/api/participaciones-competencia", {
    cuerpo: { edicionId, categoriaId, inscripcionId: integrante.inscripcionId, ...(equipoNombre === undefined ? {} : { equipoNombre }) },
  });
  return conId(participacion, "la participación").id;
}

export async function participarEnCompetencia(e: Caso, integrante: Integrante, competencia: string, edicion: string): Promise<number> {
  return registrarParticipacion(e, await crearCatalogo(e, competencia, edicion), integrante);
}

export async function crearProyecto(
  e: Caso,
  club: Club,
  titulo: string,
  integrantes: Integrante[],
  cambios: Partial<Esquemas["ProyectoCrearRequest"]> = {},
): Promise<number> {
  const proyecto = await e.previo("lucia", "POST", "/api/proyectos", {
    cuerpo: {
      clubId: club.id,
      titulo,
      objetivo: "Practicar robótica",
      tipo: "PROTOTIPO",
      docenteId: await docenteDe(e, "lucia"),
      fechaInicio: hoy(),
      estudianteIds: integrantes.map(({ id }) => id),
      ...cambios,
    },
  });
  return conId(proyecto, `el proyecto ${titulo}`).id;
}

export async function crearAvance(
  e: Caso,
  club: Club,
  avance: Pick<Esquemas["AvanceCrearRequest"], "alcance"> & Partial<Esquemas["AvanceCrearRequest"]>,
): Promise<number> {
  const cuerpo = { clubId: club.id, fecha: hoy(), resultados: "Montaje del sensor", ...avance };
  return conId(await e.previo("lucia", "POST", "/api/avances", { cuerpo }), "el avance").id;
}
