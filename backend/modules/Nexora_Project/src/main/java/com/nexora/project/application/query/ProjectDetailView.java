package com.nexora.project.application.query;

import java.util.List;

/**
 * 项目详情读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §2.3：<strong>与列表项同构 + 以下字段</strong>。
 * 用组合而不是继承：Java 的 record 不支持继承，而「详情 = 列表项 + 附加块」
 * 用组合表达得足够清楚（{@code item} 就是那一行）。
 *
 * <p><strong>详情不聚合全部子资源</strong>（§2.3）：不返回迭代 / 里程碑 / 标签 / 视图。
 * 项目可能有上百个成员与几十个迭代，一次性返回会让详情接口变成最慢的接口。
 * 这里只带 {@code customFields}（设置页要用）、{@code members}（概览页要用）、
 * {@code docLinks}（概览页要用）——三者都是「一屏能看完」的量级，
 * 且各自另有独立分页接口。
 *
 * <p><strong>{@code version} 必须返回</strong>（§2.3）：更新接口需要它做乐观锁。
 * 不返回会让调用方无法更新——这是一个「接口看起来完整、实际不可用」的缺口。
 *
 * <p><strong>{@code governor} 与 {@code item.myRole} 是两回事</strong>：前者表示
 * 「当前用户因数据范围为 {@code ALL} 而在本项目内等同 {@code OWNER}」（决策 D78），
 * 后者表示「成员表里的角色」。两者<strong>必须分开返回</strong>——把治理者直接写成
 * {@code myRole = OWNER} 会让「我的角色」与「成员表里的角色」含义不一致，
 * 前端也就无法区分「真的是成员」与「被治理者规则放行」。
 *
 * <p><strong>为什么必须返回它</strong>：后端按治理者规则放行写操作，而前端只能按
 * {@code myRole} 显隐按钮——没有这个标记时，租户管理员在自己有权操作的项目里
 * <strong>所有写操作按钮都点不动，且没有任何错误信息</strong>（缺陷 O-25）。
 *
 * @param item         列表项同构部分
 * @param customFields 自定义字段（定义 + 取值合并），只含启用中的定义
 * @param members      项目成员
 * @param docLinks     文档链接
 * @param version      乐观锁版本
 * @param governor     当前用户是否因数据范围为 {@code ALL} 而在本项目内等同 {@code OWNER}
 */
public record ProjectDetailView(
        ProjectListView item,
        List<ProjectCustomFieldView> customFields,
        List<ProjectMemberView> members,
        List<ProjectDocLinkView> docLinks,
        long version,
        boolean governor) {

    public ProjectDetailView {
        customFields = customFields == null ? List.of() : List.copyOf(customFields);
        members = members == null ? List.of() : List.copyOf(members);
        docLinks = docLinks == null ? List.of() : List.copyOf(docLinks);
    }
}
