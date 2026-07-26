package io.github.nimamokhtarian.navbot.bot;

import io.github.nimamokhtarian.navbot.config.BotConfig;
import io.github.nimamokhtarian.navbot.model.BannedUser;
import io.github.nimamokhtarian.navbot.model.CancellationResponse;
import io.github.nimamokhtarian.navbot.model.Member;
import io.github.nimamokhtarian.navbot.model.NobitexBotException;
import io.github.nimamokhtarian.navbot.repository.MemberRepository;
import io.github.nimamokhtarian.navbot.service.ActionLogService;
import io.github.nimamokhtarian.navbot.service.BoxService;
import io.github.nimamokhtarian.navbot.service.ManagerService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.telegram.telegrambots.bots.TelegramLongPollingBot;
import org.telegram.telegrambots.meta.TelegramBotsApi;
import org.telegram.telegrambots.meta.api.methods.GetFile;
import org.telegram.telegrambots.meta.api.methods.groupadministration.BanChatMember;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Document;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.updatesreceivers.DefaultBotSession;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.DecimalFormat;
import java.util.Locale;
import java.util.Objects;

@Slf4j
@Component
public class BoxBot extends TelegramLongPollingBot implements ApplicationRunner {


    private static final String USER_HELP_TEXT = """
            Available commands:
            /my_share - Show your share value
            /cancel - Request subscription cancellation
            """;
    private static final String ADMIN_HELP_TEXT = """
            Manager commands:
            /nav - Show current wallet balance
            /members - List all members
            /add_member <phoneNumber> <shareValue> <fullName> - Add or update a member
            /remove_member <phoneNumber> - Mark a member as deleted
            /my_share <phoneNumber> - Lookup member share by phone
            /cancel_requests - List pending cancellation requests
            /banned - List banned users
            /unban <chatId> - Unban a user by chat ID
            /unban_all - Clear all bans
            /set_api <token> - Set Nobitex API token
            /confirm_cancel <phoneNumber> - Approve the latest cancellation request
            Send Excel file to update members (first row must contain PhoneNumber, ShareValue, Active columns)
            """;
    private static final DecimalFormat SHARE_DECIMAL_FORMAT = new DecimalFormat("#,##0.##");
    private static final Path EXCEL_DESTINATION = Path.of("data", "members.xlsx");
    private final BotConfig botConfig;
    private final BoxService boxService;
    private final ManagerService managerService;
    private final MemberRepository memberRepository;
    private final ActionLogService actionLogService;

    public BoxBot(
            BotConfig botConfig,
            BoxService boxService,
            ManagerService managerService,
            MemberRepository memberRepository,
            ActionLogService actionLogService
    ) {
        super(botConfig.getToken());
        this.botConfig = botConfig;
        this.boxService = boxService;
        this.managerService = managerService;
        this.memberRepository = memberRepository;
        this.actionLogService = actionLogService;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            TelegramBotsApi botsApi = new TelegramBotsApi(DefaultBotSession.class);
            botsApi.registerBot(this);
            log.info("Bot '{}' registered and polling started successfully.", getBotUsername());
        } catch (TelegramApiException e) {
            log.error("Failed to register bot", e);
            throw new NobitexBotException("Bot registration failed", e);
        }
    }

    @Override
    public String getBotUsername() {
        return botConfig.getUsername();
    }

    @Override
    public void onUpdateReceived(Update update) {
        log.debug("Update received. hasMessage={} hasCallback={}", update.hasMessage(), update.hasCallbackQuery());
        if (!update.hasMessage()) {
            return;
        }
        Message message = update.getMessage();
        Long chatId = message.getChatId();

        if (!ensureAuthorizedUser(message)) {
            return;
        }

        if (message.hasDocument()) {
            handleDocumentUpload(message);
            return;
        }

        if (message.hasContact()) {
            sendMessage(chatId, "Phone number received. You can now use the bot commands.");
            return;
        }

        if (!message.hasText()) {
            sendMessage(chatId, "Unsupported message type. Use text commands only.");
            return;
        }

        String text = message.getText().trim();
        log.info("Received message: '{}' from {}", text, chatId);
        processTextMessage(message, text);
    }

    private void processTextMessage(Message message, String text) {
        Long chatId = message.getChatId();
        boolean isManager = managerService.isManager(chatId);
        User from = message.getFrom();
        Long telegramId = from != null ? from.getId() : null;

        if ("/start".equalsIgnoreCase(text)) {
            sendMessage(chatId, "Welcome to Nobitex Nav Bot. Use /help to see available commands.");
            logAction(isManager, chatId, "START", "Displayed welcome message");
            return;
        }

        if ("/help".equalsIgnoreCase(text)) {
            sendHelpMessage(chatId, isManager);
            logAction(isManager, chatId, "HELP", "Requested help text");
            return;
        }

        if ("/nav".equalsIgnoreCase(text)) {
            if (!isManager) {
                sendMessage(chatId, "This command is available to the manager only.");
                return;
            }
            sendMessage(chatId, boxService.getWalletBalance());
            logAdminAction(chatId, "NAV", "Requested wallet balance");
            return;
        }

        if ("/cancel_requests".equalsIgnoreCase(text)) {
            if (!isManager) {
                sendMessage(chatId, "This command is available to the manager only.");
                return;
            }
            sendMessage(chatId, boxService.getPendingCancellationRequests());
            logAdminAction(chatId, "LIST_CANCELLATION_REQUESTS", "Viewed pending cancellations");
            return;
        }

        if ("/members".equalsIgnoreCase(text)) {
            if (!isManager) {
                sendMessage(chatId, "This command is available to the manager only.");
                return;
            }
            sendMessage(chatId, boxService.getMemberList());
            logAdminAction(chatId, "LIST_MEMBERS", "Requested member roster");
            return;
        }

        if (text.startsWith("/add_member")) {
            handleAddMember(chatId, text);
            return;
        }

        if (text.startsWith("/remove_member")) {
            handleRemoveMember(chatId, text);
            return;
        }

        if ("/banned".equalsIgnoreCase(text)) {
            if (!isManager) {
                sendMessage(chatId, "This command is available to the manager only.");
                return;
            }
            sendMessage(chatId, formatBannedUsers());
            logAdminAction(chatId, "LIST_BANNED", "Viewed banned users");
            return;
        }

        if ("/unban_all".equalsIgnoreCase(text)) {
            if (!isManager) {
                sendMessage(chatId, "This command is available to the manager only.");
                return;
            }
            managerService.clearBans();
            sendMessage(chatId, "All banned users have been cleared.");
            logAdminAction(chatId, "UNBAN_ALL", "Cleared all bans");
            return;
        }

        if (text.startsWith("/unban")) {
            if (!isManager) {
                sendMessage(chatId, "This command is available to the manager only.");
                return;
            }
            String argument = extractArgument(text);
            if (!StringUtils.hasText(argument)) {
                sendMessage(chatId, "Usage: /unban <chatId>");
                return;
            }
            try {
                Long targetChatId = Long.parseLong(argument);
                boolean removed = managerService.unbanChatId(targetChatId);
                sendMessage(chatId, removed ? "Chat %s unbanned.".formatted(argument) : "Chat %s was not in the banned list.".formatted(argument));
                logAdminAction(chatId, "UNBAN", "target=%s removed=%s".formatted(argument, removed));
            } catch (NumberFormatException e) {
                sendMessage(chatId, "Invalid chat ID. Please provide a numeric chat ID.");
            }
            return;
        }

        if (text.startsWith("/my_share")) {
            String argument = extractArgument(text);
            String response = boxService.getUserShare(telegramId, argument, isManager);
            sendMessage(chatId, response);
            logAction(isManager, chatId, "MY_SHARE", argument != null ? "argument=" + argument : "self");
            return;
        }

        if (text.startsWith("/cancel")) {
            String argument = extractArgument(text);
            CancellationResponse response = boxService.requestCancel(telegramId, chatId, argument, isManager);
            sendMessage(chatId, response.userMessage());
            if (response.sentToManager() && response.member() != null) {
                notifyManagerOfCancellation(response.member());
            }
            logMemberAction(chatId, "CANCEL_REQUEST", argument != null ? "argument=" + argument : "self");
            return;
        }

        if (text.startsWith("/set_api")) {
            handleSetApi(chatId, text);
            return;
        }

        if (text.startsWith("/confirm_cancel")) {
            handleConfirmCancel(chatId, text);
            return;
        }

        sendMessage(chatId, "Unknown command. Use /help to see available commands.");
    }

    private void handleDocumentUpload(Message message) {
        Long chatId = message.getChatId();
        if (!managerService.isManager(chatId)) {
            sendMessage(chatId, "Only the manager can upload the member list.");
            return;
        }
        Document document = message.getDocument();
        if (document == null) {
            sendMessage(chatId, "Document was not received. Please try again.");
            return;
        }
        String fileName = document.getFileName();
        if (StringUtils.hasText(fileName) && !fileName.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            sendMessage(chatId, "Unsupported file type. Please upload an .xlsx Excel file.");
            return;
        }
        Path downloadedPath = null;
        try {
            Files.createDirectories(EXCEL_DESTINATION.getParent());
            GetFile getFile = new GetFile(document.getFileId());
            org.telegram.telegrambots.meta.api.objects.File remoteFile = execute(getFile);
            File downloaded = downloadFile(remoteFile);
            downloadedPath = downloaded.toPath();
            Files.copy(downloadedPath, EXCEL_DESTINATION, StandardCopyOption.REPLACE_EXISTING);
            managerService.updateExcelPath(EXCEL_DESTINATION);
            int memberCount = memberRepository.findAll().size();
            sendMessage(chatId, "Member list updated successfully. Loaded %d members.".formatted(memberCount));
            logAdminAction(chatId, "UPLOAD_MEMBERS", "Excel synced (%d members)".formatted(memberCount));
        } catch (Exception e) {
            log.error("Failed to handle Excel upload", e);
            sendMessage(chatId, "Failed to save Excel file. Please try again.");
        } finally {
            if (downloadedPath != null) {
                try {
                    Files.deleteIfExists(downloadedPath);
                } catch (IOException e) {
                    log.warn("Unable to delete temporary Excel file {}", downloadedPath, e);
                }
            }
        }
    }

    private void handleSetApi(Long chatId, String text) {
        if (!managerService.isManager(chatId)) {
            sendMessage(chatId, "Only the manager can configure the API key.");
            return;
        }
        String apiKey = extractArgument(text);
        if (!StringUtils.hasText(apiKey)) {
            sendMessage(chatId, "Usage: /set_api <Nobitex API token>");
            return;
        }
        managerService.updateApiKey(apiKey);
        sendMessage(chatId, "Nobitex API token updated.");
        logAdminAction(chatId, "SET_API", "Updated Nobitex API token");
    }

    private void handleConfirmCancel(Long chatId, String text) {
        if (!managerService.isManager(chatId)) {
            sendMessage(chatId, "Only the manager can confirm cancellations.");
            return;
        }
        String phoneNumber = extractArgument(text);
        if (!StringUtils.hasText(phoneNumber)) {
            sendMessage(chatId, "Usage: /confirm_cancel <phoneNumber>");
            return;
        }
        String confirmation = boxService.confirmCancellation(chatId, phoneNumber);
        sendMessage(chatId, confirmation);
        logAdminAction(chatId, "CONFIRM_CANCEL", "phone=%s".formatted(phoneNumber));
        boxService.consumePendingRequestChatId(phoneNumber)
                .ifPresent(memberChatId -> sendMessage(memberChatId, "Manager processed your cancellation. Payment will be settled shortly."));
    }

    private void handleAddMember(Long chatId, String text) {
        if (!managerService.isManager(chatId)) {
            sendMessage(chatId, "This command is available to the manager only.");
            return;
        }
        String args = extractArgument(text);
        if (!StringUtils.hasText(args)) {
            sendMessage(chatId, "Usage: /add_member <phoneNumber> <shareValue> <fullName>");
            return;
        }
        String[] parts = args.split("\\s+", 3);
        if (parts.length < 3) {
            sendMessage(chatId, "Usage: /add_member <phoneNumber> <shareValue> <fullName>");
            return;
        }
        BigDecimal shareValue;
        try {
            shareValue = new BigDecimal(parts[1].replace(",", ""));
        } catch (NumberFormatException e) {
            sendMessage(chatId, "Share value must be a valid number.");
            return;
        }
        String response = boxService.addMember(parts[0], parts[2], shareValue);
        sendMessage(chatId, response);
        logAdminAction(chatId, "ADD_MEMBER", "phone=%s".formatted(parts[0]));
    }

    private void handleRemoveMember(Long chatId, String text) {
        if (!managerService.isManager(chatId)) {
            sendMessage(chatId, "This command is available to the manager only.");
            return;
        }
        String phoneNumber = extractArgument(text);
        if (!StringUtils.hasText(phoneNumber)) {
            sendMessage(chatId, "Usage: /remove_member <phoneNumber>");
            return;
        }
        String response = boxService.removeMember(phoneNumber);
        sendMessage(chatId, response);
        logAdminAction(chatId, "REMOVE_MEMBER", "phone=%s".formatted(phoneNumber));
    }

    private String extractArgument(String text) {
        int spaceIndex = text.indexOf(' ');
        if (spaceIndex == -1) {
            return null;
        }
        return text.substring(spaceIndex + 1).trim();
    }

    private void logAction(boolean isManager, Long chatId, String action, String details) {
        if (isManager) {
            logAdminAction(chatId, action, details);
        } else {
            logMemberAction(chatId, action, details);
        }
    }

    private void logAdminAction(Long chatId, String action, String details) {
        actionLogService.recordAdminAction(chatId, action, details);
    }

    private void logMemberAction(Long chatId, String action, String details) {
        actionLogService.recordMemberAction(chatId, action, details);
    }

    private void notifyManagerOfCancellation(Member member) {
        var managerIds = botConfig.getManagerIds();
        if (managerIds == null || managerIds.isEmpty()) {
            return;
        }
        String share = member.getShareValue() != null
                ? SHARE_DECIMAL_FORMAT.format(member.getShareValue())
                : "N/A";
        StringBuilder builder = new StringBuilder()
                .append("Cancellation request received:\n");
        if (StringUtils.hasText(member.getFullName())) {
            builder.append("Name: ").append(member.getFullName()).append("\n");
        }
        if (StringUtils.hasText(member.getPhoneNumber())) {
            builder.append("Phone: ").append(member.getPhoneNumber()).append("\n");
        }
        builder.append("Share units: ").append(share).append("\n")
                .append("Use /confirm_cancel ").append(member.getPhoneNumber()).append(" to approve.");
        for (Long managerId : managerIds) {
            if (managerId != null) {
                sendMessage(managerId, builder.toString());
            }
        }
    }

    private boolean ensureAuthorizedUser(Message message) {
        Long chatId = message.getChatId();
        if (managerService.isManager(chatId)) {
            return true;
        }
        if (managerService.isBanned(chatId)) {
            log.warn("Ignoring update from banned chat {}", chatId);
            return false;
        }
        if (managerService.getExcelPath().isEmpty()) {
            // Nothing to validate against yet.
            return true;
        }
        User from = message.getFrom();
        Long telegramId = from != null ? from.getId() : null;
        String phoneNumber = extractPhoneNumber(message);

        return memberRepository.findByTelegramAccount(telegramId, phoneNumber)
                .map(member -> {
                    if (!member.isActive()) {
                        sendMessage(chatId, "Your subscription is inactive. Please contact the manager.");
                        return false;
                    }
                    if (member.getTelegramId() == null && telegramId != null) {
                        memberRepository.updateTelegramBinding(member.getPhoneNumber(), telegramId);
                    }
                    return true;
                })
                .orElseGet(() -> {
                    if (!StringUtils.hasText(phoneNumber)) {
                        requestPhoneVerification(chatId);
                        return false;
                    }
                    banUnauthorizedUser(message, phoneNumber);
                    return false;
                });
    }

    private void banUnauthorizedUser(Message message, String phoneNumber) {
        Long chatId = message.getChatId();
        User from = message.getFrom();
        Long telegramId = from != null ? from.getId() : null;
        String username = from != null ? from.getUserName() : null;
        managerService.banChat(chatId, telegramId, username, phoneNumber);
        sendMessage(chatId, "You are not authorized to use this bot.");
        if (BooleanUtils.isTrue(message.getChat().isUserChat())) {
            return;
        }
        if (from == null) {
            return;
        }
        BanChatMember banChatMember = new BanChatMember();
        banChatMember.setChatId(chatId.toString());
        banChatMember.setUserId(from.getId());
        try {
            execute(banChatMember);
            log.info("Banned unauthorized user {} from chat {}", from.getId(), chatId);
        } catch (Exception e) {
            log.warn("Failed to ban unauthorized user {} from chat {}", from.getId(), chatId, e);
        }
    }

    private void requestPhoneVerification(Long chatId) {
        sendMessage(chatId, "Please share your registered phone number by sending your Telegram contact before using this bot.");
    }

    private String extractPhoneNumber(Message message) {
        if (!message.hasContact()) {
            return null;
        }
        org.telegram.telegrambots.meta.api.objects.Contact contact = message.getContact();
        if (contact == null || !StringUtils.hasText(contact.getPhoneNumber())) {
            return null;
        }
        User from = message.getFrom();
        if (contact.getUserId() != null && from != null && !Objects.equals(contact.getUserId(), from.getId())) {
            return null;
        }
        return contact.getPhoneNumber().replaceAll("\\D", "");
    }

    private String formatBannedUsers() {
        var bannedUsers = managerService.listBannedUsers();
        if (bannedUsers.isEmpty()) {
            return "No users are currently banned.";
        }
        StringBuilder builder = new StringBuilder("Banned users:\n");
        int index = 1;
        for (BannedUser user : bannedUsers) {
            builder.append(index++).append(". Chat ID: ").append(user.chatId());
            if (StringUtils.hasText(user.username())) {
                builder.append(" | Username: @").append(user.username());
            }
            if (StringUtils.hasText(user.phoneNumber())) {
                builder.append(" | Phone: ").append(user.phoneNumber());
            }
            if (user.bannedAt() != null) {
                builder.append(" | Since: ").append(user.bannedAt());
            }
            builder.append("\n");
        }
        return builder.toString().trim();
    }

    private void sendHelpMessage(Long chatId, boolean isManager) {
        StringBuilder builder = new StringBuilder(USER_HELP_TEXT.trim());
        if (isManager) {
            builder.append("\n\n").append(ADMIN_HELP_TEXT.trim());
        }
        sendMessage(chatId, builder.toString());
    }

    private void sendMessage(Long chatId, String text) {
        if (!StringUtils.hasText(text)) {
            return;
        }
        SendMessage message = new SendMessage(chatId.toString(), text);
        try {
            execute(message);
        } catch (Exception e) {
            log.error("Error sending message", e);
        }
    }
}
