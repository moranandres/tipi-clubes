import { caso } from "../../apoyo/caso.ts";

caso("CU-001-EE-1-PP-15", async (e) => {
  e.dejarPendiente(
    "Este caso revisa producción y los guiones solo usan el ensayo. Andrés lo ejecuta con comprobar-https.ps1, que recibe la dirección, y con la consulta SQL que ese script muestra para el servidor.",
  );
});
