import { archivoDeMuestra, textoDelPdf } from "../archivos.ts";
import type { Caso } from "../caso.ts";
import {
  amieLibre,
  crearCursoTerminado,
  crearEjecutada,
  crearHabilitado,
  emitirCertificadoDeCurso,
  institucionDePractica,
  type Actividad,
  type Club,
  type Curso,
  type Estudiante,
} from "../datos.ts";
import { entrar } from "./portal.ts";
import { unaLinea, type Ventana } from "./ventana.ts";

type NombreCompleto = [nombres: string, apellidos: string];

export interface DatosDelRecorrido {
  club: Club;
  curso: Curso;
  estudiante: Estudiante;
  integrante: Estudiante;
  sesion: Actividad;
  codigoDelCertificado: string;
  institucion: { nombre: string; amie: string };
  institucionAjena: number;
}

export type AlVerPantalla = (pantalla: string, ventana: Ventana) => Promise<void>;
export type Persona = "nadia" | "lucia" | "marina" | "elena";

export const PAGINAS_PUBLICAS = ["/", "/login", "/recuperar", "/restablecer", "/verificar", "/privacidad", "/terminos"] as const;
export const SIN_ACCESO = "No tienes acceso a este registro";

const MOTIVACION = "Quiere aprender a programar robots";
const TITULO_DE_LA_EVIDENCIA = "Taller de robótica";
const PDF_DE_MATRICULA = "Descargar el reporte de matrícula y cupos";

export async function prepararRecorrido(
  e: Caso,
  estudiante: NombreCompleto,
  integrante: NombreCompleto,
  amie: string,
): Promise<DatosDelRecorrido> {
  const terminado = await crearCursoTerminado(e, e.corto, ...integrante);
  const { codigoVerificacion } = await emitirCertificadoDeCurso(e, "PARTICIPACION_CURSO", terminado.inscripcionCursoId);
  return {
    club: terminado.club,
    curso: terminado.curso,
    integrante: terminado.integrante,
    estudiante: await crearHabilitado(e, ...estudiante),
    sesion: await crearEjecutada(e, terminado.club, e.nombre(`Sesión de ensayo CP ${e.corto}`)),
    codigoDelCertificado: codigoVerificacion,
    institucion: { nombre: e.nombre(`Unidad Educativa de Ensayo CP ${e.corto}`), amie: await amieLibre(e, amie) },
    institucionAjena: (await institucionDePractica(e, 2)).id,
  };
}

export class Recorrido {
  private readonly completados = new Set<number>();

  constructor(
    private readonly e: Caso,
    private readonly datos: DatosDelRecorrido,
    private readonly alVer: AlVerPantalla = async () => undefined,
  ) {}

  get escenariosCompletados(): number[] {
    return [...this.completados].toSorted((uno, otro) => uno - otro);
  }

  async publicas(v: Ventana): Promise<void> {
    for (const ruta of PAGINAS_PUBLICAS) {
      await v.ir(ruta);
      await v.contenido.getByRole("heading", { level: 1 }).first().waitFor();
      await this.ver(`Página pública ${ruta}`, v);
    }
  }

  async ingresar(v: Ventana, quien: "lucia" | "marina" | "elena"): Promise<void> {
    await entrar(v, this.e.usuarioDe(quien), this.e.claveDe(quien));
    await v.pagina.waitForURL((direccion) => direccion.pathname === "/portal");
    await v.contenido.getByRole("heading", { level: 1 }).first().waitFor();
  }

  async deLucia(v: Ventana): Promise<void> {
    await this.ingresar(v, "lucia");
    await this.ver("Lucía: inicio del portal", v);
    await this.escenario(1, () => this.menuDeLucia(v));
    await this.solicitarInscripcion(v);
    await this.escenario(4, () => this.asistenciaYEvidencia(v));
  }

  async deMarina(v: Ventana): Promise<void> {
    await this.ingresar(v, "marina");
    await this.escenario(2, () => this.institucionRepetida(v));
    await this.reporteDeMatricula(v);
  }

  async abrirCertificados(v: Ventana): Promise<void> {
    await v.abrirDelMenu("Certificados");
    await v.contenido.getByRole("table").first().waitFor();
    await this.ver("Marina: Certificados", v);
  }

  async deElena(v: Ventana): Promise<void> {
    await this.ingresar(v, "elena");
    await this.aprobarInscripcion(v);
    await this.escenario(5, () => this.institucionAjena(v));
  }

  async verificarCertificado(v: Ventana): Promise<void> {
    await this.escenario(6, async () => {
      await v.ir("/verificar");
      await v.escribir("Código de verificación", this.datos.codigoDelCertificado);
      await v.pulsar(v.boton("Verificar"));
      await v.muestra("certificado válido", v.contenido.getByText("Certificado válido", { exact: true }));
      await this.ver("Verificación del certificado", v);
    });
  }

  async repetirSolicitud(v: Ventana): Promise<void> {
    await this.escenario(3, async () => {
      await this.abrirSolicitudNueva(v);
      await this.llenarSolicitud(v);
      await v.pulsar(v.boton("Registrar solicitud"));
      await v.aviso("El estudiante ya es integrante activo del club. Para inscribirlo en un curso, indique el curso.");
      await this.ver("Lucía: solicitud repetida", v);
    });
    const { datos } = await this.e.consultar("lucia", "GET", "/api/solicitudes-inscripcion", {
      consulta: { estudianteId: this.datos.estudiante.id, tamano: 100 },
    });
    this.e.igual("solicitudes guardadas de la persona", datos.contenido?.map(({ estado }) => estado), ["APROBADA"]);
  }

  async comprobarLoGuardado(): Promise<void> {
    const instituciones = await this.e.consultar("marina", "GET", "/api/instituciones", { consulta: { q: this.datos.institucion.amie } });
    this.e.igual("instituciones con el código AMIE", instituciones.datos.contenido?.map(({ nombre }) => nombre), [this.datos.institucion.nombre]);
    const ruta = { id: this.datos.sesion.id };
    const asistencia = await this.e.consultar("lucia", "GET", "/api/actividades/{id}/asistencia", { ruta });
    this.e.igual(
      "asistencia guardada",
      asistencia.datos.estudiantes?.filter(({ estudianteId }) => estudianteId === this.datos.integrante.id).map(({ estado }) => estado),
      ["PRESENTE"],
    );
    const evidencias = await this.e.consultar("lucia", "GET", "/api/actividades/{id}/evidencias", { ruta });
    this.e.igual("evidencias guardadas", evidencias.datos.evidencias?.map(({ tipo, titulo }) => [tipo, titulo]), [["FOTOGRAFIA", TITULO_DE_LA_EVIDENCIA]]);
    this.e.igual("escenarios completados", this.escenariosCompletados, [1, 2, 3, 4, 5, 6]);
  }

  private async ver(pantalla: string, v: Ventana): Promise<void> {
    await v.quieta();
    await this.alVer(pantalla, v);
    await v.capturar(pantalla);
  }

  private async escenario(numero: number, accion: () => Promise<void>): Promise<void> {
    const antes = this.e.incumplidas;
    await accion();
    if (this.e.incumplidas === antes) {
      this.completados.add(numero);
    }
  }

  private async menuDeLucia(v: Ventana): Promise<void> {
    await v.desplegarMenu();
    await v.muestra("opción «Mis clubes» del menú", v.enlace("Mis clubes", v.menu));
    await v.noMuestra("opción «Usuarios» del menú", v.enlace("Usuarios", v.menu));
    await v.abrirDelMenu("Mis clubes");
    await this.ver("Lucía: Mis clubes", v);
  }

  private async abrirSolicitudNueva(v: Ventana): Promise<void> {
    await v.abrirDelMenu("Solicitudes de inscripción");
    await this.ver("Lucía: Solicitudes de inscripción", v);
    await v.navegar(v.enlace("Nueva solicitud", v.contenido));
  }

  private async llenarSolicitud(v: Ventana): Promise<void> {
    const { club, estudiante } = this.datos;
    await v.elegir("Club", club.nombre);
    const lista = v.campo("Estudiante");
    await lista.and(v.pagina.locator(":enabled")).waitFor();
    await v.elegirQueEmpieza(lista, `${estudiante.apellidos} ${estudiante.nombres}`);
    await v.elegir("Nivel de conocimiento", "Principiante");
    await v.escribir("Motivación", MOTIVACION);
  }

  private async solicitarInscripcion(v: Ventana): Promise<void> {
    await this.abrirSolicitudNueva(v);
    await this.llenarSolicitud(v);
    await this.ver("Lucía: Nueva solicitud", v);
    await v.pulsar(v.boton("Registrar solicitud"));
    await v.pagina.waitForURL((direccion) => /^\/portal\/solicitudes\/\d+$/.test(direccion.pathname));
    await v.muestra("etapa En revisión pendiente", v.contenido.getByText("En revisión"));
    await this.ver("Lucía: solicitud registrada", v);
  }

  private async asistenciaYEvidencia(v: Ventana): Promise<void> {
    const { club, sesion, integrante } = this.datos;
    await v.abrirDelMenu("Asistencia");
    await v.filtrar("Club", club.nombre);
    await this.ver("Lucía: Asistencia", v);
    await v.navegar(v.enlace(`Pasar asistencia de la sesión ${sesion.tema}`));
    const grupo = v.contenido.getByRole("radiogroup", { name: `${integrante.apellidos} ${integrante.nombres}`, exact: true });
    await v.mano.marcar(v.opcion("Presente", grupo));
    await v.pulsar(v.boton("Guardar asistencia"));
    await v.avisoQueEmpieza("La asistencia quedó guardada");
    await this.ver("Lucía: planilla de asistencia", v);

    await v.abrirDelMenu("Evidencias");
    await this.ver("Lucía: Evidencias", v);
    await v.navegar(v.enlace("Registrar evidencia", v.contenido));
    await v.filtrar("Club", club.nombre);
    await this.ver("Lucía: elección de la sesión", v);
    await v.navegar(v.enlace(`Cargar evidencias de la sesión ${sesion.tema}`));
    const formulario = v.pagina.getByRole("form", { name: "Nueva evidencia" });
    await v.mano.marcar(formulario.getByRole("radio", { name: /^Fotografía/ }));
    await v.escribir(v.campo("Título", formulario), TITULO_DE_LA_EVIDENCIA);
    await v.escribir(v.campo("Descripción", formulario), TITULO_DE_LA_EVIDENCIA);
    await v.mano.adjuntar(formulario.getByLabel("Archivo", { exact: true }), archivoDeMuestra("foto-taller.jpg"));
    await v.mano.marcar(formulario.getByRole("checkbox", { name: /No aparecen estudiantes identificables/ }));
    await this.ver("Lucía: formulario de la evidencia", v);
    await v.pulsar(v.boton("Registrar evidencia", formulario));
    await v.aviso("La evidencia quedó registrada en la sesión.");
    await this.ver("Lucía: evidencia registrada", v);
  }

  private async llenarInstitucion(v: Ventana): Promise<void> {
    await v.escribir("Código AMIE", this.datos.institucion.amie);
    await v.escribir("Nombre", this.datos.institucion.nombre);
    await v.escribir("Provincia", "Guayas");
    await v.escribir("Cantón", "Guayaquil");
  }

  private async institucionRepetida(v: Ventana): Promise<void> {
    await v.abrirDelMenu("Instituciones");
    await this.ver("Marina: Instituciones", v);
    await v.navegar(v.enlace("Nueva institución", v.contenido));
    await this.llenarInstitucion(v);
    await this.ver("Marina: Nueva institución", v);
    await v.pulsar(v.boton("Registrar institución"));
    await v.avisoQueEmpieza("La institución se registró.");
    await this.ver("Marina: institución registrada", v);

    await v.abrirDelMenu("Instituciones");
    await v.navegar(v.enlace("Nueva institución", v.contenido));
    await this.llenarInstitucion(v);
    await v.pulsar(v.boton("Registrar institución"));
    await v.muestra(
      "rechazo del AMIE repetido",
      v.contenido.getByText(`Ya existe una institución con el código AMIE ${this.datos.institucion.amie}.`, { exact: true }).filter({ visible: true }),
    );
    await this.ver("Marina: AMIE repetido", v);
  }

  private async reporteDeMatricula(v: Ventana): Promise<void> {
    await v.abrirDelMenu("Reportes");
    await this.ver("Marina: Reportes", v);
    const formulario = v.contenido.getByRole("form", { name: "Matrícula y cupos" });
    await v.mano.marcar(v.opcion("PDF", formulario));
    const { nombre, contenido } = await v.descargar(() => v.pulsar(v.boton(PDF_DE_MATRICULA, formulario)));
    this.e.empieza("nombre del PDF", nombre, "matricula_");
    this.e.contiene("contenido del PDF", unaLinea(await textoDelPdf(contenido)), this.datos.club.nombre);
  }

  private async aprobarInscripcion(v: Ventana): Promise<void> {
    const { estudiante } = this.datos;
    const nombre = `${estudiante.apellidos} ${estudiante.nombres}`;
    await v.abrirDelMenu("Solicitudes de inscripción");
    await v.buscar("Buscar por estudiante", estudiante.apellidos);
    await this.ver("Elena: Solicitudes de inscripción", v);
    await v.navegar(v.enlace(`Ver solicitud de ${nombre}`));
    await this.ver("Elena: solicitud pendiente", v);
    await v.pulsar(v.boton("Tomar en revisión"));
    await v.aviso("Tomaste la solicitud en revisión. Comprueba los requisitos y resuélvela.");
    await this.ver("Elena: solicitud en revisión", v);
    await v.pulsar(v.boton("Aprobar solicitud"));
    await v.aviso("La solicitud se aprobó. El estudiante ya es integrante del club.");
    await this.ver("Elena: solicitud aprobada", v);
  }

  private async institucionAjena(v: Ventana): Promise<void> {
    await v.ir(`/portal/instituciones/${this.datos.institucionAjena}`);
    await v.aviso(SIN_ACCESO);
    await this.ver("Elena: institución ajena", v);
  }
}
