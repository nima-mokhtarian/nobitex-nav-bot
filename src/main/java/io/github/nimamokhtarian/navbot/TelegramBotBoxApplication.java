package io.github.nimamokhtarian.navbot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

@SpringBootApplication
@EnableFeignClients
public class TelegramBotBoxApplication {
    public static void main(String[] args) {
        SpringApplication.run(TelegramBotBoxApplication.class, args);
    }
}
