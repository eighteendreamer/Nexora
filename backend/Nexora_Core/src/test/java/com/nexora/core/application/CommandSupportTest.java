package com.nexora.core.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * {@link CommandSupport#requireConfirmed(Boolean, String)} 的语义测试。
 *
 * <p>对应缺陷 O-31：{@code confirmed} 是请求体字段，漏传时反序列化为 {@code null}。
 * 契约（各模块 {@code 04-api-contract.md}）要求这种情况返回 428
 * {@code CONFIRMATION_REQUIRED}，而<strong>不是</strong> 500。
 *
 * <p>「{@code null} 不抛 NPE」单独钉成一条用例：这是原始 {@code boolean} 参数
 * 自动拆箱时会踩到的静默类型陷阱——编译期不报错，只有真实请求漏传字段才暴露，
 * 且暴露出来的是 500 而不是契约要求的 428。
 */
class CommandSupportTest {

    @Test
    @DisplayName("confirmed 为 null 视为未确认，抛 CONFIRMATION_REQUIRED 而非 NPE")
    void 空确认抛确认缺失() {
        NexoraException exception = catchThrowableOfType(
                () -> CommandSupport.requireConfirmed(null, "取消任务"), NexoraException.class);

        assertThat(exception).isNotNull();
        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.CONFIRMATION_REQUIRED);
        assertThat(exception).hasMessageContaining("取消任务").hasMessageContaining("需二次确认");
    }

    @Test
    @DisplayName("confirmed 为 false 视为未确认，抛 CONFIRMATION_REQUIRED")
    void 显式不确认抛确认缺失() {
        NexoraException exception = catchThrowableOfType(
                () -> CommandSupport.requireConfirmed(false, "删除角色"), NexoraException.class);

        assertThat(exception).isNotNull();
        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.CONFIRMATION_REQUIRED);
    }

    @Test
    @DisplayName("confirmed 为 true 放行")
    void 已确认放行() {
        assertThatCode(() -> CommandSupport.requireConfirmed(true, "移动任务"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("CONFIRMATION_REQUIRED 映射到 428，与契约一致")
    void 确认缺失对应428() {
        assertThat(ErrorCode.CONFIRMATION_REQUIRED.httpStatus())
                .isEqualTo(HttpStatus.PRECONDITION_REQUIRED);
    }
}
