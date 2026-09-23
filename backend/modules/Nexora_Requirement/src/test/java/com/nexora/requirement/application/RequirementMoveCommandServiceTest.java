package com.nexora.requirement.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.application.command.MoveRequirementCommand;
import com.nexora.requirement.domain.repository.RequirementRepository;
import com.nexora.requirement.domain.service.RequirementHierarchyPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link RequirementMoveCommandService} 的单元测试。
 *
 * <p>只覆盖「缺少 {@code parentProvided} 标志」这一条前置校验的<strong>错误消息</strong>。
 *
 * <p><strong>为什么值得单独测</strong>：消息原本只提了值字段 {@code newParentId}，
 * 而真正缺的是标志字段 {@code parentProvided}（O-27）——调用方按消息去补
 * {@code newParentId} 仍然 400，必须读 DTO 源码才能发现。这条断言把「消息必须点明
 * 真正缺的字段」钉死，防止以后被改回去。
 */
class RequirementMoveCommandServiceTest {

    private RequirementMoveCommandService service;

    @BeforeEach
    void 构造服务() {
        RequirementAccessGuard guard = mock(RequirementAccessGuard.class);
        when(guard.tenantId()).thenReturn(1L);
        when(guard.operator()).thenReturn("tester");
        service = new RequirementMoveCommandService(
                guard,
                mock(RequirementRepository.class),
                mock(RequirementHierarchyPolicy.class),
                mock(RequirementWriteSupport.class));
    }

    @Test
    @DisplayName("缺少 parentProvided：错误消息点明真正缺失的标志字段")
    void 缺少parentProvided时消息点明标志字段() {
        MoveRequirementCommand command = new MoveRequirementCommand(false, 42L, 1L, true);

        assertThatThrownBy(() -> service.move(7L, command))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("parentProvided");
    }

    @Test
    @DisplayName("命令为 null：同样报缺少 parentProvided")
    void 命令为null时消息点明标志字段() {
        assertThatThrownBy(() -> service.move(7L, null))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("parentProvided");
    }

    @Test
    @DisplayName("消息不再沿用旧的「必须明确目标父需求」措辞")
    void 消息不再沿用旧措辞() {
        MoveRequirementCommand command = new MoveRequirementCommand(false, null, 1L, true);

        assertThatThrownBy(() -> service.move(7L, command))
                .isInstanceOf(NexoraException.class)
                .hasMessageNotContaining("必须明确目标父需求");
    }
}
