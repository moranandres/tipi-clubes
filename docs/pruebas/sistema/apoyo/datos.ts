import { randomBytes } from "node:crypto";
import type { DatosDe, Esquemas, Leido, Operacion, RutaDe } from "./api.ts";
import { pdf, type ArchivoDePrueba } from "./archivos.ts";
import type { Caso, CuentaPropia } from "./caso.ts";
import type { Persona } from "./ensayo.ts";
import { dentroDe, hoy } from "./fechas.ts";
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

export async function crearDocente(e: Caso, apellidos: string): Promise<number> {
  const docente = await e.previo("elena", "POST", "/api/docentes", {
    cuerpo: { institucionId: await institucionDe(e), nombres: "Docente", apellidos },
  });
  return conId(docente, "el docente creado").id;
}

export async function crearCuenta(
  e: Caso,
  persona: "lucia" | "ivan" | "diego",
  usuario: string,
): Promise<CuentaPropia & { email: string; nombres: string; apellidos: string }> {
  const datos = {
    lucia: { nombres: "Lucía", apellidos: "Cordero", rolCodigo: "DOCENTE" },
    ivan: { nombres: "Iván", apellidos: "Arboleda", rolCodigo: "DOCENTE" },
    diego: { nombres: "Diego", apellidos: "Salvatierra", rolCodigo: "CONSULTA" },
  }[persona];
  const temporal = claveAlAzar();
  const definitiva = claveAlAzar();
  const email = `${usuario}@practica.tipi.test`;
  const creada = conId(
    await e.previo("marina", "POST", "/api/usuarios", {
      cuerpo: {
        username: usuario,
        email,
        ...datos,
        ...(datos.rolCodigo === "DOCENTE" ? { institucionId: await institucionDe(e) } : {}),
        passwordTemporal: temporal,
      },
    }),
    `la cuenta ${usuario}`,
  );
  const cuenta = { id: creada.id, usuario, clave: temporal, rol: datos.rolCodigo };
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
  cambios: { nivel?: Esquemas["CursoCrearRequest"]["nivel"]; horario?: Horario | null; estado?: "PLANIFICADO" | "EN_CURSO" } = {},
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

export async function crearHabilitado(e: Caso, nombres: string, apellidos: string): Promise<Estudiante> {
  const estudiante = await crearEstudiante(e, nombres, apellidos);
  const ruta = { estudianteId: estudiante.id, tipo: "PARTICIPACION" } as const;
  await e.previo("lucia", "POST", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}/documento", {
    ruta,
    formulario: {},
    archivo: pdf("informe-sesion.pdf", "Autorización de participación de ensayo"),
  });
  await e.previo("lucia", "PUT", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}", {
    ruta,
    cuerpo: { estado: "OTORGADA", fechaRegistro: hoy(), representante: REPRESENTANTE },
  });
  return estudiante;
}

export async function solicitar(
  e: Caso,
  quien: "lucia" | "elena",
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

export async function inscribir(e: Caso, club: Club, estudiante: Estudiante, curso?: Curso): Promise<Integrante> {
  const id = await solicitar(e, "lucia", estudiante, club, curso ? { cursoId: curso.id } : {});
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

export async function pedirRetiro(e: Caso, quien: "lucia" | "elena", integrante: Integrante): Promise<number> {
  const solicitud = await e.previo(quien, "POST", "/api/solicitudes-retiro", {
    cuerpo: { inscripcionId: integrante.inscripcionId, motivo: "Cambio de domicilio de la familia" },
  });
  return conId(solicitud, "la solicitud de retiro").id;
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

export async function emitirCertificadoDeCurso(e: Caso, tipo: "PARTICIPACION_CURSO" | "APROBACION_CURSO", inscripcionCursoId: number) {
  return conId(await e.previo("elena", "POST", "/api/certificados", { cuerpo: { tipo, inscripcionCursoId } }), "el certificado emitido");
}

export async function participarEnCompetencia(e: Caso, integrante: Integrante, competencia: string, edicion: string): Promise<number> {
  const { id: competenciaId } = conId(
    await e.previo("marina", "POST", "/api/competencias", { cuerpo: { nombre: competencia } }),
    `la competencia ${competencia}`,
  );
  const { id: edicionId } = conId(
    await e.previo("marina", "POST", "/api/competencias/{competenciaId}/ediciones", {
      ruta: { competenciaId },
      cuerpo: { nombre: edicion, anio: Number(hoy().slice(0, 4)), fechaInicio: hoy() },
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
  const participacion = await e.previo("lucia", "POST", "/api/participaciones-competencia", {
    cuerpo: { edicionId, categoriaId, inscripcionId: integrante.inscripcionId },
  });
  return conId(participacion, "la participación").id;
}
