package com.goosedoodle;

import java.util.Map;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class GooseDoodleApplication {
    public static void main(String[] args) {
        SpringApplication app = new SpringApplication(GooseDoodleApplication.class);
        String port = System.getenv().getOrDefault("PORT", "3000");
        app.setDefaultProperties(Map.of("server.port", port, "vaadin.productionMode", "true"));
        app.run(args);
    }
}
