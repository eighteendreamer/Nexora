package com.nexora.testcase.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import java.time.Instant;
import java.util.Objects;

/**
 * 测试套件聚合根（<strong>树结构，独立聚合</strong>）。
 *
 * <p>依据 {@code 02-domain-model.md} §5。属性与 M07 的 {@code Requirement} 树部分同源，
 * 但多了一层容器与两条校验：
 *
 * <table border="1">
 *   <caption>与 M07 / M08 的差异</caption>
 *   <tr><th>差异</th><th>内容</th></tr>
 *   <tr><td>多一层容器</td>
 *       <td>{@code testProjectId} —— 套件必须与父套件<strong>同测试项目</strong></td></tr>
 *   <tr><td>同级名称唯一</td>
 *       <td>M07 / M08 允许同名；<strong>套件同名会让选择器无法区分</strong></td></tr>
 * </table>
 *
 * <p><strong>树不独立成「树聚合」</strong>（照抄 M07 的论证）：
 * 若整棵树是一个聚合，「加一个子套件」要加载整棵树（3 层 × 每层 100 个 = 最多 1 万条），
 * 而「移动套件」要同时改它的全部后代、锁范围会波及整棵树。
 * 因此每个套件是<strong>独立聚合</strong>，层级不变式由
 * {@link com.nexora.testcase.domain.service.TestSuiteHierarchyPolicy} 在命令事务内强制。
 *
 * <p><strong>本聚合不自己校验层级</strong>：环检测与树深需要同时看到「自己」与
 * 「新父 / 后代」，而聚合不持有仓储。<strong>路径与深度由命令服务经策略算好后传入</strong>
 * （{@link #moveTo}），聚合只负责「不可变字段不被改」与「状态前置条件」。
 *
 * <p><strong>有 {@code sortOrder} 但刻意不做拖拽</strong>（§5.3）：
 * 拖拽需要「整组重排」接口 + 「别人同时也在拖」的冲突处理，而 §19 未要求。
 * 上/下移按钮简单、可审计（每次移动是一个命令）、无并发复杂度。
 * <strong>初始值 = 同级最大 + {@value #SORT_ORDER_STEP}</strong>（留间隔，将来插入不用重排全组）。
 */
public class TestSuite {

    /** 名称上限（与库层 {@code varchar(128)} 一致）。 */
    public static final int MAX_NAME_LENGTH = 128;

    /** 同级排序的步长（留间隔，将来插入不用重排全组）。 */
    public static final int SORT_ORDER_STEP = 10;

    private final Long id;
    private final long tenantId;
    private final long projectId;

    /** 所属测试项目。<strong>不可变</strong>（与 {@code TestCase.testProjectId} 同因）。 */
    private final long testProjectId;

    private Long parentId;
    private SuitePath path;
    private int depth;
    private String name;
    private int sortOrder;

    /** 乐观锁版本，每次 UPDATE +1。 */
    private long version;

    private Instant createdAt;
    private String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    private TestSuite(
            Long id,
            long tenantId,
            long projectId,
            long testProjectId,
            Long parentId,
            SuitePath path,
            int depth,
            String name,
            int sortOrder,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this.id = id;
        this.tenantId = tenantId;
        this.projectId = projectId;
        this.testProjectId = testProjectId;
        this.parentId = parentId;
        this.path = path;
        this.depth = depth;
        this.name = name;
        this.sortOrder = sortOrder;
        this.version = version;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    /**
     * 创建新套件（<strong>唯一的创建入口</strong>）。
     *
     * <p><strong>路径与深度必须由调用方算好</strong>（经
     * {@link com.nexora.testcase.domain.service.TestSuiteHierarchyPolicy}）——
     * 本聚合不接受「自己拼路径」，否则尾斜杠语义会有两处实现。
     *
     * <p>⚠️ <strong>两步插入的中间态</strong>（{@code 03-database-design.md} §3.3）：
     * 新建时先写入占位路径 {@code /0/}，拿到主键后在同一事务内回填
     * {@code /{id}/} 或 {@code /{parentId}/{id}/}。
     * 因此 {@link SuitePath} <strong>接受</strong> {@code /0/}。
     *
     * @param tenantId      租户标识
     * @param projectId     所属 M06 项目
     * @param testProjectId 所属测试项目
     * @param parentId      父套件，{@code null} 表示根套件
     * @param path          路径（占位或最终）
     * @param depth         深度（0-based）
     * @param name          名称
     * @param sortOrder     同级排序值
     * @param operator      操作人
     * @param now           当前时间
     * @return 新套件
     */
    public static TestSuite create(
            long tenantId,
            long projectId,
            long testProjectId,
            Long parentId,
            SuitePath path,
            int depth,
            String name,
            int sortOrder,
            String operator,
            Instant now) {
        if (tenantId <= 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "套件必须归属某个租户：tenantId=" + tenantId);
        }
        if (projectId <= 0 || testProjectId <= 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "套件必须归属某个项目与测试项目：projectId=" + projectId
                            + "、testProjectId=" + testProjectId);
        }
        if (depth < 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "套件深度不能为负数：depth=" + depth);
        }
        Objects.requireNonNull(path, "套件路径不能为空");
        Objects.requireNonNull(now, "当前时间不能为空");
        return new TestSuite(
                null, tenantId, projectId, testProjectId, parentId, path, depth,
                requireName(name), sortOrder, 0L, now, operator, now, operator);
    }

    /**
     * 从持久化层重建（<strong>不做业务校验</strong>，数据已被库层约束过）。
     *
     * @return 重建的套件
     */
    @SuppressWarnings("ParameterNumber")
    public static TestSuite restore(
            Long id, long tenantId, long projectId, long testProjectId, Long parentId,
            SuitePath path, int depth, String name, int sortOrder, long version,
            Instant createdAt, String createdBy, Instant updatedAt, String updatedBy) {
        return new TestSuite(id, tenantId, projectId, testProjectId, parentId, path, depth,
                name, sortOrder, version, createdAt, createdBy, updatedAt, updatedBy);
    }

    /**
     * 重命名。
     *
     * <p>同级唯一性<strong>不在这里校验</strong>（需要查同级列表，聚合不持有仓储），
     * 由命令服务经 {@link com.nexora.testcase.domain.service.TestSuiteHierarchyPolicy}
     * 判定；库层的 {@code uk_test_suite_root_name}（根）与
     * {@code uk_test_suite_sibling_name}（非根）兜底。
     *
     * @param newName  新名称
     * @param operator 操作人
     * @param now      当前时间
     * @return 是否真的发生了变化
     */
    public boolean rename(String newName, String operator, Instant now) {
        String normalized = requireName(newName);
        if (Objects.equals(this.name, normalized)) {
            return false;
        }
        this.name = normalized;
        this.updatedAt = now;
        this.updatedBy = operator;
        return true;
    }

    /**
     * 移动（<strong>只改自己这一行</strong>；子树由命令服务用前缀替换 SQL 批量更新）。
     *
     * <p><strong>三个参数由调用方算好</strong>：环检测、树深、跨项目与同名校验
     * 都在 {@link com.nexora.testcase.domain.service.TestSuiteHierarchyPolicy} 里做完，
     * 本方法<strong>不再重复校验</strong>——否则同一规则会有两处实现（硬约束 ②）。
     *
     * <p>⚠️ <strong>子树的前缀替换不由本方法做</strong>：
     * 它是<strong>一条批量 SQL</strong>（{@code updatePathPrefix}），
     * 由仓储在<strong>同一事务内</strong>执行，且 {@code oldPrefix}
     * <strong>必须以 {@code /} 结尾</strong>（即 {@code path.value()} 本身），
     * 否则会误命中兄弟节点（{@code /12/45/} vs {@code /12/450/}）。
     *
     * @param newParentId 新父套件，{@code null} 表示提升为根
     * @param newPath     新路径
     * @param newDepth    新深度
     * @param operator    操作人
     * @param now         当前时间
     * @return 是否真的发生了变化
     */
    public boolean moveTo(Long newParentId, SuitePath newPath, int newDepth,
                          String operator, Instant now) {
        Objects.requireNonNull(newPath, "新路径不能为空");
        if (Objects.equals(this.parentId, newParentId)
                && this.path.equals(newPath)
                && this.depth == newDepth) {
            return false;
        }
        this.parentId = newParentId;
        this.path = newPath;
        this.depth = newDepth;
        this.updatedAt = now;
        this.updatedBy = operator;
        return true;
    }

    /**
     * 调整同级顺序。
     *
     * @param newSortOrder 新排序值
     * @param operator     操作人
     * @param now          当前时间
     * @return 是否真的发生了变化
     */
    public boolean reorder(int newSortOrder, String operator, Instant now) {
        if (this.sortOrder == newSortOrder) {
            return false;
        }
        this.sortOrder = newSortOrder;
        this.updatedAt = now;
        this.updatedBy = operator;
        return true;
    }

    /**
     * 计算「下一个同级排序值」的<strong>唯一入口</strong>。
     *
     * <p>调用方传入当前同级最大值，本方法加 {@value #SORT_ORDER_STEP}。
     * 集中在这里是为了让「步长」只有一处定义。
     *
     * @param currentMaxSortOrder 同级最大排序值（同级为空时传 0）
     * @return 新的排序值
     */
    public static int nextSortOrder(int currentMaxSortOrder) {
        return currentMaxSortOrder + SORT_ORDER_STEP;
    }

    // ── 供仓储写库使用 ──────────────────────────────────────────

    /**
     * 记录一次持久化完成（由仓储在 UPDATE 后调用）。
     *
     * @param newVersion 写库后的版本号
     */
    public void onPersisted(long newVersion) {
        this.version = newVersion;
    }

    // ── 校验辅助 ────────────────────────────────────────────────

    private static String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_SUITE_NAME_REQUIRED, "套件名称不能为空");
        }
        String trimmed = name.trim();
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_SUITE_NAME_TOO_LONG,
                    "套件名称不能超过 " + MAX_NAME_LENGTH + " 个字符");
        }
        return trimmed;
    }

    // ── 访问器（**无 setter**：可变性只经上述业务方法） ──────────

    /** @return 主键，新建时为 {@code null} */
    public Long id() {
        return id;
    }

    /** @return 租户标识 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 所属 M06 项目（不可变） */
    public long projectId() {
        return projectId;
    }

    /** @return 所属测试项目（不可变） */
    public long testProjectId() {
        return testProjectId;
    }

    /** @return 父套件，{@code null} 表示根套件 */
    public Long parentId() {
        return parentId;
    }

    /** @return 物化路径，形如 {@code /12/45/} */
    public SuitePath path() {
        return path;
    }

    /** @return 深度（0-based，根 = 0） */
    public int depth() {
        return depth;
    }

    /** @return 名称 */
    public String name() {
        return name;
    }

    /** @return 同级排序值 */
    public int sortOrder() {
        return sortOrder;
    }

    /** @return 乐观锁版本 */
    public long version() {
        return version;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 创建人 */
    public String createdBy() {
        return createdBy;
    }

    /** @return 更新时间 */
    public Instant updatedAt() {
        return updatedAt;
    }

    /** @return 更新人 */
    public String updatedBy() {
        return updatedBy;
    }

    /** @return 是否为根套件 */
    public boolean isRoot() {
        return parentId == null;
    }
}
