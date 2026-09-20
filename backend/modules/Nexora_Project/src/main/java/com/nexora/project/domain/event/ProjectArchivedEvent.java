package com.nexora.project.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 项目归档事件。
 *
 * <p><strong>这是本模块最重要的对外事件</strong>：它是 M07 / M08 / M09
 * 「项目归档后内容只读」这条规则的<strong>唯一触发源</strong>。
 * M06 自己的守卫（{@code ProjectLifecyclePolicy}）管不到别的模块的表。
 *
 * <p>若该事件丢失，M07 / M08 的数据在项目归档后<strong>仍可写</strong>——
 * 而 M06 无法察觉（跨模块）。因此：
 *
 * <table border="1">
 *   <caption>硬要求</caption>
 *   <tr><th>要求</th><th>理由</th></tr>
 *   <tr><td>必须在事务提交后投递（AFTER_COMMIT）</td>
 *       <td>否则会出现「M07 转只读了但 M06 的归档事务回滚」</td></tr>
 *   <tr><td>订阅方必须幂等</td><td>重复收到只是重复设只读，无害</td></tr>
 *   <tr><td>订阅方不得依赖载荷里的其它信息</td>
 *       <td>载荷刻意只有两个标识；需要项目名时自己经 {@code ProjectQueryFacade} 取</td></tr>
 * </table>
 *
 * <p><strong>反向的缺口（必须承认）</strong>：进程内事件无持久化、无重试，
 * M06 无法保证 M07 / M08 一定收到（决策 D96）。
 *
 * @param tenantId   租户标识
 * @param projectId  项目标识
 * @param occurredAt 事件发生时间
 */
public record ProjectArchivedEvent(long tenantId, long projectId, Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 发生时间为空
     */
    public ProjectArchivedEvent {
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
