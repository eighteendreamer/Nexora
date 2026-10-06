package com.nexora.testcase.application.command;

import java.util.List;

/**
 * 替换用例外部链接的命令（对应 {@code PUT /api/v1/test-cases/{id}/links}）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.3。<strong>整体替换</strong>：
 * 提交完整的链接列表。
 *
 * <p>⚠️ <strong>本命令的链接是「外部 URL」</strong>（脑图 / 设计稿 / 外部平台的用例页），
 * <strong>不是</strong>需求 / 任务关联——那两项走独立的
 * {@code /requirement} 与 {@code /task} 端点。
 *
 * <p><strong>{@code url} 的 scheme 校验是安全边界</strong>：只接受 {@code http://} /
 * {@code https://}，防的是 {@code javascript:} / {@code data:} 被前端渲染成可点链接
 * （一个存储型 XSS 的入口）。库层有 {@code ck_test_case_link_url_scheme} 兜底，
 * 领域层的 {@code TestCaseLink.requireHttpUrl} 负责给出可读的 400。
 *
 * @param links   新的链接列表（可为空 = 清空）
 * @param version 乐观锁版本（必填）
 */
public record ReplaceLinksCommand(
        List<LinkInput> links,
        Long version) {

    /**
     * 链接输入。
     *
     * <p><strong>没有 {@code sortOrder}</code></strong>：排序值由服务端按列表顺序生成——
     * 让客户端传会让「列表顺序」与「排序值」两个真相并存。
     *
     * @param title 标题（必填，1–256）
     * @param url   链接（必填，必须以 {@code http://} 或 {@code https://} 开头，≤ 2048）
     */
    public record LinkInput(
            String title,
            String url) {
    }
}
