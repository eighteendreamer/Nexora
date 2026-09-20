package com.nexora.project.application.command;

import java.time.LocalDate;

/**
 * 保存项目里程碑命令（新建与更新共用）。
 *
 * <p>对应 {@code 04-api-contract.md} §5。
 *
 * <p><strong>刻意没有 {@code progress} 字段</strong>（决策 D28）：自动进度需要读 M08 的
 * 任务完成度（依赖方向禁止），而手动维护的进度会与真实情况脱节——
 * <strong>脱节的进度比没有进度更糟</strong>，因为它会让人以为「看到了事实」。
 * 契约 §5 明确：请求里带 {@code progress} 会被忽略，不是报错（宽容处理未知字段）。
 *
 * @param name        名称
 * @param description 描述，可为 {@code null}
 * @param targetDate  目标日期，可为 {@code null}
 * @param sortOrder   排序序号，≥ 0
 */
public record SaveProjectMilestoneCommand(
        String name,
        String description,
        LocalDate targetDate,
        Integer sortOrder) {
}
