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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SaneamientoDePdfTest {

    private static final Set<TipoArchivo> PDF = Set.of(TipoArchivo.PDF);
    private static final long LIMITE = 5L * 1024 * 1024;
    private static final String CON_CODIGO =
            "El PDF contiene código JavaScript. Expórtelo de nuevo como PDF simple e intente otra vez.";
    private static final String CON_ADJUNTOS =
            "El PDF contiene archivos incrustados. Expórtelo de nuevo como PDF simple, sin adjuntos, e intente otra vez.";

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
