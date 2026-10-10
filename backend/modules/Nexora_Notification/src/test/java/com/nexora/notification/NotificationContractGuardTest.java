package com.nexora.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.notification.domain.service.TemplateRenderer;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * M20 的<strong>契约类守卫</strong>（{@code 09-test-plan.md} §六 用例 158/165/168/169/171）。
 *
 * <h2>⚠️ 为什么这一类守卫「回报最高」</h2>
 * <p>它们守的都是<strong>清单</strong>：事件有几个、约束有几个、正则长什么样、schema 归谁。
 * ⚠️ 而清单类缺陷的特征是 —— <strong>少一个、改一个，都不报错</strong>：
 * 少一个约束 = 少一道闸；放宽一个正则 = 悄悄支持了表达式；
 * 动了一行 schema 注释 = 下一个模块照抄错的地方。
 *
 * <p>⚠️ 判据：<strong>写「恰好是」而不是「至少」</strong> ——
 * 「至少」会让「悄悄少一条」也通过（{@code MEMORY.md} 1.10）。
 */
@DisplayName("M20 契约类守卫（09-test-plan §六 用例 158/165/168/169/171）")
class NotificationContractGuardTest {

    /** 模块根目录（Maven surefire 的工作目录就是模块 basedir）。 */
    private static final Path MODULE_ROOT = Path.of("").toAbsolutePath();

    /** 仓库根目录（上溯三级：模块 → modules → backend → 仓库根）。 */
    private static final Path REPO_ROOT = MODULE_ROOT.getParent().getParent().getParent();

    private static final Path EVENT_DIR =
            MODULE_ROOT.resolve("src/main/java/com/nexora/notification/domain/event");

    private static final Path MIGRATION_DIR =
            MODULE_ROOT.resolve("src/main/resources/db/migration/notification");

    private static final Path V1_SCHEMAS =
            REPO_ROOT.resolve("backend/Nexora_App/src/main/resources/db/migration/V1__init_schemas.sql");

    /** 匹配 {@code CONSTRAINT <name>} 与 {@code ADD CONSTRAINT <name>}。 */
    private static final Pattern CONSTRAINT_NAME =
            Pattern.compile("(?:ADD\\s+)?CONSTRAINT\\s+(ck_notification_[a-z_]+)");

    // ═════════════════════════════════════════════════════════════
    // 用例 158：事件恰好 2 个
    // ═════════════════════════════════════════════════════════════

    @Test
    @DisplayName("⚠️ 用例 158：domain/event 的事件类型<u>恰好</u>是那 2 个")
    void 事件恰好两个() throws IOException {
        List<String> eventClasses;
        try (Stream<Path> files = Files.list(EVENT_DIR)) {
            eventClasses =
                    files.filter(p -> p.toString().endsWith(".java"))
                            .map(p -> p.getFileName().toString())
                            .filter(name -> !name.equals("package-info.java"))
                            .sorted()
                            .toList();
        }

        // ⚠️ 「恰好」而不是「至少」：契约写 2 个、代码多一个 = 有人在契约之外发了事件
        //    （而订阅方不会知道有它）。M11 踩过「契约 2 个、代码 1 个」的反方向。
        assertThat(eventClasses)
                .containsExactly("NotificationCompletedEvent.java", "NotificationCreatedEvent.java");
    }

    // ═════════════════════════════════════════════════════════════
    // 用例 165：占位符正则
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("用例 165：模板占位符只认 ${name}（01 D104 的边界）")
    class 占位符 {

        @Test
        @DisplayName("⚠️⚠️ 正则被<u>逐字</u>钉住 —— 放宽它 = 悄悄支持了表达式")
        void 正则被钉住() throws Exception {
            Field field = TemplateRenderer.class.getDeclaredField("PLACEHOLDER");
            field.setAccessible(true);
            Pattern pattern = (Pattern) field.get(null);

            // ⚠️ 这一条刻意「脆弱」：任何改动都必须回来改这里 ——
            //    而改这里的人**必须解释**为什么（01 D104：模板由租户管理员编辑，
            //    表达式求值等于把模板变成代码）。
            assertThat(pattern.pattern())
                    .as("占位符的正则只能允许「字母/下划线开头的标识符」")
                    .isEqualTo("\\$\\{([A-Za-z_][A-Za-z0-9_]*)}");
        }

        @Test
        @DisplayName("⚠️ 表达式形状<u>不</u>被当作占位符（`${1+2}` / `${a.b}` / `${a ? b : c}`）")
        void 表达式形状不被识别() {
            for (String suspicious : List.of("${1+2}", "${a.b}", "${a ? b : c}", "${a()}", "${a-b}")) {
                assertThat(TemplateRenderer.declaredVariables(suspicious))
                        .as("%s 不该被当成占位符", suspicious)
                        .isEmpty();
            }
        }

        @Test
        @DisplayName("合法占位符被识别（含下划线与数字）")
        void 合法占位符被识别() {
            assertThat(TemplateRenderer.declaredVariables("你好 ${name}，编号 ${order_id_2}"))
                    .containsExactly("name", "order_id_2");
        }
    }

    // ═════════════════════════════════════════════════════════════
    // 用例 169/171：迁移文件
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("用例 169/171：V2000/V2001 的约束")
    class 迁移 {

        @Test
        @DisplayName("⚠️⚠️ 用例 169：约束名<u>恰好</u>是那 34 个（少一个 = 少一道闸，而没有任何测试会红）")
        void 约束名恰好三十四个() throws IOException {
            Set<String> names = constraintNames();

            assertThat(names)
                    .as("⚠️ 增删约束都必须回来改这份清单 —— 否则「少了一道闸」不会被任何人发现")
                    .containsExactlyInAnyOrderElementsOf(EXPECTED_CONSTRAINTS);
        }

        @Test
        @DisplayName("⚠️ 用例 171：config 的 CHECK 关键词清单含 password / secret / token / apiKey / api_key")
        void 配置的禁词清单() throws IOException {
            String sql = read(V2000());

            // ⚠️ 与用例 164（反射扫 ProviderConfig 的字段名）是**两层**：
            //    164 管**代码**，这一条管**库** —— 缺一层就有盲区（MEMORY.md 2.2）。
            assertThat(sql).contains("ck_notification_provider_config_no_secret");
            for (String keyword : List.of("'password'", "'secret'", "'apiKey'", "'api_key'", "'token'")) {
                assertThat(sql).as("库层禁词清单必须含 %s", keyword).contains(keyword);
            }
        }

        @Test
        @DisplayName("⚠️ 投递表的三个形状约束都在（sending / delivered / failed）")
        void 投递形状约束齐全() throws IOException {
            assertThat(constraintNames())
                    .contains(
                            "ck_notification_delivery_sending_shape",
                            "ck_notification_delivery_delivered_shape",
                            "ck_notification_delivery_failed_shape",
                            "ck_notification_delivery_not_delivered_shape");
        }

        private Set<String> constraintNames() throws IOException {
            // ⚠️ 扫**两个**文件：V2001 会 DROP 再 ADD 同名的约束 ——
            //    只看 V2000 会漏掉「V2001 悄悄加了一条新约束」
            return Stream.of(V2000(), V2001())
                    .map(
                            path -> {
                                try {
                                    return read(path);
                                } catch (IOException ex) {
                                    throw new IllegalStateException(ex);
                                }
                            })
                    .flatMap(sql -> CONSTRAINT_NAME.matcher(sql).results())
                    .map(match -> match.group(1))
                    .collect(Collectors.toSet());
        }
    }

    // ═════════════════════════════════════════════════════════════
    // 用例 168：V1 的 schema 归属
    // ═════════════════════════════════════════════════════════════

    @Test
    @DisplayName("⚠️ 用例 168：V1__init_schemas.sql 里 platform 那两行未被改动")
    void schema归属未被改动() throws IOException {
        assertThat(Files.exists(V1_SCHEMAS))
                .as("找不到 %s —— 守卫的路径写错了，这条断言本身失效", V1_SCHEMAS)
                .isTrue();

        String sql = read(V1_SCHEMAS);

        // ⚠️ 逐字断言那两行：本模块的 6 张表全在 platform schema（03-database-design §一）。
        //    改动它 = 下一个模块照抄错的地方（O-14 的成因就是「同一件事写了两遍且矛盾」）。
        assertThat(sql)
                .contains("CREATE SCHEMA IF NOT EXISTS platform;")
                .contains("COMMENT ON SCHEMA platform IS '通知、对象存储、计费、AI、插件（M19-M23）';");
    }

    // ═════════════════════════════════════════════════════════════
    // 夹具
    // ═════════════════════════════════════════════════════════════

    /** 设计里那 34 个约束（{@code 03-database-design} §三/§四）。 */
    private static final Set<String> EXPECTED_CONSTRAINTS =
            Set.of(
                    "ck_notification_body_length",
                    "ck_notification_body_not_blank",
                    "ck_notification_body_rendered",
                    "ck_notification_delivery_attempts",
                    "ck_notification_delivery_channel",
                    "ck_notification_delivery_delivered_shape",
                    "ck_notification_delivery_failed_shape",
                    "ck_notification_delivery_not_delivered_shape",
                    "ck_notification_delivery_sending_shape",
                    "ck_notification_delivery_status",
                    "ck_notification_delivery_tenant_positive",
                    "ck_notification_preference_category_format",
                    "ck_notification_preference_channel",
                    "ck_notification_preference_tenant_positive",
                    "ck_notification_preference_user_positive",
                    "ck_notification_provider_channel",
                    "ck_notification_provider_config_no_secret",
                    "ck_notification_provider_config_object",
                    "ck_notification_provider_credential_ref_shape",
                    "ck_notification_provider_tenant_positive",
                    "ck_notification_recipient_positive",
                    "ck_notification_status",
                    "ck_notification_suppressed_non_negative",
                    "ck_notification_template_body_length",
                    "ck_notification_template_body_not_blank",
                    "ck_notification_template_code_format",
                    "ck_notification_template_tenant_positive",
                    "ck_notification_template_title_not_blank",
                    "ck_notification_tenant_positive",
                    "ck_notification_title_not_blank",
                    "ck_notification_workflow_channels_not_empty",
                    "ck_notification_workflow_channels_valid",
                    "ck_notification_workflow_event_format",
                    "ck_notification_workflow_tenant_positive");

    private static Path V2000() {
        return MIGRATION_DIR.resolve("V2000__notification_core.sql");
    }

    private static Path V2001() {
        return MIGRATION_DIR.resolve("V2001__fix_workflow_channels_not_empty.sql");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

}
