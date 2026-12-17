package com.paylink.shared.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(PayLinkProperties.class)
public class OpenApiConfig {

    @Bean
    public OpenAPI payLinkOpenApi() {
        final Info info = new Info()
                .title("PayLink API")
                .version("1.0.0")
                .description("PayLink bill-payment and digital wallet backend API");
        return new OpenAPI().info(info);
    }
}
