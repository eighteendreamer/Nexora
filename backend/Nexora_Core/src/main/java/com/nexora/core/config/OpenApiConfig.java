package com.nexora.core.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI 文档装配。
 *
 * <p>对应实施文档 §44「API 规范」：统一前缀 {@code /api/v1/{module}/...}，
 * 所有 API 需具备 OpenAPI、Validation、Permission、Audit、TraceId。
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    /**
     * 平台 OpenAPI 元信息。
     *
     * @return OpenAPI 定义
     */
    @Bean
    public OpenAPI nexoraOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Nexora API")
                        .version("v1")
                        .description("企业研发与运维一体化 SaaS API 文档。"
                                + "统一响应体见实施文档 §45，所有接口携带 X-Trace-Id。"));
    }
}
