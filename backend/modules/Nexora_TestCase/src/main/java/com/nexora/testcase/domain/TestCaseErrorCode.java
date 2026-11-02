package com.nexora.testcase.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_TestCase 模块错误码。
 *
 * <p>对应 {@code 04-api-contract.md} §2.1 的全量清单。定义在本模块而非堆进
 * {@code Nexora_Core.ErrorCode}，避免平台通用错误码枚举被各业务模块持续污染
 * （AGENTS.md：不把 Common 变成业务垃圾桶）。与 M07 的 {@code RequirementErrorCode}、
 * M08 的 {@code TaskErrorCode} 同一取舍。
 *
 * <p><strong>七条值得单独说明的取值</strong>：
 *
 * <table border="1">
 *   <caption>需要解释的错误码</caption>
 *   <tr><th>错误码</th><th>为什么这样定</th></tr>
 *   <tr>
 *     <td>{@code TEST_CASE_NOT_FOUND}</td>
 *     <td>它<strong>同时表示「不存在」与「不可见」</strong>
 *         （{@code 04-api-contract.md} §2.3，与 M06 的 D58、M07、M08 同一取舍）。
 *         返回 403 等于确认「这个 id 存在」，攻击者可以用它枚举用例数量与 id 空间。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code TEST_CASE_STATUS_TRANSITION_INVALID}</td>
 *     <td>它是 409 而不是 400——调用者确实有权限，只是对象状态不允许。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code TEST_CASE_STATUS_TERMINAL} / {@code TEST_CASE_STATUS_NO_CHANGE}</td>
 *     <td><strong>刻意不合并成 {@code TRANSITION_INVALID}</strong>
 *         （{@code 02-domain-model.md} §3.3）：三者对用户的意义不同——
 *         「这个用例已封存，只能新建」（终态）、「已经是这个状态了」
 *         （无变化）、「这条线本来就不可走」（非法边）。
 *         合并会让用户拿着错误提示去找错地方（{@code 00-scope.md} §5 坑 #10）。
 *         <strong>且判定顺序是「先终态、再无变化」</strong>：
 *         「对已归档用例再点一次归档」报终态而不是「无变化」，
 *         因为前者的真实含义是「它已经被封存了」。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code TEST_CASE_STEPS_REQUIRED}</td>
 *     <td>它是「流转的<strong>前置条件</strong>不满足」，与「边不存在」
 *         （{@code TRANSITION_INVALID}）是两个不同的用户问题。
 *         {@code 02-domain-model.md} §3.4 明确要求这两步校验<strong>不合并</strong>。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code TEST_CASE_LINK_TARGET_NOT_WRITABLE} 与
 *         {@code TEST_CASE_NOT_WRITABLE} <strong>是两个错误码</strong></td>
 *     <td>{@code 04-api-contract.md} §14 已登记：「本地用例不可写」与
 *         「关联目标（需求/任务）不可写」是两件事。M09 的 {@code 05-permission-matrix.md}
 *         §6.2 的 ④a 与 ④b 是<strong>本地</strong>的两种情况（M06 项目归档 / M09 测试项目归档），
 *         <strong>共用</strong> {@code TEST_CASE_NOT_WRITABLE} 但文案区分。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code TEST_CASE_VERSION_SNAPSHOT_INVALID} 与
 *         {@code TEST_CASE_VERSION_SNAPSHOT_TOO_LARGE} <strong>用 500 / 400 分开</strong></td>
 *     <td>「过大」是用户可触发的（内容太多），400 合理；
 *         「格式不合法」只能由代码缺陷产生（用户无法构造非法快照结构），
 *         因此 500——它与 {@code TASK_PATH_INVALID} 同构。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code TEST_CASE_CODE_CONFLICT}</td>
 *     <td>500 而非 409：编码由后端的序列表生成，
 *         <strong>「生成冲突」不是用户能解决的问题</strong>（用户该做的是重试），
 *         而 500 会触发前端的重试提示。库层 {@code uk_test_case_code} 是兜底。</td>
 *   </tr>
 * </table>
 *
 * <p><strong>本枚举不含 api 层的错误码</strong>：{@code TEST_CASE_API_DEPENDENCY_MISSING}
 * 的触发者是跨模块调用方（M13），属对外契约，定义在
 * {@code com.nexora.testcase.api.TestCaseApiErrorCode}。两个枚举分开的理由：
 * domain 的错误码是<strong>给用户看的</strong>（可读 message + 4xx/5xx），
 * api 的错误码是<strong>给调用方开发者看的</strong>（参数写错是编程错误，500 合适）。
 */
public enum TestCaseErrorCode implements NexoraError {

    // ── 用例：不可见 / 不存在 / 不可写 ──────────────────────────

    /** 用例不存在，或不在当前用户的可见范围内（刻意不区分，见类注释）。 */
    TEST_CASE_NOT_FOUND("TEST_CASE_NOT_FOUND", "测试用例不存在，或你没有权限查看它",
            HttpStatus.NOT_FOUND),

    /**
     * 用例不可写。
     *
     * <p><strong>三条不同的原因共用本错误码，文案区分</strong>
     * （{@code 05-permission-matrix.md} §6.2 的 ④a / ④b）：
     * ① 用例已归档；② 所属 M06 项目已归档；③ 所属 M09 测试项目已归档。
     */
    TEST_CASE_NOT_WRITABLE("TEST_CASE_NOT_WRITABLE",
            "该用例当前不可修改（可能已归档，或所属测试项目/项目已归档）",
            HttpStatus.FORBIDDEN),

    // ── 用例：状态机 ────────────────────────────────────────────

    /** 状态机不允许这条边（{@code 02-domain-model.md} §3.2 的 6 条之外）。 */
    TEST_CASE_STATUS_TRANSITION_INVALID("TEST_CASE_STATUS_TRANSITION_INVALID",
            "不允许的状态流转", HttpStatus.CONFLICT),

    /** 同状态流转（非终态）。 */
    TEST_CASE_STATUS_NO_CHANGE("TEST_CASE_STATUS_NO_CHANGE",
            "用例已经是该状态，无需重复操作", HttpStatus.CONFLICT),

    /** 终态（{@code ARCHIVED}）流转。**判定先于「无变化」**（见类注释）。 */
    TEST_CASE_STATUS_TERMINAL("TEST_CASE_STATUS_TERMINAL",
            "该用例已归档，归档后不能再改变状态。如需继续使用，请新建一条用例",
            HttpStatus.CONFLICT),

    /**
     * 流转的前置条件不满足：提交生效（{@code DRAFT → ACTIVE} /
     * {@code DEPRECATED → ACTIVE}）需要至少 1 个步骤且每步有预期结果。
     */
    TEST_CASE_STEPS_REQUIRED("TEST_CASE_STEPS_REQUIRED",
            "提交生效前需要至少 1 个测试步骤，且每一步都要填预期结果",
            HttpStatus.BAD_REQUEST),

    // ── 用例：字段校验 ──────────────────────────────────────────

    /** 编码格式非法（防御性；正常路径由生成器保证）。 */
    TEST_CASE_CODE_INVALID("TEST_CASE_CODE_INVALID", "用例编码格式不合法",
            HttpStatus.BAD_REQUEST),

    /** 编码重复（防御性；库层 {@code uk_test_case_code} 兜底）。 */
    TEST_CASE_CODE_DUPLICATE("TEST_CASE_CODE_DUPLICATE", "用例编码已存在",
            HttpStatus.CONFLICT),

    /** 编码生成冲突（序列表并发，用户重试即可）。 */
    TEST_CASE_CODE_CONFLICT("TEST_CASE_CODE_CONFLICT", "用例编码生成冲突，请重试",
            HttpStatus.INTERNAL_SERVER_ERROR),

    /** 标题为空。 */
    TEST_CASE_TITLE_REQUIRED("TEST_CASE_TITLE_REQUIRED", "用例标题不能为空",
            HttpStatus.BAD_REQUEST),

    /** 标题超过 256 字符。 */
    TEST_CASE_TITLE_TOO_LONG("TEST_CASE_TITLE_TOO_LONG", "用例标题不能超过 256 个字符",
            HttpStatus.BAD_REQUEST),

    /** 文本字段（描述 / 前置条件 / 预期结果）超过 20000 字符。 */
    TEST_CASE_TEXT_TOO_LONG("TEST_CASE_TEXT_TOO_LONG", "文本内容不能超过 20000 个字符",
            HttpStatus.BAD_REQUEST),

    /** 乐观锁冲突。 */
    TEST_CASE_VERSION_CONFLICT("TEST_CASE_VERSION_CONFLICT",
            "该用例已被他人修改，请刷新后重试", HttpStatus.CONFLICT),

    /** 分页参数非法。 */
    TEST_CASE_PAGE_SIZE_INVALID("TEST_CASE_PAGE_SIZE_INVALID", "每页条数必须在 1 到 100 之间",
            HttpStatus.BAD_REQUEST),

    // ── 步骤 ─────────────────────────────────────────────────────

    /** 步骤的操作描述为空。 */
    TEST_CASE_STEP_ACTION_REQUIRED("TEST_CASE_STEP_ACTION_REQUIRED", "步骤的操作不能为空",
            HttpStatus.BAD_REQUEST),

    /** 步骤的预期结果为空。 */
    TEST_CASE_STEP_EXPECTED_REQUIRED("TEST_CASE_STEP_EXPECTED_REQUIRED",
            "每一步的预期结果不能为空", HttpStatus.BAD_REQUEST),

    /** 单步内容超过 2000 字符。 */
    TEST_CASE_STEP_TOO_LONG("TEST_CASE_STEP_TOO_LONG", "单步内容不能超过 2000 个字符",
            HttpStatus.BAD_REQUEST),

    /** 步骤数超过 200。 */
    TEST_CASE_STEPS_TOO_MANY("TEST_CASE_STEPS_TOO_MANY", "单个用例的步骤不能超过 200 步",
            HttpStatus.BAD_REQUEST),

    // ── 版本 ─────────────────────────────────────────────────────

    /** 快照超过大小上限（1 MB，用户可触发：内容太多）。 */
    TEST_CASE_VERSION_SNAPSHOT_TOO_LARGE("TEST_CASE_VERSION_SNAPSHOT_TOO_LARGE",
            "用例内容过大，无法生成版本快照", HttpStatus.BAD_REQUEST),

    /** 快照结构非法（用户无法触发，出现即代码缺陷）。 */
    TEST_CASE_VERSION_SNAPSHOT_INVALID("TEST_CASE_VERSION_SNAPSHOT_INVALID",
            "版本快照格式不合法，请联系管理员", HttpStatus.INTERNAL_SERVER_ERROR),

    /** 版本不存在。 */
    TEST_CASE_VERSION_NOT_FOUND("TEST_CASE_VERSION_NOT_FOUND", "版本不存在或你没有访问权限",
            HttpStatus.NOT_FOUND),

    // ── 标签 ─────────────────────────────────────────────────────

    /** 标签数超过 20。 */
    TEST_CASE_TAG_TOO_MANY("TEST_CASE_TAG_TOO_MANY", "单个用例的标签不能超过 20 个",
            HttpStatus.BAD_REQUEST),

    /** 标签不属于该用例所在的项目（**跨模块校验，标签是项目内私有的**）。 */
    TEST_CASE_TAG_NOT_IN_PROJECT("TEST_CASE_TAG_NOT_IN_PROJECT",
            "标签必须属于该用例所在的项目", HttpStatus.BAD_REQUEST),

    // ── 外部链接 ─────────────────────────────────────────────────

    /** 链接不是 http/https（**安全边界**，防存储型 XSS）。 */
    TEST_CASE_LINK_URL_INVALID("TEST_CASE_LINK_URL_INVALID",
            "链接必须以 http:// 或 https:// 开头", HttpStatus.BAD_REQUEST),

    /** 链接标题为空。 */
    TEST_CASE_LINK_TITLE_REQUIRED("TEST_CASE_LINK_TITLE_REQUIRED", "链接标题不能为空",
            HttpStatus.BAD_REQUEST),

    // ── 跨模块关联（需求 / 任务） ────────────────────────────────

    /** 要关联的需求或任务不存在。 */
    TEST_CASE_LINK_TARGET_NOT_FOUND("TEST_CASE_LINK_TARGET_NOT_FOUND",
            "要关联的需求或任务不存在", HttpStatus.NOT_FOUND),

    /** 关联目标当前不可写（已完结，或所属项目已归档）。 */
    TEST_CASE_LINK_TARGET_NOT_WRITABLE("TEST_CASE_LINK_TARGET_NOT_WRITABLE",
            "关联目标当前不可修改（它可能已完结，或其所属项目已归档）",
            HttpStatus.CONFLICT),

    /** 关联目标不在同一个 M06 项目内。 */
    TEST_CASE_LINK_CROSS_PROJECT("TEST_CASE_LINK_CROSS_PROJECT",
            "只能关联本项目的需求或任务", HttpStatus.CONFLICT),

    // ── 附件 ─────────────────────────────────────────────────────

    /** 附件不存在。 */
    TEST_CASE_ATTACHMENT_NOT_FOUND("TEST_CASE_ATTACHMENT_NOT_FOUND",
            "附件不存在或你没有访问权限", HttpStatus.NOT_FOUND),

    /** 附件不可写（已 READY 或 FAILED，不可再改元数据）。 */
    TEST_CASE_ATTACHMENT_NOT_WRITABLE("TEST_CASE_ATTACHMENT_NOT_WRITABLE",
            "该附件当前不可修改", HttpStatus.CONFLICT),

    /** 附件文件名非法。 */
    TEST_CASE_ATTACHMENT_NAME_INVALID("TEST_CASE_ATTACHMENT_NAME_INVALID",
            "附件文件名不合法", HttpStatus.BAD_REQUEST),

    /** 附件大小非法（负数或超过上限）。 */
    TEST_CASE_ATTACHMENT_SIZE_INVALID("TEST_CASE_ATTACHMENT_SIZE_INVALID",
            "附件大小不合法", HttpStatus.BAD_REQUEST),

    // ── 测试项目 ─────────────────────────────────────────────────

    /** 测试项目不存在，或不可见。 */
    TEST_PROJECT_NOT_FOUND("TEST_PROJECT_NOT_FOUND", "测试项目不存在，或你没有权限查看它",
            HttpStatus.NOT_FOUND),

    /** 测试项目不可写（已归档）。 */
    TEST_PROJECT_NOT_WRITABLE("TEST_PROJECT_NOT_WRITABLE", "该测试项目当前不可修改",
            HttpStatus.FORBIDDEN),

    /** 同一 M06 项目下测试项目重名。 */
    TEST_PROJECT_NAME_DUPLICATED("TEST_PROJECT_NAME_DUPLICATED",
            "同一项目下已存在同名测试项目", HttpStatus.CONFLICT),

    /** 测试项目名称为空。 */
    TEST_PROJECT_NAME_REQUIRED("TEST_PROJECT_NAME_REQUIRED", "测试项目名称不能为空",
            HttpStatus.BAD_REQUEST),

    /** 测试项目名超过 128 字符。 */
    TEST_PROJECT_NAME_TOO_LONG("TEST_PROJECT_NAME_TOO_LONG",
            "测试项目名称不能超过 128 个字符", HttpStatus.BAD_REQUEST),

    /**
     * 测试项目下还有套件，不能删除。
     *
     * <p>它对应 {@code 04-api-contract.md} §3.6 的「删除前影响预览」——
     * 消息里的数量由实现填充，让用户知道「要删多少东西」。
     */
    TEST_PROJECT_NOT_EMPTY("TEST_PROJECT_NOT_EMPTY",
            "该测试项目下还有测试套件，请先删除它们", HttpStatus.CONFLICT),

    // ── 测试套件 ─────────────────────────────────────────────────

    /** 套件不存在，或不可见。 */
    TEST_SUITE_NOT_FOUND("TEST_SUITE_NOT_FOUND", "测试套件不存在，或你没有权限查看它",
            HttpStatus.NOT_FOUND),

    /** 套件不可写（所属测试项目已归档）。 */
    TEST_SUITE_NOT_WRITABLE("TEST_SUITE_NOT_WRITABLE", "该套件当前不可修改",
            HttpStatus.FORBIDDEN),

    /** 套件名称为空。 */
    TEST_SUITE_NAME_REQUIRED("TEST_SUITE_NAME_REQUIRED", "套件名称不能为空",
            HttpStatus.BAD_REQUEST),

    /** 套件名超过 128 字符。 */
    TEST_SUITE_NAME_TOO_LONG("TEST_SUITE_NAME_TOO_LONG", "套件名称不能超过 128 个字符",
            HttpStatus.BAD_REQUEST),

    /** 同一层级下套件重名。 */
    TEST_SUITE_NAME_DUPLICATED("TEST_SUITE_NAME_DUPLICATED", "同一层级下已存在同名套件",
            HttpStatus.CONFLICT),

    /** 套件深度超过上限（与配置项 {@code testcase.suite.max-depth} 耦合）。 */
    TEST_SUITE_DEPTH_EXCEEDED("TEST_SUITE_DEPTH_EXCEEDED", "测试套件的层级过深",
            HttpStatus.BAD_REQUEST),

    /** 套件层级路径非法（内部错误，用户无法触发）。 */
    TEST_SUITE_PATH_INVALID("TEST_SUITE_PATH_INVALID", "测试套件层级路径非法",
            HttpStatus.INTERNAL_SERVER_ERROR),

    /** 把套件移动到自己的子树下（环）。 */
    TEST_SUITE_MOVE_INTO_DESCENDANT("TEST_SUITE_MOVE_INTO_DESCENDANT",
            "不能把套件移动到它自己的子套件下", HttpStatus.CONFLICT),

    /** 套件的父套件与自身不在同一测试项目。 */
    TEST_SUITE_NOT_IN_SAME_PROJECT("TEST_SUITE_NOT_IN_SAME_PROJECT",
            "套件必须属于同一个测试项目", HttpStatus.BAD_REQUEST),

    /** 套件的父套件就是自己。 */
    TEST_SUITE_PARENT_SELF("TEST_SUITE_PARENT_SELF", "不能把套件的父级设为它自己",
            HttpStatus.BAD_REQUEST),

    /**
     * 移动到「当前父」—— 无变化的移动。
     *
     * <p>⚠️ <strong>不是幂等成功，是拒绝</strong>（{@code 09-test-plan} 用例 43）。
     * 理由见 {@code 06-event-contract.md} §5.1「内容不变不发事件」：
     * 允许它就会发一个<strong>什么都没变</strong>的域事件，
     * 下游（通知 / 审计 / 索引）会收到一次没有信息量的变更。
     *
     * <p>⚠️ 配套：前端「移动」对话框里**当前父应当禁用**（它是默认选中项），
     * 否则用户直接提交就会撞上这个错误。
     */
    TEST_SUITE_MOVE_NO_CHANGE("TEST_SUITE_MOVE_NO_CHANGE",
            "套件已经在该父级下，无需移动", HttpStatus.BAD_REQUEST),

    /**
     * 一次移动影响的节点数超过上限（{@code 09-test-plan} 用例 45）。
     *
     * <p>⚠️ <strong>这个上限库层表达不了</strong> —— SQL 约束无法限制「一次操作影响的行数」。
     * 目的是防止一次移动<strong>锁住整张表</strong>
     * （{@code 03-database-design.md} §11.1）：移动要批量重写子树
     * {@code path} / {@code depth}，子树上万节点时那条 UPDATE 会长时间持锁。
     */
    TEST_SUITE_TOO_LARGE("TEST_SUITE_TOO_LARGE",
            "移动的子树过大，请分批调整", HttpStatus.BAD_REQUEST),

    // ── 变更记录 ─────────────────────────────────────────────────

    /**
     * 变更记录不支持按 {@code changeType} 筛选。
     *
     * <p><strong>本错误码在第一版契约里不应出现</strong>——
     * {@code 04-api-contract.md} §10 明确「第一版就不提供该筛选参数」，
     * 从而**不可能出现「契约说可选、实现拒绝」的错位**（M08 的 O-41 教训）。
     * 保留它是因为：若将来加上该参数，需要一个「值不合法」的错误码。
     * <strong>当前实现不引用它</strong>（由 {@code 09-test-plan.md} 的守卫测试断言）。
     */
    TEST_CASE_CHANGE_TYPE_NOT_SUPPORTED("TEST_CASE_CHANGE_TYPE_NOT_SUPPORTED",
            "暂不支持按变更类型筛选", HttpStatus.BAD_REQUEST);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    TestCaseErrorCode(String code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }

    @Override
    public HttpStatus httpStatus() {
        return httpStatus;
    }
}
