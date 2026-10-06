package com.nexora.testcase.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.testcase.domain.model.TestCaseChangeLog;
import java.util.List;

/**
 * 用例变更记录仓储（<strong>只追加、不可变</strong>）。
 *
 * <p>⚠️ <strong>{@link #append} 是本接口唯一的写方法</strong>——
 * 与 {@code 02-domain-model.md} §11 一致：
 * <strong>用接口的形状强制不可变，而不是靠约定</strong>
 * （与 M07 的 {@code RequirementChangeLogRepository} 同）。
 *
 * <p><strong>为什么没有 {@code update} / {@code delete}</strong>：
 * 变更记录回答的是「谁在什么时候改了什么」。
 * 一个能被修改的变更记录<strong>不能回答这个问题</strong>——
 * 而「能改」这件事一旦存在，就一定会有人为了「修一个笔误」去改它，
 * 于是审计链断裂，且<strong>没有任何报错</strong>。没有方法就无法调用。
 */
public interface TestCaseChangeLogRepository {

    /**
     * 追加一条变更记录（<strong>唯一写方法</strong>）。
     *
     * <p>⚠️ <strong>批量追加请用 {@link #appendAll}</strong>——
     * 一次命令可能产生多条变更记录（如「改了标题又改了状态」），
     * 逐条调用 {@code append} 会产生 N 次往返。
     *
     * @param changeLog 变更记录（{@code id} 为空）
     * @return 落库后的变更记录（含生成的主键）
     */
    TestCaseChangeLog append(TestCaseChangeLog changeLog);

    /**
     * 批量追加变更记录（<strong>同一事务内</strong>）。
     *
     * <p><strong>为什么需要它</strong>：一次命令的变更记录是
     * <strong>一个逻辑单元</strong>——要么全部写入，要么一条都不写。
     * 逐条 {@code append} 在两次调用之间失败会留下<strong>半份历史</strong>，
     * 而它看起来和完整历史没有区别（没有任何标记说明它不完整）。
     *
     * <p>⚠️ 空集合时<strong>不得</strong>执行 SQL（{@code IN ()} 是语法错误，
     * 而某些驱动会把它退化成「无条件的 INSERT」）。
     *
     * @param changeLogs 变更记录列表，可为空
     * @return 写入的行数
     */
    int appendAll(List<TestCaseChangeLog> changeLogs);

    /**
     * 分页列出某用例的变更记录（{@code created_at DESC}，最新的在前）。
     *
     * <p>⚠️ <strong>第一版不提供「按 {@code changeType} 筛选」参数</strong>
     * （{@code 04-api-contract.md} §10）——从而<strong>不可能出现
     * 「契约说可选、实现拒绝」的错位</strong>（M08 的 O-41 教训）。
     * 本接口相应地<strong>也不提供</strong>带类型的重载：
     * 契约没承诺的能力，仓储层不应先有。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数（1–100）
     * @return 变更记录分页
     */
    PageSlice<TestCaseChangeLog> listByTestCase(
            long tenantId, long testCaseId, int pageNumber, int pageSize);

    /**
     * 变更记录数（供详情页的「历史」标签页显示总数）。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @return 记录数
     */
    long countByTestCase(long tenantId, long testCaseId);
}
