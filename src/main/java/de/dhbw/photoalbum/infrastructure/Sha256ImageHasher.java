package de.dhbw.photoalbum.infrastructure;

import de.dhbw.photoalbum.application.StagedImage;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.application.port.ImageHasher;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/** Berechnet SHA-256 gestreamt über genau die Bytes des Import-Snapshots. */
public final class Sha256ImageHasher implements ImageHasher {
    private final StagingArea staging;

    public Sha256ImageHasher(StagingArea staging) {
        this.staging = Objects.requireNonNull(staging, "StagingArea fehlt");
    }

    @Override
    public String sha256(StagedImage staged) {
        MessageDigest digest = newDigest();
        try (InputStream in = Files.newInputStream(staging.resolve(staged))) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        } catch (IOException e) {
            throw new StorageError("Die Bilddatei konnte nicht gelesen werden.", e);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            // Jede Java-Plattform muss SHA-256 anbieten.
            throw new IllegalStateException("SHA-256 nicht verfügbar", e);
        }
    }
}
