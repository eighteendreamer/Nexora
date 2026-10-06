package com.nexora.testcase.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import java.time.Instant;
import java.util.Objects;

/**
 * 用例的外部链接聚合根。
 *
 * <p>依据 {@code 02-domain-model.md} §9 与 {@code 03-database-design.md} §6。
 *
 * <p>⚠️ <strong>本类的语义是「用例的外部链接」，不是「需求 / 任务关联」</strong>——
 * 这两者很容易混：
 *
 * <table border="1">
 *   <caption>三种「关联」的分工</caption>
 *   <tr><th>要关联的东西</th><th>落在哪里</th></tr>
 *   <tr><td>M07 需求</td><td>{@code test_case.requirement_id}（单值可空外键）</td></tr>
 *   <tr><td>M08 任务 / 缺陷</td><td>{@code test_case.task_id}（单值可空外键）</td></tr>
 *   <tr><td><strong>外部 URL</strong>（脑图 / 设计稿 / 外部平台的用例页）</td>
 *       <td><strong>本类</strong>（{@code test_case_link} 表）</td></tr>
 * </table>
 *
 * <p><strong>URL 的 scheme 校验是安全边界，不是格式洁癖</strong>：
 * {@code url} 列若接受任意字符串，{@code javascript:} 与 {@code data:} 这类 scheme
 * 会被前端渲染成可点链接 → <strong>一个存储型 XSS 的入口</strong>。
 * 库层的 {@code ck_test_case_link_url_scheme}（{@code url ~ '^https?://'}）
 * 是兜底；本类这一层的作用是把「数据库约束违反」翻译成
 * <strong>可读的 400 提示</strong>（前端仍必须做同样的校验）。
 *
 * <p><strong>scheme 大小写会被归一化为小写</strong>：RFC 3986 规定 scheme
 * 不区分大小写，而 PostgreSQL 的 {@code ~ '^https?://'} <strong>区分</strong>——
 * 若不归一化，用户粘贴 {@code HTTP://example.com} 会得到
 * 「数据库约束违反」的 500 而不是可读提示。归一化让两层判定一致。
 */
public class TestCaseLink {

    /** 标题上限（与库层 {@code varchar(256)} 一致）。 */
    public static final int MAX_TITLE_LENGTH = 256;

    /** URL 上限（与库层 {@code varchar(2048)} 一致）。 */
    public static final int MAX_URL_LENGTH = 2048;

    private final Long id;
    private final long tenantId;
    private final long testCaseId;

    private String title;
    private String url;
    private int sortOrder;

    private final Instant createdAt;
    private final String createdBy;

    private TestCaseLink(
            Long id,
            long tenantId,
            long testCaseId,
            String title,
            String url,
            int sortOrder,
            Instant createdAt,
            String createdBy) {
        this.id = id;
        this.tenantId = tenantId;
        this.testCaseId = testCaseId;
        this.title = title;
        this.url = url;
        this.sortOrder = sortOrder;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
    }

    /**
     * 新建链接（<strong>唯一的创建入口</strong>）。
     *
     * @param tenantId  租户标识
     * @param testCaseId 所属用例
     * @param title     标题（1–256 字符）
     * @param url       链接（必须以 http:// 或 https:// 开头，≤ 2048 字符）
     * @param sortOrder 排序值
     * @param operator  操作人账号标识
     * @param now       当前时间
     * @return 新链接
     */
    public static TestCaseLink create(
            long tenantId,
            long testCaseId,
            String title,
            String url,
            int sortOrder,
            String operator,
            Instant now) {
        if (tenantId <= 0 || testCaseId <= 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "链接必须归属某个租户与用例：tenantId=" + tenantId
                            + "、testCaseId=" + testCaseId);
        }
        Objects.requireNonNull(now, "当前时间不能为空");
        return new TestCaseLink(
                null, tenantId, testCaseId,
                requireTitle(title), requireHttpUrl(url), sortOrder,
                now, operator);
    }

    /**
     * 从持久化层重建（<strong>不做业务校验</strong>，数据已被库层约束过）。
     *
     * <p>⚠️ <strong>刻意没有 {@code updatedAt} / {@code updatedBy}</strong>：
     * {@code test_case_link} 表<strong>没有这两列</strong>（{@code V903}），
     * 而「一个永远在重建后变成 {@code null} 的字段」是<strong>谎言</strong>——
     * 它会让调用方以为链接有「最后修改人」。
     * 表的形状决定领域对象能有什么。
     *
     * @return 重建的链接
     */
    public static TestCaseLink restore(
            Long id, long tenantId, long testCaseId, String title, String url, int sortOrder,
            Instant createdAt, String createdBy) {
        return new TestCaseLink(id, tenantId, testCaseId, title, url, sortOrder,
                createdAt, createdBy);
    }

    /**
     * 更新标题与链接。
     *
     * @param newTitle  新标题，{@code null} 表示不改
     * @param newUrl    新链接，{@code null} 表示不改
     * @param newSortOrder 新排序值，{@code null} 表示不改
     * @return 是否真的发生了变化
     */
    public boolean update(String newTitle, String newUrl, Integer newSortOrder) {
        boolean changed = false;
        if (newTitle != null) {
            String normalized = requireTitle(newTitle);
            if (!Objects.equals(this.title, normalized)) {
                this.title = normalized;
                changed = true;
            }
        }
        if (newUrl != null) {
            String normalized = requireHttpUrl(newUrl);
            if (!Objects.equals(this.url, normalized)) {
                this.url = normalized;
                changed = true;
            }
        }
        if (newSortOrder != null && this.sortOrder != newSortOrder) {
            this.sortOrder = newSortOrder;
            changed = true;
        }
        return changed;
    }

    // ── 校验辅助 ────────────────────────────────────────────────

    private static String requireTitle(String title) {
        if (title == null || title.isBlank()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_LINK_TITLE_REQUIRED, "链接标题不能为空");
        }
        String trimmed = title.trim();
        if (trimmed.length() > MAX_TITLE_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "链接标题不能超过 " + MAX_TITLE_LENGTH + " 个字符");
        }
        return trimmed;
    }

    /**
     * 校验并归一化 URL（<strong>安全边界</strong>）。
     *
     * @param url 链接
     * @return 归一化后的链接（scheme 已转小写）
     */
    private static String requireHttpUrl(String url) {
        if (url == null || url.isBlank()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_LINK_URL_INVALID,
                    "链接不能为空，且必须以 http:// 或 https:// 开头");
        }
        String trimmed = url.trim();
        if (trimmed.length() > MAX_URL_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "链接不能超过 " + MAX_URL_LENGTH + " 个字符");
        }
        int schemeLength = schemeLength(trimmed);
        if (schemeLength < 0) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_LINK_URL_INVALID,
                    "链接必须以 http:// 或 https:// 开头（当前：" + safePrefix(trimmed) + "）");
        }
        // scheme 不区分大小写（RFC 3986），而库层正则区分——归一化让两层判定一致
        return trimmed.substring(0, schemeLength).toLowerCase(java.util.Locale.ROOT)
                + trimmed.substring(schemeLength);
    }

    /**
     * 返回 scheme 部分的长度，不匹配时返回 {@code -1}。
     *
     * @param value 已 trim 的链接
     * @return scheme 长度或 {@code -1}
     */
    private static int schemeLength(String value) {
        if (value.regionMatches(true, 0, "http://", 0, 7)) {
            return 7;
        }
        if (value.regionMatches(true, 0, "https://", 0, 8)) {
            return 8;
        }
        return -1;
    }

    /** 截取用于错误提示的前缀（**避免把整条 URL 回显进错误消息**）。 */
    private static String safePrefix(String value) {
        int end = Math.min(value.length(), 16);
        return value.substring(0, end);
    }

    // ── 访问器 ──────────────────────────────────────────────────

    /** @return 主键，新建时为 {@code null} */
    public Long id() {
        return id;
    }

    /** @return 租户标识 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 所属用例 */
    public long testCaseId() {
        return testCaseId;
    }

    /** @return 标题 */
    public String title() {
        return title;
    }

    /** @return 链接（已归一化 scheme） */
    public String url() {
        return url;
    }

    /** @return 排序值 */
    public int sortOrder() {
        return sortOrder;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 创建人 */
    public String createdBy() {
        return createdBy;
    }
}
