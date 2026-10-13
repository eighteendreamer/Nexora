package com.nexora.cicd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** 值对象与 cron/token（{@code 09-test-plan.md} §3.3 的落点，用例 1091–1105）。 */
class CiValueObjectsTest {

    @Nested
    @DisplayName("名称族：RepositoryName / PipelineName")
    class 名称族 {

        @Test
        void 空白与超长拒_trim后保存() {
            assertThat(new RepositoryName("  主应用  ").value()).isEqualTo("主应用");
            assertThatThrownBy(() -> new RepositoryName("   "))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new PipelineName("x".repeat(65)))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 控制字符拒() {
            assertThatThrownBy(() -> new RepositoryName("bad\u0007name"))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("RepoUrl / BranchName")
    class 地址与分支 {

        @Test
        void 只接受https_且不含空白() {
            assertThat(new RepoUrl("https://git.example.com/team/app.git").value())
                    .isEqualTo("https://git.example.com/team/app.git");
            assertThatThrownBy(() -> new RepoUrl("ssh://git@example.com/app.git"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new RepoUrl("https://example.com/a b"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new RepoUrl("https://"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 分支禁空白与解析破坏字符() {
            assertThat(new BranchName("feature/login").value()).isEqualTo("feature/login");
            assertThatThrownBy(() -> new BranchName("feature login"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new BranchName("a~b"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new BranchName("a?b"))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("键与值：形状相同、方向不同（错误码）")
    class 键与值 {

        @Test
        void 键形状_大写起手() {
            assertThat(new VariableKey("BRANCH_NAME").value()).isEqualTo("BRANCH_NAME");
            assertThatThrownBy(() -> new VariableKey("branch"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new VariableKey("A-B"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 键错误码按方向分流() {
            assertThatThrownBy(() -> new VariableKey("bad"))
                    .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                            .isEqualTo(CiErrorCode.CI_VARIABLE_INVALID));
            assertThatThrownBy(() -> new SecretKey("bad"))
                    .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                            .isEqualTo(CiErrorCode.CI_SECRET_INVALID));
        }

        @Test
        void 值拒换行与NUL_不trim() {
            assertThat(new VariableValue("a b ").value()).isEqualTo("a b ");
            assertThatThrownBy(() -> new VariableValue("a\nb"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new VariableValue("a\0b"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new VariableValue("x".repeat(4097)))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 秘密值toString被redact() {
            assertThat(new SecretValue("s3cr3t").toString()).isEqualTo("***");
        }
    }

    @Nested
    @DisplayName("CronExpression：5 段形状 + 6 段转换 + JSON 裸字符串（5.6）")
    class 定时表达式 {

        @Test
        void 五段合法_四段六段拒() {
            assertThat(new CronExpression("0 2 * * *").sixFieldForm()).isEqualTo("0 0 2 * * *");
            assertThat(new CronExpression(" */5  *  * * * ").value()).isEqualTo("*/5 * * * *");
            assertThatThrownBy(() -> new CronExpression("0 2 * *"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new CronExpression("0 0 2 * * *"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 字符集外的语法拒_名称与扩展() {
            assertThatThrownBy(() -> new CronExpression("0 2 * JAN *"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new CronExpression("0 2 L * *"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void JSON形状是裸字符串_不是value对象() {
            // MEMORY 5.6：单值 record 默认 {"value":...}——@JsonValue/@JsonCreator 显式声明形状。
            JsonMapper mapper = JsonMapper.builder().build();
            String json = mapper.writeValueAsString(new CronExpression("0 2 * * *"));
            assertThat(json).isEqualTo("\"0 2 * * *\"");

            CronExpression back = mapper.readValue("\"0 2 * * *\"", CronExpression.class);
            assertThat(back.value()).isEqualTo("0 2 * * *");
        }

        @Test
        void triggers整体JSON形状_cron嵌在对象里且为裸值() {
            JsonMapper mapper = JsonMapper.builder().build();
            PipelineTriggers triggers =
                    new PipelineTriggers(
                            true,
                            new PipelineTriggers.WebhookTriggers(
                                    java.util.List.of("push"), java.util.List.of("main")),
                            new PipelineTriggers.ScheduleTriggers(new CronExpression("0 2 * * *")));

            String json = mapper.writeValueAsString(triggers);

            assertThat(json).contains("\"cron\":\"0 2 * * *\"");
            PipelineTriggers back = mapper.readValue(json, PipelineTriggers.class);
            assertThat(back.schedule().cron().value()).isEqualTo("0 2 * * *");
            assertThat(back.webhook().events()).containsExactly("push");
        }
    }

    @Nested
    @DisplayName("WebhookToken：签发 + 哈希（唯一实现）+ redact")
    class webhook令牌 {

        @Test
        void 生成形状与哈希() {
            WebhookToken token = WebhookToken.generate();
            assertThat(token.plaintext()).startsWith("whk_").hasSize(4 + 32);
            assertThat(token.hash()).hasSize(64).matches("^[0-9a-f]{64}$");
        }

        @Test
        void 哈希是已知向量_且可重复() {
            // 公开测试向量：sha256("abc")（两边共用同一个哈希实现——落库与比对）
            assertThat(WebhookToken.sha256Hex("abc"))
                    .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
            WebhookToken token = new WebhookToken("whk_abc");
            assertThat(token.hash()).isEqualTo(WebhookToken.sha256Hex("whk_abc"));
        }

        @Test
        void toString被redact() {
            assertThat(WebhookToken.generate().toString()).isEqualTo("whk_***");
        }
    }
}
