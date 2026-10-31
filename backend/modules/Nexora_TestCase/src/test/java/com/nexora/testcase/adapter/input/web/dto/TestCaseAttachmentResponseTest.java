package com.nexora.testcase.adapter.input.web.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.testcase.application.query.TestCaseAttachmentView;
import java.time.Instant;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 附件响应的 {@code storageKey}（{@code OPEN-DECISIONS} **O-47**）。
 *
 * <h2>⚠️⚠️ 为什么这条值得单独测</h2>
 * <p>2026-10-31 之前 M09 的响应**不含** {@code storageKey}，理由是「它是敏感值」。
 * 而那条理由的**前提**是「服务端能代换临时地址」—— M09 **没有**这个入口
 * ⇒ 结果是 M09 的附件**根本没有下载能力**（M07 有、M08/M09 都没有）。
 *
 * <p>三模块统一口径后，下载 = 前端拿 key 去
 * {@code storageApi.downloadUrlByKey} 换一个短时效地址。因此这条映射
 * <strong>是那条链路唯一的后端出口</strong>：把字段删掉，前端就再也换不到地址，
 * 而界面看起来一切正常（按钮只是永远不出现）。
 */
class TestCaseAttachmentResponseTest {

    private static final Instant AT = Instant.parse("2026-10-10T04:00:00Z");

    @Test
    @DisplayName("⚠️⚠️ storageKey 原样带出（前端靠它换下载地址）")
    void storageKey原样带出() {
        TestCaseAttachmentView view =
                new TestCaseAttachmentView(
                        7L, "设计稿.pdf", 2048L, "application/pdf",
                        "t9/2026/10/01ABC", "READY", AT, null);

        TestCaseAttachmentResponse response = TestCaseAttachmentResponse.from(view);

        assertThat(response.storageKey()).isEqualTo("t9/2026/10/01ABC");
        // ⚠️ 顺带钉住「没有把别的字段串错位」—— 加一个字段最容易犯的错就是位置写错
        assertThat(response.fileName()).isEqualTo("设计稿.pdf");
        assertThat(response.uploadStatus()).isEqualTo("READY");
    }

    @Test
    @DisplayName("PENDING 时 storageKey 为 null（文件还没上传，不能编一个空串）")
    void 未上传时为空() {
        TestCaseAttachmentView view =
                new TestCaseAttachmentView(
                        8L, "未上传.txt", 10L, null, null, "PENDING", AT, null);

        assertThat(TestCaseAttachmentResponse.from(view).storageKey()).isNull();
    }

    @Test
    @DisplayName("⚠️ 响应形状里有 storageKey（删掉它会让下载链路静默断掉）")
    void 响应形状含storageKey() {
        assertThat(
                        Arrays.stream(TestCaseAttachmentResponse.class.getRecordComponents())
                                .map(java.lang.reflect.RecordComponent::getName))
                .contains("storageKey");
    }
}
