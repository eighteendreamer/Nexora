package com.nexora.project.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.ProjectErrorCode;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;

/**
 * 文档链接地址。
 *
 * <p>约束：绝对 URL、协议限 {@code http} / {@code https}、长度 ≤ 1024。
 *
 * <p><strong>为什么在写入时就拒绝而不是渲染时转义</strong>：这是本模块<strong>唯一</strong>
 * 会输出成可点击链接的数据。渲染时的转义是前端的责任，但「库里存着一个
 * {@code javascript:} 地址」这件事本身就该被拒绝——与 M04 的主题变量白名单同一思路：
 * <strong>把安全约定变成构造即校验</strong>。库层另有
 * {@code ck_project_doc_link_url_scheme} 兜底，覆盖「绕过应用层的新写入路径」
 * （例如将来的批量导入）。
 *
 * <p>拒绝的典型输入：{@code javascript:alert(1)}、{@code data:text/html;base64,...}
 * （协议不在白名单）、{@code /relative/path} 与 {@code //host/path}
 * （非绝对 URL 或没有协议）、{@code http:///path}（没有主机）。
 *
 * @param value 原始 URL 文本（不做归一，URL 的大小写敏感部分必须原样保留）
 */
public record DocLinkUrl(String value) {

    /** 允许的协议（小写比较）。 */
    private static final Set<String> ALLOWED_SCHEMES = Set.of("http", "https");

    /** 长度上限，与库层 {@code project_doc_link.url varchar(1024)} 一致。 */
    public static final int MAX_LENGTH = 1024;

    /**
     * 构造链接地址并校验。
     *
     * @param value URL 文本
     * @throws NexoraException 为空、超长、不是合法 URI、协议不在白名单，或缺少主机
     */
    public DocLinkUrl {
        if (value == null || value.isBlank()) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_DOC_LINK_URL_INVALID, "文档链接地址不能为空");
        }
        if (value.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_DOC_LINK_URL_INVALID,
                    "文档链接地址长度不能超过 " + MAX_LENGTH + "，实际：" + value.length());
        }
        URI uri = parse(value);
        if (!uri.isAbsolute() || uri.getScheme() == null
                || !ALLOWED_SCHEMES.contains(uri.getScheme().toLowerCase(Locale.ROOT))) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_DOC_LINK_URL_INVALID,
                    "文档链接必须是 http / https 绝对地址，实际：" + value);
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            // 没有主机意味着「点了不知道去哪」，且 http:///path 这类地址常被用来绕过前缀校验
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_DOC_LINK_URL_INVALID,
                    "文档链接缺少主机名，实际：" + value);
        }
    }

    /**
     * 解析 URI。
     *
     * <p>显式捕获 {@code URISyntaxException}（受检异常）而不是更宽的类型：
     * 宽泛的 catch 会把「URI 解析器自身的问题」也当成「用户输入非法」吞掉。
     *
     * @param value URL 文本
     * @return 解析后的 URI
     */
    private static URI parse(String value) {
        try {
            return new URI(value);
        } catch (URISyntaxException ex) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_DOC_LINK_URL_INVALID,
                    "文档链接地址格式非法：" + value,
                    ex);
        }
    }
}
