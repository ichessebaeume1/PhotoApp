package de.dhbw.photoalbum.application;

import java.util.Objects;
import java.util.UUID;

/** Opaker Verweis auf einen unveränderlichen Import-Snapshot. */
public record StagedImage(UUID token) {
    public StagedImage {
        Objects.requireNonNull(token, "Snapshot-Token fehlt");
    }
}
