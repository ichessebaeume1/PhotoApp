package de.dhbw.photoalbum.application;

import java.net.URI;
import java.util.Objects;

/** Vom Adapter zu prüfende Quellreferenz, etwa eine lokale Datei-URI. */
public record SourceRef(URI uri) {
    public SourceRef {
        Objects.requireNonNull(uri, "Quellreferenz fehlt");
    }
}
