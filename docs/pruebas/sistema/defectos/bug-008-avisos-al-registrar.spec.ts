import type { Caso } from "../apoyo/caso.ts";
import { crearCatalogo, crearClub, crearCurso, crearIntegrante } from "../apoyo/datos.ts";
import type { Ventana } from "../apoyo/portal/ventana.ts";
import { defecto, type PasoDeDefecto } from "./defecto.ts";

const PASOS = (registro: string): PasoDeDefecto[] => [
  { cuenta: "lucia", texto: registro },
  { cuenta: "lucia", texto: "Sale por el menú y vuelve al mismo detalle" },
  { cuenta: "lucia", texto: "Registra otra vez y recarga el detalle" },
];

function textoDelAviso(v: Ventana, aviso: string) {
  return v.contenido.getByText(aviso, { exact: true });
}

async function comprobarQueNoSeGuarda(e: Caso, v: Ventana, ...nombres: string[]): Promise<void> {
  const guardado = await v.pagina.evaluate(() => JSON.stringify([{ ...localStorage }, { ...sessionStorage }, document.cookie, history.state ?? null]));
  const cookies = JSON.stringify(await v.pagina.context().cookies());
  const direccion = decodeURIComponent(v.pagina.url());
  e.igual(
    "nombres en la dirección, las cookies o el almacenamiento",
    nombres.filter((nombre) => [guardado, cookies, direccion].some((texto) => texto.includes(nombre))),
    [],
  );
}

async function recorrer(
  e: Caso,
  lista: string,
  confirmacion: string,
  registrar: (v: Ventana, vez: number) => Promise<{ aviso: string; nombre: string }>,
): Promise<void> {
  let detalle = "";
  let primero = { aviso: "", nombre: "" };

  await e.enPantalla(1, "lucia", async (v) => {
    primero = await registrar(v, 1);
    await v.aviso(confirmacion);
    await v.aviso(primero.aviso);
    e.igual("veces que aparece el aviso", await textoDelAviso(v, primero.aviso).filter({ visible: true }).count(), 1);
    await comprobarQueNoSeGuarda(e, v, primero.nombre);
    detalle = new URL(v.pagina.url()).pathname;
  });

  await e.enPantalla(2, "lucia", async (v) => {
    await v.abrirDelMenu(lista);
    await v.navegarEnLaLista(v.contenido.locator(`a[href="${detalle}"]`).filter({ visible: true }).first());
    await v.noMuestra("aviso al volver por el menú", textoDelAviso(v, primero.aviso));
    await v.pagina.goBack();
    await v.pagina.goBack();
    await v.pagina.waitForURL((direccion) => direccion.pathname === detalle);
    await v.muestra("detalle al retroceder", v.contenido.getByText(confirmacion, { exact: true }));
    await v.noMuestra("aviso al retroceder", textoDelAviso(v, primero.aviso));
  });

  await e.enPantalla(3, "lucia", async (v) => {
    const segundo = await registrar(v, 2);
    await v.aviso(segundo.aviso);
    await v.pagina.reload();
    await v.muestra("detalle al recargar", v.contenido.getByText(confirmacion, { exact: true }));
    await v.noMuestra("aviso al recargar", textoDelAviso(v, segundo.aviso));
  });
}

defecto("BUG-008-A", "Los avisos del retiro se ven una vez en el detalle", PASOS("Registra un retiro de un estudiante con un curso activo"), async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo BUG-008-A"));
  const curso = await crearCurso(e, club, e.nombre("Curso de ensayo BUG-008-A"));
  const integrantes = [
    await crearIntegrante(e, club, "Damaris", "Vélez Macías", curso),
    await crearIntegrante(e, club, "Emilio", "Villón Rosales", curso),
  ];

  await recorrer(e, "Solicitudes de retiro", "La solicitud de retiro se registró y queda pendiente de resolución.", async (v, vez) => {
    const integrante = integrantes[vez - 1];
    await v.abrirDelMenu("Solicitudes de retiro");
    await v.navegar(v.enlace("Nuevo retiro", v.contenido));
    const formulario = v.pagina.getByRole("form", { name: "Datos de la nueva solicitud de retiro" });
    await v.elegir(v.campo("Club", formulario), club.nombre);
    await formulario.getByText("Solo aparecen los integrantes activos del club.").waitFor();
    await v.elegirQueEmpieza(v.campo("Estudiante", formulario), `${integrante?.apellidos} ${integrante?.nombres}`);
    await v.escribir(v.campo("Motivo del retiro", formulario), "Cambio de domicilio de la familia");
    await v.pulsar(v.boton("Registrar retiro", formulario));
    await v.pagina.waitForURL(/\/portal\/retiros\/\d+/);
    return { aviso: `Al aprobarse el retiro también se cerrarán sus inscripciones en 1 curso del club: «${curso.nombre}».`, nombre: curso.nombre };
  });
});

defecto("BUG-008-B", "Los avisos de la participación se ven una vez en el detalle", PASOS("Registra una participación en equipo"), async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo BUG-008-B"));
  const integrantes = [await crearIntegrante(e, club, "Fabiola", "Tumbaco Reyes"), await crearIntegrante(e, club, "Gonzalo", "Triviño Lino")];
  const competencia = e.nombre("Competencia de ensayo BUG-008-B");
  const edicion = e.nombre("Edición BUG-008-B");
  await crearCatalogo(e, competencia, edicion);
  const equipo = "Circuito Once";

  await recorrer(
    e,
    "Competencias",
    "La participación quedó registrada. Completa el puesto o el reconocimiento cuando se conozcan los resultados.",
    async (v, vez) => {
      const integrante = integrantes[vez - 1];
      await v.abrirDelMenu("Competencias");
      await v.navegar(v.enlace("Registrar participación", v.contenido));
      const formulario = v.pagina.getByRole("form", { name: "Datos de la participación" });
      await v.elegir(v.campo("Club", formulario), club.nombre);
      await v.elegirQueEmpieza(v.campo("Integrante", formulario), `${integrante?.apellidos} ${integrante?.nombres}`);
      await v.elegir(v.campo("Competencia", formulario), competencia);
      await v.elegirQueEmpieza(v.campo("Edición", formulario), edicion);
      await v.elegirQueEmpieza(v.campo("Categoría", formulario), "Seguidor de línea");
      await v.escribir(v.campo("Equipo (opcional)", formulario), equipo);
      await v.pulsar(v.boton("Registrar participación", formulario));
      await v.pagina.waitForURL(/\/portal\/competencias\/\d+/);
      return {
        aviso:
          vez === 1
            ? `El equipo «${equipo}» queda registrado con su primer integrante en esta categoría.`
            : `El equipo «${equipo}» tiene ahora 2 integrantes registrados en esta categoría.`,
        nombre: equipo,
      };
    },
  );
});
