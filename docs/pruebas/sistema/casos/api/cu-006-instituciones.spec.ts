import { caso } from "../../apoyo/caso.ts";
import { amieLibre } from "../../apoyo/datos.ts";
import { ayer, hoy } from "../../apoyo/fechas.ts";

const EN_GUAYAQUIL = { provincia: "Guayas", canton: "Guayaquil" };

caso("CU-006-EE-1-PP-1", async (e) => {
  const codigoAmie = await amieLibre(e, "09H99821");
  const nombre = e.nombre("Unidad Educativa de Ensayo CP 006-1-1");

  const registro = await e.paso(1, "marina", "POST", "/api/instituciones", {
    cuerpo: { codigoAmie, nombre, zona: "Zona 8", ...EN_GUAYAQUIL, estadoAdhesion: "ADHERIDA", fechaAdhesion: ayer() },
  });
  const id = e.creado(registro, "/api/instituciones");

  const busqueda = await e.paso(2, "marina", "GET", "/api/instituciones", { consulta: { q: nombre } });
  e.igual("instituciones con ese nombre", busqueda.datos.totalElementos, 1);
  const encontrada = busqueda.datos.contenido?.[0];
  e.igual("número de la institución", encontrada?.id, id);
  e.igual("código AMIE", encontrada?.codigoAmie, codigoAmie);
  e.igual("estado de adhesión", encontrada?.estadoAdhesion, "ADHERIDA");
  e.igual("fecha de adhesión", encontrada?.fechaAdhesion, ayer());
  e.igual("zona, provincia y cantón", [encontrada?.zona, encontrada?.provincia, encontrada?.canton], ["Zona 8", "Guayas", "Guayaquil"]);

  const auditoria = await e.paso(3, "marina", "GET", "/api/auditoria", {
    consulta: { accion: "INSTITUCION_CREADA", entidadId: id },
  });
  e.auditoria(auditoria, "INSTITUCION_CREADA", "marina");

  const docentes = await e.consultar("marina", "GET", "/api/docentes", { consulta: { institucionId: id } });
  e.igual("docentes de la institución", docentes.datos.totalElementos, 0);
  const clubes = await e.consultar("marina", "GET", "/api/clubes", { consulta: { institucionId: id } });
  e.igual("clubes de la institución", clubes.datos.totalElementos, 0);
});

caso("CU-006-EE-1-PP-2", async (e) => {
  const nombre = e.nombre("Unidad Educativa de Ensayo CP 006-1-2");
  const previas = await e.previo("marina", "GET", "/api/instituciones", { consulta: { q: nombre } });
  e.exigir(previas.totalElementos === 0, `no existe ninguna institución llamada «${nombre}»`);

  const intentos = [
    { paso: 1, valor: "Con siete caracteres", codigoAmie: "09H9981" },
    { paso: 2, valor: "Con nueve caracteres", codigoAmie: "09H998111" },
    { paso: 3, valor: "Sin la letra", codigoAmie: "09999811" },
  ];
  for (const { paso, valor, codigoAmie } of intentos) {
    await e.variante(valor, async () => {
      const registro = await e.paso(paso, "marina", "POST", "/api/instituciones", {
        cuerpo: { codigoAmie, nombre, ...EN_GUAYAQUIL },
      });
      e.campoInvalido(registro, "codigoAmie", "Formato de AMIE inválido (ejemplo: 09H00001)");
    });
  }

  const busqueda = await e.paso(4, "marina", "GET", "/api/instituciones", { consulta: { q: nombre } });
  e.igual("instituciones guardadas", busqueda.datos.totalElementos, 0);
});

caso("CU-006-EE-2-PP-1", async (e) => {
  const codigoAmie = "09H99801";
  const nombre = e.nombre("Unidad Educativa de Ensayo CP 006-2-1");
  const previas = await e.previo("marina", "GET", "/api/instituciones", { consulta: { q: codigoAmie } });
  const practica = previas.contenido?.[0];
  e.exigir(
    previas.totalElementos === 1 && practica?.nombre === "Unidad Educativa Fiscal de Práctica 01",
    `la Práctica 01 tiene el código ${codigoAmie}`,
  );
  const deHoy = { accion: "INSTITUCION_CREADA", usuario: e.usuarioDe("marina"), desde: hoy(), hasta: hoy() };
  const registrosPrevios = await e.previo("marina", "GET", "/api/auditoria", { consulta: deHoy });

  const registro = await e.paso(1, "marina", "POST", "/api/instituciones", {
    cuerpo: { codigoAmie, nombre, ...EN_GUAYAQUIL },
  });
  e.mensaje(registro, "Ya existe una institución con el código AMIE 09H99801.");

  const porNombre = await e.paso(2, "marina", "GET", "/api/instituciones", { consulta: { q: nombre } });
  e.igual("instituciones guardadas", porNombre.datos.totalElementos, 0);

  const porCodigo = await e.paso(3, "marina", "GET", "/api/instituciones", { consulta: { q: codigoAmie } });
  e.igual("instituciones con el código", porCodigo.datos.contenido, [practica]);

  const registros = await e.consultar("marina", "GET", "/api/auditoria", { consulta: deHoy });
  e.igual("registros INSTITUCION_CREADA", registros.datos.totalElementos, registrosPrevios.totalElementos);
});
