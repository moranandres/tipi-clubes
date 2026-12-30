import { crearClub, crearCurso, crearIntegrante, pedirRetiro } from "../apoyo/datos.ts";
import type { Ventana } from "../apoyo/portal/ventana.ts";
import { defecto } from "./defecto.ts";

const CONFIRMACION = "El retiro se aprobó. El estudiante salió del club y su cupo quedó libre.";
const LISTA = "Solicitudes de retiro";

defecto(
  "BUG-021",
  "Los avisos de los cupos se ven una vez al aprobar un retiro",
  [
    { cuenta: "elena", texto: "Aprueba el retiro de un estudiante con un curso activo" },
    { cuenta: "elena", texto: "Sale por el menú, vuelve al mismo detalle y retrocede" },
    { cuenta: "elena", texto: "Aprueba otro retiro y recarga el detalle" },
  ],
  async (e) => {
    const club = await crearClub(e, e.nombre("Club de ensayo BUG-021"));
    const curso = await crearCurso(e, club, e.nombre("Curso de ensayo BUG-021"));
    const retiros = [
      await pedirRetiro(e, "lucia", await crearIntegrante(e, club, "Noelia", "Yagual Tomalá", curso)),
      await pedirRetiro(e, "lucia", await crearIntegrante(e, club, "Omar", "Zurita Lindao", curso)),
    ];
    const avisos = (v: Ventana) => [`Se liberó un cupo en el club «${club.nombre}»`, `Se liberó un cupo en el curso «${curso.nombre}»`].map((texto) => v.contenido.getByRole("status").getByText(texto));
    const cuantos = async (v: Ventana) => Promise.all(avisos(v).map((aviso) => aviso.filter({ visible: true }).count()));
    const aprobar = async (v: Ventana, id: number | undefined) => {
      const ruta = `/portal/retiros/${id}`;
      await v.abrirDelMenu(LISTA);
      await v.navegarEnLaLista(v.contenido.locator(`a[href="${ruta}"]`).filter({ visible: true }).first());
      await v.pulsar(v.boton("Aprobar retiro"));
      await v.pagina.waitForURL((direccion) => direccion.pathname === ruta && direccion.search === "?aviso=aprobado");
      await v.aviso(CONFIRMACION);
      return ruta;
    };
    let detalle = "";

    await e.enPantalla(1, "elena", async (v) => {
      detalle = await aprobar(v, retiros[0]);
      e.igual("veces que se ve cada aviso", await cuantos(v), [1, 1]);
      e.igual("dirección del detalle", new URL(v.pagina.url()).search, "?aviso=aprobado");
    });

    await e.enPantalla(2, "elena", async (v) => {
      await v.abrirDelMenu(LISTA);
      await v.navegarEnLaLista(v.contenido.locator(`a[href="${detalle}"]`).filter({ visible: true }).first());
      e.igual("avisos al volver por el menú", await cuantos(v), [0, 0]);
      await v.pagina.goBack();
      await v.pagina.goBack();
      await v.pagina.waitForURL((direccion) => direccion.pathname === detalle);
      await v.muestra("detalle al retroceder", v.contenido.getByText(CONFIRMACION, { exact: true }));
      e.igual("avisos al retroceder", await cuantos(v), [0, 0]);
    });

    await e.enPantalla(3, "elena", async (v) => {
      await aprobar(v, retiros[1]);
      e.igual("veces que se ve cada aviso la segunda vez", await cuantos(v), [1, 1]);
      await v.pagina.reload();
      await v.muestra("detalle al recargar", v.contenido.getByText(CONFIRMACION, { exact: true }));
      e.igual("avisos al recargar", await cuantos(v), [0, 0]);
    });
  },
);
