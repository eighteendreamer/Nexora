package com.nexora.testcase.infrastructure;

/**
 * 本模块的配置键与默认值。
 *
 * <p>对应 {@code 03-database-design.md} §9 的配置项清单。键名与默认值集中在
 * 一处，避免「同一个键在两处拼写不同」——那会让配置改了却不生效，
 * 而系统<strong>不报错</strong>，只表现为「配了上限还是旧值」。
 *
 * <p><strong>默认值写在这里而不是散在调用点</strong>：默认值是产品决策
 * （树深 3 / 步骤 200 / 标签 20），散落会让「某个入口忘了给默认值」变成 0，
 * 而 0 会被当成「不允许任何步骤」或「不允许任何标签」。
 *
 * <p><strong>两项配置与库层 CHECK 耦合</strong>（§9 的说明）：
 * {@link #SUITE_MAX_DEPTH} 与 {@code ck_test_suite_depth_range}
 * （{@code depth BETWEEN 0 AND 3}）、
 * {@link #VERSION_MAX_BYTES} 与 {@code ck_test_case_version_snapshot_size}（1 MB）。
 * 改大它们<strong>必须同时新增迁移改 CHECK</strong>，否则配置写大只会在插入时撞上
 * 数据库约束（一个 500）而不是在写入前给出 400。
 *
 * <p>⚠️ <strong>另有两项上限只有领域层常量、没有配置项</strong>
 * （如实记录，避免被当成遗漏）：
 * {@code TestCase.MAX_TITLE_LENGTH}（256）与 {@code TestCase.MAX_TEXT_LENGTH}（20 000）
 * 直接对应库层的 {@code varchar} 宽度——它们<strong>不是可调参数</strong>，
 * 调大必须改表结构。因此不设配置键（与 M07 / M08 的同一取舍）。
 */
public final class TestCaseConfigKeys {

    /** 列表分页上限。 */
    public static final String LIST_MAX_PAGE_SIZE = "nexora.testcase.list.max-page-size";

    /** 列表默认分页大小。 */
    public static final String LIST_PAGE_SIZE_DEFAULT = "nexora.testcase.list.page-size.default";

    /** 套件树的最大深度（与 {@code ck_test_suite_depth_range} 的 {@code 0..3} 一致）。 */
    public static final String SUITE_MAX_DEPTH = "nexora.testcase.suite.max-depth";

    /** 单用例步骤数上限。 */
    public static final String STEPS_MAX_COUNT = "nexora.testcase.steps.max-count";

    /** 单用例标签数上限。 */
    public static final String TAGS_MAX_COUNT = "nexora.testcase.tags.max-count";

    /** 版本快照的字节上限（与 {@code ck_test_case_version_snapshot_size} 一致）。 */
    public static final String VERSION_MAX_BYTES = "nexora.testcase.version.max-bytes";

    /**
     * 单个附件的字节上限。
     *
     * <p>⚠️ <strong>本键不在 {@code 03-database-design.md} §9 的配置清单里</strong>
     * （那份清单列了 5 项，没有附件大小）。本键是编码时补的，理由：
     * 库层的 {@code ck_test_case_attachment_size_non_negative} <strong>只校验
     * 「非负」</strong>，不设上限——而「客户端声明的 fileSize」是
     * <strong>不可信输入</strong>（服务端在上传前无法验证），
     * 没有上限意味着一条请求可以声明 10 TB 并写进库里。
     *
     * <p>默认值 <strong>20 MiB</strong> 与 M08 的
     * {@code nexora.task.attachment.max-size-bytes} <strong>对齐</strong>——
     * 同一平台的两个模块对「附件多大算合理」不该有两套答案。
     */
    public static final String ATTACHMENT_MAX_SIZE_BYTES =
            "nexora.testcase.attachment.max-size-bytes";

    /** 「可见项目集合」的取用上限（超过即降级为「与我相关」）。 */
    public static final String VISIBLE_PROJECT_LIMIT = "nexora.testcase.visible-project.limit";

    /** 列表分页默认上限。 */
    public static final int DEFAULT_LIST_MAX_PAGE_SIZE = 100;

    /** 列表默认分页大小。 */
    public static final int DEFAULT_LIST_PAGE_SIZE = 20;

    /** 套件树深默认值（与库层 {@code ck_test_suite_depth_range} 的 0..3 一致）。 */
    public static final int DEFAULT_SUITE_MAX_DEPTH = 3;

    /** 步骤数默认上限（与 {@code TestCaseStepList.MAX_STEPS} 一致）。 */
    public static final int DEFAULT_STEPS_MAX_COUNT = 200;

    /** 标签数默认上限（与 {@code TestCase.MAX_TAGS} 一致）。 */
    public static final int DEFAULT_TAGS_MAX_COUNT = 20;

    /** 版本快照默认字节上限：1 MiB（与 {@code TestCaseVersion.MAX_SNAPSHOT_BYTES} 一致）。 */
    public static final int DEFAULT_VERSION_MAX_BYTES = 1048576;

    /** 附件默认字节上限：20 MiB（与 M08 的 {@code DEFAULT_ATTACHMENT_MAX_SIZE_BYTES} 对齐）。 */
    public static final int DEFAULT_ATTACHMENT_MAX_SIZE_BYTES = 20971520;

    /** 可见项目集合默认取用上限。 */
    public static final int DEFAULT_VISIBLE_PROJECT_LIMIT = 1000;

    private TestCaseConfigKeys() {
    }
}
