package com.nexora.project.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.repository.ProjectRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 项目编码策略的委托与查重边界，不重复值对象的完整格式矩阵。
 *
 * <p>生产创建入口传 null 排除标识；非 null 仅验证现有策略接口的参数透传，
 * 不表示项目编码可变更，也不代替数据库唯一索引或并发创建验证。
 */
class ProjectCodePolicyTest {

    private final ProjectRepository repository = mock(ProjectRepository.class);
    private final ProjectCodePolicy policy = new ProjectCodePolicy(repository);

    @Test
    void 归一委托值对象且不负责格式校验或查重() {
        assertThat(policy.normalize(" nex ")).isEqualTo("NEX");
        assertThat(policy.normalize(null)).isNull();
        assertThat(policy.normalize(" prj-1 ")).isEqualTo("PRJ-1");
        verifyNoInteractions(repository);
    }

    @Test
    void 解析归一并构造值对象但不自行查重() {
        assertThat(policy.parse(" nex ")).isEqualTo(new ProjectCode("NEX"));
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"1PRJ", "PRJ-1"})
    void 解析非法输入保留格式错误码(String raw) {
        assertThatThrownBy(() -> policy.parse(raw))
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode()).isEqualTo(ProjectErrorCode.PROJECT_CODE_INVALID));
        verifyNoInteractions(repository);
    }

    @Test
    void 创建时未占用编码允许通过且不排除任何项目() {
        ProjectCode code = new ProjectCode("NEX");
        when(repository.existsByCode(42L, code, null)).thenReturn(false);

        assertThatCode(() -> policy.requireUnique(42L, code, null)).doesNotThrowAnyException();
        verify(repository).existsByCode(42L, code, null);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void 已占用编码返回重复错误及归一后编码() {
        ProjectCode code = policy.parse(" nex ");
        when(repository.existsByCode(42L, code, null)).thenReturn(true);

        assertThatThrownBy(() -> policy.requireUnique(42L, code, null))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode()).isEqualTo(ProjectErrorCode.PROJECT_CODE_DUPLICATE);
                    assertThat(error.getMessage()).contains("NEX");
                });
        verify(repository).existsByCode(42L, code, null);
        verifyNoMoreInteractions(repository);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void 排除标识传给仓储但最终是否占用仍由仓储判定(boolean occupied) {
        ProjectCode code = new ProjectCode("NEX");
        when(repository.existsByCode(42L, code, 77L)).thenReturn(occupied);

        if (occupied) {
            assertThatThrownBy(() -> policy.requireUnique(42L, code, 77L))
                    .isInstanceOfSatisfying(NexoraException.class, error ->
                            assertThat(error.getErrorCode()).isEqualTo(ProjectErrorCode.PROJECT_CODE_DUPLICATE));
        } else {
            assertThatCode(() -> policy.requireUnique(42L, code, 77L)).doesNotThrowAnyException();
        }
        verify(repository).existsByCode(42L, code, 77L);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void 相同编码按传入租户分别查询() {
        ProjectCode code = new ProjectCode("NEX");
        when(repository.existsByCode(42L, code, null)).thenReturn(true);
        when(repository.existsByCode(88L, code, null)).thenReturn(false);

        assertThatThrownBy(() -> policy.requireUnique(42L, code, null)).isInstanceOf(NexoraException.class);
        assertThatCode(() -> policy.requireUnique(88L, code, null)).doesNotThrowAnyException();
        verify(repository).existsByCode(42L, code, null);
        verify(repository).existsByCode(88L, code, null);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void 每次按本次编码查询而非复用上次结果() {
        ProjectCode occupied = new ProjectCode("NEX");
        ProjectCode available = new ProjectCode("APP");
        when(repository.existsByCode(42L, occupied, null)).thenReturn(true);
        when(repository.existsByCode(42L, available, null)).thenReturn(false);

        assertThatThrownBy(() -> policy.requireUnique(42L, occupied, null)).isInstanceOf(NexoraException.class);
        assertThatCode(() -> policy.requireUnique(42L, available, null)).doesNotThrowAnyException();
        verify(repository).existsByCode(42L, occupied, null);
        verify(repository).existsByCode(42L, available, null);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void 仓储查询故障原样传播而非静默放行或误报重复() {
        ProjectCode code = new ProjectCode("NEX");
        IllegalStateException failure = new IllegalStateException("repository unavailable");
        when(repository.existsByCode(42L, code, null)).thenThrow(failure);

        assertThatThrownBy(() -> policy.requireUnique(42L, code, null)).isSameAs(failure);
        verify(repository).existsByCode(42L, code, null);
        verifyNoMoreInteractions(repository);
    }
}
