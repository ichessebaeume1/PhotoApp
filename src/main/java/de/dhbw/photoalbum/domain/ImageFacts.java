package de.dhbw.photoalbum.domain;

/** Technisch erkannte Fakten eines Import-Snapshots. */
public record ImageFacts(long sizeBytes, String detectedFormat) {}
