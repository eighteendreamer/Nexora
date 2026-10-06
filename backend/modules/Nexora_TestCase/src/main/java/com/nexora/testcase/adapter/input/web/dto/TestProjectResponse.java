package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.query.TestProjectView;
import java.time.Instant;

/**
 * 测试项目响应（列表项与详情<strong>共用同一形状</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.2 / §3.3。
 *
 * <p><strong>为什么列表项与详情共用一个 DTO</strong>：
 * 两者的字段<strong>完全一致</strong>（测试项目的字段本来就少）。
 * 分成两个类型会带来「列表多了/少了一个字段」的漂移，
 * 而那种漂移的表现是「详情页有、列表页没有」，排查时先怀疑前端。
 *
 * <p>⚠️ <strong>{@code version} 必须返回</strong>：客户端下一次 {@code PATCH}
 * 要带上它——不返回会让「改一次之后必须刷新页面」成为唯一路径。
 *
 * @param id            测试项目标识
 * @param projectId     所属 M06 项目
 * @param name          名称
 * @param description   描述，可为 {@code null}
 * @param status        {@code ACTIVE} / {@code ARCHIVED}
 * @param version       乐观锁版本
 * @param caseCount     用例数
 * @param suiteCount    套件数
 * @param createdAt     创建时间
 * @param createdByName 创建人姓名，可为 {@code null}
 * @param updatedAt     更新时间
 */
public record TestProjectResponse(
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

    /**
     * 由读模型构造。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TestProjectResponse from(TestProjectView view) {
        return new TestProjectResponse(
                view.id(),
                view.projectId(),
                view.name(),
                view.description(),
                view.status(),
                view.version(),
                view.caseCount(),
                view.suiteCount(),
                view.createdAt(),
                view.createdByName(),
                view.updatedAt());
    }
}
