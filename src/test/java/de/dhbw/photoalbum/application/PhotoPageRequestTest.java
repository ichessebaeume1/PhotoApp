package de.dhbw.photoalbum.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.dhbw.photoalbum.domain.ValidationError;
import org.junit.jupiter.api.Test;

class PhotoPageRequestTest {
    @Test
    void acceptsEmptyAndMaximumPages() {
        assertEquals(0, new PhotoPageRequest(0, 0).limit());
        assertEquals(100, new PhotoPageRequest(50, 100).limit());
    }

    @Test
    void rejectsNegativeOffsetsAndLimitsOutsideTheRange() {
        assertThrows(ValidationError.class, () -> new PhotoPageRequest(-1, 50));
        assertThrows(ValidationError.class, () -> new PhotoPageRequest(0, -1));
        assertThrows(ValidationError.class, () -> new PhotoPageRequest(0, 101));
    }
}
