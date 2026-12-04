package de.dhbw.photoalbum.infrastructure;

import de.dhbw.photoalbum.application.error.PersistenceError;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Benannte Sperren, die sowohl Threads dieser Anwendung als auch andere lokale Prozesse
 * serialisieren. Innerhalb der JVM sorgt ein {@link ReentrantLock} für den Ausschluss, weil
 * Betriebssystem-Dateisperren nur zwischen Prozessen wirken. Die Dateisperre wird nur beim
 * ersten (äußersten) Betreten gesetzt, damit verschachtelte Aufrufe desselben Threads möglich sind.
 */
final class FileLocks {
    private static final System.Logger LOG = System.getLogger(FileLocks.class.getName());

    private final Path lockDirectory;
    private static final ConcurrentHashMap<Path, ReentrantLock> LOCAL_LOCKS = new ConcurrentHashMap<>();

    FileLocks(Path lockDirectory) {
        this.lockDirectory = lockDirectory.toAbsolutePath().normalize();
    }

    <T> T withLock(String name, Supplier<T> operation) {
        ReentrantLock localLock = LOCAL_LOCKS.computeIfAbsent(lockDirectory.resolve(name), ignored -> new ReentrantLock());
        localLock.lock();
        FileChannel channel = null;
        try {
            if (localLock.getHoldCount() == 1) {
                channel = acquireFileLock(name);
            }
            return operation.get();
        } finally {
            try {
                // Schließen des Kanals gibt die Dateisperre frei.
                closeQuietly(name, channel);
            } finally {
                localLock.unlock();
            }
        }
    }

    private FileChannel acquireFileLock(String name) {
        Path lockFile = lockDirectory.resolve(name + ".lock");
        FileChannel channel = null;
        try {
            Files.createDirectories(lockDirectory);
            channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            channel.lock();
            return channel;
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Sperre konnte nicht gesetzt werden: " + lockFile, e);
            closeQuietly(name, channel);
            throw new PersistenceError("Die Albumdaten sind gerade nicht zugänglich. Bitte versuche es erneut.", e);
        }
    }

    private static void closeQuietly(String name, FileChannel channel) {
        if (channel == null) {
            return;
        }
        try {
            channel.close();
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Sperre konnte nicht sauber freigegeben werden: " + name, e);
        }
    }
}
