package com.nexora.notification.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.notification.domain.model.NotificationTemplate;
import com.nexora.notification.domain.model.TemplateCode;
import java.util.Optional;

/**
 * 模板仓储（{@code 03-database-design.md}）。
 *
 * <h2>⚠️ 不提供物理 {@code delete}</h2>
 * <p>历史通知的 {@code template_code} 指向本表 —— 删掉会让引用<strong>悬空</strong>，
 * 而「当时用的是哪个模板」正是投递日志要回答的问题（{@code 04} §六）。
 * 只有 {@code enabled = false}。
 */
public interface NotificationTemplateRepository {

    /**
     * 按标识查（带租户过滤）。
     *
     * @param tenantId 租户标识
     * @param id       模板标识
     * @return 模板，不存在时为空
     */
    Optional<NotificationTemplate> findById(long tenantId, long id);

    /**
     * 按码查（带租户过滤）。
     *
     * <p>⚠️ 发送链路<strong>只能</strong>用码查 —— 调用方（工作流 / 手动发送）
     * 手里只有模板码，没有 id。
     *
     * @param tenantId 租户标识
     * @param code     模板码
     * @return 模板，不存在时为空
     */
    Optional<NotificationTemplate> findByCode(long tenantId, TemplateCode code);

    /**
     * 列表查询。
     *
     * @param tenantId    租户标识
     * @param enabledOnly 只看启用的
     * @param page        页码（从 1 开始）
     * @param pageSize    每页条数
     * @return 分页结果
     */
    PageSlice<NotificationTemplate> list(long tenantId, boolean enabledOnly, int page, int pageSize);

    /**
     * 插入并回填主键（{@code MEMORY.md} 2.11）。
     *
     * @param template 新模板（{@code id} 为 {@code null}）
     * @return 带主键的模板
     */
    NotificationTemplate insert(NotificationTemplate template);

    /**
     * 乐观锁更新。
     *
     * @param template 带当前 {@code version} 的模板
     * @return 更新后的模板；版本不匹配时为空
     */
    Optional<NotificationTemplate> updateWithVersion(NotificationTemplate template);
}
