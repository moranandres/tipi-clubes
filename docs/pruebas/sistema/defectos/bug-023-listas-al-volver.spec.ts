import {
  crearClub,
  crearCuenta,
  crearCurso,
  crearDocente,
  crearEstudiante,
  crearIntegrante,
  institucionDe,
} from "../apoyo/datos.ts";
import type { Caso } from "../apoyo/caso.ts";
import type { Ventana } from "../apoyo/portal/ventana.ts";
import { defecto } from "./defecto.ts";

async function nombreDeLaInstitucion(e: Caso): Promise<string> {
  const institucion = await e.previo("elena", "GET", "/api/instituciones/{id}", { ruta: { id: await institucionDe(e) } });
  return institucion.nombre ?? "";
}

async function ofrece(v: Ventana, etiqueta: string, texto: string): Promise<boolean> {
  const campo = v.campo(etiqueta, v.contenido);
  await campo.waitFor();
  const opcion = campo.getByRole("option").filter({ hasText: texto });
  for (let intento = 0; intento < 12; intento += 1) {
    if ((await opcion.count()) > 0) {
      return true;
    }
    await v.pagina.waitForTimeout(250);
  }
  return false;
}

defecto(
  "BUG-023-A",
  "«Nuevo club» ofrece al docente registrado mientras la pantalla estaba oculta",
  [
    { cuenta: "elena", texto: "Abre «Nuevo club» y sale por el menú" },
    { cuenta: "marina", texto: "Abre «Nuevo club», elige la institución y sale por el menú" },
    { cuenta: "elena", texto: "Vuelve cuando ya se registró otro docente" },
    { cuenta: "marina", texto: "Vuelve con la institución ya elegida" },
    { cuenta: "elena", texto: "Recarga la página" },
  ],
  async (e) => {
    const apellidos = e.apellidos("Zambrano Reyes");
    const abrir = async (v: Ventana) => {
      await v.abrirDelMenu("Clubes");
      await v.navegar(v.enlace("Nuevo club", v.contenido));
      await v.campo("Docente responsable", v.contenido).waitFor();
    };
    await e.enPantalla(1, "elena", async (v) => {
      await abrir(v);
      await v.abrirDelMenu("Docentes");
    });
    const institucion = await nombreDeLaInstitucion(e);
    const elegida = String(await institucionDe(e));
    await e.enPantalla(2, "marina", async (v) => {
      await abrir(v);
      await v.elegir("Institución", institucion);
      await v.contenido.getByText("Solo aparecen docentes activos de la institución.").filter({ visible: true }).waitFor();
      await v.abrirDelMenu("Docentes");
    });
    await crearDocente(e, apellidos);
    await e.enPantalla(3, "elena", async (v) => {
      await abrir(v);
      e.igual("el docente nuevo aparece al volver", await ofrece(v, "Docente responsable", apellidos), true);
    });
    await e.enPantalla(4, "marina", async (v) => {
      await abrir(v);
      e.igual("institución elegida al volver", await v.campo("Institución", v.contenido).inputValue(), elegida);
      e.igual("el docente nuevo aparece al volver", await ofrece(v, "Docente responsable", apellidos), true);
    });
    await e.enPantalla(5, "elena", async (v) => {
      await v.pagina.reload();
      e.igual("el docente nuevo aparece al recargar", await ofrece(v, "Docente responsable", apellidos), true);
    });
  },
);

defecto(
  "BUG-023-B",
  "«Nuevo docente» ofrece la cuenta creada mientras la pantalla estaba oculta",
  [
    { cuenta: "elena", texto: "Abre «Nuevo docente» y sale por el menú" },
    { cuenta: "marina", texto: "Abre «Nuevo docente», elige la institución y sale por el menú" },
    { cuenta: "elena", texto: "Vuelve cuando ya se creó otra cuenta de docente" },
    { cuenta: "marina", texto: "Vuelve con la institución ya elegida" },
    { cuenta: "elena", texto: "Recarga la página" },
  ],
  async (e) => {
    const usuario = e.usuario("iarboleda.bug023");
    const abrir = async (v: Ventana) => {
      await v.abrirDelMenu("Docentes");
      await v.navegar(v.enlace("Nuevo docente", v.contenido));
      await v.campo("Cuenta de usuario (opcional)", v.contenido).waitFor();
    };
    await e.enPantalla(1, "elena", async (v) => {
      await abrir(v);
      await v.abrirDelMenu("Clubes");
    });
    const institucion = await nombreDeLaInstitucion(e);
    const elegida = String(await institucionDe(e));
    await e.enPantalla(2, "marina", async (v) => {
      await abrir(v);
      await v.elegir("Institución", institucion);
      await v.contenido.getByText("Cargando las cuentas de la institución.").filter({ visible: true }).waitFor({ state: "hidden" });
      await v.abrirDelMenu("Clubes");
    });
    await crearCuenta(e, "ivan", usuario);
    await e.enPantalla(3, "elena", async (v) => {
      await abrir(v);
      e.igual("la cuenta nueva aparece al volver", await ofrece(v, "Cuenta de usuario (opcional)", usuario), true);
    });
    await e.enPantalla(4, "marina", async (v) => {
      await abrir(v);
      e.igual("institución elegida al volver", await v.campo("Institución", v.contenido).inputValue(), elegida);
      e.igual("la cuenta nueva aparece al volver", await ofrece(v, "Cuenta de usuario (opcional)", usuario), true);
    });
    await e.enPantalla(5, "elena", async (v) => {
      await v.pagina.reload();
      e.igual("la cuenta nueva aparece al recargar", await ofrece(v, "Cuenta de usuario (opcional)", usuario), true);
    });
  },
);

defecto(
  "BUG-023-C",
  "«Nuevo retiro» ofrece al integrante inscrito mientras la pantalla estaba oculta",
  [
    { cuenta: "elena", texto: "Abre «Nuevo retiro», elige el club y sale por el menú" },
    { cuenta: "elena", texto: "Vuelve cuando el club ya tiene otro integrante" },
    { cuenta: "elena", texto: "Vuelve a elegir el club" },
  ],
  async (e) => {
    const club = await crearClub(e, e.nombre("Club de ensayo BUG-023 C"));
    const primero = await crearIntegrante(e, club, "Bruno", "Aguirre Mora");
    const abrir = async (v: Ventana) => {
      await v.abrirDelMenu("Solicitudes de retiro");
      await v.navegar(v.enlace("Nuevo retiro", v.contenido));
      await v.campo("Club", v.contenido).waitFor();
    };
    await e.enPantalla(1, "elena", async (v) => {
      await abrir(v);
      await v.elegirQueEmpieza("Club", club.nombre);
      e.igual("el primer integrante aparece", await ofrece(v, "Estudiante", primero.apellidos), true);
      await v.abrirDelMenu("Clubes");
    });
    const segundo = await crearIntegrante(e, club, "Zoe", "Zurita Paz");
    await e.enPantalla(2, "elena", async (v) => {
      await abrir(v);
      e.igual("club elegido al volver", await v.campo("Club", v.contenido).inputValue(), String(club.id));
      e.igual("el integrante nuevo aparece al volver", await ofrece(v, "Estudiante", segundo.apellidos), true);
    });
    await e.enPantalla(3, "elena", async (v) => {
      await v.elegir("Club", "Elige un club");
      await v.elegirQueEmpieza("Club", club.nombre);
      e.igual("el integrante nuevo aparece al elegir otra vez", await ofrece(v, "Estudiante", segundo.apellidos), true);
    });
  },
);

defecto(
  "BUG-023-D",
  "«Nueva solicitud» ofrece al estudiante y el curso registrados mientras la pantalla estaba oculta",
  [
    { cuenta: "propia", texto: "Con un solo club, abre «Nueva solicitud» y sale por el menú" },
    { cuenta: "elena", texto: "Con varios clubes, abre «Nueva solicitud», elige el club y sale por el menú" },
    { cuenta: "propia", texto: "Vuelve cuando ya hay otro estudiante y otro curso" },
    { cuenta: "elena", texto: "Vuelve con el club ya elegido" },
    { cuenta: "propia", texto: "Recarga la página" },
  ],
  async (e) => {
    const cuenta = await crearCuenta(e, "ivan", e.usuario("iarboleda.bug023d"));
    const docente = await e.previo("elena", "POST", "/api/docentes", {
      cuerpo: { institucionId: await institucionDe(e), nombres: "Iván", apellidos: e.apellidos("Arboleda"), usuarioId: cuenta.id },
    });
    const club = await crearClub(e, e.nombre("Club de ensayo BUG-023 D"), { docenteId: docente.id ?? 0 });
    const abrir = async (v: Ventana) => {
      await v.abrirDelMenu("Solicitudes de inscripción");
      await v.navegar(v.enlace("Nueva solicitud", v.contenido));
      await v.campo("Estudiante", v.contenido).waitFor();
    };
    await e.enPantalla(1, cuenta, async (v) => {
      await v.ir("/portal");
      await abrir(v);
      e.igual("club elegido al abrir", await v.campo("Club", v.contenido).inputValue(), String(club.id));
      await v.abrirDelMenu("Estudiantes");
    });
    await e.enPantalla(2, "elena", async (v) => {
      await abrir(v);
      await v.elegirQueEmpieza("Club", club.nombre);
      await v.contenido.getByText("Solo aparecen estudiantes activos de la institución del club.").filter({ visible: true }).waitFor();
      await v.abrirDelMenu("Estudiantes");
    });
    const estudiante = await crearEstudiante(e, "Zulma", "Zambrano Paz");
    const curso = await crearCurso(e, club, e.nombre("Curso de ensayo BUG-023"));
    await e.enPantalla(3, cuenta, async (v) => {
      await abrir(v);
      e.igual(
        "estudiante y curso nuevos al volver",
        [await ofrece(v, "Estudiante", estudiante.apellidos), await ofrece(v, "Curso (opcional)", curso.nombre)],
        [true, true],
      );
    });
    await e.enPantalla(4, "elena", async (v) => {
      await abrir(v);
      e.igual("club elegido al volver", await v.campo("Club", v.contenido).inputValue(), String(club.id));
      e.igual(
        "estudiante y curso nuevos con el club ya elegido",
        [await ofrece(v, "Estudiante", estudiante.apellidos), await ofrece(v, "Curso (opcional)", curso.nombre)],
        [true, true],
      );
    });
    await e.enPantalla(5, cuenta, async (v) => {
      await v.pagina.reload();
      e.igual(
        "estudiante y curso nuevos al recargar",
        [await ofrece(v, "Estudiante", estudiante.apellidos), await ofrece(v, "Curso (opcional)", curso.nombre)],
        [true, true],
      );
    });
  },
);

defecto(
  "BUG-023-E",
  "Al volver se conservan el club y la institución que eligió la persona, con su propia lista",
  [
    { cuenta: "elena", texto: "Abre «Nuevo retiro» con un club propuesto, elige otro y sale por el menú" },
    { cuenta: "elena", texto: "Vuelve a la misma página" },
    { cuenta: "elena", texto: "Hace lo mismo en «Nueva solicitud»" },
    { cuenta: "marina", texto: "Elige una institución y su docente en «Nuevo club», sale y vuelve" },
  ],
  async (e) => {
    const propuesto = await crearClub(e, e.nombre("Club de ensayo BUG-023 E propuesto"));
    const elegido = await crearClub(e, e.nombre("Club de ensayo BUG-023 E elegido"));
    const delPropuesto = await crearIntegrante(e, propuesto, "Abel", "Abad Mora");
    const delElegido = await crearIntegrante(e, elegido, "Berta", "Bravo Luna");
    const cursoPropuesto = await crearCurso(e, propuesto, e.nombre("Curso BUG-023 E propuesto"));
    const cursoElegido = await crearCurso(e, elegido, e.nombre("Curso BUG-023 E elegido"));
    const opciones = async (v: Ventana, etiqueta: string, ...textos: string[]) => {
      await ofrece(v, etiqueta, textos[0] ?? "");
      const leidas = await v.campo(etiqueta, v.contenido).getByRole("option").allInnerTexts();
      return textos.map((texto) => leidas.some((leida) => leida.includes(texto)));
    };
    const volver = async (v: Ventana, ruta: string) => {
      await v.pagina.goBack();
      await v.pagina.waitForURL((direccion) => direccion.pathname === ruta);
      await v.campo("Club", v.contenido).waitFor();
      await v.pagina.waitForTimeout(1_500);
    };

    await e.enPantalla(1, "elena", async (v) => {
      await v.ir(`/portal/retiros/nuevo?club=${propuesto.id}`);
      e.igual("integrantes del club propuesto", await opciones(v, "Estudiante", delPropuesto.apellidos, delElegido.apellidos), [true, false]);
      await v.elegirQueEmpieza("Club", elegido.nombre);
      e.igual("integrantes del club elegido", await opciones(v, "Estudiante", delElegido.apellidos, delPropuesto.apellidos), [true, false]);
      await v.elegirQueEmpieza("Estudiante", delElegido.apellidos);
      await v.abrirDelMenu("Clubes");
    });
    await crearIntegrante(e, propuesto, "Carla", "Cedeño Rivas");
    await e.enPantalla(2, "elena", async (v) => {
      await volver(v, "/portal/retiros/nuevo");
      e.igual("club elegido al volver", await v.campo("Club", v.contenido).inputValue(), String(elegido.id));
      e.igual("integrantes al volver", await opciones(v, "Estudiante", delElegido.apellidos, delPropuesto.apellidos), [true, false]);
      e.igual("integrante elegido al volver", await v.campo("Estudiante", v.contenido).inputValue(), String(delElegido.inscripcionId));
    });
    await e.enPantalla(3, "elena", async (v) => {
      await v.ir(`/portal/solicitudes/nueva?club=${propuesto.id}`);
      e.igual("cursos del club propuesto", await opciones(v, "Curso (opcional)", cursoPropuesto.nombre, cursoElegido.nombre), [true, false]);
      await v.elegirQueEmpieza("Club", elegido.nombre);
      e.igual("cursos del club elegido", await opciones(v, "Curso (opcional)", cursoElegido.nombre, cursoPropuesto.nombre), [true, false]);
      await v.abrirDelMenu("Clubes");
      await volver(v, "/portal/solicitudes/nueva");
      e.igual("club elegido al volver a la solicitud", await v.campo("Club", v.contenido).inputValue(), String(elegido.id));
      e.igual("cursos al volver", await opciones(v, "Curso (opcional)", cursoElegido.nombre, cursoPropuesto.nombre), [true, false]);
    });
    const institucion = await nombreDeLaInstitucion(e);
    const apellidos = e.apellidos("Quiroz Bajaña");
    const docenteId = await crearDocente(e, apellidos);
    await e.enPantalla(4, "marina", async (v) => {
      await v.abrirDelMenu("Clubes");
      await v.navegar(v.enlace("Nuevo club", v.contenido));
      await v.elegir("Institución", institucion);
      e.igual("docente de la institución elegida", await ofrece(v, "Docente responsable", apellidos), true);
      await v.elegirQueEmpieza("Docente responsable", apellidos);
      await v.abrirDelMenu("Docentes");
      await v.pagina.goBack();
      await v.pagina.waitForURL((direccion) => direccion.pathname === "/portal/clubes/nuevo");
      await v.pagina.waitForTimeout(1_500);
      e.igual("institución elegida al volver", await v.campo("Institución", v.contenido).inputValue(), String(await institucionDe(e)));
      e.igual("docente elegido al volver", await v.campo("Docente responsable", v.contenido).inputValue(), String(docenteId));
    });
  },
);
