package com.nexora.testcase.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Objects;

/**
 * 用例版本快照聚合根（<strong>只追加、不可变</strong>）。
 *
 * <p>依据 {@code 02-domain-model.md} §7。
 *
 * <p><strong>不可变由「表的形状」强制</strong>：本类
 * <strong>没有 {@code updatedAt} / {@code updatedBy}</strong>，
 * 也<strong>没有任何修改方法</strong>——与 M07 的 {@code requirement_change_log} 同。
 * 「这一版被改过」这件事在类型上无法表达，因此不可能发生。
 *
 * <p><strong>快照的内容范围必须逐字遵守 §7.2</strong>：
 *
 * <table border="1">
 *   <caption>快照含 / 不含</caption>
 *   <tr><th>含</th><td>{@code code} / {@code title} / {@code description} /
 *       {@code precondition} / {@code expectedResult} / {@code status} /
 *       {@code priority} / {@code steps} / {@code requirementId} / {@code taskId} /
 *       {@code labelIds}</td></tr>
 *   <tr><th>不含</th><td>{@code id} / {@code tenantId} / {@code projectId} /
 *       {@code testProjectId} / <strong>{@code testSuiteId}</strong> /
 *       {@code version}（乐观锁）/ 审计时间 / 附件列表</td></tr>
 * </table>
 *
 * <p>⚠️ <strong>{@code labelIds} 进快照、{@code testSuiteId} 不进</strong>——
 * 这个区别要能说清：<strong>标签是「这条用例的内容属性」</strong>（它验的是什么类型的东西），
 * <strong>套件是「这条用例在哪个抽屉里」</strong>。
 * 把 {@code testSuiteId} 写进快照会让「还原一版」产生一个
 * <strong>指向错误套件的用例</strong>（套件会被移动或删除）。
 *
 * <p><strong>四条禁令</strong>（§7.3）：快照不得包含 ① 用户标识到姓名的映射
 * ② 附件内容 / {@code storage_key} 的可访问 URL ③ 其它模块的实体全文
 * ④ 任何「当前时间」派生值。理由：<strong>快照要能被「原样还原」，
 * 因此它只能含「用例自己的、那一刻的」内容</strong>。
 */
public class TestCaseVersion {

    /** 变更摘要上限（与库层 {@code varchar(500)} 一致）。 */
    public static final int MAX_SUMMARY_LENGTH = 500;

    /** 快照字节上限（与 {@code ck_test_case_version_snapshot_size} 的 1 MB 一致）。 */
    public static final int MAX_SNAPSHOT_BYTES = 1024 * 1024;

    private final Long id;
    private final long tenantId;
    private final long testCaseId;
    private final VersionNo versionNo;

    /** 用例的完整快照（JSON 对象），映射到库层的 {@code jsonb} 列。 */
    private final String snapshot;

    private final String changeSummary;
    private final Instant createdAt;
    private final String createdBy;

    private TestCaseVersion(
            Long id,
            long tenantId,
            long testCaseId,
            VersionNo versionNo,
            String snapshot,
            String changeSummary,
            Instant createdAt,
            String createdBy) {
        this.id = id;
        this.tenantId = tenantId;
        this.testCaseId = testCaseId;
        this.versionNo = versionNo;
        this.snapshot = snapshot;
        this.changeSummary = changeSummary;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
    }

    /**
     * 追加一版快照（<strong>唯一的创建入口，也是本聚合唯一的写操作</strong>）。
     *
     * <p><strong>两条校验的分工</strong>（{@code TestCaseErrorCode} 的类注释）：
     * <ul>
     *   <li><strong>过大</strong> → 400（用户可触发：内容太多）</li>
     *   <li><strong>结构非法</strong> → 500（用户无法构造非法快照结构，出现即代码缺陷）</li>
     * </ul>
     *
     * <p>⚠️ <strong>本校验与库层是「双重表达」而不是重复实现</strong>：
     * 库层的 {@code ck_test_case_version_snapshot_object} /
     * {@code ck_test_case_version_snapshot_size} 是<strong>兜底</strong>
     * （防绕过应用层的写入），领域层这一层的作用是
     * <strong>把「数据库约束违反」翻译成可读的业务错误</strong>。
     *
     * @param tenantId      租户标识
     * @param testCaseId    所属用例
     * @param versionNo     版本号（用例内递增，从 1 开始）
     * @param snapshot      快照 JSON（对象）
     * @param changeSummary 变更摘要，可空（≤ 500 字符）
     * @param operator      操作人账号标识
     * @param now           当前时间
     * @return 新版本
     */
    public static TestCaseVersion append(
            long tenantId,
            long testCaseId,
            VersionNo versionNo,
            String snapshot,
            String changeSummary,
            String operator,
            Instant now) {
        if (tenantId <= 0 || testCaseId <= 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "版本必须归属某个租户与用例：tenantId=" + tenantId
                            + "、testCaseId=" + testCaseId);
        }
        Objects.requireNonNull(versionNo, "版本号不能为空");
        Objects.requireNonNull(now, "当前时间不能为空");
        return new TestCaseVersion(
                null, tenantId, testCaseId, versionNo,
                requireSnapshot(snapshot), normalizeSummary(changeSummary),
                now, operator);
    }

    /**
     * 从持久化层重建（<strong>不做业务校验</strong>，数据已被库层约束过）。
     *
     * @return 重建的版本
     */
    public static TestCaseVersion restore(
            Long id, long tenantId, long testCaseId, VersionNo versionNo, String snapshot,
            String changeSummary, Instant createdAt, String createdBy) {
        return new TestCaseVersion(
                id, tenantId, testCaseId, versionNo, snapshot, changeSummary,
                createdAt, createdBy);
    }

    // ── 校验辅助 ────────────────────────────────────────────────

    /**
     * 校验快照：必须是 JSON 对象且不超过 1 MB。
     *
     * <p><strong>为什么用「首尾字符」判断而不是解析 JSON</strong>：
     * 领域层不引入 JSON 库（那会把序列化细节带进领域模型），
     * 而库层的 {@code jsonb} 列会做<strong>真正的语法校验</strong>
     * （非法 JSON 根本写不进去）。这里只拦最明显的一类错误：
     * 把数组 / 字符串 / 标量当成快照传进来。
     *
     * @param snapshot 快照
     * @return 校验后的快照
     */
    private static String requireSnapshot(String snapshot) {
        if (snapshot == null || snapshot.isBlank()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_VERSION_SNAPSHOT_INVALID, "版本快照不能为空");
        }
        String trimmed = snapshot.trim();
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_VERSION_SNAPSHOT_INVALID,
                    "版本快照必须是 JSON 对象（以 { 开始、以 } 结束）");
        }
        int bytes = trimmed.getBytes(StandardCharsets.UTF_8).length;
        if (bytes > MAX_SNAPSHOT_BYTES) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_VERSION_SNAPSHOT_TOO_LARGE,
                    "用例内容过大（" + bytes + " 字节），无法生成版本快照"
                            + "（上限 " + MAX_SNAPSHOT_BYTES + " 字节）");
        }
        return trimmed;
    }

    private static String normalizeSummary(String changeSummary) {
        if (changeSummary == null) {
            return null;
        }
        String trimmed = changeSummary.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_SUMMARY_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "变更摘要不能超过 " + MAX_SUMMARY_LENGTH + " 个字符");
        }
        return trimmed;
    }

    // ── 访问器（**无 setter、无任何修改方法**：不可变由类型强制） ──

    /** @return 主键，新建时为 {@code null} */
    public Long id() {
        return id;
    }

    /** @return 租户标识 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 所属用例 */
    public long testCaseId() {
        return testCaseId;
    }

    /** @return 版本号 */
    public VersionNo versionNo() {
        return versionNo;
    }

    /** @return 快照 JSON 原文（**不得直接进事件载荷**，见类注释的禁令） */
    public String snapshot() {
        return snapshot;
    }

    /** @return 变更摘要，可空 */
    public String changeSummary() {
        return changeSummary;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 创建人 */
    public String createdBy() {
        return createdBy;
    }
}
