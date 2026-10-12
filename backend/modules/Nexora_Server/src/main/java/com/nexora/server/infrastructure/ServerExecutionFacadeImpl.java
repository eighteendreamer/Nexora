package com.nexora.server.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.api.CommandOrigin;
import com.nexora.server.api.CommandOutcome;
import com.nexora.server.api.ServerExecutionFacade;
import com.nexora.server.application.CommandExecutionView;
import com.nexora.server.application.ServerConnectionService;
import com.nexora.server.domain.ServerErrorCode;
import java.time.Duration;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * {@link ServerExecutionFacade} 的唯一实现（在<strong>基础设施层</strong>）。
 *
 * <h2>⚠️ 它是一层<u>极薄</u>的适配 —— 这是刻意的</h2>
 * <p>本类只做两件事：① 调 {@link ServerConnectionService#executeInternal}；
 * ② 把「服务器不存在」的异常转成 {@code Optional.empty()}。
 *
 * <p><strong>不做</strong>：不判权限、不判危险命令、不写审计、不解析输出。
 * <p>⚠️ <strong>判权限与判危险命令都在 {@code ServerConnectionService} 里</strong> ——
 * 本类若「顺手」再做一次，就会出现<strong>两份策略</strong>，
 * 而它们<strong>必然分叉</strong>（AGENTS.md 硬约束 ②）。
 *
 * <h2>⚠️ 为什么「服务器不存在」要转成 {@code Optional.empty()}</h2>
 * <p>因为它对调用方（M11）是一个<strong>可预期且可跳过</strong>的情况：
 * M11 在异步发现的过程中，服务器可能刚被别的用户删掉。
 * <p>而其它失败（未配凭据 / 被拒 / 不可达 / 超时）<strong>一律抛异常</strong> ——
 * 调用方需要它们的<strong>错误码</strong>来判定 {@code failureKind}
 * （{@code Nexora_Resource/02-domain-model.md} §4.2）。
 *
 * <p><strong>判据：一个「可以跳过」的结果用返回值表达，一个「需要处置」的结果用异常表达。</strong>
 */
@Component("serverExecutionFacade")
public class ServerExecutionFacadeImpl implements ServerExecutionFacade {

    private final ServerConnectionService connectionService;

    /**
     * 构造。
     *
     * @param connectionService 连接与执行的门面
     */
    public ServerExecutionFacadeImpl(ServerConnectionService connectionService) {
        this.connectionService = connectionService;
    }

    @Override
    public Optional<CommandOutcome> execute(
            long tenantId, long serverId, String command,
            Duration timeout, int maxOutputBytes, String operator, CommandOrigin origin) {
        try {
            CommandExecutionView view = connectionService.executeInternal(
                    tenantId, serverId, command, timeout, maxOutputBytes, operator, origin);
            return Optional.of(new CommandOutcome(
                    // ⚠️ 走 runAndRecord 的路径退出码**恒非空**（只有「被拒绝」才是 null，
                    //    而那条路径会抛异常）。这里的兜底只是为了不引入一个装箱的 NPE 风险
                    view.exitCode() == null ? -1 : view.exitCode(),
                    view.stdout(),
                    view.stderr(),
                    view.truncated()));
        } catch (NexoraException ex) {
            if (ex.getErrorCode() == ServerErrorCode.SERVER_NOT_FOUND) {
                return Optional.empty();
            }
            throw ex;
        }
    }
}
