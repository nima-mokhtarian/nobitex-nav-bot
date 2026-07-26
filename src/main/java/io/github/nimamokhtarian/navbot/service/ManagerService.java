package io.github.nimamokhtarian.navbot.service;

import io.github.nimamokhtarian.navbot.config.BotConfig;
import io.github.nimamokhtarian.navbot.model.BannedUser;
import io.github.nimamokhtarian.navbot.model.Manager;
import io.github.nimamokhtarian.navbot.storage.ManagerStorage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class ManagerService {

    private final BotConfig botConfig;
    private final ManagerStorage managerStorage;

    private Manager cachedManager;

    public synchronized boolean isManager(Long chatId) {
        if (chatId == null) {
            return false;
        }
        return getConfiguredManagerIds().contains(chatId);
    }

    public synchronized boolean isBanned(Long chatId) {
        if (chatId == null) {
            return false;
        }
        return getBannedUsersInternal().stream()
                .anyMatch(user -> chatId.equals(user.chatId()));
    }

    public synchronized void banChat(Long chatId, Long telegramId, String username, String phoneNumber) {
        if (chatId == null) {
            return;
        }
        if (isManager(chatId)) {
            log.warn("Refusing to ban manager chat {}", chatId);
            return;
        }
        List<BannedUser> bannedUsers = getBannedUsersInternal();
        boolean alreadyBanned = bannedUsers.stream().anyMatch(user -> chatId.equals(user.chatId()));
        if (!alreadyBanned) {
            bannedUsers.add(BannedUser.builder()
                    .chatId(chatId)
                    .telegramId(telegramId)
                    .username(username)
                    .phoneNumber(phoneNumber)
                    .bannedAt(Instant.now())
                    .build());
            managerStorage.save(getManager());
            log.warn("Chat {} banned from accessing the bot", chatId);
        }
    }

    public synchronized List<BannedUser> listBannedUsers() {
        return List.copyOf(getBannedUsersInternal());
    }

    public synchronized boolean unbanChatId(Long chatId) {
        if (chatId == null) {
            return false;
        }
        List<BannedUser> bannedUsers = getBannedUsersInternal();
        boolean removed = bannedUsers.removeIf(user -> chatId.equals(user.chatId()));
        if (removed) {
            managerStorage.save(getManager());
            log.info("Chat {} unbanned", chatId);
        }
        return removed;
    }

    public synchronized void clearBans() {
        List<BannedUser> bannedUsers = getBannedUsersInternal();
        if (bannedUsers.isEmpty()) {
            return;
        }
        bannedUsers.clear();
        managerStorage.save(getManager());
        log.info("All bans cleared");
    }

    public synchronized Optional<String> getApiKey() {
        return Optional.ofNullable(getManager().getNobitexApiKey())
                .filter(StringUtils::hasText);
    }

    public synchronized void updateApiKey(String apiKey) {
        Manager manager = getManager();
        manager.setNobitexApiKey(apiKey);
        managerStorage.save(manager);
        log.info("Manager API key updated");
    }

    public synchronized Optional<String> getExcelPath() {
        return Optional.ofNullable(getManager().getExcelFilePath())
                .filter(StringUtils::hasText);
    }

    public synchronized void updateExcelPath(Path path) {
        Manager manager = getManager();
        manager.setExcelFilePath(path.toAbsolutePath().toString());
        managerStorage.save(manager);
        log.info("Excel path updated to {}", path);
    }

    private Manager getManager() {
        if (cachedManager == null) {
            cachedManager = managerStorage.load();
            if (cachedManager.getBannedUsers() == null) {
                cachedManager.setBannedUsers(new ArrayList<>());
            }
        }
        return cachedManager;
    }

    private List<BannedUser> getBannedUsersInternal() {
        Manager manager = getManager();
        if (manager.getBannedUsers() == null) {
            manager.setBannedUsers(new ArrayList<>());
        }
        return manager.getBannedUsers();
    }

    private Set<Long> getConfiguredManagerIds() {
        Set<Long> managerIds = new HashSet<>();
        if (botConfig.getManagerIds() != null) {
            botConfig.getManagerIds().stream()
                    .filter(id -> id != null && id > 0)
                    .forEach(managerIds::add);
        }
        return managerIds;
    }
}
