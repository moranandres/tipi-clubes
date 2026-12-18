import type { Metadata } from "next";
import Link from "next/link";
import { DocumentoLegal, type SeccionLegal } from "@/components/legal/DocumentoLegal";
import { metadatosDePagina } from "@/lib/metadatos";
import { CORREO_SOPORTE } from "@/lib/proyecto";

export const metadata: Metadata = metadatosDePagina({
  titulo: "Términos de uso",
  descripcion:
    "Condiciones de uso del portal TIPI 3.0 y de la verificación pública de certificados de los clubes de robótica y programación de la Zona 8.",
  ruta: "/terminos",
});

const correo = <a href={`mailto:${CORREO_SOPORTE}`}>{CORREO_SOPORTE}</a>;

const SECCIONES: SeccionLegal[] = [
  {
    id: "servicio",
    titulo: "Qué es TIPI 3.0",
    contenido: (
      <p>
        TIPI 3.0 es el sistema web que gestiona los clubes de robótica y programación de las
        unidades educativas fiscales de la Zona 8 adheridas al proyecto de vinculación TIPI 3.0 de
        la Universidad Politécnica Salesiana, sede Guayaquil. Su uso es gratuito para las
        instituciones participantes.
      </p>
    ),
  },
  {
    id: "cuentas",
    titulo: "Quién puede usar el portal",
    contenido: (
      <>
        <p>
          No hay registro abierto. La administración crea las cuentas para el personal de las
          instituciones y de la coordinación, y asigna a cada una un rol y, cuando corresponde, una
          institución.
        </p>
        <ul>
          <li>Tu usuario y tu contraseña son personales; no los compartas.</li>
          <li>La primera contraseña es temporal y el sistema te pedirá cambiarla al entrar.</li>
          <li>
            Varios intentos fallidos detienen por unos minutos los intentos con esa cuenta desde esa
            conexión, o todos los intentos de esa conexión. Desde otra conexión puedes entrar con
            normalidad.
          </li>
          <li>Si crees que alguien usó tu cuenta, cambia tu contraseña y escribe a {correo}.</li>
        </ul>
      </>
    ),
  },
  {
    id: "uso",
    titulo: "Uso permitido",
    contenido: (
      <>
        <p>Al usar el portal te comprometes a:</p>
        <ul>
          <li>Registrar información verídica y solo de tu institución y de tus clubes.</li>
          <li>No intentar ver ni modificar datos de otras instituciones o de otros roles.</li>
          <li>
            No cargar fotografías de estudiantes identificables sin la autorización de uso de
            imagen otorgada por su representante.
          </li>
          <li>No subir archivos dañinos ni contenido ajeno a las actividades de los clubes.</li>
          <li>No automatizar consultas masivas al portal ni a la verificación pública.</li>
        </ul>
      </>
    ),
  },
  {
    id: "contenido",
    titulo: "Lo que cargas en el sistema",
    contenido: (
      <p>
        Quien carga una evidencia, una autorización o cualquier otro archivo responde por su
        veracidad y por contar con los permisos necesarios. Una evidencia puede retirarse del
        portal indicando el motivo, que queda registrado.
      </p>
    ),
  },
  {
    id: "certificados",
    titulo: "Certificados y verificación pública",
    contenido: (
      <>
        <p>
          Un certificado es válido mientras su código conste como vigente en{" "}
          <Link href="/verificar">la verificación pública</Link>. Si fue anulado, la consulta lo
          indica con su fecha de anulación.
        </p>
        <p>
          La comparación de la huella del PDF se hace en tu navegador: el archivo no se envía al
          servidor. Para evitar abusos, la verificación limita las consultas seguidas desde una
          misma conexión.
        </p>
      </>
    ),
  },
  {
    id: "registro",
    titulo: "Registro de actividad",
    contenido: (
      <p>
        Para proteger la información, el sistema registra quién hizo cada cambio importante, cuándo
        lo hizo y desde qué dirección IP. Ese registro solo lo consultan la administración y el rol de
        consulta, este último sin el detalle completo.
      </p>
    ),
  },
  {
    id: "disponibilidad",
    titulo: "Disponibilidad",
    contenido: (
      <p>
        TIPI 3.0 es un servicio académico. Procuramos que esté disponible y hacemos copias de
        seguridad, pero puede interrumpirse por mantenimiento o por fallas técnicas.
      </p>
    ),
  },
  {
    id: "privacidad",
    titulo: "Datos personales",
    contenido: (
      <p>
        El tratamiento de los datos personales se explica en la{" "}
        <Link href="/privacidad">política de privacidad</Link>.
      </p>
    ),
  },
  {
    id: "cambios",
    titulo: "Cambios y contacto",
    contenido: (
      <p>
        Si estos términos cambian, publicaremos la nueva versión en esta página con su fecha de
        vigencia. Para dudas o reportes, escribe a {correo}.
      </p>
    ),
  },
];

export default function PaginaTerminos() {
  return (
    <DocumentoLegal
      titulo="Términos de uso"
      presentacion={
        <p>
          Estas condiciones se aplican al portal TIPI 3.0 y a la verificación pública de
          certificados. Al usar el sitio, las aceptas.
        </p>
      }
      secciones={SECCIONES}
    />
  );
}
