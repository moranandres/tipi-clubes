package ec.edu.ups.tipi.evidencias;

import ec.edu.ups.tipi.almacenamiento.TipoArchivo;
import ec.edu.ups.tipi.common.ApiException;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentNameDictionary;
import org.apache.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.apache.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionLaunch;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.action.PDAnnotationAdditionalActions;
import org.apache.pdfbox.pdmodel.interactive.action.PDDocumentCatalogAdditionalActions;
import org.apache.pdfbox.pdmodel.interactive.action.PDFormFieldAdditionalActions;
import org.apache.pdfbox.pdmodel.interactive.action.PDPageAdditionalActions;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationFileAttachment;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDTextField;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

class SaneamientoDePdfTest {

    private static final Set<TipoArchivo> PDF = Set.of(TipoArchivo.PDF);
    private static final long LIMITE = 5L * 1024 * 1024;
    private static final String CON_CODIGO =
            "El PDF contiene código JavaScript. Expórtelo de nuevo como PDF simple e intente otra vez.";
    private static final String CON_ADJUNTOS =
            "El PDF contiene archivos incrustados. Expórtelo de nuevo como PDF simple, sin adjuntos, e intente otra vez.";
    private static final String ILEGIBLE = "El PDF está dañado o no se puede leer.";
    private static final String SIN_PAGINAS = "El PDF no tiene páginas.";
    private static final String CATALOGO = "<< /Type /Catalog /Pages 2 0 R >>";
    private static final String PAGINAS = "<< /Type /Pages /Kids [3 0 R] /Count 1 >>";
    private static final String JAVASCRIPT = "<< /S /JavaScript /JS (app.alert\\('TIPI'\\);) >>";
    private static final String ENLACE_WEB = "<< /S /URI /URI (https://tipi.ups.edu.ec) >>";

    private final SaneamientoArchivos saneamiento = new SaneamientoArchivos();

    @Test
    void aceptaUnPdfSimpleYUnoConEnlacesWeb() throws IOException {
        byte[] simple = pdf(documento -> {
        });
        assertThat(saneamiento.preparar(archivo(simple), PDF, LIMITE).contenido()).isEqualTo(simple);

        byte[] conEnlace = pdf(documento -> {
            PDAnnotationLink enlace = new PDAnnotationLink();
            enlace.setRectangle(new PDRectangle(10, 10, 100, 20));
            PDActionURI uri = new PDActionURI();
            uri.setURI("https://tipi.ups.edu.ec");
            enlace.setAction(uri);
            anotar(documento, enlace);
        });
        assertThat(saneamiento.preparar(archivo(conEnlace), PDF, LIMITE).contenido()).isEqualTo(conEnlace);
    }

    @Test
    void rechazaLasAccionesAdicionalesDeUnaPagina() throws IOException {
        rechaza(CON_CODIGO, pdf(documento -> {
            PDPageAdditionalActions acciones = new PDPageAdditionalActions();
            acciones.getCOSObject().setItem(COSName.O, javascript().getCOSObject());
            documento.getPage(0).setActions(acciones);
        }));
    }

    @Test
    void rechazaLasAccionesAdicionalesDelCatalogo() throws IOException {
        rechaza(CON_CODIGO, pdf(documento -> {
            PDDocumentCatalogAdditionalActions acciones = new PDDocumentCatalogAdditionalActions();
            acciones.getCOSObject().setItem(COSName.getPDFName("WC"), javascript().getCOSObject());
            documento.getDocumentCatalog().getCOSObject().setItem(COSName.AA, acciones.getCOSObject());
        }));
    }

    @Test
    void rechazaUnaAnotacionQueLanzaUnPrograma() throws IOException {
        rechaza(CON_CODIGO, pdf(documento -> {
            PDAnnotationLink enlace = new PDAnnotationLink();
            enlace.setRectangle(new PDRectangle(10, 10, 100, 20));
            PDActionLaunch lanzar = new PDActionLaunch();
            lanzar.getCOSObject().setString(COSName.F, "cmd.exe");
            enlace.setAction(lanzar);
            anotar(documento, enlace);
        }));
    }

    @Test
    void rechazaUnEnlaceConJavascriptEncadenadoEnSuAccion() throws IOException {
        rechaza(CON_CODIGO, pdf(documento -> {
            PDAnnotationLink enlace = new PDAnnotationLink();
            enlace.setRectangle(new PDRectangle(10, 10, 100, 20));
            PDActionURI uri = new PDActionURI();
            uri.setURI("https://tipi.ups.edu.ec");
            COSArray siguientes = new COSArray();
            siguientes.add(javascript().getCOSObject());
            uri.getCOSObject().setItem(COSName.NEXT, siguientes);
            enlace.setAction(uri);
            anotar(documento, enlace);
        }));
    }

    @Test
    void rechazaLasAccionesAdicionalesDeUnaAnotacion() throws IOException {
        rechaza(CON_CODIGO, pdf(documento -> {
            PDAnnotationLink enlace = new PDAnnotationLink();
            enlace.setRectangle(new PDRectangle(10, 10, 100, 20));
            PDAnnotationAdditionalActions acciones = new PDAnnotationAdditionalActions();
            acciones.setE(javascript());
            enlace.getCOSObject().setItem(COSName.AA, acciones.getCOSObject());
            anotar(documento, enlace);
        }));
    }

    @Test
    void rechazaUnCampoDeFormularioConJavascript() throws IOException {
        rechaza(CON_CODIGO, pdf(documento -> {
            PDAcroForm formulario = new PDAcroForm(documento);
            documento.getDocumentCatalog().setAcroForm(formulario);
            PDTextField campo = new PDTextField(formulario);
            campo.setPartialName("nombre");
            PDFormFieldAdditionalActions acciones = new PDFormFieldAdditionalActions();
            acciones.getCOSObject().setItem(COSName.K, javascript().getCOSObject());
            campo.getCOSObject().setItem(COSName.AA, acciones.getCOSObject());
            PDAnnotationWidget widget = campo.getWidgets().get(0);
            widget.setRectangle(new PDRectangle(10, 10, 100, 20));
            widget.setPage(documento.getPage(0));
            anotar(documento, widget);
            formulario.setFields(List.of(campo));
        }));
    }

    @Test
    void rechazaUnWidgetConJavascriptEnSuAccion() throws IOException {
        rechaza(CON_CODIGO, pdf(documento -> {
            PDAcroForm formulario = new PDAcroForm(documento);
            documento.getDocumentCatalog().setAcroForm(formulario);
            PDTextField campo = new PDTextField(formulario);
            campo.setPartialName("firma");
            PDAnnotationWidget widget = campo.getWidgets().get(0);
            widget.setRectangle(new PDRectangle(10, 10, 100, 20));
            widget.setAction(javascript());
            formulario.setFields(List.of(campo));
        }));
    }

    @Test
    void rechazaUnFormularioXfa() throws IOException {
        rechaza(CON_CODIGO, pdf(documento -> {
            PDAcroForm formulario = new PDAcroForm(documento);
            formulario.getCOSObject().setString(COSName.XFA, "<xdp:xdp xmlns:xdp=\"http://ns.adobe.com/xdp/\"/>");
            documento.getDocumentCatalog().setAcroForm(formulario);
        }));
    }

    @Test
    void rechazaLosArchivosIncrustados() throws IOException {
        rechaza(CON_ADJUNTOS, pdf(documento -> {
            PDComplexFileSpecification especificacion = especificacion(documento);
            PDEmbeddedFilesNameTreeNode arbol = new PDEmbeddedFilesNameTreeNode();
            arbol.setNames(Map.of("programa.exe", especificacion));
            PDDocumentNameDictionary nombres = new PDDocumentNameDictionary(documento.getDocumentCatalog());
            nombres.setEmbeddedFiles(arbol);
            documento.getDocumentCatalog().setNames(nombres);
        }));
    }

    @Test
    void rechazaUnaAnotacionConUnArchivoAdjunto() throws IOException {
        rechaza(CON_ADJUNTOS, pdf(documento -> {
            PDAnnotationFileAttachment adjunto = new PDAnnotationFileAttachment();
            adjunto.setRectangle(new PDRectangle(10, 10, 20, 20));
            adjunto.setFile(especificacion(documento));
            anotar(documento, adjunto);
        }));
    }

    @Test
    void sigueRechazandoElJavascriptAlAbrir() throws IOException {
        rechaza(CON_CODIGO, pdf(documento -> documento.getDocumentCatalog().setOpenAction(javascript())));
    }

    @Test
    void unaCadenaCircularDeAccionesNoCuelgaLaRevision() throws IOException {
        byte[] circular = pdf(documento -> {
            PDActionURI uri = new PDActionURI();
            uri.setURI("https://tipi.ups.edu.ec");
            COSArray siguientes = new COSArray();
            siguientes.add(uri.getCOSObject());
            siguientes.add(uri.getCOSObject());
            uri.getCOSObject().setItem(COSName.NEXT, siguientes);
            PDAnnotationLink enlace = new PDAnnotationLink();
            enlace.setRectangle(new PDRectangle(10, 10, 100, 20));
            enlace.setAction(uri);
            anotar(documento, enlace);
        });
        assertThat(saneamiento.preparar(archivo(circular), PDF, LIMITE).contenido()).isEqualTo(circular);
    }

    @Test
    void rechazaElJavascriptDeUnaPaginaDentroDeUnObjetoDemasiadoAnidado() {
        rechaza(pdfCrudo(CATALOGO, PAGINAS, pagina("/AA 4 0 R"),
                "<< /O " + JAVASCRIPT + " /Relleno " + arreglos(300) + " >>"));
    }

    @Test
    void rechazaElJavascriptDeUnaAnotacionDentroDeUnObjetoDemasiadoAnidado() {
        rechaza(pdfCrudo(CATALOGO, PAGINAS, pagina("/Annots [4 0 R]"),
                enlace(JAVASCRIPT, arreglos(300))));
    }

    @Test
    void rechazaElJavascriptAlAbrirDentroDeUnObjetoDemasiadoAnidado() {
        rechaza(pdfCrudo("<< /Type /Catalog /Pages 2 0 R /OpenAction 4 0 R >>", PAGINAS, pagina(""),
                "<< /S /JavaScript /JS (app.alert\\('TIPI'\\);) /Relleno " + arreglos(300) + " >>"));
    }

    @Test
    void rechazaUnObjetoDemasiadoAnidadoAunqueNoTengaJavascript() {
        rechaza(ILEGIBLE, pdfCrudo(CATALOGO, PAGINAS, pagina("/Annots [4 0 R]"), enlace(ENLACE_WEB, arreglos(300))));
        rechaza(ILEGIBLE, pdfCrudo(CATALOGO, PAGINAS, pagina("/PieceInfo 4 0 R"), arreglos(300)));
    }

    @Test
    void rechazaVeinteMilArreglosAnidadosSinDesbordarLaPila() {
        rechaza(ILEGIBLE, pdfCrudo(CATALOGO, PAGINAS, pagina("/Annots [4 0 R]"), enlace(ENLACE_WEB, arreglos(20_000))));
    }

    @Test
    void rechazaVeinteMilDiccionariosAnidadosSinDesbordarLaPila() {
        rechaza(ILEGIBLE, pdfCrudo(CATALOGO, PAGINAS, pagina("/Annots [4 0 R]"), enlace(ENLACE_WEB, diccionarios(20_000))));
    }

    @Test
    void rechazaUnArbolDePaginasCircular() {
        rechaza(SIN_PAGINAS, pdfCrudo(CATALOGO, "<< /Type /Pages /Kids [2 0 R] /Count 1 >>"));
    }

    @Test
    void rechazaUnArbolDePaginasSinKids() {
        rechaza(SIN_PAGINAS, pdfCrudo(CATALOGO, "<< /Type /Pages /Count 1 >>"));
    }

    @Test
    void aceptaCienArreglosAnidadosSinNadaPeligroso() {
        byte[] anidado = pdfCrudo(CATALOGO, PAGINAS, pagina("/Annots [4 0 R]"), enlace(ENLACE_WEB, arreglos(100)));
        assertThat(saneamiento.preparar(archivo(anidado), PDF, LIMITE).contenido()).isEqualTo(anidado);
    }

    @Test
    void rechazaVeinteMilNivelesDePaginasSinDesbordarLaPila() {
        rechaza(ILEGIBLE, paginasEnNiveles(20_000));
    }

    @Test
    void rechazaVeinteMilNivelesDeCamposSinDesbordarLaPila() {
        rechaza(ILEGIBLE, camposEnNiveles(20_000, ""));
    }

    @Test
    void revisaCompletosLosArbolesDeTrescientosNiveles() {
        byte[] paginas = paginasEnNiveles(300);
        assertThat(saneamiento.preparar(archivo(paginas), PDF, LIMITE).contenido()).isEqualTo(paginas);

        byte[] campos = camposEnNiveles(300, "");
        assertThat(saneamiento.preparar(archivo(campos), PDF, LIMITE).contenido()).isEqualTo(campos);

        rechaza(CON_CODIGO, camposEnNiveles(300, "/AA << /K " + JAVASCRIPT + " >>"));
    }

    @Test
    void unCampoConVeinteMilAntecesoresNoDesbordaLaPila() {
        String[] objetos = new String[20_004];
        objetos[0] = "<< /Type /Catalog /Pages 2 0 R /AcroForm << /Fields [4 0 R] >> >>";
        objetos[1] = PAGINAS;
        objetos[2] = pagina("");
        for (int i = 3; i < objetos.length - 1; i++) {
            objetos[i] = "<< /T (c) /Parent " + (i + 2) + " 0 R >>";
        }
        objetos[objetos.length - 1] = "<< /T (c) /FT /Tx >>";
        byte[] contenido = pdfCrudo(objetos);
        assertThat(saneamiento.preparar(archivo(contenido), PDF, LIMITE).contenido()).isEqualTo(contenido);
    }

    @Test
    void rechazaElJavascriptDeUnaPaginaSinTipoDeclarado() {
        String paginas = "<< /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 >>";
        rechaza(CON_CODIGO, pdfCrudo(CATALOGO, paginas, pagina(""),
                "<< /Parent 2 0 R /MediaBox [0 0 595 842] /AA << /O " + JAVASCRIPT + " >> >>"));
    }

    @Test
    void unaListaDePaginasCompartidaNoAlargaLaRevision() {
        String[] objetos = new String[20_004];
        StringBuilder compartida = new StringBuilder("[");
        for (int i = 4; i < objetos.length; i++) {
            compartida.append(i + 1).append(" 0 R ");
            objetos[i] = "<< /Type /Pages /Kids 3 0 R /Count 1 >>";
        }
        objetos[0] = CATALOGO;
        objetos[1] = "<< /Type /Pages /Kids 3 0 R /Count 1 >>";
        objetos[2] = compartida.append("4 0 R]").toString();
        objetos[3] = pagina("");
        byte[] contenido = pdfCrudo(objetos);
        assertTimeoutPreemptively(Duration.ofSeconds(10), () ->
                assertThat(saneamiento.preparar(archivo(contenido), PDF, LIMITE).contenido()).isEqualTo(contenido));
    }

    private void rechaza(byte[] contenido) {
        assertThatThrownBy(() -> saneamiento.preparar(archivo(contenido), PDF, LIMITE))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> assertThat(((ApiException) error).getStatus().value()).isEqualTo(400));
    }

    private void rechaza(String mensaje, byte[] contenido) {
        assertThatThrownBy(() -> saneamiento.preparar(archivo(contenido), PDF, LIMITE))
                .isInstanceOf(ApiException.class)
                .hasMessage(mensaje)
                .satisfies(error -> assertThat(((ApiException) error).getStatus().value()).isEqualTo(400));
    }

    private static PDActionJavaScript javascript() {
        return new PDActionJavaScript("app.alert('TIPI');");
    }

    private static PDComplexFileSpecification especificacion(PDDocument documento) {
        try {
            PDEmbeddedFile incrustado = new PDEmbeddedFile(documento,
                    new ByteArrayInputStream("MZ contenido".getBytes(StandardCharsets.US_ASCII)));
            incrustado.setSubtype("application/octet-stream");
            PDComplexFileSpecification especificacion = new PDComplexFileSpecification();
            especificacion.setFile("programa.exe");
            especificacion.setEmbeddedFile(incrustado);
            return especificacion;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void anotar(PDDocument documento, PDAnnotation anotacion) {
        try {
            PDPage pagina = documento.getPage(0);
            List<PDAnnotation> anotaciones = pagina.getAnnotations();
            anotaciones.add(anotacion);
            pagina.setAnnotations(anotaciones);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String pagina(String extra) {
        return "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] " + extra + " >>";
    }

    private static String enlace(String accion, String relleno) {
        return "<< /Type /Annot /Subtype /Link /Rect [10 10 100 20] /A " + accion + " /Relleno " + relleno + " >>";
    }

    private static String arreglos(int niveles) {
        return "[".repeat(niveles) + "]".repeat(niveles);
    }

    private static String diccionarios(int niveles) {
        return "<< /N ".repeat(niveles) + "0" + " >>".repeat(niveles);
    }

    private static byte[] paginasEnNiveles(int niveles) {
        String[] objetos = new String[niveles + 1];
        objetos[0] = CATALOGO;
        for (int i = 1; i < niveles; i++) {
            objetos[i] = "<< /Type /Pages /Count 1 /Kids [" + (i + 2) + " 0 R] >>";
        }
        objetos[niveles] = "<< /Type /Page /Parent " + niveles + " 0 R /MediaBox [0 0 595 842] >>";
        return pdfCrudo(objetos);
    }

    private static byte[] camposEnNiveles(int niveles, String acciones) {
        String[] objetos = new String[niveles + 3];
        objetos[0] = "<< /Type /Catalog /Pages 2 0 R /AcroForm << /Fields [4 0 R] >> >>";
        objetos[1] = PAGINAS;
        objetos[2] = pagina("");
        for (int i = 3; i < niveles + 2; i++) {
            objetos[i] = "<< /T (c) /Kids [" + (i + 2) + " 0 R] >>";
        }
        objetos[niveles + 2] = "<< /T (c) /FT /Tx " + acciones + " >>";
        return pdfCrudo(objetos);
    }

    private static byte[] pdfCrudo(String... objetos) {
        StringBuilder salida = new StringBuilder("%PDF-1.4\n");
        StringBuilder tabla = new StringBuilder("0000000000 65535 f \n");
        for (int i = 0; i < objetos.length; i++) {
            tabla.append("%010d 00000 n \n".formatted(salida.length()));
            salida.append(i + 1).append(" 0 obj\n").append(objetos[i]).append("\nendobj\n");
        }
        int inicioDeTabla = salida.length();
        salida.append("xref\n0 ").append(objetos.length + 1).append("\n").append(tabla)
                .append("trailer\n<< /Size ").append(objetos.length + 1).append(" /Root 1 0 R >>\nstartxref\n")
                .append(inicioDeTabla).append("\n%%EOF\n");
        return salida.toString().getBytes(StandardCharsets.ISO_8859_1);
    }

    static byte[] pdf(Consumer<PDDocument> ajuste) throws IOException {
        try (PDDocument documento = new PDDocument(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            documento.addPage(new PDPage(PDRectangle.A4));
            ajuste.accept(documento);
            documento.save(salida);
            return salida.toByteArray();
        }
    }

    private static MockMultipartFile archivo(byte[] contenido) {
        return new MockMultipartFile("archivo", "autorizacion.pdf", "application/pdf", contenido);
    }
}
