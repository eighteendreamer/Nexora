package com.nexora.notification.application;

import com.nexora.notification.application.command.SaveProviderCommand;
import com.nexora.notification.domain.model.NotificationProvider;
import com.nexora.notification.domain.model.NotificationTemplate;
import com.nexora.notification.domain.model.NotificationWorkflow;
import com.nexora.notification.domain.model.ProviderConfig;
import java.time.Instant;
import java.util.Map;

/**
 * 命令 → 领域对象的映射（{@link NotificationCommandService} 的私有辅助）。
 *
 * <h2>⚠️ 为什么抽出来</h2>
 * <p>{@code NotificationCommandService} 已到 checkstyle 的 <strong>500 行上限</strong> ——
 * 继续往里堆会让它在下一次改动时再次撞线。
 * 而这三个方法都是「<strong>把命令翻译成领域调用</strong>」，与服务的事务编排<strong>不是一类东西</strong>。
 *
 * <p>⚠️ 它们是 <strong>package-private</strong>：本模块之外不需要它们，
 * 暴露出去会让调用方以为「可以直接构造 ProviderConfig」——
 * 而凭据的规则在 {@link ProviderConfig} 的构造器里（同一规则只能有一个实现）。
 */
final class NotificationCommandMapping {

    private NotificationCommandMapping() {
    }

    /**
     * 由命令构造配置，<strong>但保留原有的凭据引用</strong>（当命令里没给时）。
     *
     * <h2>⚠️⚠️ 为什么「缺失」必须是「不改」而不是「清空」</h2>
     * <p>{@code 04} §3.3 写着「响应里也<strong>不回显</strong>凭据」——
     * 只回显 {@code hasCredentialRef}（**有没有**）。
     * 于是调用方<strong>永远拿不到 {@code credentialRef} 的值</strong>，
     * 因此<strong>构造不出</strong>一个「把它带上」的 PATCH。
     *
     * <p>⚠️ 若把「缺失」当成「清空」，那么**改一次 Provider 的配置**
     * 就会静默清掉凭据引用 → 该 Provider 立刻不再「可用」
     * （{@code findUsableByChannel} 要求 {@code credential_ref IS NOT NULL}）
     * → 投递开始失败，而<strong>没有任何人动过凭据</strong>。
     *
     * <p>⚠️ <strong>这与 {@code enabled} 是同一条 PATCH 语义</strong>：
     * 请求体里「没给」= 不改那一项。要清空凭据引用应当<strong>停用该 Provider</strong>。
     *
     * @param command  命令
     * @param provider 库里的当前状态（提供「原来的凭据引用」）
     * @return 配置
     */
    static ProviderConfig toConfigKeepingCredential(
            SaveProviderCommand command, NotificationProvider provider) {
        Map<String, String> settings = command.config() == null ? Map.of() : command.config();
        String credentialRef =
                command.credentialRef() == null
                        ? provider.config().credentialRef()
                        : command.credentialRef();
        return new ProviderConfig(settings, credentialRef);
    }

    /**
     * 应用可选的 {@code enabled}（⚠️ {@code null} = **不改**）。
     *
     * <h2>⚠️⚠️ 它是 {@code 04} §六 第 2/4 条的落点</h2>
     * <p>那里写着「{@code DELETE /notification-providers/{id}}」与
     * 「{@code DELETE /notification-templates/{id}}」**不存在**，
     * 理由是「<strong>用 {@code enabled = false} 停用</strong>」（删除会让历史行的
     * {@code provider_code} / {@code template_code} 悬空）。
     * ⚠️ 而在补上本方法之前，**没有任何入口能设它** ——
     * 于是 `enable()` / `disable()` 在生产里零调用点、`NOTIFICATION_TEMPLATE_DISABLED`
     * 永远不可达（`OPEN-DECISIONS` O-51）。
     *
     * <p>⚠️ <strong>三个聚合共用本方法</strong>：它们的 {@code enable}/{@code disable}
     * 语义一致（幂等、返回「是否变化」），因此这里只做**一处**映射 ——
     * 否则「{@code null} = 不改」这条语义会有三份实现。
     *
     * @param enabled  是否启用；{@code null} = 不改
     * @param target   目标聚合
     * @param operator 操作人
     * @param <T>      聚合类型
     */
    static <T> void applyEnabled(Boolean enabled, T target, String operator) {
        if (enabled == null) {
            return;
        }
        Instant now = Instant.now();
        if (target instanceof NotificationTemplate template) {
            if (enabled) {
                template.enable(operator, now);
            } else {
                template.disable(operator, now);
            }
        } else if (target instanceof NotificationWorkflow workflow) {
            if (enabled) {
                workflow.enable(operator, now);
            } else {
                workflow.disable(operator, now);
            }
        } else if (target instanceof NotificationProvider provider) {
            if (enabled) {
                provider.enable(operator, now);
            } else {
                provider.disable(operator, now);
            }
        } else {
            throw new IllegalArgumentException("不支持的聚合类型：" + target.getClass().getName());
        }
    }

    /**
     * 由命令构造配置。
     *
     * @param command 命令
     * @return 配置（⚠️ 凭据字段已在 {@code ProviderConfig} 的构造器里被拒）
     */
    static ProviderConfig toConfig(SaveProviderCommand command) {
        return new ProviderConfig(
                command.config() == null ? Map.of() : command.config(), command.credentialRef());
    }
}
