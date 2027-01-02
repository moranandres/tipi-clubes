import type { Metadata } from "next";
import Link from "next/link";
import { DocumentoLegal, type SeccionLegal } from "@/components/legal/DocumentoLegal";
import { RESPONSABLE_DEL_TRATAMIENTO } from "@/lib/legal";
import { metadatosDePagina } from "@/lib/metadatos";
import { CORREO_SOPORTE } from "@/lib/proyecto";

export const metadata: Metadata = metadatosDePagina({
  titulo: "Política de privacidad",
  descripcion:
    "Cómo TIPI 3.0 trata los datos de estudiantes, representantes, docentes y usuarios de los clubes, y cómo ejercer tus derechos según la LOPDP.",
  ruta: "/privacidad",
});

const correo = <a href={`mailto:${CORREO_SOPORTE}`}>{CORREO_SOPORTE}</a>;

const SECCIONES: SeccionLegal[] = [
  {
    id: "responsable",
    titulo: "Responsable del tratamiento",
    contenido: (
      <>
        <p>{RESPONSABLE_DEL_TRATAMIENTO}.</p>
        <p>
          Para cualquier pregunta sobre tus datos o para ejercer tus derechos, escribe a {correo}.
        </p>
      </>
    ),
  },
  {
    id: "datos",
    titulo: "Qué datos tratamos",
    contenido: (
      <>
        <p>Solo registramos los datos necesarios para gestionar los clubes:</p>
        <ul>
          <li>
            <strong>Estudiantes:</strong> nombres, apellidos, código interno (EST-), institución y
            curso; sus inscripciones en clubes y cursos, la asistencia a las sesiones, los avances
            y resultados, los proyectos, la participación en competencias y los certificados
            emitidos.
          </li>
          <li>
            <strong>Representantes legales:</strong> nombres, apellidos, cédula, parentesco,
            teléfono y correo, junto con el estado de las autorizaciones de participación y de uso
            de imagen y el documento firmado que las respalda.
          </li>
          <li>
            <strong>Docentes:</strong> nombres, apellidos, institución, correo y teléfono de
            contacto.
          </li>
          <li>
            <strong>Autoridades de las instituciones:</strong> nombre, cargo y datos de contacto, y
            los documentos que respaldan la adhesión de la institución al proyecto, como convenios,
            cartas de compromiso, actas u oficios, que pueden llevar su firma.
          </li>
          <li>
            <strong>Usuarios del portal:</strong> usuario, correo, nombres, apellidos, rol e
            institución, la fecha del último acceso y los intentos fallidos de inicio de sesión. La
            contraseña se guarda transformada con un algoritmo de un solo sentido; nadie puede
            leerla, ni siquiera la administración.
          </li>
          <li>
            <strong>Evidencias de las actividades:</strong> fotografías, informes y enlaces. Una
            fotografía en la que aparece un estudiante identificable solo se acepta si su
            representante otorgó la autorización de uso de imagen.
          </li>
          <li>
            <strong>Cambios de estado de clubes y cursos:</strong> el motivo que se escribe al
            cambiar el estado, obligatorio al suspender, cerrar, reabrir o cancelar, se guarda en
            el historial del club o del curso. Solo lo ven la administración, la institución y el
            docente del club.
          </li>
          <li>
            <strong>Registro técnico:</strong> la dirección IP, la fecha y la acción realizada,
            en la auditoría del sistema y en las solicitudes de recuperación de contraseña.
          </li>
        </ul>
        <p>
          El sistema no pide la cédula ni la fecha de nacimiento de los estudiantes, ni datos de
          salud.
        </p>
      </>
    ),
  },
  {
    id: "finalidades",
    titulo: "Para qué los usamos",
    contenido: (
      <>
        <ul>
          <li>Gestionar los clubes, los cursos, las inscripciones, la asistencia y las evidencias.</li>
          <li>Emitir los certificados y permitir que cualquier persona compruebe su validez.</li>
          <li>Preparar los reportes estadísticos que respaldan los resultados del proyecto TIPI 3.0.</li>
          <li>Proteger el sistema, registrar quién hizo cada cambio y recuperar el acceso a las cuentas.</li>
        </ul>
        <p>
          No usamos los datos con fines comerciales ni publicitarios, no elaboramos perfiles y no
          tomamos decisiones automatizadas sobre ninguna persona.
        </p>
      </>
    ),
  },
  {
    id: "base-legal",
    titulo: "Base legal",
    contenido: (
      <>
        <p>
          Los datos de niñas, niños y adolescentes son una categoría especial según el artículo 25
          de la Ley Orgánica de Protección de Datos Personales (LOPDP). Por eso, la participación de
          cada estudiante en los clubes y el uso de su imagen dependen del consentimiento de su
          representante legal (artículo 7, numeral 1), que se registra en el sistema con el
          documento firmado y puede revocarse en cualquier momento.
        </p>
        <p>
          Los datos de docentes y usuarios se tratan para que puedan trabajar en el portal dentro
          del proyecto de vinculación TIPI 3.0.
        </p>
      </>
    ),
  },
  {
    id: "acceso",
    titulo: "Quién puede verlos",
    contenido: (
      <>
        <p>Cada rol ve solo lo que necesita para su tarea:</p>
        <ul>
          <li>La administración del sistema gestiona las cuentas, los catálogos y la auditoría.</li>
          <li>
            El responsable institucional y los docentes ven únicamente los datos de su institución;
            un docente, solo los de sus clubes.
          </li>
          <li>
            La coordinación TIPI 3.0 y los usuarios de consulta ven datos mínimos: los estudiantes
            aparecen con su código EST- y no con su nombre.
          </li>
        </ul>
        <p>
          La verificación pública de certificados muestra el tipo, el título, la institución, las
          fechas y la huella del PDF. Nunca muestra el nombre del estudiante. Los archivos de
          evidencias, autorizaciones y certificados y los documentos de respaldo de la adhesión solo
          se descargan con una sesión iniciada.
        </p>
      </>
    ),
  },
  {
    id: "transferencia",
    titulo: "Dónde se guardan y transferencia internacional",
    contenido: (
      <>
        <p>
          El sistema funciona en servidores de Oracle Cloud ubicados en Ashburn, Estados Unidos, y
          envía sus correos con Gmail, el servicio de correo de Google. Esto supone una
          transferencia internacional de datos en los términos de los artículos 55 y siguientes de
          la LOPDP.
        </p>
        <p>
          Los correos solo llevan enlaces para recuperar la contraseña y avisos técnicos para la
          administración; no incluyen nombres de estudiantes.
        </p>
      </>
    ),
  },
  {
    id: "conservacion",
    titulo: "Cuánto tiempo los conservamos",
    contenido: (
      <>
        <p>
          Conservamos los datos mientras se necesiten para el proyecto y sus reportes. Cuando
          corresponde retirar los datos de un estudiante, la institución puede anonimizarlo: el
          sistema reemplaza su nombre por su código interno, borra los datos de su representante y
          elimina los documentos de autorización, los PDF de sus certificados y los archivos de las
          fotografías en las que aparece. Las observaciones y demás textos libres de sus propios
          registros quedan con un texto fijo, y donde su nombre completo aparece en textos compartidos con otros
          estudiantes se cambia por su código. Las cifras del proyecto no cambian.
        </p>
        <p>
          Si un texto nombra también a otra persona con el mismo nombre, no se cambia y queda
          señalado para que el administrador lo revise.
        </p>
        <p>
          Las copias de seguridad se cifran con <span className="whitespace-nowrap">AES-256-GCM</span> y se eliminan automáticamente cuando
          vence su plazo de retención; hasta entonces conservan los datos tal como estaban el día de
          la copia.
        </p>
      </>
    ),
  },
  {
    id: "cookies",
    titulo: "Cookies y almacenamiento en tu navegador",
    contenido: (
      <>
        <p>El sitio usa solo lo técnicamente necesario:</p>
        <ul>
          <li>
            Una cookie de sesión, que se crea al iniciar sesión, no es legible desde JavaScript y
            se borra al cerrar sesión o cuando vence.
          </li>
          <li>
            Una cookie de aviso, que se crea junto con la de sesión y dura hasta 12 horas. No guarda
            datos tuyos ni sirve para entrar: solo permite avisarte de que tu sesión terminó. Tampoco
            es legible desde JavaScript y se borra al cerrar sesión o al restablecer la contraseña.
          </li>
          <li>
            Tu preferencia de tema claro u oscuro, guardada en el almacenamiento local de tu
            navegador.
          </li>
        </ul>
        <p>
          No usamos cookies de análisis ni de publicidad, ni servicios de terceros que sigan tu
          navegación.
        </p>
      </>
    ),
  },
  {
    id: "derechos",
    titulo: "Tus derechos",
    contenido: (
      <>
        <p>La LOPDP te reconoce, entre otros, estos derechos:</p>
        <ul>
          <li>Información y acceso a tus datos (artículos 12 y 13).</li>
          <li>Rectificación y actualización (artículo 14).</li>
          <li>Eliminación (artículo 15) y oposición (artículo 16).</li>
          <li>Portabilidad (artículo 17) y suspensión del tratamiento (artículo 19).</li>
          <li>No ser objeto de decisiones basadas en valoraciones automatizadas (artículo 20).</li>
        </ul>
        <p>
          Para ejercerlos, escribe a {correo} indicando tu nombre, la institución y lo que pides.
          Las solicitudes de acceso, rectificación, eliminación y oposición se atienden en un plazo
          de quince días, como fijan los artículos 13 a 16.
        </p>
        <p>
          Los derechos de niñas, niños y adolescentes menores de 15 años se ejercen por medio de su
          representante legal; desde los 15 años pueden ejercerlos de forma directa (artículo 24).
          Si no recibes respuesta o no estás de acuerdo con ella, puedes presentar un reclamo ante
          la Autoridad de Protección de Datos Personales (artículo 64).
        </p>
      </>
    ),
  },
  {
    id: "seguridad",
    titulo: "Cómo protegemos los datos",
    contenido: (
      <ul>
        <li>Conexión cifrada en todo el sitio y sesión que no puede leerse desde el navegador.</li>
        <li>Permisos por rol y por institución comprobados en cada consulta.</li>
        <li>
          Pausa temporal de los intentos de inicio de sesión de una cuenta desde una conexión, y
          de las conexiones, tras varios intentos fallidos.
        </li>
        <li>Auditoría de los cambios y copias de seguridad cifradas con <span className="whitespace-nowrap">AES-256-GCM</span>.</li>
      </ul>
    ),
  },
  {
    id: "cambios",
    titulo: "Cambios en esta política",
    contenido: (
      <p>
        Si esta política cambia, publicaremos la nueva versión en esta página con su fecha de
        vigencia. Las condiciones de uso del portal están en los{" "}
        <Link href="/terminos">términos de uso</Link>.
      </p>
    ),
  },
];

export default function PaginaPrivacidad() {
  return (
    <DocumentoLegal
      titulo="Política de privacidad"
      presentacion={
        <p>
          Este texto describe el tratamiento de datos personales que hace el sistema TIPI 3.0. No
          reemplaza las políticas institucionales de la Universidad Politécnica Salesiana ni de las
          unidades educativas.
        </p>
      }
      secciones={SECCIONES}
    />
  );
}
