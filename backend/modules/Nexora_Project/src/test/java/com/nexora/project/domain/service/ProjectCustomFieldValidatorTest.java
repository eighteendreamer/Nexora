package com.nexora.project.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.system.api.CustomFieldDefinitionSnapshot;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 自定义字段取值校验单元测试（{@code 02-domain-model.md} §9.4）。
 *
 * <p><strong>断言必须同时覆盖「该拒的」与「该放的」</strong>：
 * 一个只会拒绝的校验器会把所有项目都变成不可保存——那比不校验更糟，
 * 因为「不校验」至少是显式声明的行为，而「全拒」看起来像环境故障。
 * 因此每个「拒绝」用例旁边都有一个形态相近的「放行」用例。
 *
 * <p>三个引用校验器用 lambda 注入：本类<strong>没有 Spring、没有数据库</strong>，
 * 这正是把外部 Facade 换成函数式接口的收益。
 */
class ProjectCustomFieldValidatorTest {

    private static final long TENANT_ID = 1L;

    /** 全部引用都存在，用于「只关心类型校验」的用例。 */
    private static final ProjectCustomFieldValidator.UserReferenceChecker USERS =
            (tenantId, userId) -> true;
    private static final ProjectCustomFieldValidator.DepartmentReferenceChecker DEPARTMENTS =
            (tenantId, departmentId) -> true;
    private static final ProjectCustomFieldValidator.ProjectReferenceChecker PROJECTS =
            (tenantId, projectId) -> true;

    private final ProjectCustomFieldValidator validator = new ProjectCustomFieldValidator();

    private static CustomFieldDefinitionSnapshot definition(
            long id, String code, String fieldType, boolean required, boolean enabled) {
        return definition(id, code, fieldType, required, enabled, null, null);
    }

    private static CustomFieldDefinitionSnapshot definition(
            long id,
            String code,
            String fieldType,
            boolean required,
            boolean enabled,
            String options,
            String validation) {
        return new CustomFieldDefinitionSnapshot(
                id, ProjectCustomFieldValidator.ENTITY_TYPE, code, code, fieldType,
                required, null, options, validation, 0, enabled);
    }

    private void validate(List<CustomFieldDefinitionSnapshot> definitions, Map<Long, String> values) {
        validator.validate(TENANT_ID, definitions, values, USERS, DEPARTMENTS, PROJECTS);
    }

    @Nested
    @DisplayName("字段定义的存在性与启用状态")
    class 字段定义的存在性与启用状态 {

        @Test
        void 取值指向未知字段时拒绝() {
            assertThatThrownBy(() -> validate(
                    List.of(definition(1L, "priority", "string", false, true)),
                    Map.of(1L, "高", 999L, "幽灵字段")))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_CUSTOM_FIELD_UNKNOWN));
        }

        @Test
        void 定义挂载在别的对象类型上时按未知字段拒绝() {
            CustomFieldDefinitionSnapshot foreign = new CustomFieldDefinitionSnapshot(
                    1L, "server", "cpu", "CPU", "number", false, null, null, null, 0, true);

            assertThatThrownBy(() -> validate(List.of(foreign), Map.of(1L, "8")))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_CUSTOM_FIELD_UNKNOWN));
        }

        @Test
        void 向已停用字段写入非空取值时拒绝() {
            assertThatThrownBy(() -> validate(
                    List.of(definition(1L, "priority", "string", false, false)),
                    Map.of(1L, "高")))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_CUSTOM_FIELD_DISABLED));
        }

        @Test
        void 已停用字段不带取值时放行() {
            // 整体替换语义下，界面不渲染已停用字段，调用方自然不会传它
            assertThatCode(() -> validate(
                    List.of(definition(1L, "priority", "string", false, false)),
                    Map.of()))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("必填")
    class 必填 {

        @Test
        void 必填字段缺失取值时拒绝() {
            assertThatThrownBy(() -> validate(
                    List.of(definition(1L, "priority", "string", true, true)),
                    Map.of()))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_CUSTOM_FIELD_REQUIRED_MISSING));
        }

        @Test
        void 必填字段取值全为空白时同样视为缺失() {
            assertThatThrownBy(() -> validate(
                    List.of(definition(1L, "priority", "string", true, true)),
                    Map.of(1L, "   ")))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_CUSTOM_FIELD_REQUIRED_MISSING));
        }

        @Test
        void 已停用的必填字段不再要求取值() {
            // 否则会出现一个永远保存不了的项目：界面按「停用」不渲染，后端按「必填」索要
            assertThatCode(() -> validate(
                    List.of(definition(1L, "priority", "string", true, false)),
                    Map.of()))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("按类型校验")
    class 按类型校验 {

        @Test
        void 整数类型接受整数拒绝其他() {
            List<CustomFieldDefinitionSnapshot> definitions =
                    List.of(definition(1L, "story_points", "number", false, true));

            assertThatCode(() -> validate(definitions, Map.of(1L, "13")))
                    .doesNotThrowAnyException();
            assertThatThrownBy(() -> validate(definitions, Map.of(1L, "13.5")))
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_CUSTOM_FIELD_TYPE_MISMATCH));
        }

        @Test
        void 小数类型按validation的边界校验() {
            List<CustomFieldDefinitionSnapshot> definitions = List.of(
                    definition(1L, "budget", "decimal", false, true, null, "{\"min\":0,\"max\":100}"));

            assertThatCode(() -> validate(definitions, Map.of(1L, "99.5")))
                    .doesNotThrowAnyException();
            assertThatThrownBy(() -> validate(definitions, Map.of(1L, "100.5")))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("max");
        }

        @Test
        void 只给下界时上界不设限() {
            List<CustomFieldDefinitionSnapshot> definitions = List.of(
                    definition(1L, "budget", "decimal", false, true, null, "{\"min\":0}"));

            assertThatCode(() -> validate(definitions, Map.of(1L, "999999")))
                    .doesNotThrowAnyException();
        }

        @Test
        void 布尔类型只接受true与false() {
            List<CustomFieldDefinitionSnapshot> definitions =
                    List.of(definition(1L, "flagged", "boolean", false, true));

            assertThatCode(() -> validate(definitions, Map.of(1L, "TRUE")))
                    .doesNotThrowAnyException();
            assertThatThrownBy(() -> validate(definitions, Map.of(1L, "yes")))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 日期类型只接受横线分隔的格式() {
            List<CustomFieldDefinitionSnapshot> definitions =
                    List.of(definition(1L, "due", "date", false, true));

            assertThatCode(() -> validate(definitions, Map.of(1L, "2026-09-18")))
                    .doesNotThrowAnyException();
            assertThatThrownBy(() -> validate(definitions, Map.of(1L, "2026/09/18")))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 日期时间类型同时接受本地时间与瞬时时间() {
            // M04 的定义侧按 LocalDateTime 校验默认值；这里只认 Instant 会出现
            // 「定义建得出来、取值写不进去」的自相矛盾
            List<CustomFieldDefinitionSnapshot> definitions =
                    List.of(definition(1L, "kickoff", "datetime", false, true));

            assertThatCode(() -> validate(definitions, Map.of(1L, "2026-09-18T10:00:00")))
                    .doesNotThrowAnyException();
            assertThatCode(() -> validate(definitions, Map.of(1L, "2026-09-18T10:00:00Z")))
                    .doesNotThrowAnyException();
        }

        @Test
        void 单选值必须在选项内() {
            List<CustomFieldDefinitionSnapshot> definitions = List.of(definition(
                    1L, "priority", "select", false, true,
                    "[{\"label\":\"高\",\"value\":\"HIGH\"},{\"label\":\"低\",\"value\":\"LOW\"}]", null));

            assertThatCode(() -> validate(definitions, Map.of(1L, "HIGH")))
                    .doesNotThrowAnyException();
            assertThatThrownBy(() -> validate(definitions, Map.of(1L, "URGENT")))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 单选兼容纯值数组形态的选项() {
            List<CustomFieldDefinitionSnapshot> definitions = List.of(
                    definition(1L, "priority", "select", false, true, "[\"HIGH\",\"LOW\"]", null));

            assertThatCode(() -> validate(definitions, Map.of(1L, "LOW")))
                    .doesNotThrowAnyException();
        }

        @Test
        void 多选逐项校验() {
            List<CustomFieldDefinitionSnapshot> definitions = List.of(
                    definition(1L, "tags", "multi_select", false, true, "[\"A\",\"B\",\"C\"]", null));

            assertThatCode(() -> validate(definitions, Map.of(1L, "A, C")))
                    .doesNotThrowAnyException();
            assertThatThrownBy(() -> validate(definitions, Map.of(1L, "A,D")))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 选项定义无法解析时拒绝而不是放行() {
            // fail-closed：放行等于接受一个无法判断合法性的值
            List<CustomFieldDefinitionSnapshot> definitions = List.of(
                    definition(1L, "priority", "select", false, true, "这不是 JSON", null));

            assertThatThrownBy(() -> validate(definitions, Map.of(1L, "HIGH")))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("选项定义无法解析");
        }

        @Test
        void server类型显式拒绝() {
            // 静默通过会让「指向服务器的字段」存进任意数字，等 M10 交付后全是脏数据
            assertThatThrownBy(() -> validate(
                    List.of(definition(1L, "server_id", "server", false, true)),
                    Map.of(1L, "8")))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_CUSTOM_FIELD_UNSUPPORTED_TYPE));
        }

        @Test
        void 未知类型拒绝而不是放行() {
            assertThatThrownBy(() -> validate(
                    List.of(definition(1L, "future", "geo_point", false, true)),
                    Map.of(1L, "1,2")))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_CUSTOM_FIELD_UNSUPPORTED_TYPE));
        }

        @Test
        void 取值超长时拒绝() {
            String tooLong = "x".repeat(ProjectCustomFieldValidator.MAX_VALUE_LENGTH + 1);

            assertThatThrownBy(() -> validate(
                    List.of(definition(1L, "notes", "text", false, true)),
                    Map.of(1L, tooLong)))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_CUSTOM_FIELD_TYPE_MISMATCH));
        }

        @Test
        void 取值恰好等于上限时放行() {
            String atLimit = "x".repeat(ProjectCustomFieldValidator.MAX_VALUE_LENGTH);

            assertThatCode(() -> validate(
                    List.of(definition(1L, "notes", "text", false, true)),
                    Map.of(1L, atLimit)))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("引用完整性")
    class 引用完整性 {

        @Test
        void 用户引用不存在时拒绝() {
            ProjectCustomFieldValidator.UserReferenceChecker missing = (tenantId, userId) -> false;

            assertThatThrownBy(() -> validator.validate(
                    TENANT_ID,
                    List.of(definition(1L, "reviewer", "user", false, true)),
                    Map.of(1L, "77"),
                    missing, DEPARTMENTS, PROJECTS))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_CUSTOM_FIELD_REFERENCE_INVALID));
        }

        @Test
        void 用户引用非数值时按类型不符拒绝() {
            // 「填的不是一个 id」与「id 指向的对象不存在」是两回事，
            // 混成一句「引用无效」会让用户不知道该改什么
            assertThatThrownBy(() -> validate(
                    List.of(definition(1L, "reviewer", "user", false, true)),
                    Map.of(1L, "张三")))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_CUSTOM_FIELD_TYPE_MISMATCH));
        }

        @Test
        void 引用主键非正数时按类型不符拒绝() {
            assertThatThrownBy(() -> validate(
                    List.of(definition(1L, "reviewer", "user", false, true)),
                    Map.of(1L, "0")))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_CUSTOM_FIELD_TYPE_MISMATCH));
        }

        @Test
        void 部门引用存在时放行() {
            assertThatCode(() -> validate(
                    List.of(definition(1L, "owner_dept", "department", false, true)),
                    Map.of(1L, "5")))
                    .doesNotThrowAnyException();
        }

        @Test
        void 项目引用已归档时拒绝() {
            ProjectCustomFieldValidator.ProjectReferenceChecker archived =
                    (tenantId, projectId) -> false;

            assertThatThrownBy(() -> validator.validate(
                    TENANT_ID,
                    List.of(definition(1L, "related", "project", false, true)),
                    Map.of(1L, "9"),
                    USERS, DEPARTMENTS, archived))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_CUSTOM_FIELD_REFERENCE_INVALID));
        }

        @Test
        void 引用校验器收到的租户标识与入参一致() {
            long[] seen = {-1L};
            ProjectCustomFieldValidator.UserReferenceChecker recorder = (tenantId, userId) -> {
                seen[0] = tenantId;
                return true;
            };

            validator.validate(
                    TENANT_ID,
                    List.of(definition(1L, "reviewer", "user", false, true)),
                    Map.of(1L, "77"),
                    recorder, DEPARTMENTS, PROJECTS);

            // 漏传租户会让引用校验跨租户通过——这正是仓储方法强制带 tenantId 要防的事
            assertThat(seen[0]).isEqualTo(TENANT_ID);
        }
    }

    @Nested
    @DisplayName("敏感值形态")
    class 敏感值形态 {

        @Test
        void 文本字段命中键值形态时拒绝() {
            assertThatThrownBy(() -> validate(
                    List.of(definition(1L, "notes", "text", false, true)),
                    Map.of(1L, "password=Abc123!")))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_CUSTOM_FIELD_SENSITIVE_VALUE));
        }

        @Test
        void 文本字段命中JWT时拒绝() {
            assertThatThrownBy(() -> validate(
                    List.of(definition(1L, "notes", "text", false, true)),
                    Map.of(1L, "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.abcdefghijklmnop")))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_CUSTOM_FIELD_SENSITIVE_VALUE));
        }

        @Test
        void 正常描述含敏感词但非键值形态时放行() {
            // 过度匹配会把合法内容挡在门外，而用户只看到一个说不出所以然的「疑似凭据」
            assertThatCode(() -> validate(
                    List.of(definition(1L, "notes", "text", false, true)),
                    Map.of(1L, "重置了用户密码，token 刷新失败")))
                    .doesNotThrowAnyException();
        }

        @Test
        void vault引用形态放行() {
            // §57 明确 vault:// 是「引用」而非明文，拒绝它反而丢失「改的是哪个密钥」
            assertThatCode(() -> validate(
                    List.of(definition(1L, "notes", "text", false, true)),
                    Map.of(1L, "vault://smtp-password")))
                    .doesNotThrowAnyException();
        }

        @Test
        void 错误信息不回显命中的凭据内容() {
            // 错误响应会进日志与前端，回显等于把凭据又搬了一次家
            assertThatThrownBy(() -> validate(
                    List.of(definition(1L, "notes", "text", false, true)),
                    Map.of(1L, "password=SuperSecret123")))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageNotContaining("SuperSecret123");
        }
    }

    @Nested
    @DisplayName("边界输入")
    class 边界输入 {

        @Test
        void 定义列表为空而取值也为空时放行() {
            assertThatCode(() -> validate(List.of(), Map.of())).doesNotThrowAnyException();
        }

        @Test
        void 取值为null时按空处理() {
            assertThatCode(() -> validator.validate(
                    TENANT_ID, List.of(), null, USERS, DEPARTMENTS, PROJECTS))
                    .doesNotThrowAnyException();
        }

        @Test
        void 标识为空的定义被忽略而不是变成永久的必填() {
            // 没有标识就无法与取值对应；留在索引里会造出一个永远匹配不到取值的必填字段
            CustomFieldDefinitionSnapshot noId = new CustomFieldDefinitionSnapshot(
                    null, ProjectCustomFieldValidator.ENTITY_TYPE, "ghost", "幽灵",
                    "string", true, null, null, null, 0, true);

            assertThatCode(() -> validate(List.of(noId), Map.of()))
                    .doesNotThrowAnyException();
        }
    }
}
