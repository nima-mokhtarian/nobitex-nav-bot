package io.github.nimamokhtarian.navbot.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "telegram.bot")
@Data
public class BotConfig {
    private String username;
    private String token;
    private java.util.List<Long> managerIds;
}
