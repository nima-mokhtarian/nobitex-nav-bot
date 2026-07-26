package io.github.nimamokhtarian.navbot.model;

import org.telegram.telegrambots.meta.exceptions.TelegramApiException;

public class NobitexBotException extends RuntimeException {
    public NobitexBotException(String botRegistrationFailed, TelegramApiException e) {
        super(botRegistrationFailed, e);
    }
}
