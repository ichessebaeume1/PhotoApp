package de.dhbw.photoalbum.domain;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ImportPolicyTest {
    @Test
    void acceptsExactMaximumSizeAndSupportedFormatsRegardlessOfCase() {
        assertDoesNotThrow(() -> ImportPolicy.DEFAULT.check(new ImageFacts(50_000_000, "jPg")));
        assertDoesNotThrow(() -> ImportPolicy.DEFAULT.check(new ImageFacts(50_000_000, "JPEG")));
        assertDoesNotThrow(() -> ImportPolicy.DEFAULT.check(new ImageFacts(1, "png")));
        assertDoesNotThrow(() -> ImportPolicy.DEFAULT.check(new ImageFacts(1, "SVG")));
    }

    @Test
    void rejectsEmptyOversizedAndUnsupportedImages() {
        assertThrows(ValidationError.class, () -> ImportPolicy.DEFAULT.check(new ImageFacts(0, "PNG")));
        assertThrows(ValidationError.class,
                () -> ImportPolicy.DEFAULT.check(new ImageFacts(50_000_001, "PNG")));
        assertThrows(ValidationError.class, () -> ImportPolicy.DEFAULT.check(new ImageFacts(1, "GIF")));
        assertThrows(ValidationError.class, () -> ImportPolicy.DEFAULT.check(null));
    }
}
