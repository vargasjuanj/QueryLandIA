package com.querylandia.monolith;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;

@SpringBootApplication(
        scanBasePackages = "com.querylandia",
        exclude = {DataSourceAutoConfiguration.class, FlywayAutoConfiguration.class})
public class QueryLandiaApplication {

    public static void main(String[] args) {
        SpringApplication.run(QueryLandiaApplication.class, args);
    }
}
