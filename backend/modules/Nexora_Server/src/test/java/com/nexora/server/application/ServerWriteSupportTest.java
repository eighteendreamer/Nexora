package com.nexora.server.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link ServerWriteSupport} 的乐观锁校验单测。
 *
 * <h2>⚠️ 为什么「缺少版本号」这一支要单独测</h2>
 * <p>它是一道<strong>兜底</strong>：正常情况下 web 层已经先拦下了
 * （query 参数必填、请求体带 {@code @NotNull}），
 * 因此集成测试<strong>走不到这里</strong> —— 在 HTTP 层它是「未覆盖」的。
 *
 * <p>而它又必须存在：{@code ServerWriteSupport#requireVersion} 是
 * <strong>8 个调用点共用的校验入口</strong>（服务器 4 + 凭据 2 + 分组 2）。
 * 若哪天有调用方绕过 web 层传了 {@code null}，必须<strong>立刻失败</strong> ——
 * 而不是拿 {@code null} 继续往下比版本。
 *
 * <h2>⚠️ 它断言的是 <strong>400</strong>，不是 409</h2>
 * <p>{@code 409 Conflict} 的语义是「请求与目标资源的<u>当前状态</u>冲突」，
 * 而缺参数时服务器<strong>还没有机会看资源状态</strong> —— 它是「请求不完整」，
 * 属于客户端错误。完整论证见
 * {@code docs/modules/Nexora_Server/04-api-contract.md} §三（原 TD-9）。
 */
class ServerWriteSupportTest {

    /**
     * 只为调用 {@code requireVersion}。
     *
     * <p>三个依赖传 {@code null} 是安全的：{@code requireVersion} 不碰它们 ——
     * 「版本为 {@code null}」与「版本不匹配」两种情况下它都在访问仓储之前就抛了。
     */
    private final ServerWriteSupport support = new ServerWriteSupport(null, null, null);

    @Test
    @DisplayName("缺少版本号 → 400 BAD_REQUEST（而不是 409）")
    void 缺少版本号是400() {
        NexoraException ex = catchThrowableOfType(
                () -> support.requireVersion(null, 3L, "ONLINE"), NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    @DisplayName("版本不匹配 → 409 SERVER_VERSION_CONFLICT（只留给「确实过期」）")
    void 版本过期仍是409() {
        NexoraException ex = catchThrowableOfType(
                () -> support.requireVersion(2L, 3L, "ONLINE"), NexoraException.class);

        assertThat(ex.getErrorCode()).isEqualTo(ServerErrorCode.SERVER_VERSION_CONFLICT);
    }
}
