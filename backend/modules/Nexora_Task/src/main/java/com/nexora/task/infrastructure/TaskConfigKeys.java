package com.nexora.task.infrastructure;

/**
 * 本模块的配置键与默认值。
 *
 * <p>对应 {@code 03-database-design.md} §9 的配置项清单（7 项）。键名与默认值集中在
 * 一处，避免「同一个键在两处拼写不同」——那会让配置改了却不生效，
 * 而系统<strong>不报错</strong>，只表现为「配了上限还是旧值」。
 *
 * <p><strong>默认值写在这里而不是散在调用点</strong>：默认值是产品决策
 * （树深 2 / 关联需求 20 / 附件 20MB），散落会让「某个入口忘了给默认值」变成 0，
 * 而 0 会被当成「不允许任何关联」或「不允许任何附件」。
 *
 * <p><strong>与 M07 的键名风格差异（如实记录）</strong>：M07 的键是
 * {@code requirement.tree.max-depth}（无 {@code nexora.} 前缀），
 * 而 M08 的 {@code 03-database-design.md} §9 明确写作 {@code nexora.task.tree.max-depth}
 * （带前缀）。本实现沿用<strong>本模块设计文档</strong>的键名——契约 §1.2 也逐字引用了
 * {@code nexora.task.list.max-page-size}。两者都能被 M04 的配置读取解析
 * （{@code SystemConfigFacade.findInt} 只按字符串键查），差异不影响功能，
 * 但登记在实现报告里以免被当作笔误。
 *
 * <p><strong>两项配置与库层 CHECK 耦合</strong>（§9 的「库层约束」列）：
 * {@link #TREE_MAX_DEPTH} 与 {@code ck_task_depth_range}（{@code depth BETWEEN 0 AND 2}）、
 * {@link #WORKLOG_MAX_HOURS_PER_ENTRY} 与 {@code ck_task_work_log_hours}（{@code (0, 24]}）。
 * 改大它们<strong>必须同时新增迁移改 CHECK</strong>，否则配置写大只会在插入时撞上
 * 数据库约束（一个 500）而不是在写入前给出 400。因此本类保留「配置读取」入口，
 * 但 {@code ModuleConfiguration} 里的层级 / 工时策略仍用编译期默认值构造
 * （与 M07 的 {@code RequirementSettings} 同一取舍）。
 */
public final class TaskConfigKeys {

    /** 任务树的最大深度（与 {@code ck_task_depth_range} 的 {@code 0..2} 一致）。 */
    public static final String TREE_MAX_DEPTH = "nexora.task.tree.max-depth";

    /** 确认修复是否要求「确认人 ≠ 负责人」（四眼原则，纯应用层）。 */
    public static final String VERIFICATION_REQUIRE_DISTINCT_VERIFIER =
            "nexora.task.verification.require-distinct-verifier";

    /** 单条任务可关联的需求数上限。 */
    public static final String LINK_MAX_REQUIREMENTS_PER_TASK =
            "nexora.task.link.max-requirements-per-task";

    /** 单条任务可挂的标签数上限。 */
    public static final String LABEL_MAX_PER_TASK = "nexora.task.label.max-per-task";

    /** 单个附件的大小上限（字节）。库层兜底是 100MB（{@code ck_task_attachment_size}）。 */
    public static final String ATTACHMENT_MAX_SIZE_BYTES = "nexora.task.attachment.max-size-bytes";

    /** 列表分页上限。 */
    public static final String LIST_MAX_PAGE_SIZE = "nexora.task.list.max-page-size";

    /** 单条工时的最大小时数（与 {@code ck_task_work_log_hours} 的 {@code (0, 24]} 一致）。 */
    public static final String WORKLOG_MAX_HOURS_PER_ENTRY =
            "nexora.task.worklog.max-hours-per-entry";

    /** 树深默认值（与库层 {@code ck_task_depth_range} 的 0..2 一致）。 */
    public static final int DEFAULT_TREE_MAX_DEPTH = 2;

    /** 四眼原则默认开启。 */
    public static final boolean DEFAULT_VERIFICATION_REQUIRE_DISTINCT_VERIFIER = true;

    /** 关联需求数默认上限。 */
    public static final int DEFAULT_LINK_MAX_REQUIREMENTS_PER_TASK = 20;

    /** 标签数默认上限。 */
    public static final int DEFAULT_LABEL_MAX_PER_TASK = 10;

    /** 附件大小默认上限：20 MiB。 */
    public static final int DEFAULT_ATTACHMENT_MAX_SIZE_BYTES = 20971520;

    /** 列表分页默认上限。 */
    public static final int DEFAULT_LIST_MAX_PAGE_SIZE = 100;

    /** 单条工时默认最大小时数。 */
    public static final int DEFAULT_WORKLOG_MAX_HOURS_PER_ENTRY = 24;

    /** 「可见项目集合」的取用上限（超过即降级为「与我相关」）。 */
    public static final String VISIBLE_PROJECT_LIMIT = "nexora.task.visible-project.limit";

    /** 列表默认分页大小。 */
    public static final String LIST_PAGE_SIZE_DEFAULT = "nexora.task.list.page-size.default";

    /** 可见项目集合默认取用上限。 */
    public static final int DEFAULT_VISIBLE_PROJECT_LIMIT = 1000;

    /** 列表默认分页大小。 */
    public static final int DEFAULT_LIST_PAGE_SIZE = 20;

    private TaskConfigKeys() {
    }
}
