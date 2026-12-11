package com.querylandia.analyzerservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;

@SpringBootApplication(
        scanBasePackages = {"com.querylandia.analyzer", "com.querylandia.analyzerservice"},
        exclude = {DataSourceAutoConfiguration.class, FlywayAutoConfiguration.class})
public class QueryAnalyzerServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(QueryAnalyzerServiceApplication.class, args);
    }
}
