package com.ankan.flashsale.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    @Bean
    OpenAPI dropZoneApi() {
        return new OpenAPI().info(new Info()
                .title("DropZone API")
                .version("v1")
                .description("Flash sales that do not oversell. Errors use RFC 7807 Problem Details with a stable code."));
    }
}
