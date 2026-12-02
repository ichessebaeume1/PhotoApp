package de.dhbw.photoalbum.domain;

import java.util.Locale;
import java.util.Set;

public record ImportPolicy(long maxFileBytes, Set<ImageFormat> allowedFormats) {
    public static final ImportPolicy DEFAULT = new ImportPolicy(50_000_000, Set.of(ImageFormat.values()));

    public ImportPolicy {
        if (maxFileBytes < 1) {
            throw new ValidationError("Das Dateigrößenlimit muss positiv sein.");
        }
        if (allowedFormats == null || allowedFormats.isEmpty()) {
            throw new ValidationError("Mindestens ein Bildformat muss zugelassen sein.");
        }
        try {
            allowedFormats = Set.copyOf(allowedFormats);
        } catch (NullPointerException exception) {
            throw new ValidationError("Die Liste der Bildformate enthält einen ungültigen Eintrag.");
        }
    }

    public void check(ImageFacts facts) {
        if (facts == null) {
            throw new ValidationError("Die Bildinformationen fehlen.");
        }
        if (facts.sizeBytes() < 1 || facts.sizeBytes() > maxFileBytes) {
            throw new ValidationError("Die Dateigröße liegt außerhalb des erlaubten Bereichs.");
        }
        String format = facts.detectedFormat();
        if (format == null || allowedFormats.stream().noneMatch(
                allowed -> allowed.name().equals(format.toUpperCase(Locale.ROOT)))) {
            throw new ValidationError("Das erkannte Bildformat wird nicht unterstützt.");
        }
    }

    public enum ImageFormat {
        JPG, JPEG, PNG, SVG
    }
}
