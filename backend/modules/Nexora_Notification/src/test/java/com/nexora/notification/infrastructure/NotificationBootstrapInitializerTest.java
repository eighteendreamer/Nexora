package com.nexora.notification.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.notification.domain.model.EventCode;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationTemplate;
import com.nexora.notification.domain.model.NotificationWorkflow;
import com.nexora.notification.domain.model.TemplateCode;
import com.nexora.notification.domain.repository.NotificationTemplateRepository;
import com.nexora.notification.domain.repository.NotificationWorkflowRepository;
import com.nexora.tenant.api.TenantQueryFacade;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

/**
 * {@link NotificationBootstrapInitializer} 的单元测试（O-59）。
 *
 * <h2>⚠️⚠️ 本类守的核心判据：<u>预置</u>与<u>覆盖</u>是两件事</h2>
 * <p>「每次启动都按代码里的常量重写一遍」是本仓明确登记过的反模式
 * （{@code SystemBootstrapInitializer} 类注释）：运维把预置工作流停用了、或把模板正文改了，
 * 下次重启被静默抹掉 —— 而改的人根本不会想到要去查「是不是重启复原了」。
 * 因此每一条预置都必须「先查、缺则补」。
 *
 * <h2>⚠️ 为什么用 {@code anyInt()} 而不是写死 pageSize</h2>
 * <p>分页大小是<strong>实现细节</strong>，不是契约。若测试写死 {@code (1, 200)}，
 * 实现改成 500 就得改测试 —— 而那种改动<strong>没有改变任何行为</strong>。
 * 用 {@code anyInt()} 让测试只钉住「按页码递增、遇空页停」这个语义。
 */
@DisplayName("M20 NotificationBootstrapInitializer（O-59 告警预置）")
class NotificationBootstrapInitializerTest {

    private static final long TENANT = 7L;
    private static final long OTHER_TENANT = 8L;
    private static final long OWNER = 101L;

    private final NotificationTemplateRepository templateRepository =
            mock(NotificationTemplateRepository.class);
    private final NotificationWorkflowRepository workflowRepository =
            mock(NotificationWorkflowRepository.class);
    private final TenantQueryFacade tenantFacade = mock(TenantQueryFacade.class);

    @SuppressWarnings("unchecked")
    private final ObjectProvider<TenantQueryFacade> tenantFacadeProvider =
            mock(ObjectProvider.class);

    private final NotificationBootstrapInitializer initializer =
            new NotificationBootstrapInitializer(
                    templateRepository, workflowRepository, tenantFacadeProvider);

    @Test
    @DisplayName("① 新租户补齐预置模板与工作流，收件人取租户所有者")
    void 新租户补齐预置() {
        givenTenants(List.of(TENANT));
        when(tenantFacade.listActiveOwnerUserIds(TENANT)).thenReturn(List.of(OWNER));
        givenNothingPreconfigured();
        stubInserts();

        initializer.initialize();

        ArgumentCaptor<NotificationTemplate> templates =
                ArgumentCaptor.forClass(NotificationTemplate.class);
        verify(templateRepository, times(NotificationBootstrapCatalog.TEMPLATES.size()))
                .insert(templates.capture());
        assertThat(templates.getAllValues())
                .as("模板码必须与目录逐条对应")
                .extracting(template -> template.code().value())
                .containsExactlyElementsOf(
                        NotificationBootstrapCatalog.TEMPLATES.stream()
                                .map(NotificationBootstrapCatalog.TemplateSeed::code)
                                .toList());

        ArgumentCaptor<NotificationWorkflow> workflows =
                ArgumentCaptor.forClass(NotificationWorkflow.class);
        verify(workflowRepository, times(NotificationBootstrapCatalog.WORKFLOWS.size()))
                .insert(workflows.capture());
        assertThat(workflows.getAllValues())
                .as("事件码必须与目录逐条对应")
                .extracting(workflow -> workflow.eventCode().value())
                .containsExactlyElementsOf(
                        NotificationBootstrapCatalog.WORKFLOWS.stream()
                                .map(NotificationBootstrapCatalog.WorkflowSeed::eventCode)
                                .toList());
        assertThat(workflows.getAllValues())
                .as("⚠️ 预置工作流的收件人必须是租户所有者 —— 这是 O-59 的全部意义")
                .allSatisfy(workflow ->
                        assertThat(workflow.recipientUserIds()).containsExactly(OWNER));
        assertThat(workflows.getAllValues())
                .as("⚠️ 预置渠道是 IN_APP：告警要开箱可见，而 EMAIL/SMS 需要先配 Provider")
                .allSatisfy(workflow ->
                        assertThat(workflow.channels()).containsExactly(NotificationChannel.IN_APP));
        assertThat(workflows.getAllValues())
                .as("⚠️ 预置工作流必须启用，否则等于没预置")
                .allSatisfy(workflow -> assertThat(workflow.enabled()).isTrue());
    }

    @Test
    @DisplayName("② 已存在的模板与工作流一概不碰（含用户停用的）")
    void 已存在的不覆盖() {
        givenTenants(List.of(TENANT));
        when(tenantFacade.listActiveOwnerUserIds(TENANT)).thenReturn(List.of(OWNER));
        // 模板与工作流都已存在，且工作流被用户**停用**了
        when(templateRepository.findByCode(anyLong(), any(TemplateCode.class)))
                .thenAnswer(invocation ->
                        Optional.of(template(invocation.getArgument(1, TemplateCode.class))));
        when(workflowRepository.findByEventCode(anyLong(), any(EventCode.class)))
                .thenAnswer(invocation -> Optional.of(workflow(
                        invocation.getArgument(1, EventCode.class), List.of(OWNER), false)));

        initializer.initialize();

        // ⚠️⚠️ 关键：不 insert、也**不 enable** —— 「停用」是用户的决定，
        //    重启后悄悄恢复等于「用户的操作被系统撤销，而全程不报错」。
        verify(templateRepository, never()).insert(any(NotificationTemplate.class));
        verify(workflowRepository, never()).insert(any(NotificationWorkflow.class));
    }

    @Test
    @DisplayName("③ 模板已存在时只补工作流")
    void 只补缺的那一半() {
        givenTenants(List.of(TENANT));
        when(tenantFacade.listActiveOwnerUserIds(TENANT)).thenReturn(List.of(OWNER));
        when(templateRepository.findByCode(anyLong(), any(TemplateCode.class)))
                .thenAnswer(invocation ->
                        Optional.of(template(invocation.getArgument(1, TemplateCode.class))));
        when(workflowRepository.findByEventCode(anyLong(), any(EventCode.class)))
                .thenReturn(Optional.empty());
        stubWorkflowInsert();

        initializer.initialize();

        verify(templateRepository, never()).insert(any(NotificationTemplate.class));
        verify(workflowRepository, times(NotificationBootstrapCatalog.WORKFLOWS.size()))
                .insert(any(NotificationWorkflow.class));
    }

    @Test
    @DisplayName("④ 没有所有者时仍建工作流，但收件人为空（缺失要可见，不能干脆不建）")
    void 没有所有者仍建工作流() {
        givenTenants(List.of(TENANT));
        when(tenantFacade.listActiveOwnerUserIds(TENANT)).thenReturn(List.of());
        givenNothingPreconfigured();
        stubInserts();

        initializer.initialize();

        ArgumentCaptor<NotificationWorkflow> workflows =
                ArgumentCaptor.forClass(NotificationWorkflow.class);
        verify(workflowRepository, times(NotificationBootstrapCatalog.WORKFLOWS.size()))
                .insert(workflows.capture());
        // ⚠️ 判据：**建出来但收件人为空** 好过 **干脆不建** ——
        //    前者在界面上是一条「缺收件人」的可见记录（sendByEvent 也会 WARN），
        //    后者让用户面对一个空列表，连「这里该有什么」都不知道。
        assertThat(workflows.getAllValues())
                .allSatisfy(workflow -> assertThat(workflow.recipientUserIds()).isEmpty());
    }

    @Test
    @DisplayName("⑤ 多个租户逐个补齐，各拿各自的所有者")
    void 多个租户各补各的() {
        givenTenants(List.of(TENANT, OTHER_TENANT));
        when(tenantFacade.listActiveOwnerUserIds(TENANT)).thenReturn(List.of(OWNER));
        when(tenantFacade.listActiveOwnerUserIds(OTHER_TENANT)).thenReturn(List.of(202L));
        givenNothingPreconfigured();
        stubInserts();

        initializer.initialize();

        ArgumentCaptor<NotificationWorkflow> workflows =
                ArgumentCaptor.forClass(NotificationWorkflow.class);
        verify(workflowRepository, times(NotificationBootstrapCatalog.WORKFLOWS.size() * 2))
                .insert(workflows.capture());
        assertThat(workflows.getAllValues())
                .as("⚠️ 收件人不能串租户 —— 那会把 A 的告警发给 B 的人")
                .filteredOn(workflow -> workflow.tenantId() == OTHER_TENANT)
                .allSatisfy(workflow ->
                        assertThat(workflow.recipientUserIds()).containsExactly(202L));
        assertThat(workflows.getAllValues())
                .filteredOn(workflow -> workflow.tenantId() == TENANT)
                .allSatisfy(workflow ->
                        assertThat(workflow.recipientUserIds()).containsExactly(OWNER));
    }

    @Test
    @DisplayName("⑥ 分页遍历：遇到空页才停，不能只取第一页")
    void 分页遍历() {
        // ⚠️ 只取第一页会让**第二页之后的租户永远没有预置** ——
        //    而那种缺陷不报错、不红，只是「某些租户收不到告警」。
        when(tenantFacade.listActiveTenantIds(anyInt(), anyInt()))
                .thenAnswer(invocation -> switch (invocation.getArgument(0, Integer.class)) {
                    case 1 -> List.of(TENANT);
                    case 2 -> List.of(OTHER_TENANT);
                    default -> List.of();
                });
        when(tenantFacadeProvider.getIfAvailable()).thenReturn(tenantFacade);
        when(tenantFacade.listActiveOwnerUserIds(anyLong())).thenReturn(List.of(OWNER));
        givenNothingPreconfigured();
        stubInserts();

        initializer.initialize();

        verify(tenantFacade).listActiveTenantIds(eq(2), anyInt());
        verify(workflowRepository, times(NotificationBootstrapCatalog.WORKFLOWS.size() * 2))
                .insert(any(NotificationWorkflow.class));
    }

    @Test
    @DisplayName("⑦ M01 不可用（模块被禁用）时跳过预置，不抛")
    void M01不可用时跳过() {
        when(tenantFacadeProvider.getIfAvailable()).thenReturn(null);

        // ⚠️ 模块可热插拔（实施文档 §4.3）：M01 被禁用时 M20 **仍要能启动**，
        //    只是预置跳过。让整个应用起不来是**过度反应** ——
        //    告警预置缺失是「收不到告警」，不是「系统不可用」。
        initializer.initialize();

        verify(templateRepository, never()).insert(any(NotificationTemplate.class));
        verify(workflowRepository, never()).insert(any(NotificationWorkflow.class));
    }

    // ── 夹具 ─────────────────────────────────────────────────────

    private void givenTenants(List<Long> tenantIds) {
        when(tenantFacadeProvider.getIfAvailable()).thenReturn(tenantFacade);
        when(tenantFacade.listActiveTenantIds(anyInt(), anyInt()))
                .thenAnswer(invocation -> switch (invocation.getArgument(0, Integer.class)) {
                    case 1 -> tenantIds;
                    default -> List.of();
                });
    }

    private void givenNothingPreconfigured() {
        when(templateRepository.findByCode(anyLong(), any(TemplateCode.class)))
                .thenReturn(Optional.empty());
        when(workflowRepository.findByEventCode(anyLong(), any(EventCode.class)))
                .thenReturn(Optional.empty());
    }

    private void stubInserts() {
        when(templateRepository.insert(any(NotificationTemplate.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        stubWorkflowInsert();
    }

    private void stubWorkflowInsert() {
        when(workflowRepository.insert(any(NotificationWorkflow.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static NotificationTemplate template(TemplateCode code) {
        return NotificationTemplate.restore(
                1L, TENANT, code, "标题", "正文", true, "test", Instant.EPOCH, "test", Instant.EPOCH, 0L);
    }

    private static NotificationWorkflow workflow(
            EventCode eventCode, List<Long> recipients, boolean enabled) {
        NotificationWorkflow workflow = NotificationWorkflow.restore(
                1L,
                TENANT,
                eventCode,
                new TemplateCode(eventCode.value()),
                List.of(NotificationChannel.IN_APP),
                recipients,
                enabled,
                "test",
                Instant.EPOCH,
                "test",
                Instant.EPOCH,
                0L);
        return workflow;
    }
}
