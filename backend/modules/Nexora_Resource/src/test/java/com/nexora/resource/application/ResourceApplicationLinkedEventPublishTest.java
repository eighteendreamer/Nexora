package com.nexora.resource.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.resource.application.query.ResourceViewAssembler;
import com.nexora.resource.application.query.ResourceViews.ApplicationView;
import com.nexora.resource.domain.event.ResourceApplicationLinkedEvent;
import com.nexora.resource.domain.model.ApplicationKey;
import com.nexora.resource.domain.model.ResourceApplication;
import com.nexora.resource.domain.model.ResourceInventory;
import com.nexora.resource.domain.repository.DiscoveryRunRepository;
import com.nexora.resource.domain.repository.ResourceApplicationRepository;
import com.nexora.resource.domain.repository.ResourceInventoryRepository;
import com.nexora.resource.domain.service.ResourceResolvePolicy.ProjectBrief;
import com.nexora.server.api.ServerSnapshot;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 「应用 → 项目」关联事件的<strong>发布</strong>验证。
 *
 * <h2>⚠️⚠️ 为什么必须单独测「<u>发布了没有</u>」</h2>
 * <p>{@code 06-event-contract.md} §一 承诺 3 个事件，而「事件类存在」与
 * 「**真的发出来了**」是**两件事** ——
 * <p>⚠️ 本项目在 M05 踩过一次同类事故：{@code PersistentAuditEventPublisher}
 * <strong>漏了实现</strong> → <strong>审计表一条都写不进，且没有任何报错</strong>。
 * 「有类、有接口、编译通过」完全不能说明它被调用了。
 *
 * <p>⚠️ 因此本类断言的是<strong>调用方收到了什么</strong>：
 * 用 {@link ArgumentCaptor} 抓 {@code ResourceWriteSupport.publish} 的实参，
 * 再逐字段核对载荷。
 *
 * <h2>⚠️ 为什么用 Mockito 而不是集成测试</h2>
 * <p>集成测试里确认关联需要一个**可见的项目**（{@code candidates()} 会过滤），
 * 而那要先把 M06 的项目建起来 —— 成本远高于它要验证的那一行。
 * <p>⚠️ <strong>如实登记</strong>：本类验证的是「服务编排里发了事件」，
 * <strong>不是</strong>「Spring 事件总线把它送到了订阅方」——
 * 后者由 M10/M09 的既有机制保证（同一个 {@code ApplicationEventPublisher}）。
 */
class ResourceApplicationLinkedEventPublishTest {

    private static final long TENANT = 9_930_001L;
    private static final long SERVER = 12L;
    private static final long APPLICATION_ID = 5L;
    private static final long PROJECT = 7L;

    /** 当前登录用户标识（{@code confirmLink} 用它做可见性判定）。 */
    private static final long USER = 100L;

    private ResourceAccessGuard guard;
    private ResourceWriteSupport writeSupport;
    private ResourceApplicationRepository applicationRepository;
    private ResourceViewAssembler assembler;
    private ResourceQueryService service;

    /** 记录「事件被发出来了吗」。 */
    @BeforeEach
    void 装配() {
        guard = mock(ResourceAccessGuard.class);
        writeSupport = mock(ResourceWriteSupport.class);
        applicationRepository = mock(ResourceApplicationRepository.class);
        assembler = mock(ResourceViewAssembler.class);

        ResourceInventoryRepository inventoryRepository = mock(ResourceInventoryRepository.class);
        DiscoveryRunRepository runRepository = mock(DiscoveryRunRepository.class);

        when(guard.tenantId()).thenReturn(TENANT);
        when(guard.operator()).thenReturn("zhangsan");
        when(guard.currentUserId()).thenReturn(USER);
        when(guard.requireServer(SERVER)).thenReturn(new ServerSnapshot(
                SERVER, TENANT, "prod-web-01", "10.0.0.1", 22, "deploy", "DEV", "ONLINE",
                null, null, true));
        when(inventoryRepository.loadByServer(TENANT, SERVER)).thenReturn(ResourceInventory.EMPTY);
        when(assembler.candidates()).thenReturn(List.of(new ProjectBrief(PROJECT, "P7", "Dify 平台")));
        // ⚠️ confirmLink 的目标项目校验走**写路径**（requireVisibleProject），
        //    不走读路径 candidates() ——后者查询失败会降级为空列表，
        //    会把「项目模块挂了」伪装成「目标项目不存在」（400）。
        //    因此这里也要桩写路径，否则会走到 orElseThrow 报 400。
        when(assembler.requireVisibleProject(TENANT, USER, PROJECT))
                .thenReturn(java.util.Optional.of(new ProjectBrief(PROJECT, "P7", "Dify 平台")));
        when(assembler.applicationView(any(), any(int.class), any(), any(), any()))
                .thenReturn(mock(ApplicationView.class));

        service = new ResourceQueryService(
                guard, writeSupport, inventoryRepository, applicationRepository,
                runRepository, assembler);
    }

    @Test
    @DisplayName("⚠️⚠️ 确认关联 → 发**恰好一条** CONFIRMED 事件，且 old → new 正确")
    void 确认关联发事件() {
        ResourceApplication application = linked(null, 0L);
        when(guard.requireApplication(APPLICATION_ID)).thenReturn(application);
        when(applicationRepository.updateWithVersion(any())).thenAnswer(call -> {
            ResourceApplication saved = call.getArgument(0);
            return java.util.Optional.of(saved);
        });

        service.confirmLink(APPLICATION_ID, PROJECT, 0L);

        ResourceApplicationLinkedEvent event = captureEvent();

        assertThat(event.tenantId()).isEqualTo(TENANT);
        assertThat(event.serverId()).isEqualTo(SERVER);
        assertThat(event.applicationId()).isEqualTo(APPLICATION_ID);
        assertThat(event.appKey()).isEqualTo("compose:dify");
        assertThat(event.action())
                .as("⚠️ action 表示**这次操作的性质**，不是操作后的状态")
                .isEqualTo("CONFIRMED");
        assertThat(event.oldProjectId()).as("首次关联：null → 7").isNull();
        assertThat(event.newProjectId()).isEqualTo(PROJECT);
        assertThat(event.operatedBy()).isEqualTo("zhangsan");
        assertThat(event.occurredAt()).isNotNull();
    }

    @Test
    @DisplayName("⚠️ 取消关联 → 发 UNCONFIRMED，且 new 为 null（7 → null）")
    void 取消关联发事件() {
        ResourceApplication application = linked(PROJECT, 3L);
        when(guard.requireApplication(APPLICATION_ID)).thenReturn(application);
        when(applicationRepository.updateWithVersion(any())).thenAnswer(call -> {
            ResourceApplication saved = call.getArgument(0);
            return java.util.Optional.of(saved);
        });

        service.unlink(APPLICATION_ID, 3L);

        ResourceApplicationLinkedEvent event = captureEvent();

        assertThat(event.action()).isEqualTo("UNCONFIRMED");
        assertThat(event.oldProjectId()).isEqualTo(PROJECT);
        assertThat(event.newProjectId())
                .as("取消关联 = 「原项目 → null」；⚠️ null → null 不可能发生")
                .isNull();
    }

    @Test
    @DisplayName("⚠️ 版本冲突时**不发**事件（操作没成功就不该有事实）")
    void 版本冲突不发事件() {
        ResourceApplication application = linked(null, 0L);
        when(guard.requireApplication(APPLICATION_ID)).thenReturn(application);
        when(applicationRepository.updateWithVersion(any())).thenReturn(java.util.Optional.empty());

        org.assertj.core.api.Assertions
                .assertThatThrownBy(() -> service.confirmLink(APPLICATION_ID, PROJECT, 0L))
                .isInstanceOf(com.nexora.core.common.exception.NexoraException.class);

        verify(writeSupport, org.mockito.Mockito.never()).publish(any());
    }

    @Test
    @DisplayName("⚠️⚠️ 确认关联走写路径校验：候选集为空也能确认（不是从 candidates 里捞）")
    void 确认关联不依赖读路径候选集() {
        ResourceApplication application = linked(null, 0L);
        when(guard.requireApplication(APPLICATION_ID)).thenReturn(application);
        when(applicationRepository.updateWithVersion(any())).thenAnswer(call ->
                java.util.Optional.of(call.getArgument(0)));

        // ⚠️ 关键：把**读路径**候选集桩成空列表。
        //    candidates() 是读路径，项目模块查询失败时它就会降级成空列表——
        //    若 confirmLink 还从它里面捞目标项目，这里就会报
        //    RESOURCE_PROJECT_NOT_FOUND（400「目标项目不存在」），
        //    而真相是项目模块挂了。写路径有自己的可见性判定，不受候选集影响。
        when(assembler.candidates()).thenReturn(List.of());

        service.confirmLink(APPLICATION_ID, PROJECT, 0L);

        // 写路径被调用（证明校验确实走了 requireVisibleProject）
        verify(assembler).requireVisibleProject(TENANT, USER, PROJECT);
        // 且事件照常发出（操作成功）
        assertThat(captureEvent().action()).isEqualTo("CONFIRMED");
    }

    /**
     * 抓出唯一一条 {@link ResourceApplicationLinkedEvent}。
     *
     * @return 事件
     */
    @SuppressWarnings("unchecked")
    private ResourceApplicationLinkedEvent captureEvent() {
        ArgumentCaptor<List<Object>> captor = ArgumentCaptor.forClass(List.class);
        verify(writeSupport).publish(captor.capture());

        List<Object> published = captor.getValue();
        assertThat(published).as("一次操作 → 一次事件发布").hasSize(1);
        assertThat(published.get(0)).isInstanceOf(ResourceApplicationLinkedEvent.class);
        return (ResourceApplicationLinkedEvent) published.get(0);
    }

    /**
     * 造一个已持久化的应用。
     *
     * @param projectId 已确认的项目（可为 {@code null}）
     * @param version   乐观锁版本
     * @return 应用
     */
    private static ResourceApplication linked(Long projectId, long version) {
        Instant now = Instant.now();
        return ResourceApplication.restore(
                APPLICATION_ID, TENANT, SERVER,
                "compose:dify", "dify",
                projectId, projectId == null ? null : "someone",
                projectId == null ? null : now,
                version, now, now, "it-tester", "it-tester");
    }
}
