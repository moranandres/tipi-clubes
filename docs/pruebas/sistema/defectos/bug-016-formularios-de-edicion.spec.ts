import { archivoDeMuestra } from "../apoyo/archivos.ts";
import {
  crearClub,
  crearCuenta,
  crearEjecutada,
  crearEstudiante,
  crearEvidencia,
  crearIntegrantes,
  crearProyecto,
  cuerpoDelClub,
  institucionDe,
  otorgarAutorizacion,
  REPRESENTANTE,
} from "../apoyo/datos.ts";
import { hoy } from "../apoyo/fechas.ts";
import type { Ventana } from "../apoyo/portal/ventana.ts";
import { defecto } from "./defecto.ts";

const AVISO = "Estos datos cambiaron mientras editabas. Tus cambios sin guardar se conservan; revísalos antes de guardar.";

async function valoresDe(v: Ventana, ...etiquetas: string[]): Promise<string[]> {
  const leidos: string[] = [];
  for (const etiqueta of etiquetas) {
    leidos.push(await v.campo(etiqueta, v.contenido).inputValue());
  }
  return leidos;
}

async function sinAviso(v: Ventana): Promise<void> {
  await v.noMuestra("aviso de cambio ajeno", v.contenido.getByText(AVISO, { exact: true }));
}

async function conAviso(v: Ventana): Promise<void> {
  await v.aviso(AVISO, v.contenido.getByRole("status"));
}

async function guardar(v: Ventana, esperado: string): Promise<void> {
  await v.pulsar(v.boton("Guardar cambios", v.contenido).filter({ visible: true }).first());
  await v.aviso(esperado);
  await v.quieta();
}

defecto(
  "BUG-016-A",
  "La ficha del club toma lo guardado por otra sesión al volver por el menú",
  [
    { cuenta: "elena", texto: "Abre el club y sale por el menú" },
    { cuenta: "elena", texto: "Vuelve cuando otra sesión cambió el lugar, cambia el objetivo y guarda" },
    { cuenta: "elena", texto: "Cambia el lugar sin guardar y sale por el menú" },
    { cuenta: "elena", texto: "Vuelve cuando otra sesión cambió el mismo lugar y el cupo" },
    { cuenta: "elena", texto: "Guarda su lugar, sale y vuelve por el menú" },
  ],
  async (e) => {
    const club = await crearClub(e, e.nombre("Club de ensayo BUG-016"));
    const abrir = async (v: Ventana) => {
      await v.abrirDelMenu("Clubes");
      await v.navegarEnLaLista(v.enlace(`Gestionar el club ${club.nombre}`));
      await v.campo("Lugar", v.contenido).waitFor();
    };
    const cambiar = (cambios: Parameters<typeof cuerpoDelClub>[1]) =>
      e.previo("elena", "PUT", "/api/clubes/{id}", { ruta: { id: club.id }, cuerpo: cuerpoDelClub(club, cambios) });
    const guardado = async () => {
      const { datos } = await e.consultar("elena", "GET", "/api/clubes/{id}", { ruta: { id: club.id } });
      return [datos.objetivo, datos.lugar, datos.cupoMaximo];
    };

    await e.enPantalla(1, "elena", async (v) => {
      await abrir(v);
      e.igual("lugar al abrir", await valoresDe(v, "Lugar"), ["Laboratorio"]);
      await v.abrirDelMenu("Clubes");
    });

    await cambiar({ lugar: "Biblioteca" });

    await e.enPantalla(2, "elena", async (v) => {
      await abrir(v);
      e.igual("lugar al volver", await valoresDe(v, "Lugar"), ["Biblioteca"]);
      await sinAviso(v);
      await v.escribir("Objetivo", "  Programar   robots  ");
      await guardar(v, "Los cambios del club se guardaron.");
      await sinAviso(v);
    });
    e.igual("objetivo, lugar y cupo guardados", await guardado(), ["Programar   robots", "Biblioteca", 25]);

    await e.enPantalla(3, "elena", async (v) => {
      await v.escribir("Lugar", "Patio cubierto");
      await v.abrirDelMenu("Clubes");
    });

    await cambiar({ objetivo: "Programar robots", lugar: "Aula 12", cupoMaximo: 18 });

    await e.enPantalla(4, "elena", async (v) => {
      await abrir(v);
      e.igual("objetivo, lugar y cupo al volver", await valoresDe(v, "Objetivo", "Lugar", "Cupo máximo"), ["Programar robots", "Patio cubierto", "18"]);
      await conAviso(v);
    });

    await e.enPantalla(5, "elena", async (v) => {
      await guardar(v, "Los cambios del club se guardaron.");
      await sinAviso(v);
      await v.abrirDelMenu("Clubes");
      await abrir(v);
      e.igual("lugar al volver", await valoresDe(v, "Lugar"), ["Patio cubierto"]);
      await sinAviso(v);
    });
    e.igual("objetivo, lugar y cupo guardados", await guardado(), ["Programar robots", "Patio cubierto", 18]);
  },
  4,
);

defecto(
  "BUG-016-B",
  "La ficha del estudiante toma lo guardado por otra sesión al volver por el menú",
  [
    { cuenta: "lucia", texto: "Abre la ficha y sale por el menú" },
    { cuenta: "lucia", texto: "Vuelve cuando otra sesión cambió el curso, cambia los nombres y guarda" },
  ],
  async (e) => {
    const estudiante = await crearEstudiante(e, "Zoila", "Zúñiga Zurita");
    const abrir = async (v: Ventana) => {
      await v.abrirDelMenu("Estudiantes");
      await v.navegarEnLaLista(v.enlace(`Ver ficha de ${estudiante.apellidos} ${estudiante.nombres}`));
      await v.campo("Curso educativo", v.contenido).waitFor();
    };

    await e.enPantalla(1, "lucia", async (v) => {
      await abrir(v);
      e.igual("curso al abrir", await valoresDe(v, "Curso educativo"), ["EGB_10"]);
      await v.abrirDelMenu("Estudiantes");
    });

    await e.previo("elena", "PUT", "/api/estudiantes/{id}", {
      ruta: { id: estudiante.id },
      cuerpo: { nombres: estudiante.nombres, apellidos: estudiante.apellidos, curso: "BGU_1" },
    });

    await e.enPantalla(2, "lucia", async (v) => {
      await abrir(v);
      e.igual("curso al volver", await valoresDe(v, "Curso educativo"), ["BGU_1"]);
      await v.escribir("Nombres", "  Zoila   Marcela ");
      await guardar(v, "Los datos del estudiante se guardaron.");
      e.igual("nombres después de guardar", await valoresDe(v, "Nombres"), ["Zoila Marcela"]);
      await sinAviso(v);
    });

    const { datos } = await e.consultar("lucia", "GET", "/api/estudiantes/{id}", { ruta: { id: estudiante.id } });
    e.igual("nombres y curso guardados", [datos.nombres, datos.curso], ["Zoila Marcela", "BGU_1"]);
  },
);

defecto(
  "BUG-016-C",
  "La autorización toma lo guardado por otra sesión y no mezcla los datos de dos representantes",
  [
    { cuenta: "lucia", texto: "Abre la autorización y sale por el menú" },
    { cuenta: "lucia", texto: "Vuelve cuando otra sesión cambió de representante, cambia el correo y guarda" },
    { cuenta: "lucia", texto: "Cambia los nombres sin guardar y sale por el menú" },
    { cuenta: "lucia", texto: "Vuelve cuando otra sesión cambió los apellidos" },
  ],
  async (e) => {
    const estudiante = await crearEstudiante(e, "Yadira", "Zapata Zúñiga");
    await otorgarAutorizacion(e, estudiante.id, "PARTICIPACION");
    const ruta = { estudianteId: estudiante.id, tipo: "PARTICIPACION" as const };
    const abrir = async (v: Ventana) => {
      await v.abrirDelMenu("Autorizaciones");
      await v.navegarEnLaLista(v.enlace(`Gestionar la autorización de participación de ${estudiante.apellidos} ${estudiante.nombres}`));
      await v.campo("Apellidos", v.contenido).waitFor();
    };
    const cambiar = (representante: Partial<typeof REPRESENTANTE>) =>
      e.previo("elena", "PUT", "/api/estudiantes/{estudianteId}/autorizaciones/{tipo}", {
        ruta,
        cuerpo: { estado: "OTORGADA", fechaRegistro: hoy(), representante: { ...REPRESENTANTE, ...representante } },
      });
    const identidad = ["Nombres", "Apellidos", "Parentesco"];

    await e.enPantalla(1, "lucia", async (v) => {
      await abrir(v);
      e.igual("representante al abrir", await valoresDe(v, ...identidad), ["Rosa", "Vera Mora", "MADRE"]);
      await v.abrirDelMenu("Autorizaciones");
    });

    await cambiar({ nombres: "Hugo", apellidos: "Zapata León", parentesco: "PADRE" });

    await e.enPantalla(2, "lucia", async (v) => {
      await abrir(v);
      e.igual("representante al volver", await valoresDe(v, ...identidad), ["Hugo", "Zapata León", "PADRE"]);
      await v.escribir("Correo (opcional)", "Hugo.Zapata@Practica.tipi.test");
      await v.pulsar(v.boton("Guardar autorización", v.contenido));
      await v.boton("Guardar autorización", v.contenido).waitFor();
      await v.quieta();
      await v.muestra("resultado del guardado", v.contenido.getByRole("status").filter({ hasText: /autorizaci/i, visible: true }));
      e.igual("correo después de guardar", await valoresDe(v, "Correo (opcional)"), ["hugo.zapata@practica.tipi.test"]);
      await sinAviso(v);
    });

    const { datos } = await e.consultar("lucia", "GET", "/api/estudiantes/{estudianteId}/autorizaciones", { ruta: { estudianteId: estudiante.id } });
    const representante = datos.find(({ tipo }) => tipo === "PARTICIPACION")?.representante;
    e.igual(
      "representante guardado",
      [representante?.nombres, representante?.apellidos, representante?.parentesco, representante?.correo],
      ["Hugo", "Zapata León", "PADRE", "hugo.zapata@practica.tipi.test"],
    );

    await e.enPantalla(3, "lucia", async (v) => {
      await v.escribir("Nombres", "Hugo Andrés");
      await v.abrirDelMenu("Autorizaciones");
    });

    await cambiar({ nombres: "Rosa", apellidos: "Vera Mora", parentesco: "MADRE" });

    await e.enPantalla(4, "lucia", async (v) => {
      await abrir(v);
      e.igual("representante al volver", await valoresDe(v, ...identidad), ["Hugo Andrés", "Zapata León", "PADRE"]);
      await conAviso(v);
    });
  },
  4,
);

defecto(
  "BUG-016-D",
  "El rol y la institución de una cuenta se actualizan juntos al volver por el menú",
  [
    { cuenta: "marina", texto: "Abre la cuenta y sale por el menú" },
    { cuenta: "marina", texto: "Vuelve cuando otra sesión cambió el rol y la institución, cambia los nombres y guarda" },
    { cuenta: "marina", texto: "Cambia el rol sin guardar y sale por el menú" },
    { cuenta: "marina", texto: "Vuelve cuando otra sesión cambió la institución" },
  ],
  async (e) => {
    const [propia, otra] = [await institucionDe(e, "elena"), await institucionDe(e, "oscar")];
    const usuario = e.usuario("zz.bug016");
    const cuenta = await crearCuenta(e, "diego", usuario);
    const abrir = async (v: Ventana) => {
      await v.abrirDelMenu("Usuarios");
      await v.navegarEnLaLista(v.fila(usuario).getByRole("link", { name: /^Gestionar la cuenta de / }));
      await v.campo("Rol", v.contenido).waitFor();
    };
    const cambiar = (rolCodigo: string, institucionId?: number) =>
      e.previo("marina", "PUT", "/api/usuarios/{id}", {
        ruta: { id: cuenta.id },
        cuerpo: { nombres: cuenta.nombres, apellidos: cuenta.apellidos, email: cuenta.email, rolCodigo, ...(institucionId ? { institucionId } : {}) },
      });

    await e.enPantalla(1, "marina", async (v) => {
      await abrir(v);
      e.igual("rol al abrir", await valoresDe(v, "Rol"), ["CONSULTA"]);
      await v.abrirDelMenu("Usuarios");
    });

    await cambiar("RESP_INSTITUCIONAL", otra);

    await e.enPantalla(2, "marina", async (v) => {
      await abrir(v);
      e.igual("rol al volver", await valoresDe(v, "Rol"), ["RESP_INSTITUCIONAL"]);
      await v.muestra("institución de la cuenta", v.campo("Institución", v.contenido));
      e.igual("institución al volver", await valoresDe(v, "Institución"), [String(otra)]);
      await v.escribir("Nombres", "Diego Armando");
      await guardar(v, "Los datos de la cuenta se guardaron.");
      await sinAviso(v);
    });

    const { datos } = await e.consultar("marina", "GET", "/api/usuarios/{id}", { ruta: { id: cuenta.id } });
    e.igual("nombres, rol e institución guardados", [datos.nombres, datos.rol, datos.institucionId], ["Diego Armando", "RESP_INSTITUCIONAL", otra]);

    await e.enPantalla(3, "marina", async (v) => {
      await v.elegir(v.campo("Rol", v.contenido), "Docente coordinador");
      await v.abrirDelMenu("Usuarios");
    });

    await cambiar("RESP_INSTITUCIONAL", propia);

    await e.enPantalla(4, "marina", async (v) => {
      await abrir(v);
      e.igual("rol e institución al volver", await valoresDe(v, "Rol", "Institución"), ["DOCENTE", String(otra)]);
      e.igual("nombres al volver", await valoresDe(v, "Nombres"), [cuenta.nombres]);
      await conAviso(v);
    });
  },
  4,
);

defecto(
  "BUG-016-E",
  "Los integrantes de un proyecto se actualizan y un registro sin terminar no se pierde",
  [
    { cuenta: "lucia", texto: "Abre el proyecto y sale por el menú" },
    { cuenta: "lucia", texto: "Vuelve cuando otra sesión agregó a un integrante, cambia el objetivo y guarda" },
    { cuenta: "lucia", texto: "Empieza a registrar un estudiante, sale por el menú y vuelve" },
  ],
  async (e) => {
    const club = await crearClub(e, e.nombre("Club de proyectos BUG-016"));
    const integrantes = await crearIntegrantes(e, club, [
      ["Xiomara", "Quinde Baque"],
      ["Wilmer", "Tigrero Suárez"],
    ]);
    const titulo = e.nombre("Proyecto de ensayo BUG-016");
    const id = await crearProyecto(e, club, titulo, integrantes.slice(0, 1));
    const { datos: proyecto } = await e.consultar("lucia", "GET", "/api/proyectos/{id}", { ruta: { id } });
    const abrir = async (v: Ventana) => {
      await v.abrirDelMenu("Proyectos de estudiantes");
      await v.navegarEnLaLista(v.enlace(`Ver proyecto ${titulo}`));
      await v.campo("Objetivo", v.contenido).waitFor();
    };
    const marcados = (v: Ventana) => v.pagina.getByRole("form", { name: "Datos del proyecto" }).getByRole("checkbox", { checked: true }).count();

    await e.enPantalla(1, "lucia", async (v) => {
      await abrir(v);
      e.igual("integrantes marcados al abrir", await marcados(v), 1);
      await v.abrirDelMenu("Proyectos de estudiantes");
    });

    await e.previo("elena", "PUT", "/api/proyectos/{id}", {
      ruta: { id },
      cuerpo: {
        titulo,
        objetivo: proyecto.objetivo ?? "",
        tipo: "PROTOTIPO",
        docenteId: proyecto.docenteId ?? 0,
        fechaInicio: proyecto.fechaInicio ?? hoy(),
        estudianteIds: integrantes.map((integrante) => integrante.id),
      },
    });

    await e.enPantalla(2, "lucia", async (v) => {
      await abrir(v);
      e.igual("integrantes marcados al volver", await marcados(v), 2);
      await v.escribir("Objetivo", "Clasificar piezas por color");
      await guardar(v, "Los datos del proyecto se guardaron.");
      await sinAviso(v);
    });

    const { datos } = await e.consultar("lucia", "GET", "/api/proyectos/{id}", { ruta: { id } });
    e.igual("objetivo e integrantes guardados", [datos.objetivo, datos.integrantes?.length], ["Clasificar piezas por color", 2]);

    await e.enPantalla(3, "lucia", async (v) => {
      const abrirRegistro = async () => {
        await v.abrirDelMenu("Estudiantes");
        await v.navegar(v.enlace("Nuevo estudiante", v.contenido));
        await v.campo("Nombres", v.contenido).waitFor();
      };
      await abrirRegistro();
      await v.escribir("Nombres", "Valentina");
      await abrirRegistro();
      e.igual("nombres sin guardar", await valoresDe(v, "Nombres"), ["Valentina"]);
      await sinAviso(v);
    });
  },
  5,
);

defecto(
  "BUG-016-F",
  "La edición de una evidencia que se cerró sin guardar no deja un aviso equivocado",
  [
    { cuenta: "lucia", texto: "Cambia el título de una evidencia y sale por el menú sin guardar" },
    { cuenta: "lucia", texto: "Vuelve cuando otra sesión cambió ese título y abre la edición" },
    { cuenta: "lucia", texto: "Cambia el título y pulsa «Volver»" },
    { cuenta: "lucia", texto: "Sale y vuelve por el menú cuando otra sesión cambió ese título" },
    { cuenta: "lucia", texto: "Cambia el título y, con la edición abierta, guarda la otra evidencia" },
  ],
  async (e) => {
    const club = await crearClub(e, e.nombre("Club de evidencias BUG-016"));
    const tema = e.nombre("Sesión de evidencias BUG-016");
    const { id: actividadId } = await crearEjecutada(e, club, tema);
    const fija = "Robot en la pista";
    const crear = async (titulo: string, archivo: "foto-taller.jpg" | "prototipo.png") => {
      const { id } = await crearEvidencia(
        e,
        actividadId,
        { tipo: "FOTOGRAFIA", titulo, descripcion: "Práctica del club", sinEstudiantesIdentificables: true },
        archivoDeMuestra(archivo),
      );
      return id ?? 0;
    };
    const id = await crear("Robot en el taller", "foto-taller.jpg");
    await crear(fija, "prototipo.png");
    const cambiar = (titulo: string) =>
      e.previo("elena", "PUT", "/api/evidencias/{id}", {
        ruta: { id },
        cuerpo: { titulo, descripcion: "Práctica del club", fechaEvidencia: hoy(), sinEstudiantesIdentificables: true },
      });
    const tarjeta = (v: Ventana, titulo: string) => v.pagina.getByRole("article", { name: titulo, exact: true }).filter({ visible: true });
    const enEdicion = (v: Ventana, titulo: string) => v.campo("Título", tarjeta(v, titulo));
    const abrir = async (v: Ventana) => {
      await v.abrirDelMenu("Evidencias");
      await v.navegarEnLaLista(v.enlace(tema, tarjeta(v, fija)));
      await tarjeta(v, fija).waitFor();
      await v.quieta();
    };
    const editar = async (v: Ventana, titulo: string) => {
      await v.pulsar(v.boton(`Editar ${titulo}`));
      await enEdicion(v, titulo).waitFor();
    };

    await e.enPantalla(1, "lucia", async (v) => {
      await abrir(v);
      await editar(v, "Robot en el taller");
      await v.escribir(enEdicion(v, "Robot en el taller"), "Robot sin guardar");
      await v.abrirDelMenu("Evidencias");
    });

    await cambiar("Robot armado");

    await e.enPantalla(2, "lucia", async (v) => {
      await abrir(v);
      await v.muestra("tarjeta con el título nuevo", tarjeta(v, "Robot armado"));
      await sinAviso(v);
      await editar(v, "Robot armado");
      e.igual("título en la edición", await enEdicion(v, "Robot armado").inputValue(), "Robot armado");
      await sinAviso(v);
    });

    await e.enPantalla(3, "lucia", async (v) => {
      await v.escribir(enEdicion(v, "Robot armado"), "Robot sin guardar");
      await v.pulsar(v.boton("Volver", tarjeta(v, "Robot armado")));
      await v.boton("Editar Robot armado").waitFor();
    });

    await cambiar("Robot terminado");

    await e.enPantalla(4, "lucia", async (v) => {
      await abrir(v);
      await v.muestra("tarjeta con el título nuevo", tarjeta(v, "Robot terminado"));
      await sinAviso(v);
    });

    await e.enPantalla(5, "lucia", async (v) => {
      await editar(v, "Robot terminado");
      await v.escribir(enEdicion(v, "Robot terminado"), "Robot sin guardar");
      await cambiar("Robot en exhibición");
      await v.pulsar(v.boton(`Editar ${fija}`));
      await v.pulsar(v.boton("Guardar cambios", tarjeta(v, fija)));
      await conAviso(v);
      e.igual("título sin guardar", await enEdicion(v, "Robot en exhibición").inputValue(), "Robot sin guardar");
      await v.pulsar(v.boton("Volver", tarjeta(v, "Robot en exhibición")));
      await v.boton("Editar Robot en exhibición").waitFor();
      await sinAviso(v);
    });
  },
  4,
);
