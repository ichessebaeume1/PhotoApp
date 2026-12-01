package de.dhbw.photoalbum.application;

/** Ergebnis eines erfolgreichen Papierkorb-Commits. */
public record TrashResult(boolean cleanupPending) {}
