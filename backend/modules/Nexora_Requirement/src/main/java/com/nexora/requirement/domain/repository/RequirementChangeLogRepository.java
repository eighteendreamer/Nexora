package com.nexora.requirement.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.requirement.domain.model.ChangeSet;
import com.nexora.requirement.domain.model.RequirementChangeLog;
import java.time.Instant;

/**
 * 需求变更记录仓储（<strong>只追加，没有任何 update / delete 方法</strong>）。
 *
 * <p><strong>用接口形状强制不可变</strong>（{@code 02-domain-model.md} §6.2）：
 * 与 M05 的 {@code AuditLogRepository} 同一做法。历史不能被改写，
 * 而「约定不要改」不如「根本没有这个方法可靠」。
 *
 * <p>变更记录<strong>随需求物理删除而级联删除</strong>（决策 D34）：
 * 它服务于业务用户（需求详情页的「历史」标签），需求不存在了就没有页面能展示它。
 * 这一点与审计<strong>相反</strong>——审计必须在被审计对象消失后仍然存在。
 */
public interface RequirementChangeLogRepository {

    /**
     * 追加一次命令产生的全部字段级变更。
     *
     * <p><strong>实现必须先判空</strong>：{@link ChangeSet#isEmpty()} 为 {@code true} 时
     * <strong>不写任何行</strong>——否则每次「打开详情页再保存」都会产生一堆空记录，
     * 而变更记录表是本模块增长最快的表（{@code 03-database-design.md} §10.1）。
     *
     * <p>每条变更的分类由 {@code RequirementChangeLog.changeTypeOf(fieldName)} 决定
     * （决策 D36 的单一映射点）。
     *
     * @param tenantId           租户标识
     * @param requirementId      需求标识
     * @param changeSet          变更集（可为空集）
     * @param operatorId         操作人账号标识
     * @param operatorEmployeeId 操作人员工标识，可为 {@code null}
     * @param asRole             身份名（{@code OWNER} / {@code MEMBER} / {@code VIEWER} /
     *                           {@code GOVERNOR} / {@code SYSTEM}）
     * @param at                 变更时间
     * @return 实际写入的行数
     */
    int append(
            long tenantId,
            long requirementId,
            ChangeSet changeSet,
            String operatorId,
            Long operatorEmployeeId,
            String asRole,
            Instant at);

    /**
     * 某需求的变更记录分页（按 {@code changed_at DESC}，最新的在前）。
     *
     * @param tenantId      租户标识
     * @param requirementId 需求标识
     * @param pageNumber    页码，从 1 开始
     * @param pageSize      每页条数
     * @return 变更记录分页
     */
    PageSlice<RequirementChangeLog> listByRequirement(
            long tenantId, long requirementId, int pageNumber, int pageSize);
}
