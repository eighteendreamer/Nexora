package com.nexora.project.infrastructure;

/**
 * 本模块的配置键与默认值。
 *
 * <p>对应 {@code 03-database-design.md} §9 的配置项清单。键名与默认值集中在一处，
 * 避免「同一个键在两处拼写不同」——那会让配置改了却不生效，而系统<strong>不报错</strong>，
 * 只表现为「配了上限还是旧值」。
 *
 * <p><strong>默认值写在这里而不是散在调用点</strong>：默认值是产品决策（上限 500 / 100 / 50），
 * 散落会让「某个入口忘了给默认值」变成 0，而 0 会被当成「不允许任何成员」。
 */
public final class ProjectConfigKeys {

    /** 单项目成员上限。 */
    public static final String MEMBER_MAX_COUNT = "project.member.max-count";

    /** 单项目视图上限。 */
    public static final String VIEW_MAX_COUNT = "project.view.max-count";

    /** 单项目文档链接上限。 */
    public static final String DOC_LINK_MAX_COUNT = "project.doc-link.max-count";

    /** 列表默认分页大小。 */
    public static final String LIST_PAGE_SIZE_DEFAULT = "project.list.page-size.default";

    /** 列表分页上限。 */
    public static final String LIST_PAGE_SIZE_MAX = "project.list.page-size.max";

    /** 成员上限默认值。 */
    public static final int DEFAULT_MEMBER_MAX_COUNT = 500;

    /** 视图上限默认值。 */
    public static final int DEFAULT_VIEW_MAX_COUNT = 100;

    /** 文档链接上限默认值。 */
    public static final int DEFAULT_DOC_LINK_MAX_COUNT = 50;

    /** 列表默认分页大小。 */
    public static final int DEFAULT_LIST_PAGE_SIZE = 20;

    /** 列表分页上限。 */
    public static final int DEFAULT_LIST_PAGE_SIZE_MAX = 100;

    private ProjectConfigKeys() {
    }
}
