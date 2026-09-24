package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskCustomFieldOptionView;

/**
 * 自定义字段选项响应（{@code SELECT} 类字段的可选值）。
 *
 * <p>对应 {@code 04-api-contract.md} §10.2。
 *
 * <p>{@code code} 是存进取值里的标识，{@code label} 是展示名。两者分开是因为
 * 展示名可以改（国际化、措辞调整），而 {@code code} 一旦用于取值就不能变。
 *
 * @param code  选项编码
 * @param label 选项展示名
 */
public record TaskCustomFieldOptionResponse(String code, String label) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskCustomFieldOptionResponse from(TaskCustomFieldOptionView view) {
        return new TaskCustomFieldOptionResponse(view.code(), view.label());
    }
}
