package com.nexora.testcase.application.query;

import java.time.Instant;

/**
 * 测试项目列表项 / 详情（读模型）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.2 / §3.3。
 *
 * <p><strong>{@code version} 进响应</strong>：它是乐观锁版本，
 * 客户端下一次 {@code PATCH} 必须带上它——不返回会让「改一次之后必须刷新页面」
 * 成为唯一路径（{@code 07-ui-pages.md} §6.2 的说明）。
 *
 * @param id            测试项目标识
 * @param projectId     所属 M06 项目
 * @param name          名称
 * @param description   描述，可为 {@code null}
 * @param status        {@code ACTIVE} / {@code ARCHIVED}
 * @param version       乐观锁版本（客户端写请求必须回传）
 * @param caseCount     用例数（**含所有套件下的**；列表页展示用）
 * @param suiteCount    套件数（删除前的提示用）
 * @param createdAt     创建时间
 * @param createdByName 创建人姓名，可为 {@code null}（组织模块不可用时）
 * @param updatedAt     更新时间
 */
public record TestProjectView(
        long id,
        long projectId,
        String name,
        String description,
        String status,
        long version,
        long caseCount,
        long suiteCount,
        Instant createdAt,
        String createdByName,
        Instant updatedAt) {
}
