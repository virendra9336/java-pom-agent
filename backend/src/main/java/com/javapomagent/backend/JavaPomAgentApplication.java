package com.javapomagent.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class JavaPomAgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(JavaPomAgentApplication.class, args);
    }

    @Bean
    public org.springframework.ai.chat.client.ChatClient chatClient(
            org.springframework.ai.chat.client.ChatClient.Builder builder) {
        return builder.build();
    }
}
