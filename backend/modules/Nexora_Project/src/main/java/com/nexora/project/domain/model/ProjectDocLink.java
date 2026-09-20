package com.nexora.project.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.Objects;

/**
 * 项目文档入口（聚合根：外部链接）。
 *
 * <p><strong>只存外部链接，不做文档存储</strong>（决策 D6）：实施文档的模块清单（M00–M23）里
 * 没有文档 / 知识库模块，M19 Storage 也未交付（查证结论 Q17）。
 * 若将来有文档模块规划，再评估「是否接入」——而不是现在造一个没有正文来源的文档表。
 *
 * <p><strong>协议白名单是本聚合最重要的约束</strong>：{@code url} 是本模块<strong>唯一</strong>
 * 会输出成可点击链接的数据。校验放在写入时（{@link DocLinkUrl} 的构造器）而不是渲染时，
 * 库层另有 {@code ck_project_doc_link_url_scheme} 兜底——<strong>把安全约定变成构造即校验</strong>。
 *
 * <p><strong>本聚合不发领域事件</strong>（决策 D94）：{@code url} 可能含预签名参数
 * （如对象存储的临时令牌），事件会被日志记录，写入即泄露；且 M07/M08 不需要知道
 * 项目的文档链接变了。若将来需要，事件只带 {@code docLinkId}，不带 {@code url}。
 *
 * @param id        主键，未持久化时为 {@code null}
 * @param tenantId  租户标识
 * @param projectId 所属项目
 * @param title     链接标题，长度 ≤ 128
 * @param url       外部链接（协议限 {@code http} / {@code https}）
 * @param sortOrder 排序序号，≥ 0
 * @param createdAt 创建时间
 * @param createdBy 创建人
 * @param updatedAt 更新时间
 * @param updatedBy 更新人
 */
public record ProjectDocLink(
        Long id,
        long tenantId,
        long projectId,
        String title,
        DocLinkUrl url,
        int sortOrder,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy) {

    /** 标题最大长度，与库层 {@code project_doc_link.title varchar(128)} 一致。 */
    public static final int MAX_TITLE_LENGTH = 128;

    /**
     * 构造文档链接并校验不变式。
     *
     * @throws NexoraException 标题为空或超长、URL 为空，或排序为负
     */
    public ProjectDocLink {
        Objects.requireNonNull(url, "文档链接地址不能为空");
        assertTitle(title);
        if (sortOrder < 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "文档链接排序序号不能为负，实际：" + sortOrder);
        }
    }

    /**
     * 新建文档链接。
     *
     * <p>「单项目链接上限 50」由应用层判定（上限值来自配置）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param title     标题
     * @param url       链接地址
     * @param sortOrder 排序序号
     * @param operator  操作人
     * @return 新链接
     */
    public static ProjectDocLink create(
            long tenantId, long projectId, String title, DocLinkUrl url, int sortOrder,
            String operator) {
        Instant now = Instant.now();
        return new ProjectDocLink(
                null, tenantId, projectId, title, url, sortOrder, now, operator, now, operator);
    }

    /**
     * 更新链接（标题 / 地址 / 排序）。
     *
     * @param newTitle     新标题
     * @param newUrl       新地址
     * @param newSortOrder 新排序序号
     * @param operator     操作人
     * @return 变更后的链接
     */
    public ProjectDocLink updateBasicInfo(
            String newTitle, DocLinkUrl newUrl, int newSortOrder, String operator) {
        return new ProjectDocLink(
                id, tenantId, projectId, newTitle, newUrl, newSortOrder,
                createdAt, createdBy, Instant.now(), operator);
    }

    private static void assertTitle(String title) {
        String trimmed = title == null ? null : title.trim();
        if (trimmed == null || trimmed.isEmpty()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "文档链接标题不能为空");
        }
        if (trimmed.length() > MAX_TITLE_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "文档链接标题长度不能超过 " + MAX_TITLE_LENGTH + "，实际：" + trimmed.length());
        }
    }
}
