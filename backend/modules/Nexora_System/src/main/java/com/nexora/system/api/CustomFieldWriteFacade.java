package com.nexora.system.api;

import java.util.Map;

/**
 * 自定义字段写入门面。
 *
 * <p>它是 {@link CustomFieldFacade}（只读）的写入对应物：业务模块自己维护的业务对象
 * （如 {@code project} / {@code server}）要挂自定义字段时，取值数据的<strong>权威在 M04</strong>
 * （{@code sys_custom_field_value}），但业务模块<strong>不得直接写 M04 的表</strong>
 * （跨模块直接改数据库属明确禁止）。本门面就是那条合规的写入通道。
 *
 * <p><strong>整体替换而不是逐条 upsert</strong>：业务对象的编辑页提交的是完整表单，
 * 增量语义无法表达「把某个字段清空」——清空与「这次没提交」在增量下无法区分，
 * 久而久之会留下一堆本该被清掉的旧值（与 {@code CustomFieldRepository.replaceValues}
 * 同一语义，本门面只是把它暴露给其它模块）。
 *
 * <p><strong>只提供机制，不校验业务语义</strong>（决策 D14）：{@code user} /
 * {@code department} / {@code project} 类型的取值是否是本租户的有效对象，
 * 由调用方业务模块负责——放在本模块会让它依赖 M01–M03，模块边界彻底破裂。
 * 本门面只校验<strong>格式</strong>：字段定义存在、属于同一个业务对象类型、
 * 取值能被该字段类型解析（含必填），校验实现与 HTTP 入口<strong>共用同一处</strong>
 * （{@code CustomFieldCommandService}），不另写一套。
 *
 * <p><strong>与 HTTP 入口 {@code PUT /api/v1/system/custom-field-values} 的分工</strong>：
 * 两者写的是同一份数据，但权限口径不同——HTTP 入口要求
 * {@code system:custom-field:manage}（系统管理员的批量维护通道），
 * 本门面则由调用方按<strong>自己的业务权限</strong>判定后再调用
 * （如 M06 要求 {@code project:custom-field:manage} + 项目角色 {@code ≥ MEMBER}）。
 * 这不是「两套真相」（数据只有一份），而是两个风险级别不同的入口。
 *
 * <p><strong>写失败必须让调用方的事务回滚</strong>：本门面不吞异常。
 * 调用方（如「创建项目时一并写入自定义字段」）依赖它抛出异常来保证
 * 「字段没写进去，业务对象也不创建」。
 */
public interface CustomFieldWriteFacade {

    /**
     * 整体替换某业务对象的自定义字段取值。
     *
     * <p>调用方必须显式给出 {@code tenantId}：字段定义是<strong>租户级</strong>数据，
     * 而本门面刻意<strong>不读</strong> {@code TenantContext}——读上下文会让
     * 「跨模块调用恰好发生在某个用户请求线程里」时静默使用那个用户的租户。
     *
     * @param tenantId   租户标识
     * @param entityType 业务对象类型（如 {@code project}）
     * @param entityId   业务对象标识
     * @param values     字段标识 → 取值；{@code null} 或空表示清空全部取值
     * @throws com.nexora.core.common.exception.NexoraException 字段定义不存在、
     *         不属于该业务对象类型，或取值格式非法
     */
    void replaceValues(long tenantId, String entityType, long entityId, Map<Long, String> values);
}
