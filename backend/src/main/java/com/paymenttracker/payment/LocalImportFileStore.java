package com.paymenttracker.payment;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

@Component
public class LocalImportFileStore {
    private static final long MAX_FILE_SIZE = 15L * 1024 * 1024;
    private final Path importDirectory;
    private final Path uploadDirectory;

    public LocalImportFileStore(
            @Value("${app.import-dir}") String importDirectory,
            @Value("${app.upload-dir}") String uploadDirectory) {
        this.importDirectory = Paths.get(importDirectory).toAbsolutePath().normalize();
        this.uploadDirectory = Paths.get(uploadDirectory).toAbsolutePath().normalize();
    }

    public Path resolve(String fileReference) throws IOException {
        if (!StringUtils.hasText(fileReference)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A local file path is required.");
        }
        Files.createDirectories(importDirectory);
        Path root = importDirectory.toRealPath();
        Path requested = Paths.get(fileReference.trim());
        Path candidate = (requested.isAbsolute() ? requested : root.resolve(requested)).normalize();
        Path realFile;
        try {
            realFile = candidate.toRealPath();
        } catch (NoSuchFileException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The referenced file was not found inside the configured import folder.", exception);
        }
        if (!realFile.startsWith(root) || !Files.isRegularFile(realFile)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The referenced file was not found inside the configured import folder.");
        }
        if (Files.size(realFile) > MAX_FILE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Imported files must be 15 MB or smaller.");
        }
        return realFile;
    }

    public StoredFile copyIntoUploads(Path source) throws IOException {
        Path root = importDirectory.toRealPath();
        Path realFile = source.toRealPath();
        if (!realFile.startsWith(root) || !Files.isRegularFile(realFile)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Imported files must be inside the configured import folder.");
        }
        if (Files.size(realFile) > MAX_FILE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Imported files must be 15 MB or smaller.");
        }
        String originalName = StringUtils.cleanPath(realFile.getFileName().toString());
        if (!StringUtils.hasText(originalName) || originalName.contains("..")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid imported filename.");
        }
        Files.createDirectories(uploadDirectory);
        Path target = uploadDirectory.resolve(UUID.randomUUID().toString()).normalize();
        Files.copy(realFile, target);
        return new StoredFile(originalName, target.toString());
    }

    public void deleteStoredFile(String storedPath) throws IOException {
        Path path = Paths.get(storedPath).toAbsolutePath().normalize();
        if (path.startsWith(uploadDirectory)) {
            Files.deleteIfExists(path);
        }
    }

    public record StoredFile(String originalName, String path) {}
}
