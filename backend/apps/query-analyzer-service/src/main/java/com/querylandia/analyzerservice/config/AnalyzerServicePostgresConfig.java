package com.querylandia.analyzerservice.config;

import com.querylandia.analyzer.infrastructure.config.PostgresProperties;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(PostgresProperties.class)
@ConditionalOnProperty(prefix = "querylandia.postgres", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AnalyzerServicePostgresConfig {

    @Bean(name = "roDataSource", destroyMethod = "close")
    public HikariDataSource roDataSource(PostgresProperties props) {
        HikariConfig cfg = new HikariConfig();
        cfg.setPoolName("ql-svc-ro-pool");
        cfg.setJdbcUrl(props.jdbcUrl());
        cfg.setUsername(props.roUser());
        cfg.setPassword(props.roPassword());
        cfg.setMaximumPoolSize(4);
        cfg.setMinimumIdle(0);
        cfg.setInitializationFailTimeout(-1);
        cfg.setReadOnly(true);
        cfg.setAutoCommit(false);
        return new HikariDataSource(cfg);
    }

    @Bean(name = "sandboxDataSource", destroyMethod = "close")
    public HikariDataSource sandboxDataSource(PostgresProperties props) {
        HikariConfig cfg = new HikariConfig();
        cfg.setPoolName("ql-svc-sandbox-pool");
        cfg.setJdbcUrl(props.jdbcUrl());
        cfg.setUsername(props.sandboxUser());
        cfg.setPassword(props.sandboxPassword());
        cfg.setMaximumPoolSize(2);
        cfg.setMinimumIdle(0);
        cfg.setInitializationFailTimeout(-1);
        cfg.setAutoCommit(true);
        return new HikariDataSource(cfg);
    }

    @Bean(initMethod = "migrate")
    @ConditionalOnProperty(
            prefix = "querylandia.flyway",
            name = "enabled",
            havingValue = "true",
            matchIfMissing = false)
    public Flyway ownerFlyway(PostgresProperties props) {
        return Flyway.configure()
                .dataSource(props.jdbcUrl(), props.ownerUser(), props.ownerPassword())
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .load();
    }
}
