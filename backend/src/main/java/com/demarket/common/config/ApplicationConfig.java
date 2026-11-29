package com.demarket.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;
import java.time.Clock;

@Configuration
@EnableCaching
@EnableAsync
@EnableScheduling
public class ApplicationConfig implements WebMvcConfigurer {

    private final AppProperties props;

    public ApplicationConfig(AppProperties props) {
        this.props = props;
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    RestClient.Builder restClientBuilder() {
        return RestClient.builder();
    }

    @Bean
    OpenAPI openApi() {
        return new OpenAPI()
                .info(new Info().title("deMarket API").version("1.0")
                        .description("REST API for the deMarket African marketplace. All calls require HTTPS; " +
                                "protected endpoints need a Bearer access token."))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }

    /** Serves locally stored (public) images when the S3 backend is not used. */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        if ("local".equalsIgnoreCase(props.getStorage().getType())) {
            Path dir = Path.of(props.getStorage().getLocalDir()).toAbsolutePath().normalize();
            registry.addResourceHandler("/media/**")
                    .addResourceLocations(dir.toUri().toString())
                    .setCachePeriod(86_400);
        }
    }
}
