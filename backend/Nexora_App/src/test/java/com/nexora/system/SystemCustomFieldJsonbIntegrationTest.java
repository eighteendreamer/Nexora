package com.nexora.system;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.AbstractIntegrationTest;
import com.nexora.system.domain.model.CustomFieldCode;
import com.nexora.system.domain.model.CustomFieldDefinition;
import com.nexora.system.domain.model.FieldType;
import com.nexora.system.domain.repository.CustomFieldRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * 自定义字段定义的 {@code jsonb} 往返集成测试。
 *
 * <p>{@code options} 与 {@code validation} 在库里是 {@code jsonb}，
 * 而 MyBatis 默认按 {@code varchar} 绑定 {@code String} 参数，
 * PostgreSQL 不允许 {@code varchar} 隐式转 {@code jsonb}。这条约束只有真实数据库能验证，
 * 因此这里专门覆盖「带选项的字段定义能存能取」。
 */
@Transactional
class SystemCustomFieldJsonbIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT_ID = 9_500_002L;

    @Autowired
    private CustomFieldRepository customFieldRepository;

    @Test
    @DisplayName("带 options / validation 的字段定义可存可读（jsonb 往返）")
    void 带选项的字段定义往返() {
        String code = "opt_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        CustomFieldDefinition definition = CustomFieldDefinition.of(
                null,
                TENANT_ID,
                "project",
                CustomFieldCode.of(code),
                "优先级",
                FieldType.SELECT,
                false,
                null,
                "[{\"label\":\"高\",\"value\":\"high\"}]",
                "{\"min\":0}",
                10,
                true);

        CustomFieldDefinition saved = customFieldRepository.saveDefinition(definition);

        assertThat(saved.id()).isNotNull();
        List<CustomFieldDefinition> found =
                customFieldRepository.findDefinitions(TENANT_ID, "project");
        assertThat(found).hasSize(1);
        assertThat(found.get(0).options()).contains("\"high\"");
        assertThat(found.get(0).validation()).contains("\"min\"");
    }
}
