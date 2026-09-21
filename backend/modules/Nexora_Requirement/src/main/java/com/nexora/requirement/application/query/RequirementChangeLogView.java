package com.nexora.requirement.application.query;

import java.time.Instant;

/**
 * 需求变更记录读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §9。
 *
 * <table border="1">
 *   <caption>三个必须解释的字段</caption>
 *   <tr><th>字段</th><th>说明</th></tr>
 *   <tr><td>{@code fieldName}</td>
 *       <td>后端返回<strong>字段名</strong>（{@code priority}），中文名由前端映射。
 *           若后端返回中文，字段名与展示名的映射就有两处实现</td></tr>
 *   <tr><td>{@code oldValue} / {@code newValue}</td>
 *       <td>可能都是 {@code null}：① 新增（{@code oldValue = null}）；
 *           ② {@code description} 的变更（两者都是 {@code null}，只表示「变了」，
 *           {@code 01-module-design.md} §4.6.2）</td></tr>
 *   <tr><td>{@code asRole}</td>
 *       <td>{@code OWNER} / {@code MEMBER} / {@code VIEWER} / {@code GOVERNOR} /
 *           {@code SYSTEM}。只有「谁做了什么」看不出「他凭什么能做」</td></tr>
 * </table>
 *
 * @param id                 变更记录标识
 * @param changeType         变更分类
 * @param fieldName          字段名；非 {@code FIELD} 分类时为 {@code null}
 * @param oldValue           旧值，可为 {@code null}
 * @param newValue           新值，可为 {@code null}
 * @param operatorId         操作人账号标识
 * @param operatorEmployeeId 操作人员工标识，可为 {@code null}
 * @param operatorName       操作人姓名，解析不到时为 {@code null}
 * @param asRole             操作身份名
 * @param changedAt          变更时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record RequirementChangeLogView(
        Long id,
        String changeType,
        String fieldName,
        String oldValue,
        String newValue,
        String operatorId,
        Long operatorEmployeeId,
        String operatorName,
        String asRole,
        Instant changedAt) {
}
