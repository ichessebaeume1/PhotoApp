package de.dhbw.photoalbum.application.port;

import de.dhbw.photoalbum.application.Suggestion;
import de.dhbw.photoalbum.application.SuggestionRequest;

/** Optionaler, deaktivierter Port für einen Beschreibungsvorschlag gemäß ADR-004. */
public interface DescriptionSuggester {
    Suggestion suggest(SuggestionRequest request);
}
