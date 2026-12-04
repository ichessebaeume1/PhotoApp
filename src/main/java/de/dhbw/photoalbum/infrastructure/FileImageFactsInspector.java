package de.dhbw.photoalbum.infrastructure;

import de.dhbw.photoalbum.application.StagedImage;
import de.dhbw.photoalbum.application.error.InspectionError;
import de.dhbw.photoalbum.application.port.ImageFactsInspector;
import de.dhbw.photoalbum.domain.ImageFacts;
import java.io.CharConversionException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Iterator;
import java.util.Locale;
import java.util.Objects;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Ermittelt Größe und tatsächliches Format anhand des Inhalts, nicht der Dateiendung.
 * JPEG und PNG werden an ihrer Signatur erkannt und müssen einen lesbaren Bildkopf haben.
 * SVG muss wohlgeformtes XML mit dem Wurzelelement {@code svg} sein; geprüft wird mit einem
 * SAX-Parser ohne externe Entitäten und ohne Nachladen von DTDs (kein XXE, kein Netzzugriff).
 * SVG-Vorschauen werden separat mit derselben sicheren XML-Parser-Konfiguration gerendert.
 * Unbekannte Inhalte liefern
 * kein Format; die Entscheidung trifft {@link de.dhbw.photoalbum.domain.ImportPolicy}.
 */
public final class FileImageFactsInspector implements ImageFactsInspector {
    static final String JPEG = "JPEG";
    static final String PNG = "PNG";
    static final String SVG = "SVG";
    private static final byte[] JPEG_SIGNATURE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final int HEAD_BYTES = 4096;

    private final StagingArea staging;

    public FileImageFactsInspector(StagingArea staging) {
        this.staging = Objects.requireNonNull(staging, "StagingArea fehlt");
    }

    @Override
    public ImageFacts inspect(StagedImage staged) {
        Path file = staging.resolve(staged);
        try {
            return new ImageFacts(Files.size(file), detectFormat(file));
        } catch (IOException e) {
            throw new InspectionError("Die Bilddatei konnte nicht gelesen werden.", e);
        }
    }

    /** @return JPEG, PNG, SVG oder {@code null}, wenn der Inhalt keinem unterstützten Format entspricht */
    static String detectFormat(Path file) throws IOException {
        byte[] head = readHead(file);
        if (startsWith(head, JPEG_SIGNATURE)) {
            return hasReadableRasterHeader(file) ? JPEG : null;
        }
        if (startsWith(head, PNG_SIGNATURE)) {
            return hasReadableRasterHeader(file) ? PNG : null;
        }
        return looksLikeSvg(head) && isWellFormedSvg(file) ? SVG : null;
    }

    private static byte[] readHead(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            return in.readNBytes(HEAD_BYTES);
        }
    }

    private static boolean startsWith(byte[] content, byte[] signature) {
        return content.length >= signature.length
                && Arrays.equals(content, 0, signature.length, signature, 0, signature.length);
    }

    private static boolean hasReadableRasterHeader(Path file) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(file.toFile())) {
            if (input == null) {
                return false;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return false;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                return reader.getWidth(0) > 0 && reader.getHeight(0) > 0;
            } catch (IOException | RuntimeException e) {
                return false;
            } finally {
                reader.dispose();
            }
        }
    }

    private static boolean looksLikeSvg(byte[] head) {
        String text = new String(head, StandardCharsets.UTF_8);
        if (text.startsWith("﻿")) {
            text = text.substring(1);
        }
        text = text.stripLeading();
        return text.startsWith("<") && text.toLowerCase(Locale.ROOT).contains("<svg");
    }

    /** Liest die ganze Datei als XML; nur ein vollständig wohlgeformtes Dokument mit Wurzel svg zählt. */
    private static boolean isWellFormedSvg(Path file) throws IOException {
        XMLReader parser = secureXmlReader();
        RootElement root = new RootElement();
        parser.setContentHandler(root);
        try (InputStream in = Files.newInputStream(file)) {
            parser.parse(new InputSource(in));
        } catch (SAXException | CharConversionException e) {
            return false;
        }
        return "svg".equals(root.name);
    }

    static XMLReader secureXmlReader() throws IOException {
        try {
            SAXParser parser = secureParserFactory().newSAXParser();
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            return parser.getXMLReader();
        } catch (ParserConfigurationException | SAXException e) {
            throw new IOException("XML-Parser nicht verfügbar", e);
        }
    }

    private static SAXParserFactory secureParserFactory() throws ParserConfigurationException, SAXException {
        SAXParserFactory factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setXIncludeAware(false);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        return factory;
    }

    /** Merkt sich den Namen des Wurzelelements. */
    private static final class RootElement extends DefaultHandler {
        private String name;

        @Override
        public void startElement(String uri, String localName, String qualifiedName, Attributes attributes) {
            if (name == null) {
                name = localName.isEmpty() ? qualifiedName : localName;
            }
        }
    }
}
