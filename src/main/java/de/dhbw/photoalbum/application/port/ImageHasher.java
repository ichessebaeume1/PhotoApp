package de.dhbw.photoalbum.application.port;

import de.dhbw.photoalbum.application.StagedImage;

public interface ImageHasher {
    /** Liefert SHA-256 als Hex-String aus genau den Bytes des Snapshots. */
    String sha256(StagedImage staged);
}
