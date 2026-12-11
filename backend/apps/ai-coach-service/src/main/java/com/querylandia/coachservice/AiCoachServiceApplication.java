package com.querylandia.coachservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = {"com.querylandia.coach", "com.querylandia.coachservice"})
public class AiCoachServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AiCoachServiceApplication.class, args);
    }
}
