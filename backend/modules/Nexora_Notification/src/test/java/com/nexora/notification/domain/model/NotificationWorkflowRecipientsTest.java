package com.nexora.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code NotificationWorkflow} 的<strong>收件人</strong>用例（{@code V2002}）。
 *
 * <h2>⚠️ 为什么收件人是<u>独立</u>的方法（而不是 {@code update} 的一个参数）</h2>
 * <p>若并进 {@code update(...)}，那么每次改模板或渠道都要把它带上 ——
 * 而「带上」的两种写法都是坑（见 {@code updateRecipients} 的注释）。
 * ⚠️ 本类的最后一条用例<strong>钉住「改模板不会动收件人」</strong> ——
 * 那正是「独立方法」这个设计的<strong>唯一可观察后果</strong>。
 */
@DisplayName("M20 工作流收件人（V2002）")
class NotificationWorkflowRecipientsTest {

    private static final long TENANT = 1L;
    private static final Instant NOW = Instant.parse("2026-10-12T04:00:00Z");
    private static final EventCode EVENT = new EventCode("task.assigned");
    private static final TemplateCode CODE = new TemplateCode("task.assigned");

    /** 造一个工作流（默认**没有**收件人）。 */
    private static NotificationWorkflow workflow() {
        return new NotificationWorkflow(
                TENANT, EVENT, CODE, List.of(NotificationChannel.EMAIL), "u1", NOW);
    }

    @Test
    @DisplayName("新建的工作流收件人为**空**（空是合法的 —— 旧路径由调用方给收件人）")
    void newWorkflowHasNoRecipients() {
        assertThat(workflow().recipientUserIds()).isEmpty();
    }

    @Test
    @DisplayName("设置收件人：原样保存（不可变副本）")
    void setsRecipients() {
        NotificationWorkflow workflow = workflow();
        List<Long> input = new ArrayList<>(List.of(7L, 8L));

        workflow.updateRecipients(input, "u2", NOW);

        assertThat(workflow.recipientUserIds()).containsExactly(7L, 8L);
        // ⚠️ 防御性拷贝：调用方之后改原列表不该影响聚合。
        input.add(9L);
        assertThat(workflow.recipientUserIds()).containsExactly(7L, 8L);
    }

    @Test
    @DisplayName("⚠️ 重复的收件人被**去重**（重复会让同一个人收到两条）")
    void deduplicatesRecipients() {
        NotificationWorkflow workflow = workflow();

        workflow.updateRecipients(Arrays.asList(7L, 7L, 8L, 7L), "u2", NOW);

        assertThat(workflow.recipientUserIds()).containsExactly(7L, 8L);
    }

    @Test
    @DisplayName("非正数 id 被拒（那是**写坏了的数据**，不是「合法的空」）")
    void rejectsNonPositiveIds() {
        NotificationWorkflow workflow = workflow();

        assertThatThrownBy(() -> workflow.updateRecipients(List.of(0L), "u2", NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> workflow.updateRecipients(Arrays.asList(7L, null), "u2", NOW))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("⚠️ 传 null / 空列表 = 「这个工作流不配收件人」（合法）")
    void emptyIsLegal() {
        NotificationWorkflow workflow = workflow();
        workflow.updateRecipients(List.of(7L), "u2", NOW);

        assertThatCode(() -> workflow.updateRecipients(null, "u2", NOW)).doesNotThrowAnyException();
        assertThat(workflow.recipientUserIds()).isEmpty();

        workflow.updateRecipients(List.of(7L), "u2", NOW);
        workflow.updateRecipients(List.of(), "u2", NOW);
        assertThat(workflow.recipientUserIds()).isEmpty();
    }

    @Test
    @DisplayName("⚠️⚠️ **改模板/渠道不会动收件人**（「独立方法」这个设计的唯一可观察后果）")
    void updatingTemplateDoesNotTouchRecipients() {
        NotificationWorkflow workflow = workflow();
        workflow.updateRecipients(List.of(7L, 8L), "u2", NOW);

        workflow.update(new TemplateCode("task.updated"), List.of(NotificationChannel.SMS), "u3", NOW);

        assertThat(workflow.templateCode().value()).isEqualTo("task.updated");
        assertThat(workflow.channels()).containsExactly(NotificationChannel.SMS);
        assertThat(workflow.recipientUserIds())
                .as("改模板顺手清掉收件人 = 告警静默地不再送达")
                .containsExactly(7L, 8L);
    }
}
