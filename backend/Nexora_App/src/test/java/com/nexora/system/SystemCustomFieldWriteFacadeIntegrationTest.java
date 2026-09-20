package com.nexora.system;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.api.CustomFieldFacade;
import com.nexora.system.api.CustomFieldWriteFacade;
import com.nexora.system.domain.SystemErrorCode;
import com.nexora.system.domain.model.CustomFieldCode;
import com.nexora.system.domain.model.CustomFieldDefinition;
import com.nexora.system.domain.model.FieldType;
import com.nexora.system.domain.repository.CustomFieldRepository;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * 自定义字段写入门面（{@link CustomFieldWriteFacade}）集成测试。
 *
 * <p>它覆盖的是 M06 等业务模块唯一合规的取值写入通道（决策 D4：业务模块不得直接写
 * {@code sys_custom_field_value}）。三条断言对应三个<strong>不会报错、只会静默出错</strong>
 * 的风险：
 *
 * <table border="1">
 *   <caption>覆盖点</caption>
 *   <tr><th>用例</th><th>漏了会怎样</th></tr>
 *   <tr><td>写入后可查</td><td>写入「成功」但读不到——业务对象上的扩展字段永远为空</td></tr>
 *   <tr><td>整体替换清空未提交项</td><td>界面上删掉的取值残留在库里，且没有任何提示</td></tr>
 *   <tr><td>跨租户隔离</td><td>一个租户能读到另一个租户的取值——静默越权</td></tr>
 *   <tr><td>取值与字段类型不匹配被拒</td><td>脏值进库，读的时候才在界面报错，无法定位来源</td></tr>
 * </table>
 */
@Transactional
class SystemCustomFieldWriteFacadeIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT_ID = 9_500_201L;
    private static final long OTHER_TENANT_ID = 9_500_202L;
    private static final String ENTITY_TYPE = "project";
    private static final long ENTITY_ID = 8_800_001L;

    @Autowired
    private CustomFieldWriteFacade writeFacade;

    @Autowired
    private CustomFieldFacade readFacade;

    @Autowired
    private CustomFieldRepository customFieldRepository;

    /**
     * 建一个字段定义并返回其标识。
     *
     * @param tenantId 租户标识
     * @param fieldType 字段类型
     * @param code 字段编码
     * @return 字段定义标识
     */
    private long createDefinition(long tenantId, FieldType fieldType, String code) {
        CustomFieldDefinition saved = customFieldRepository.saveDefinition(CustomFieldDefinition.of(
                null,
                tenantId,
                ENTITY_TYPE,
                CustomFieldCode.of(code),
                "标签",
                fieldType,
                false,
                null,
                null,
                null,
                0,
                true));
        return saved.id();
    }

    private static String code(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    @Test
    @DisplayName("写入的取值可按同一租户读回")
    void 写入后可查() {
        long fieldId = createDefinition(TENANT_ID, FieldType.STRING, code("wf_"));

        writeFacade.replaceValues(TENANT_ID, ENTITY_TYPE, ENTITY_ID, Map.of(fieldId, "v1"));

        assertThat(readFacade.values(TENANT_ID, ENTITY_TYPE, ENTITY_ID))
                .containsEntry(fieldId, "v1");
    }

    @Test
    @DisplayName("整体替换语义：未提交的字段被清空")
    void 整体替换清空未提交的取值() {
        long keep = createDefinition(TENANT_ID, FieldType.STRING, code("keep_"));
        long drop = createDefinition(TENANT_ID, FieldType.STRING, code("drop_"));
        writeFacade.replaceValues(
                TENANT_ID, ENTITY_TYPE, ENTITY_ID, Map.of(keep, "a", drop, "b"));

        writeFacade.replaceValues(TENANT_ID, ENTITY_TYPE, ENTITY_ID, Map.of(keep, "a2"));

        assertThat(readFacade.values(TENANT_ID, ENTITY_TYPE, ENTITY_ID))
                .containsExactlyInAnyOrderEntriesOf(Map.of(keep, "a2"));
    }

    @Test
    @DisplayName("跨租户读不到另一个租户的取值")
    void 跨租户读取被隔离() {
        long fieldId = createDefinition(TENANT_ID, FieldType.STRING, code("secret_"));
        writeFacade.replaceValues(TENANT_ID, ENTITY_TYPE, ENTITY_ID, Map.of(fieldId, "confidential"));

        assertThat(readFacade.values(OTHER_TENANT_ID, ENTITY_TYPE, ENTITY_ID)).isEmpty();
        // 同一租户仍然读得到——隔离的是租户，不是「读不到」本身
        assertThat(readFacade.values(TENANT_ID, ENTITY_TYPE, ENTITY_ID))
                .containsEntry(fieldId, "confidential");
    }

    @Test
    @DisplayName("用另一个租户的字段定义写入被拒")
    void 跨租户写入被拒() {
        long fieldId = createDefinition(TENANT_ID, FieldType.STRING, code("foreign_"));

        assertThatThrownBy(() -> writeFacade.replaceValues(
                OTHER_TENANT_ID, ENTITY_TYPE, ENTITY_ID, Map.of(fieldId, "x")))
                .isInstanceOf(NexoraException.class)
                .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                        .isEqualTo(SystemErrorCode.CUSTOM_FIELD_NOT_FOUND));
        assertThat(readFacade.values(OTHER_TENANT_ID, ENTITY_TYPE, ENTITY_ID)).isEmpty();
    }

    @Test
    @DisplayName("取值与字段类型不匹配时被拒且不落库")
    void 取值与字段类型不匹配被拒() {
        long fieldId = createDefinition(TENANT_ID, FieldType.NUMBER, code("num_"));

        assertThatThrownBy(() -> writeFacade.replaceValues(
                TENANT_ID, ENTITY_TYPE, ENTITY_ID, Map.of(fieldId, "not-a-number")))
                .isInstanceOf(NexoraException.class)
                .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                        .isEqualTo(SystemErrorCode.CUSTOM_FIELD_VALUE_INVALID));
        assertThat(readFacade.values(TENANT_ID, ENTITY_TYPE, ENTITY_ID)).isEmpty();
    }

    @Test
    @DisplayName("空取值表示清空该业务对象的全部取值")
    void 空取值清空全部() {
        long fieldId = createDefinition(TENANT_ID, FieldType.STRING, code("clear_"));
        writeFacade.replaceValues(TENANT_ID, ENTITY_TYPE, ENTITY_ID, Map.of(fieldId, "v"));

        writeFacade.replaceValues(TENANT_ID, ENTITY_TYPE, ENTITY_ID, Map.of());

        assertThat(readFacade.values(TENANT_ID, ENTITY_TYPE, ENTITY_ID)).isEmpty();
    }
}
