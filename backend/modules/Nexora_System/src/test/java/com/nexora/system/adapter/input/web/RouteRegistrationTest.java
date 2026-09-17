package com.nexora.system.adapter.input.web;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.core.common.exception.GlobalExceptionHandler;
import com.nexora.core.module.ModuleGuardInterceptor;
import com.nexora.core.module.ModuleRegistry;
import com.nexora.system.application.CustomFieldCommandService;
import com.nexora.system.application.CustomFieldQueryService;
import com.nexora.system.application.DictionaryCommandService;
import com.nexora.system.application.DictionaryQueryService;
import com.nexora.system.application.FeatureFlagCommandService;
import com.nexora.system.application.FeatureFlagQueryService;
import com.nexora.system.application.MenuCommandService;
import com.nexora.system.application.MenuQueryService;
import com.nexora.system.application.ModuleCommandService;
import com.nexora.system.application.ModuleQueryService;
import com.nexora.system.application.SystemConfigCommandService;
import com.nexora.system.application.SystemConfigQueryService;
import com.nexora.system.application.ThemeCommandService;
import com.nexora.system.application.ThemeQueryService;
import com.nexora.system.domain.repository.CustomFieldRepository;
import com.nexora.system.domain.repository.CustomStatusRepository;
import com.nexora.system.domain.repository.CustomTagRepository;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.json.JsonMapper;

/** 路由契约测试：控制器注册出来的路由必须与 04-api-contract.md §2–§9 一致。 */
class RouteRegistrationTest {

    @Configuration
    @EnableWebMvc
    static class Controllers {

        @Bean
        MenuController menuController() {
            return new MenuController(mock(MenuCommandService.class), mock(MenuQueryService.class));
        }

        @Bean
        ModuleController moduleController() {
            return new ModuleController(
                    mock(ModuleCommandService.class), mock(ModuleQueryService.class));
        }

        @Bean
        SystemConfigController systemConfigController() {
            return new SystemConfigController(
                    mock(SystemConfigCommandService.class), mock(SystemConfigQueryService.class));
        }

        @Bean
        FeatureFlagController featureFlagController() {
            return new FeatureFlagController(
                    mock(FeatureFlagCommandService.class), mock(FeatureFlagQueryService.class));
        }

        @Bean
        DictionaryController dictionaryController() {
            return new DictionaryController(
                    mock(DictionaryCommandService.class), mock(DictionaryQueryService.class));
        }

        @Bean
        CustomFieldController customFieldController() {
            return new CustomFieldController(
                    mock(CustomFieldCommandService.class),
                    mock(CustomFieldQueryService.class),
                    mock(CustomFieldRepository.class),
                    JsonMapper.builder().build());
        }

        @Bean
        CustomStatusController customStatusController() {
            return new CustomStatusController(mock(CustomStatusRepository.class));
        }

        @Bean
        CustomTagController customTagController() {
            return new CustomTagController(mock(CustomTagRepository.class));
        }

        @Bean
        ThemeController themeController() {
            return new ThemeController(mock(ThemeCommandService.class), mock(ThemeQueryService.class));
        }
    }

    @Test
    void 契约路由全部注册() {
        AnnotationConfigWebApplicationContext context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(Controllers.class);
        context.refresh();
        RequestMappingHandlerMapping mapping = context.getBean(RequestMappingHandlerMapping.class);
        Set<String> routes = new HashSet<>();
        for (Map.Entry<RequestMappingInfo, ?> entry : mapping.getHandlerMethods().entrySet()) {
            Set<String> patterns = entry.getKey().getPathPatternsCondition().getPatternValues();
            Set<RequestMethod> methods = entry.getKey().getMethodsCondition().getMethods();
            for (String pattern : patterns) {
                for (RequestMethod method : methods) {
                    routes.add(method.name() + " " + pattern);
                }
            }
        }
        List<String> expected = List.of(
                "GET /api/v1/system/menus",
                "GET /api/v1/system/menus/tree",
                "POST /api/v1/system/menus",
                "PATCH /api/v1/system/menus/{menuId}",
                "DELETE /api/v1/system/menus/{menuId}",
                "GET /api/v1/system/modules",
                "POST /api/v1/system/modules/{moduleName}/enable",
                "POST /api/v1/system/modules/{moduleName}/disable",
                "GET /api/v1/system/configs",
                "PUT /api/v1/system/configs/{key}",
                "DELETE /api/v1/system/configs/{key}",
                "GET /api/v1/system/feature-flags",
                "PUT /api/v1/system/feature-flags/{code}",
                "GET /api/v1/system/dictionaries",
                "POST /api/v1/system/dictionaries",
                "PATCH /api/v1/system/dictionaries/{typeId}",
                "DELETE /api/v1/system/dictionaries/{typeId}",
                "GET /api/v1/system/dictionaries/{typeId}/items",
                "POST /api/v1/system/dictionaries/{typeId}/items",
                "PATCH /api/v1/system/dictionary-items/{itemId}",
                "DELETE /api/v1/system/dictionary-items/{itemId}",
                "GET /api/v1/system/custom-fields",
                "POST /api/v1/system/custom-fields",
                "PATCH /api/v1/system/custom-fields/{fieldId}",
                "DELETE /api/v1/system/custom-fields/{fieldId}",
                "GET /api/v1/system/custom-fields/{fieldId}/impact",
                "GET /api/v1/system/custom-field-values",
                "PUT /api/v1/system/custom-field-values",
                "GET /api/v1/system/custom-statuses",
                "POST /api/v1/system/custom-statuses",
                "GET /api/v1/system/custom-tags",
                "POST /api/v1/system/custom-tags",
                "GET /api/v1/system/themes",
                "PUT /api/v1/system/themes/{themeCode}");
        List<String> missing = expected.stream().filter(route -> !routes.contains(route)).toList();
        assertTrue(missing.isEmpty(), "缺失路由：" + missing + "；实际注册：" + routes);
        context.close();
    }

    @Test
    void 模块被停用时写操作返回MODULE_DISABLED而读操作放行() throws Exception {
        ModuleRegistry registry = mock(ModuleRegistry.class);
        when(registry.isEnabled("system")).thenReturn(false);
        MockMvc mockMvc =
                MockMvcBuilders.standaloneSetup(
                                new MenuController(
                                        mock(MenuCommandService.class),
                                        mock(MenuQueryService.class)))
                        .setControllerAdvice(new GlobalExceptionHandler())
                        .addMappedInterceptors(
                                new String[] {"/api/v1/system/**"},
                                new ModuleGuardInterceptor("system", registry))
                        .build();
        mockMvc.perform(get("/api/v1/system/menus"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"));
        mockMvc.perform(post("/api/v1/system/menus").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(jsonPath("$.code").value("MODULE_DISABLED"));
        when(registry.isEnabled("system")).thenReturn(true);
        mockMvc.perform(post("/api/v1/system/menus").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
