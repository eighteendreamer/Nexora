package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.command.ReplaceLinksCommand;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 替换用例外部链接请求（{@code PUT /api/v1/test-cases/{id}/links}）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.3。<strong>整体替换</strong>。
 *
 * <p>⚠️ <strong>本请求的链接是「外部 URL」</strong>（脑图 / 设计稿 / 外部平台的用例页），
 * <strong>不是</strong>需求 / 任务关联——那两项走 {@code /requirement} 与 {@code /task}。
 *
 * @param links   新的链接列表（可为空 = 清空）
 * @param version 乐观锁版本（必填）
 */
public record ReplaceLinksRequest(
        @Valid
        List<LinkInput> links,

        @NotNull(message = "写请求必须携带版本号（乐观锁）")
        Long version) {

    /**
     * 转成应用层命令。
     *
     * @return 替换命令
     */
    public ReplaceLinksCommand toCommand() {
        List<ReplaceLinksCommand.LinkInput> inputs = links == null
                ? null
                : links.stream()
                        .map(link -> new ReplaceLinksCommand.LinkInput(
                                link.title(), link.url()))
                        .toList();
        return new ReplaceLinksCommand(inputs, version);
    }

    /**
     * 链接输入。
     *
     * <p>⚠️ <strong>{@code url} 的 scheme 不在 DTO 用正则校验</strong>：
     * 那是<strong>安全边界</strong>，必须只有一处实现
     * （{@code TestCaseLink.requireHttpUrl}，它还会把 scheme 归一化为小写）。
     * 在 DTO 里再写一个正则会让两处判定分叉——
     * 而分叉的表现是「DTO 放行了、领域层拒绝」或反过来。
     *
     * @param title 标题（必填，1–256）
     * @param url   链接（必填，必须以 {@code http://} 或 {@code https://} 开头）
     */
    public record LinkInput(
            @NotBlank(message = "链接标题不能为空")
            @Size(max = 256, message = "链接标题不能超过 256 个字符")
            String title,

            @NotBlank(message = "链接不能为空")
            @Size(max = 2048, message = "链接不能超过 2048 个字符")
            String url) {
    }
}
