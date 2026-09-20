package com.nexora.project.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.repository.ProjectRepository;

/**
 * 项目编码策略。
 *
 * <p>它把「归一 → 校验 → 查重」这三步收在一处，避免调用方只做其中两步——
 * 而漏掉「归一」是最容易发生的（{@code " nex "} 与 {@code "NEX"} 会各建一个项目）。
 *
 * <p><strong>唯一性检查不能只靠本类</strong>：并发创建同编码时，应用层「先查后插」会漏。
 * 库层的 {@code uk_project_code} 是唯一可靠手段；{@link #requireUnique} 的存在
 * 只是为了让错误信息更友好（「编码 NEX 已被占用」而不是「违反唯一约束」）。
 *
 * <p><strong>与设计稿的一处差异</strong>：{@code 02-domain-model.md} §9.5 列出的是
 * {@code validate(ProjectCode)}，但 {@link ProjectCode} 的构造器已经完成格式校验，
 * 再收一个已经合法的值对象进来做「校验」是空操作。因此这里提供的是
 * {@code parse(String raw)}（归一 + 构造），它才是调用方真正需要的入口。
 */
public class ProjectCodePolicy {

    private final ProjectRepository repository;

    /**
     * 构造策略。
     *
     * @param repository 项目仓储（用于编码查重）
     */
    public ProjectCodePolicy(ProjectRepository repository) {
        this.repository = repository;
    }

    /**
     * 归一编码：去首尾空白 + 转大写。
     *
     * <p>直接委托 {@link ProjectCode#normalize(String)}，保证「归一规则只有一处实现」。
     *
     * @param raw 原始字符串，可为 {@code null}
     * @return 归一后的字符串；入参为 {@code null} 时返回 {@code null}
     */
    public String normalize(String raw) {
        return ProjectCode.normalize(raw);
    }

    /**
     * 归一并校验编码，返回可用的值对象。
     *
     * @param raw 原始编码
     * @return 归一后的编码
     * @throws NexoraException 格式非法
     */
    public ProjectCode parse(String raw) {
        return new ProjectCode(raw);
    }

    /**
     * 断言编码在本租户内未被占用。
     *
     * @param tenantId        租户标识
     * @param code            编码（已归一）
     * @param excludeProjectId 排除的项目标识（更新场景传自身，创建场景传 {@code null}）
     * @throws NexoraException 编码已被占用
     */
    public void requireUnique(long tenantId, ProjectCode code, Long excludeProjectId) {
        if (repository.existsByCode(tenantId, code, excludeProjectId)) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_CODE_DUPLICATE,
                    "项目编码 " + code.value() + " 在本租户内已被占用");
        }
    }
}
