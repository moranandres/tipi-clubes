import { caso } from "../../apoyo/caso.ts";
import { crearClub, crearIntegrante, crearProyecto } from "../../apoyo/datos.ts";
import { hoy } from "../../apoyo/fechas.ts";

caso("CU-022-EE-1-PP-1", async (e) => {
  const club = await crearClub(e, e.nombre("Club de ensayo CP 022-1-1"));
  const integrante = await crearIntegrante(e, club, "Kiara", "Macías Cañarte");
  const titulo = e.nombre("Proyecto de ensayo CP 022-1-1");
  const proyectoId = await crearProyecto(e, club, titulo, [integrante]);
  let avanceId = 0;

  await e.enPantalla(1, "lucia", async (v) => {
    await v.abrirDelMenu("Avances y resultados");
    await v.navegar(v.enlace("Registrar avance", v.contenido));
  });

  await e.enPantalla(2, "lucia", async (v) => {
    const formulario = v.pagina.getByRole("form", { name: "Datos del nuevo avance" });
    await v.elegir(v.campo("Club", formulario), club.nombre);
    await v.elegir(v.campo("Alcance", formulario), "De un proyecto");
    await v.elegirQueEmpieza(v.campo("Proyecto", formulario), titulo);
    await v.escribir(v.campo("Fecha (opcional)", formulario), hoy());
    await v.escribir(v.campo("Porcentaje de avance", formulario), "40");
    await v.escribir(v.campo("Resultados obtenidos", formulario), "Montaje del sensor de color");
    await v.escribir(v.campo("Dificultades (opcional)", formulario), "La luz cambia la lectura");
    await e.laApiResponde("POST", "/api/avances", () => v.pulsar(v.boton("Registrar avance", formulario)));
    await v.pagina.waitForURL(/\/portal\/avances\/\d+/);
    await v.avisoQueEmpieza("El avance quedó registrado.");
    avanceId = Number(/avances\/(\d+)/.exec(v.pagina.url())?.[1]);
  });

  const { datos } = await e.paso(3, "lucia", "GET", "/api/proyectos/{id}", { ruta: { id: proyectoId } });
  e.igual("porcentaje y avances", [datos.porcentajeAvance, datos.avancesRegistrados], [40, 1]);
  const { datos: avance } = await e.consultar("lucia", "GET", "/api/avances/{id}", { ruta: { id: avanceId } });
  e.igual(
    "avance guardado",
    [avance.proyectoId, avance.fecha, avance.porcentajeAvance, avance.resultados, avance.dificultades],
    [proyectoId, hoy(), 40, "Montaje del sensor de color", "La luz cambia la lectura"],
  );

  const auditoria = await e.paso(4, "marina", "GET", "/api/auditoria", { consulta: { accion: "AVANCE_REGISTRADO", entidadId: avanceId } });
  e.auditoriaDelPortal(auditoria, "AVANCE_REGISTRADO", "lucia");
});
