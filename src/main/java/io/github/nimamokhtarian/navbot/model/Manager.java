package io.github.nimamokhtarian.navbot.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class Manager {
    private Long telegramId;
    private String nobitexApiKey;
    private String excelFilePath;
    private List<BannedUser> bannedUsers = new ArrayList<>();
}
