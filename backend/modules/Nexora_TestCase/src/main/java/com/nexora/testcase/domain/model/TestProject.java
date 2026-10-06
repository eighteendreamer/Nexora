package com.nexora.testcase.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import java.time.Instant;
import java.util.Objects;

/**
 * 测试项目聚合根（<strong>只有两态</strong>）。
 *
 * <p>依据 {@code 02-domain-model.md} §4。
 *
 * <p><strong>它是「容器」，不是「内容」</strong>：测试项目承载套件与用例，
 * 但<strong>不拥有</strong>它们的生命周期。归档一个测试项目 ⇒ 其下所有套件与用例
 * 变为只读，<strong>但不改变它们的 {@code status}</strong>（§4.3）：
 *
 * <table border="1">
 *   <caption>为什么归档不批量改用例状态</caption>
 *   <tr><th>若实现成批量改成 {@code ARCHIVED}</th><th>后果</th></tr>
 *   <tr><td>① 不可逆</td>
 *       <td>取消归档时无法知道哪些用例<strong>原本</strong>是 {@code ARCHIVED}、
 *           哪些是被牵连的</td></tr>
 *   <tr><td>② 审计爆炸</td><td>一次操作产生 N 条用例审计</td></tr>
 * </table>
 *
 * <p><strong>实现方式</strong>：可写性判定里查<strong>本聚合的状态</strong>（一次查询），
 * <strong>不做批量更新</strong>。这与 M08 的「项目归档 → 任务只读」完全同构。
 *
 * <p><strong>{@code projectId} 不可变</strong>：换项目 = 换容器，
 * 其下套件与用例的可见性、标签集合、项目角色全部失效。
 * 「不可变」由「类型里没有修改方法」保证，而不是靠约定与评审。
 */
public class TestProject {

    /** 名称上限（与库层 {@code varchar(128)} 一致）。 */
    public static final int MAX_NAME_LENGTH = 128;

    /** 描述上限（与库层 {@code varchar(2000)} 一致）。 */
    public static final int MAX_DESCRIPTION_LENGTH = 2000;

    private final Long id;
    private final long tenantId;

    /** 所属 M06 项目。<strong>不可变</strong>。 */
    private final long projectId;

    private String name;
    private String description;
    private TestProjectStatus status;

    /** 乐观锁版本，每次 UPDATE +1。 */
    private long version;

    private Instant createdAt;
    private String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    private TestProject(
            Long id,
            long tenantId,
            long projectId,
            String name,
            String description,
            TestProjectStatus status,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this.id = id;
        this.tenantId = tenantId;
        this.projectId = projectId;
        this.name = name;
        this.description = description;
        this.status = status;
        this.version = version;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    /**
     * 创建新测试项目（<strong>唯一的创建入口</strong>）。
     *
     * <p>新测试项目的状态恒为 {@link TestProjectStatus#ACTIVE}——
     * <strong>不接受 {@code status} 参数</strong>，因为「创建即归档」没有意义。
     *
     * @param tenantId    租户标识
     * @param projectId   所属 M06 项目
     * @param name        名称（1–128 字符，同一项目内唯一——唯一性由库层与命令服务保证）
     * @param description 描述，可空
     * @param operator    操作人账号标识
     * @param now         当前时间
     * @return 新测试项目
     * @throws NexoraException 参数非法
     */
    public static TestProject create(
            long tenantId,
            long projectId,
            String name,
            String description,
            String operator,
            Instant now) {
        if (tenantId <= 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "测试项目必须归属某个租户：tenantId=" + tenantId);
        }
        if (projectId <= 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "测试项目必须归属某个项目：projectId=" + projectId);
        }
        Objects.requireNonNull(now, "当前时间不能为空");
        return new TestProject(
                null, tenantId, projectId,
                requireName(name), normalizeDescription(description),
                TestProjectStatus.ACTIVE, 0L, now, operator, now, operator);
    }

    /**
     * 从持久化层重建（<strong>不做业务校验</strong>，数据已被库层约束过）。
     *
     * <p>该方法专供仓储实现，<strong>不应用于业务代码</strong>。
     *
     * @return 重建的测试项目
     */
    public static TestProject restore(
            Long id, long tenantId, long projectId, String name, String description,
            TestProjectStatus status, long version,
            Instant createdAt, String createdBy, Instant updatedAt, String updatedBy) {
        return new TestProject(id, tenantId, projectId, name, description, status, version,
                createdAt, createdBy, updatedAt, updatedBy);
    }

    /**
     * 更新名称与描述（{@code null} 表示「不改这一项」）。
     *
     * <p>⚠️ <strong>本方法无法把描述清空</strong>（{@code null} 已用于「不修改」）——
     * 传空串可清空（{@link #normalizeDescription} 把空白归一化为 {@code null}）。
     *
     * @param newName        新名称，{@code null} 表示不改
     * @param newDescription 新描述，{@code null} 表示不改；空串表示清空
     * @param operator       操作人
     * @param now            当前时间
     * @return 是否真的发生了变化
     */
    public boolean update(String newName, String newDescription, String operator, Instant now) {
        requireWritable();
        boolean changed = false;
        if (newName != null) {
            String normalized = requireName(newName);
            if (!Objects.equals(this.name, normalized)) {
                this.name = normalized;
                changed = true;
            }
        }
        if (newDescription != null) {
            String normalized = normalizeDescription(newDescription);
            if (!Objects.equals(this.description, normalized)) {
                this.description = normalized;
                changed = true;
            }
        }
        if (changed) {
            this.updatedAt = now;
            this.updatedBy = operator;
        }
        return changed;
    }

    /**
     * 归档（<strong>唯一的状态流转</strong>，且是单向的）。
     *
     * <p><strong>幂等语义</strong>：已归档时再归档<strong>不报错</strong>也不改任何字段
     * （返回 {@code false}）——这与 {@link TestCase} 的状态机不同：
     * 用例的状态流转是<strong>用户显式选择的动作</strong>（「提交生效」），
     * 重复点击是误操作，应报 {@code TEST_CASE_STATUS_NO_CHANGE}；
     * 而归档是<strong>容器封存</strong>，重复请求是重试，静默成功更合适。
     *
     * @param operator 操作人
     * @param now      当前时间
     * @return 本次是否真的完成了归档
     */
    public boolean archive(String operator, Instant now) {
        if (status.isTerminal()) {
            return false;
        }
        this.status = TestProjectStatus.ARCHIVED;
        this.updatedAt = now;
        this.updatedBy = operator;
        return true;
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

    /** 已归档时不可改内容。 */
    private void requireWritable() {
        if (!status.isWritable()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_PROJECT_NOT_WRITABLE,
                    "该测试项目已归档（" + status + "），归档后不可修改");
        }
    }

    private static String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_PROJECT_NAME_REQUIRED, "测试项目名称不能为空");
        }
        String trimmed = name.trim();
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_PROJECT_NAME_TOO_LONG,
                    "测试项目名称不能超过 " + MAX_NAME_LENGTH + " 个字符");
        }
        return trimmed;
    }

    private static String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String trimmed = description.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_DESCRIPTION_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "测试项目描述不能超过 " + MAX_DESCRIPTION_LENGTH + " 个字符");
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

    /** @return 名称 */
    public String name() {
        return name;
    }

    /** @return 描述，可空 */
    public String description() {
        return description;
    }

    /** @return 状态 */
    public TestProjectStatus status() {
        return status;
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

    /** @return 是否可写（**判据只有一处**：{@link TestProjectStatus#isWritable()}） */
    public boolean isWritable() {
        return status.isWritable();
    }
}
