package com.nexora.project.application.command;

import com.nexora.project.domain.model.ViewLayout;
import java.util.Map;

/**
 * 保存项目视图命令（新建与更新共用）。
 *
 * <p>对应 {@code 04-api-contract.md} §6.2。
 *
 * <p><strong>{@code filter} 用 {@code Map} 而不是字符串</strong>：契约声明
 * 「服务端不解释 {@code filter} 的含义，但必须校验它是合法 JSON」。
 * 接 {@code Map} 让「不是合法 JSON」在反序列化阶段就被拒（比事后正则校验更可靠），
 * 再由应用层序列化成 M06 存储所需的 JSON 文本。
 *
 * <p><strong>{@code shared} 可变，{@code ownerId} 不可变</strong>：视图归属一旦确定
 * 就不应转移——转移会让「私有视图只对创建者可见」这条规则变得难以解释
 * （原来的创建者会突然看不到自己建的视图）。因此共享范围变更走
 * {@code changeSharing}，而 {@code ownerId} 由服务端从当前用户解析。
 *
 * @param name     视图名
 * @param layout   布局
 * @param filter   筛选条件，可为 {@code null}（无筛选）
 * @param groupBy  分组维度，可为 {@code null}
 * @param sortSpec 排序规格，可为 {@code null}
 * @param shared   是否共享给项目成员
 */
public record SaveProjectViewCommand(
        String name,
        ViewLayout layout,
        Map<String, Object> filter,
        String groupBy,
        String sortSpec,
        Boolean shared) {
}
