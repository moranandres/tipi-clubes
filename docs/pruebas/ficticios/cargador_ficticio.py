import concurrent.futures
import hashlib
import json
import os
import random
import secrets
import struct
import sys
import threading
import time
import urllib.error
import urllib.request
import uuid
import zlib

CEDULA_UNICA = "3059999999"
TRABAJADORES = 3

FUENTE = {
    "A": ["01110", "10001", "10001", "11111", "10001", "10001", "10001"],
    "B": ["11110", "10001", "10001", "11110", "10001", "10001", "11110"],
    "C": ["01110", "10001", "10000", "10000", "10000", "10001", "01110"],
    "D": ["11110", "10001", "10001", "10001", "10001", "10001", "11110"],
    "E": ["11111", "10000", "10000", "11110", "10000", "10000", "11111"],
    "F": ["11111", "10000", "10000", "11110", "10000", "10000", "10000"],
    "G": ["01110", "10001", "10000", "10111", "10001", "10001", "01111"],
    "H": ["10001", "10001", "10001", "11111", "10001", "10001", "10001"],
    "I": ["01110", "00100", "00100", "00100", "00100", "00100", "01110"],
    "J": ["00111", "00010", "00010", "00010", "00010", "10010", "01100"],
    "K": ["10001", "10010", "10100", "11000", "10100", "10010", "10001"],
    "L": ["10000", "10000", "10000", "10000", "10000", "10000", "11111"],
    "M": ["10001", "11011", "10101", "10101", "10001", "10001", "10001"],
    "N": ["10001", "10001", "11001", "10101", "10011", "10001", "10001"],
    "O": ["01110", "10001", "10001", "10001", "10001", "10001", "01110"],
    "P": ["11110", "10001", "10001", "11110", "10000", "10000", "10000"],
    "Q": ["01110", "10001", "10001", "10001", "10101", "10010", "01101"],
    "R": ["11110", "10001", "10001", "11110", "10100", "10010", "10001"],
    "S": ["01111", "10000", "10000", "01110", "00001", "00001", "11110"],
    "T": ["11111", "00100", "00100", "00100", "00100", "00100", "00100"],
    "U": ["10001", "10001", "10001", "10001", "10001", "10001", "01110"],
    "V": ["10001", "10001", "10001", "10001", "10001", "01010", "00100"],
    "W": ["10001", "10001", "10001", "10101", "10101", "10101", "01010"],
    "X": ["10001", "10001", "01010", "00100", "01010", "10001", "10001"],
    "Y": ["10001", "10001", "01010", "00100", "00100", "00100", "00100"],
    "Z": ["11111", "00001", "00010", "00100", "01000", "10000", "11111"],
    "0": ["01110", "10001", "10011", "10101", "11001", "10001", "01110"],
    "1": ["00100", "01100", "00100", "00100", "00100", "00100", "01110"],
    "2": ["01110", "10001", "00001", "00010", "00100", "01000", "11111"],
    "3": ["11111", "00010", "00100", "00010", "00001", "10001", "01110"],
    "4": ["00010", "00110", "01010", "10010", "11111", "00010", "00010"],
    "5": ["11111", "10000", "11110", "00001", "00001", "10001", "01110"],
    "6": ["00110", "01000", "10000", "11110", "10001", "10001", "01110"],
    "7": ["11111", "00001", "00010", "00100", "01000", "01000", "01000"],
    "8": ["01110", "10001", "10001", "01110", "10001", "10001", "01110"],
    "9": ["01110", "10001", "10001", "01111", "00001", "00010", "01100"],
    "#": ["01010", "01010", "11111", "01010", "11111", "01010", "01010"],
    "-": ["00000", "00000", "00000", "11111", "00000", "00000", "00000"],
    ".": ["00000", "00000", "00000", "00000", "00000", "01100", "01100"],
    " ": ["00000", "00000", "00000", "00000", "00000", "00000", "00000"],
}

SIN_TILDES = str.maketrans("ÁÉÍÓÚÜÑáéíóúüñ", "AEIOUUNaeiouun")


def salir(mensaje):
    print(mensaje, file=sys.stderr)
    sys.exit(1)


def leer_plan(ruta, prefijo):
    filas = []
    with open(ruta, encoding="utf-8") as archivo:
        for linea in archivo:
            linea = linea.rstrip("\r\n")
            if linea.startswith(prefijo + "|"):
                filas.append(linea.split("|"))
    if not filas:
        salir("El plan " + ruta + " no tiene filas " + prefijo + "; genérelo con la etapa correspondiente de datos_ficticios.sql")
    return filas


def texto_pdf(texto):
    datos = texto.encode("cp1252", "replace")
    return datos.replace(b"\\", b"\\\\").replace(b"(", b"\\(").replace(b")", b"\\)")


def pdf_ficticio(titulo, lineas, semilla):
    azar = random.Random(semilla)
    r, g, b = (azar.uniform(0.55, 0.9) for _ in range(3))
    contenido = []
    contenido.append(b"%.3f %.3f %.3f rg 40 700 515 100 re f" % (r, g, b))
    contenido.append(b"%.3f %.3f %.3f rg" % (b, r, g))
    for _ in range(4):
        x = azar.randint(60, 480)
        y = azar.randint(120, 520)
        contenido.append(b"%d %d %d %d re f" % (x, y, azar.randint(30, 90), azar.randint(30, 90)))
    contenido.append(b"0.2 0.2 0.2 RG 2 w 40 60 515 620 re S")
    contenido.append(b"BT /F1 26 Tf 0.1 0.1 0.1 rg 60 750 Td (" + texto_pdf(titulo) + b") Tj ET")
    y = 660
    for linea in lineas:
        contenido.append(b"BT /F1 13 Tf 0.1 0.1 0.1 rg 60 %d Td (" % y + texto_pdf(linea) + b") Tj ET")
        y -= 22
    flujo = b"\n".join(contenido)
    objetos = [
        b"<< /Type /Catalog /Pages 2 0 R >>",
        b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>",
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>",
        b"<< /Length %d >>\nstream\n" % len(flujo) + flujo + b"\nendstream",
    ]
    salida = bytearray(b"%PDF-1.4\n")
    posiciones = []
    for numero, objeto in enumerate(objetos, start=1):
        posiciones.append(len(salida))
        salida += b"%d 0 obj\n" % numero + objeto + b"\nendobj\n"
    inicio_xref = len(salida)
    salida += b"xref\n0 %d\n0000000000 65535 f \n" % (len(objetos) + 1)
    for posicion in posiciones:
        salida += b"%010d 00000 n \n" % posicion
    salida += b"trailer\n<< /Size %d /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n" % (len(objetos) + 1, inicio_xref)
    return bytes(salida)


def png_ficticio(titulo, lineas, semilla):
    ancho, alto = 640, 400
    azar = random.Random(semilla)
    fondo = [azar.randint(150, 235) for _ in range(3)]
    lienzo = [bytearray(bytes(fondo) * ancho) for _ in range(alto)]

    def pintar(x0, y0, x1, y1, color):
        for y in range(max(0, y0), min(alto, y1)):
            fila = lienzo[y]
            for x in range(max(0, x0), min(ancho, x1)):
                fila[3 * x:3 * x + 3] = color

    def circulo(cx, cy, radio, color):
        for y in range(max(0, cy - radio), min(alto, cy + radio)):
            fila = lienzo[y]
            for x in range(max(0, cx - radio), min(ancho, cx + radio)):
                if (x - cx) ** 2 + (y - cy) ** 2 <= radio * radio:
                    fila[3 * x:3 * x + 3] = color

    def escribir(texto, x, y, escala, color):
        for caracter in texto.translate(SIN_TILDES).upper():
            glifo = FUENTE.get(caracter, FUENTE[" "])
            for fila_glifo, bits in enumerate(glifo):
                for columna, bit in enumerate(bits):
                    if bit == "1":
                        pintar(x + columna * escala, y + fila_glifo * escala,
                               x + (columna + 1) * escala, y + (fila_glifo + 1) * escala, color)
            x += 6 * escala

    for _ in range(5):
        color = bytes(azar.randint(40, 200) for _ in range(3))
        if azar.random() < 0.5:
            x = azar.randint(0, ancho - 120)
            y = azar.randint(110, alto - 100)
            pintar(x, y, x + azar.randint(40, 120), y + azar.randint(30, 90), color)
        else:
            circulo(azar.randint(60, ancho - 60), azar.randint(150, alto - 50), azar.randint(20, 50), color)
    pintar(0, 0, ancho, 90, bytes([30, 30, 30]))
    escribir(titulo, 20, 27, 5, bytes([250, 250, 250]))
    y = alto - 20 - 14 * len(lineas)
    for linea in lineas:
        escribir(linea, 20, y, 2, bytes([20, 20, 20]))
        y += 14
    crudo = b"".join(b"\x00" + bytes(fila) for fila in lienzo)

    def bloque(tipo, datos):
        return struct.pack(">I", len(datos)) + tipo + datos + struct.pack(">I", zlib.crc32(tipo + datos) & 0xFFFFFFFF)

    return (b"\x89PNG\r\n\x1a\n" + bloque(b"IHDR", struct.pack(">IIBBBBB", ancho, alto, 8, 2, 0, 0, 0))
            + bloque(b"IDAT", zlib.compress(crudo, 6)) + bloque(b"IEND", b""))


def cedula_valida(base):
    suma = 0
    for posicion, digito in enumerate(base):
        producto = int(digito) * (2 if posicion % 2 == 0 else 1)
        suma += producto - 9 if producto > 9 else producto
    return base + str((10 - suma % 10) % 10)


def cedula_de(estudiante_id):
    modo = os.environ.get("TIPI_CEDULAS", "unica")
    if modo == "unica":
        return CEDULA_UNICA
    if modo == "por_representante":
        return cedula_valida("305999" + str(int(estudiante_id) % 1000).zfill(3))
    salir("TIPI_CEDULAS debe ser unica o por_representante")


class ErrorApi(Exception):
    def __init__(self, estado, cuerpo):
        super().__init__("HTTP " + str(estado) + ": " + cuerpo[:300])
        self.estado = estado


class Cliente:
    def __init__(self, base, usuario, clave):
        self.base = base.rstrip("/")
        self.usuario = usuario
        self.clave = clave
        self.token = None

    def _enviar(self, metodo, ruta, cuerpo=None, tipo=None, autenticar=True):
        cabeceras = {}
        if tipo:
            cabeceras["Content-Type"] = tipo
        if autenticar:
            cabeceras["Authorization"] = "Bearer " + self.token
        peticion = urllib.request.Request(self.base + ruta, data=cuerpo, method=metodo, headers=cabeceras)
        try:
            with urllib.request.urlopen(peticion, timeout=120) as respuesta:
                return respuesta.status, respuesta.read()
        except urllib.error.HTTPError as error:
            return error.code, error.read()

    def entrar(self):
        cuerpo = json.dumps({"identificador": self.usuario, "password": self.clave}).encode("utf-8")
        estado, datos = self._enviar("POST", "/api/auth/login", cuerpo, "application/json", autenticar=False)
        if estado != 200:
            raise ErrorApi(estado, datos.decode("utf-8", "replace"))
        self.token = json.loads(datos)["accessToken"]

    def llamar(self, metodo, ruta, cuerpo=None, tipo=None, esperado=(200, 201, 204)):
        if self.token is None:
            self.entrar()
        estado, datos = self._enviar(metodo, ruta, cuerpo, tipo)
        if estado == 401:
            self.entrar()
            estado, datos = self._enviar(metodo, ruta, cuerpo, tipo)
        if estado not in esperado:
            raise ErrorApi(estado, datos.decode("utf-8", "replace"))
        return estado, datos

    def json(self, metodo, ruta, valor, esperado=(200, 201, 204)):
        _, datos = self.llamar(metodo, ruta, json.dumps(valor).encode("utf-8"), "application/json", esperado)
        return json.loads(datos) if datos else None

    def multipart(self, ruta, campos, archivo):
        frontera = "tipi" + uuid.uuid4().hex
        partes = []
        for nombre, valor in campos:
            partes.append(("--" + frontera + "\r\nContent-Disposition: form-data; name=\"" + nombre + "\"\r\n\r\n"
                           + str(valor) + "\r\n").encode("utf-8"))
        if archivo is not None:
            nombre_archivo, tipo_archivo, contenido = archivo
            partes.append(("--" + frontera + "\r\nContent-Disposition: form-data; name=\"archivo\"; filename=\""
                           + nombre_archivo + "\"\r\nContent-Type: " + tipo_archivo + "\r\n\r\n").encode("utf-8")
                          + contenido + b"\r\n")
        partes.append(("--" + frontera + "--\r\n").encode("utf-8"))
        _, datos = self.llamar("POST", ruta, b"".join(partes), "multipart/form-data; boundary=" + frontera)
        return json.loads(datos) if datos else None


def base_api():
    base = os.environ.get("TIPI_API_URL", "")
    if not base.startswith("http"):
        salir("Defina TIPI_API_URL con la dirección del backend, por ejemplo http://localhost:8081")
    return base


def clave_carga():
    clave = os.environ.get("TIPI_CLAVE_CARGA", "")
    if not clave:
        salir("Defina TIPI_CLAVE_CARGA con la clave temporal de las cuentas resp.demoNN durante la carga")
    return clave


def por_institucion(filas):
    grupos = {}
    for fila in filas:
        grupos.setdefault(int(fila[1]), []).append(fila)
    return grupos


def ejecutar_en_paralelo(grupos, tarea):
    errores = []
    resultados = {}
    with concurrent.futures.ThreadPoolExecutor(max_workers=TRABAJADORES) as grupo:
        futuros = {grupo.submit(tarea, n, filas): n for n, filas in sorted(grupos.items())}
        for futuro in concurrent.futures.as_completed(futuros):
            n = futuros[futuro]
            try:
                resultados[n] = futuro.result()
            except Exception as error:
                errores.append("Institución " + str(n).zfill(2) + ": " + str(error))
    if errores:
        salir("\n".join(sorted(errores)))
    return resultados


def orden_autorizaciones(ruta_plan):
    base, clave = base_api(), clave_carga()
    filas = leer_plan(ruta_plan, "AUTORIZACION")
    contador = {"documentos": 0, "otorgadas": 0, "no_otorgadas": 0, "descargas": 0}
    candado = threading.Lock()

    def tarea(n, filas_institucion):
        cliente = Cliente(base, "resp.demo" + str(n).zfill(2), clave)
        subidos = []
        for fila in filas_institucion:
            _, _, estudiante, tipo, estado, fecha, nombres, apellidos, parentesco, telefono, correo, observacion, formato = fila
            if estado == "PENDIENTE":
                continue
            ruta = "/api/estudiantes/" + estudiante + "/autorizaciones/" + tipo
            if estado == "OTORGADA":
                titulo = "Documento ficticio"
                lineas = ["Autorización de " + ("participación" if tipo == "PARTICIPACION" else "uso de imagen"),
                          "Estudiante ficticio " + estudiante + " de la institución de demostración " + str(n).zfill(2),
                          "Representante ficticio: " + nombres + " " + apellidos,
                          "Este documento no tiene validez: es un dato de demostración"]
                semilla = int(estudiante) * 7 + (1 if tipo == "PARTICIPACION" else 2)
                if formato == "png":
                    contenido = png_ficticio("DOCUMENTO FICTICIO", ["AUTORIZACION " + tipo.replace("_", " ") + " #" + estudiante], semilla)
                    archivo = ("autorizacion_ficticia.png", "image/png", contenido)
                else:
                    contenido = pdf_ficticio(titulo, lineas, semilla)
                    archivo = ("autorizacion_ficticia.pdf", "application/pdf", contenido)
                cliente.multipart(ruta + "/documento", [], archivo)
                subidos.append((ruta, len(contenido), formato))
                with candado:
                    contador["documentos"] += 1
            representante = {"nombres": nombres, "apellidos": apellidos,
                             "cedula": cedula_de(estudiante),
                             "parentesco": parentesco, "telefono": telefono, "correo": correo}
            respuesta = cliente.json("PUT", ruta, {"estado": estado, "fechaRegistro": fecha,
                                                   "observacion": observacion, "representante": representante})
            if respuesta["estado"] != estado:
                raise RuntimeError("La autorización " + tipo + " del estudiante " + estudiante + " quedó en " + respuesta["estado"])
            with candado:
                contador["otorgadas" if estado == "OTORGADA" else "no_otorgadas"] += 1
        for ruta, tamano, formato in subidos:
            _, datos = cliente.llamar("GET", ruta + "/documento")
            if not datos or (formato == "pdf" and not datos.startswith(b"%PDF")) or (formato == "png" and not datos.startswith(b"\x89PNG")):
                raise RuntimeError("La descarga de " + ruta + " no devolvió el documento")
            with candado:
                contador["descargas"] += 1
        return len(subidos)

    inicio = time.time()
    ejecutar_en_paralelo(por_institucion(filas), tarea)
    print("CARGADOR|autorizaciones|documentos subidos|" + str(contador["documentos"]))
    print("CARGADOR|autorizaciones|otorgadas|" + str(contador["otorgadas"]))
    print("CARGADOR|autorizaciones|no otorgadas|" + str(contador["no_otorgadas"]))
    print("CARGADOR|autorizaciones|documentos descargados y comprobados|" + str(contador["descargas"]))
    print("CARGADOR|autorizaciones|segundos|" + str(round(time.time() - inicio, 1)))


def orden_evidencias(ruta_plan):
    base, clave = base_api(), clave_carga()
    evidencias = leer_plan(ruta_plan, "EVIDENCIA")
    certificados = leer_plan(ruta_plan, "CERTIFICADO")
    grupos = {}
    for fila in evidencias:
        grupos.setdefault(int(fila[1]), {"evidencias": [], "certificados": []})["evidencias"].append(fila)
    for fila in certificados:
        grupos.setdefault(int(fila[1]), {"evidencias": [], "certificados": []})["certificados"].append(fila)
    contador = {"evidencias": 0, "archivos": 0, "vinculos": 0, "retiradas": 0, "certificados": 0, "anulados": 0,
                "descargas": 0}
    codigos = {"vigente": None, "anulado": None}
    candado = threading.Lock()

    def tarea(n, trabajo):
        cliente = Cliente(base, "resp.demo" + str(n).zfill(2), clave)
        por_proyecto = {}
        por_descargar = []
        for fila in trabajo["evidencias"]:
            _, _, actividad, tipo, titulo, descripcion, fecha, url, estudiantes, sin_identificables, formato, proyecto, motivo_retiro = fila
            campos = [("tipo", tipo), ("titulo", titulo), ("descripcion", descripcion), ("fechaEvidencia", fecha)]
            if url:
                campos.append(("url", url))
            for estudiante in [e for e in estudiantes.split(",") if e]:
                campos.append(("estudianteIds", estudiante))
            if sin_identificables == "t":
                campos.append(("sinEstudiantesIdentificables", "true"))
            archivo = None
            semilla = int(actividad) * 13 + len(titulo) + len(tipo)
            lineas = [titulo[:60], "Actividad " + actividad + " de la institución de demostración " + str(n).zfill(2),
                      "Imagen generada con formas: no muestra personas"]
            if formato == "png":
                archivo = ("evidencia_ficticia.png", "image/png",
                           png_ficticio("EVIDENCIA FICTICIA", ["ACTIVIDAD " + actividad + " #" + str(semilla)], semilla))
            elif formato == "pdf":
                archivo = ("evidencia_ficticia.pdf", "application/pdf", pdf_ficticio("Evidencia ficticia", lineas, semilla))
            respuesta = cliente.multipart("/api/actividades/" + actividad + "/evidencias", campos, archivo)
            with candado:
                contador["evidencias"] += 1
                if archivo is not None:
                    contador["archivos"] += 1
            if archivo is not None:
                por_descargar.append((respuesta["id"], respuesta["archivoHash"]))
            if proyecto:
                por_proyecto.setdefault(proyecto, []).append(respuesta["id"])
            if motivo_retiro:
                cliente.json("POST", "/api/evidencias/" + str(respuesta["id"]) + "/retiro", {"motivo": motivo_retiro})
                with candado:
                    contador["retiradas"] += 1
        for proyecto, ids in sorted(por_proyecto.items()):
            cliente.json("PUT", "/api/proyectos/" + proyecto + "/evidencias", {"evidenciaIds": ids})
            with candado:
                contador["vinculos"] += len(ids)
        certificados_emitidos = []
        for fila in trabajo["certificados"]:
            _, _, tipo, inscripcion_curso, participacion, anular, reemitir = fila
            solicitud = {"tipo": tipo}
            if inscripcion_curso:
                solicitud["inscripcionCursoId"] = int(inscripcion_curso)
            if participacion:
                solicitud["participacionId"] = int(participacion)
            certificado = cliente.json("POST", "/api/certificados", solicitud)
            if not anular:
                certificados_emitidos.append(certificado)
            with candado:
                contador["certificados"] += 1
            if anular:
                anulado = cliente.json("PATCH", "/api/certificados/" + str(certificado["id"]) + "/anulacion", {"motivo": anular})
                with candado:
                    contador["anulados"] += 1
                    if codigos["anulado"] is None or n == 1:
                        codigos["anulado"] = anulado["codigoVerificacion"]
                if reemitir == "t":
                    nuevo = cliente.json("POST", "/api/certificados", solicitud)
                    certificados_emitidos.append(nuevo)
                    with candado:
                        contador["certificados"] += 1
            elif n == 1:
                with candado:
                    if codigos["vigente"] is None:
                        codigos["vigente"] = certificado["codigoVerificacion"]
        for evidencia, huella in por_descargar:
            _, datos = cliente.llamar("GET", "/api/evidencias/" + str(evidencia) + "/archivo")
            if hashlib.sha256(datos).hexdigest() != huella:
                raise RuntimeError("El archivo de la evidencia " + str(evidencia) + " no coincide con su hash")
            with candado:
                contador["descargas"] += 1
        for certificado in certificados_emitidos:
            _, datos = cliente.llamar("GET", "/api/certificados/" + str(certificado["id"]) + "/pdf")
            if hashlib.sha256(datos).hexdigest() != certificado["archivoHash"]:
                raise RuntimeError("El PDF del certificado " + str(certificado["id"]) + " no coincide con su hash")
            with candado:
                contador["descargas"] += 1
        return True

    inicio = time.time()
    ejecutar_en_paralelo(grupos, tarea)
    publico = Cliente(base, "", "")
    for clave_codigo, codigo in sorted(codigos.items()):
        if codigo is None:
            salir("No quedó un certificado " + clave_codigo + " de la institución 01 para la verificación pública")
        estado, datos = publico._enviar("GET", "/api/publico/certificados/" + codigo, autenticar=False)
        if estado != 200:
            salir("La verificación pública del código " + codigo + " respondió " + str(estado))
        respuesta = json.loads(datos)
        print("CARGADOR|verificación pública|" + clave_codigo + "|" + codigo + "|" + json.dumps(respuesta, ensure_ascii=False)[:200])
    for nombre in ["evidencias", "archivos", "vinculos", "retiradas", "certificados", "anulados", "descargas"]:
        print("CARGADOR|evidencias y certificados|" + nombre + "|" + str(contador[nombre]))
    print("CARGADOR|evidencias y certificados|segundos|" + str(round(time.time() - inicio, 1)))


def orden_probar_sin_clave(usuario):
    cliente = Cliente(base_api(), usuario, secrets.token_urlsafe(18))
    cuerpo = json.dumps({"identificador": usuario, "password": cliente.clave}).encode("utf-8")
    estado, _ = cliente._enviar("POST", "/api/auth/login", cuerpo, "application/json", autenticar=False)
    print("CARGADOR|login sin clave|" + usuario + "|" + str(estado))
    if estado != 401:
        sys.exit(1)


def main():
    if len(sys.argv) < 3:
        salir("Uso: cargador_ficticio.py autorizaciones <plan etapa 1> | evidencias <plan etapa 2> | probar-sin-clave <usuario>")
    orden, argumento = sys.argv[1], sys.argv[2]
    if orden == "autorizaciones":
        orden_autorizaciones(argumento)
    elif orden == "evidencias":
        orden_evidencias(argumento)
    elif orden == "probar-sin-clave":
        orden_probar_sin_clave(argumento)
    else:
        salir("Orden desconocida: " + orden)


if __name__ == "__main__":
    main()
