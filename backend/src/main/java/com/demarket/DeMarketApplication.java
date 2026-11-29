package com.demarket;

import com.demarket.common.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * deMarket - African second-hand marketplace.
 * Modular monolith: every top-level package under com.demarket is a logical module.
 * Each module groups its Spring Data repositories as nested interfaces in a single {@code *Repositories} class.
 */
@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
@EnableJpaRepositories(considerNestedRepositories = true)
public class DeMarketApplication {

    public static void main(String[] args) {
        SpringApplication.run(DeMarketApplication.class, args);
    }
}
