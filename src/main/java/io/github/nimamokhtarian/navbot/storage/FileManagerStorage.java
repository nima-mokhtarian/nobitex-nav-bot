package io.github.nimamokhtarian.navbot.storage;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.nimamokhtarian.navbot.model.Manager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Slf4j
@Component
@RequiredArgsConstructor
public class FileManagerStorage implements ManagerStorage {

    private static final String STORAGE_DIR = "data";
    private static final String STORAGE_FILE = "manager-settings.json";

    private final ObjectMapper objectMapper;

    @Override
    public Manager load() {
        Path file = ensureStorageFile();
        if (Files.exists(file)) {
            try {
                return objectMapper.readValue(file.toFile(), Manager.class);
            } catch (IOException e) {
                log.error("Failed to read manager settings, creating new defaults", e);
            }
        }
        return new Manager();
    }

    @Override
    public void save(Manager manager) {
        Path file = ensureStorageFile();
        try {
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), manager);
        } catch (IOException e) {
            log.error("Failed to persist manager settings", e);
        }
    }

    private Path ensureStorageFile() {
        Path directory = Path.of(STORAGE_DIR);
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            log.error("Unable to create configuration directory {}", directory, e);
        }
        return directory.resolve(STORAGE_FILE);
    }
}
