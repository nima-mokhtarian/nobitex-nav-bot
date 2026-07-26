package io.github.nimamokhtarian.navbot.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.nimamokhtarian.navbot.model.ActionLogEntry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class ActionLogService {

    private static final Path LOG_PATH = Path.of("data", "action-history.jsonl");

    private final ObjectMapper objectMapper;

    public void recordAdminAction(Long chatId, String action, String details) {
        recordAction(new ActionLogEntry(Instant.now(), "ADMIN", chatId, action, details));
    }

    public void recordMemberAction(Long chatId, String action, String details) {
        recordAction(new ActionLogEntry(Instant.now(), "MEMBER", chatId, action, details));
    }

    public void recordSystemAction(String action, String details) {
        recordAction(new ActionLogEntry(Instant.now(), "SYSTEM", null, action, details));
    }

    private synchronized void recordAction(ActionLogEntry entry) {
        try {
            Files.createDirectories(LOG_PATH.getParent());
            try (BufferedWriter writer = Files.newBufferedWriter(
                    LOG_PATH,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND)) {
                writer.write(objectMapper.writeValueAsString(entry));
                writer.newLine();
            }
        } catch (IOException e) {
            log.warn("Failed to persist action log entry {}", entry, e);
        }
    }
}
