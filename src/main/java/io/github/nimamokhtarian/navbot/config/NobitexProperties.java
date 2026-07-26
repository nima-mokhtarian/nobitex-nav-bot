package io.github.nimamokhtarian.navbot.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "nobitex")
@Data
public class NobitexProperties {

    private String baseUrl;
    private String currency;
}
