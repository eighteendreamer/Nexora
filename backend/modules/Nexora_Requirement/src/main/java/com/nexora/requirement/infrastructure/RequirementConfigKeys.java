package com.nexora.requirement.infrastructure;

/**
 * 本模块的配置键与默认值。
 *
 * <p>对应 {@code 03-database-design.md} §9 的配置项清单。键名与默认值集中在一处，
 * 避免「同一个键在两处拼写不同」——那会让配置改了却不生效，而系统<strong>不报错</strong>，
 * 只表现为「配了上限还是旧值」。
 *
 * <p><strong>默认值写在这里而不是散在调用点</strong>：默认值是产品决策
 * （树深 2 / 子需求 100 / 附件 20MB），散落会让「某个入口忘了给默认值」变成 0，
 * 而 0 会被当成「不允许任何子需求」或「不允许任何附件」。
 *
 * <p><strong>{@link #TREE_NODE_LIMIT} 是 §9 清单之外的一项</strong>：它服务于
 * {@code 04-api-contract.md} §5.1 决策 D69（「树视图的节点数保护」）——
 * 超过阈值时降级为「只返回顶层」+ {@code degradations}，而不是返回几 MB 响应。
 * 该决策明确了阈值 2000 但未把它登记为配置项，这里补齐并如实标注。
 */
public final class RequirementConfigKeys {

    /** 需求树的最大深度（{@code 03-database-design.md} §9）。 */
    public static final String TREE_MAX_DEPTH = "requirement.tree.max-depth";

    /** 单个父需求的子需求数上限。 */
    public static final String CHILDREN_MAX_COUNT = "requirement.children.max-count";

    /** 单个附件的大小上限（字节）。 */
    public static final String ATTACHMENT_MAX_SIZE_BYTES = "requirement.attachment.max-size-bytes";

    /** 单条需求的附件数上限。 */
    public static final String ATTACHMENT_MAX_COUNT = "requirement.attachment.max-count";

    /** 评论正文长度上限。 */
    public static final String COMMENT_MAX_LENGTH = "requirement.comment.max-length";

    /** 「可见项目集合」的取用上限（超过即降级为「与我相关」，决策 D69 的邻居）。 */
    public static final String VISIBLE_PROJECT_LIMIT = "requirement.visible-project.limit";

    /** 列表默认分页大小。 */
    public static final String LIST_PAGE_SIZE_DEFAULT = "requirement.list.page-size.default";

    /** 列表分页上限。 */
    public static final String LIST_PAGE_SIZE_MAX = "requirement.list.page-size.max";

    /** 树视图的节点数保护阈值（决策 D69）。 */
    public static final String TREE_NODE_LIMIT = "requirement.tree.node-limit";

    /** 树深默认值（与库层 {@code ck_requirement_depth_range} 的 0..2 一致）。 */
    public static final int DEFAULT_TREE_MAX_DEPTH = 2;

    /** 子需求数默认上限。 */
    public static final int DEFAULT_CHILDREN_MAX_COUNT = 100;

    /** 附件大小默认上限：20 MiB。 */
    public static final int DEFAULT_ATTACHMENT_MAX_SIZE_BYTES = 20971520;

    /** 附件数默认上限。 */
    public static final int DEFAULT_ATTACHMENT_MAX_COUNT = 50;

    /** 评论正文默认长度上限。 */
    public static final int DEFAULT_COMMENT_MAX_LENGTH = 4000;

    /** 可见项目集合默认取用上限。 */
    public static final int DEFAULT_VISIBLE_PROJECT_LIMIT = 1000;

    /** 列表默认分页大小。 */
    public static final int DEFAULT_LIST_PAGE_SIZE = 20;

    /** 列表分页上限。 */
    public static final int DEFAULT_LIST_PAGE_SIZE_MAX = 100;

    /** 树视图节点数保护阈值默认值（决策 D69）。 */
    public static final int DEFAULT_TREE_NODE_LIMIT = 2000;

    private RequirementConfigKeys() {
    }
}
