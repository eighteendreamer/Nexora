package com.nexora.project.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/**
 * 新建 / 修改项目视图请求。
 *
 * <p>对应 {@code 04-api-contract.md} §6.2。
 *
 * <p><strong>{@code filter} 用 {@link JsonNode} 承载</strong>：契约 §6.2 把它写成
 * JSON 对象（{@code { "assigneeId": 42, "priority": ["HIGH"] }}）。
 * 声明成 {@code String} 会让按文档编写的请求直接 400——调用方得把对象
 * 转义成字符串再传，那是接口形状在为难使用者。
 *
 * <p><strong>服务端不解释 {@code filter} 的语义</strong>（决策 D67），
 * 但<strong>必须校验它是合法 JSON</strong>：否则前端会拿到一个无法
 * {@code JSON.parse} 的值，而错误发生在<strong>渲染时</strong>（离写入很远）。
 * 用 {@link JsonNode} 接参天然满足这一条——反序列化失败就是 400。
 *
 * @param name     视图名称（1–64）
 * @param layout   布局（{@code LIST} / {@code BOARD} / {@code CALENDAR} / {@code TIMELINE} / {@code TABLE}）
 * @param filter   筛选条件（JSON 对象，长度 ≤ 4096），可为 {@code null}
 * @param groupBy  分组维度（≤ 64），可为 {@code null}
 * @param sortSpec 排序规格（≤ 256），可为 {@code null}
 * @param shared   是否项目内共享；{@code false} 时只有创建者可见，可为 {@code null}（默认私有）
 */
public record SaveProjectViewRequest(
        @NotBlank(message = "视图名称不能为空")
        @Size(max = 64, message = "视图名称不能超过 64 个字符")
        String name,
        @NotBlank(message = "视图布局不能为空")
        @Pattern(
                regexp = "LIST|BOARD|CALENDAR|TIMELINE|TABLE",
                message = "视图布局只能是 LIST / BOARD / CALENDAR / TIMELINE / TABLE")
        String layout,
        JsonNode filter,
        @Size(max = 64, message = "分组维度不能超过 64 个字符") String groupBy,
        @Size(max = 256, message = "排序规格不能超过 256 个字符") String sortSpec,
        Boolean shared) {
}
