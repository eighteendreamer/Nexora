package com.nexora.notification.domain.repository;

import com.nexora.notification.domain.model.NotificationPreference;
import java.util.List;

/**
 * 偏好仓储（{@code 03-database-design.md}）。
 *
 * <h2>⚠️ 只有两个方法 —— 因为它只有两种用法</h2>
 * <table border="1">
 *   <caption>用法</caption>
 *   <tr><th>场景</th><th>方法</th></tr>
 *   <tr><td>投递时判定「这个人愿不愿意收」</td><td>{@link #listByUser}</td></tr>
 *   <tr><td>用户保存偏好（{@code PUT}，<strong>整体替换</strong>）</td><td>{@link #replaceAll}</td></tr>
 * </table>
 *
 * ⚠️ <strong>没有「按 id 改一行」</strong>：{@code 04} §3.5 的接口是整体替换 ——
 * 逐条改会让「<strong>删除一条</strong>」与「<strong>没这条</strong>」无法区分
 * （而两者语义完全不同：前者是「用默认值」，后者是「不存在」）。
 */
public interface NotificationPreferenceRepository {

    /**
     * 查某个用户的<strong>全部</strong>偏好行。
     *
     * <p>⚠️ 返回<strong>全部</strong>而不是「按渠道+分类查一条」——
     * 因为 {@code ChannelPreferencePolicy} 要组合多行，
     * 而「逐个组合去查一次库」会产生 N 次往返。
     *
     * <p>⚠️ 没有行<strong>不代表关闭</strong>：那是「用默认值（开启）」
     * （{@code ChannelPreferencePolicy} 的核心规则）。
     *
     * @param tenantId 租户标识
     * @param userId   用户账号 id
     * @return 偏好行（可能为空）
     */
    List<NotificationPreference> listByUser(long tenantId, long userId);

    /**
     * <strong>整体替换</strong>某个用户的偏好行（{@code 04} §3.5）。
     *
     * <p>⚠️ 语义是「这份清单<strong>就是</strong>全部」—— 实现应当
     * <strong>先删该用户的全部行，再插入这份清单</strong>。
     * ⚠️ 只做「插入/更新」而不删，会让「<strong>取消勾选</strong>」静默失效
     * （被取消的那条还在库里，仍然是「明确关闭」）。
     *
     * <p>⚠️ 清单里的行必须<strong>已经属于同一个用户</strong> ——
     * 实现要断言 {@code tenantId} / {@code userId} 与参数一致
     * （否则一次 PUT 能改到别人的偏好）。
     *
     * @param tenantId    租户标识
     * @param userId      用户账号 id
     * @param preferences 新的完整清单（可为空 = 全部恢复默认）
     * @return 写入的行数
     */
    int replaceAll(long tenantId, long userId, List<NotificationPreference> preferences);
}
