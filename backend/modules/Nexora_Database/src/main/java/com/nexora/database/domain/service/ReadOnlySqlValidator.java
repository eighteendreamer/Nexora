package com.nexora.database.domain.service;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.ExplainStatement;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.StatementFeatures;
import net.sf.jsqlparser.statement.Statements;
import net.sf.jsqlparser.statement.StmtFeature;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.WithItem;

/**
 * 只读 SQL 检查器 —— §27 第一阶段白名单（SELECT / WITH / EXPLAIN）的**语义裁判**。
 *
 * <p><b>纯函数</b>（无状态、无 IO、不依赖 Spring 容器）——它是**领域规则**，
 * 不是适配器（{@code 01} D104）。唯一的第三方依赖是 JSqlParser（SQL 的语义解析器）。
 *
 * <h2>六条规则（{@code 04} §3.6 / {@code 09} §3.1；每一条都有实测用例）</h2>
 * <ol>
 *   <li><b>R1 可执行注释</b>：原文含 {@code /*!} → 拒。
 *       ⚠️ MySQL 会**执行** {@code /*!…*} 里的内容，而 JSqlParser 当普通注释忽略 ——
 *       「解析器与数据库理解不一致」是最经典的绕过面（E1 实测：两版本都放行，必须原文预检）。
 *       代价如实登记：字符串字面量里出现 {@code /*!} 也会被拒（宁可误拒，不放过）；</li>
 *   <li><b>R2 单语句</b>：{@code parseStatements} 恰好 1 条。
 *       ⚠️⚠️ <b>绝不用 {@code CCJSqlParserUtil.parse()}</b> —— 5.x 对多语句
 *       <u>静默截断</u>（只返回第一条，E1 实测），而 PG 的 simple query 协议会执行**全部**；
 *       这是「升级后行为变化的静默绕过」的典型（{@code 09} §九 第 2 条）。空/空白 SQL 同归本条；</li>
 *   <li><b>R3 语句类型</b>：顶层必须是 {@code Select}；{@code ExplainStatement} → 递归校验内层；
 *       {@code Values}（它 {@code extends Select} 但不在白名单）显式拒；其余（INSERT/UPDATE/
 *       DELETE/DROP/ALTER/TRUNCATE/CREATE/GRANT/REVOKE/MERGE/SET/SHOW/CALL…）按类拒；
 *       <b>解析失败也归本条</b>（fail-closed：无法判定为白名单语句 = 拒）；</li>
 *   <li><b>R4 会改数据</b>：特性位（certain）命中 {@code MODIFIES_DATA / MODIFIES_SCHEMA /
 *       MODIFIES_SESSION / MODIFIES_TRANSACTION / OPAQUE} 任一，或 {@code isOpaque()} → 拒。
 *       ⚠️ 这是<b>数据修改型 CTE 的主拦截</b>：PG 允许 {@code WITH d AS (DELETE … RETURNING *) SELECT …}，
 *       而 5.x 把 CTE 内的 DML **传染到顶层特性位**（E1 实测）——
 *       4.9 是靠「解析不了」侥幸拒的，5.x 能解析，语义判定必须自己扛；</li>
 *   <li><b>R5 锁定或写文件</b>（特性位的盲区 + 语义双保险）：{@code FOR UPDATE/FOR SHARE/NOWAIT/
 *       SKIP LOCKED}（getForClause/getForMode/forUpdateTable）、{@code SELECT INTO}（建表）、
 *       ⚠️ MySQL {@code INTO OUTFILE/DUMPFILE}（{@code getMySqlSelectIntoClause()} ——
 *       <b>特性位不覆盖它</b>，E1 实测）；</li>
 *   <li><b>R6 嵌套形状</b>：WITH 项递归（{@code getStatement()} / {@code getSelect()} 两条路径）+
 *       深度上限（防恶意深嵌套拖垮解析器）。</li>
 * </ol>
 *
 * <h2>⚠️ 刻意放行的边界（不是「忘了」—— {@code 01} D104）</h2>
 * <p><b>函数调用一律放行</b>（{@code pg_sleep}/{@code nextval}/{@code pg_read_file}/未知函数 ——
 * 特性位标记为 uncertain，本检查器不看 uncertain）。安全由兜底层负责：
 * {@code pg_sleep} → 超时层；{@code nextval} → <b>会话只读真的拒</b>（E2 实测）；
 * {@code pg_read_file} 一类 → 只读账号的角色限制。<b>函数名级黑名单永不完备，不做。</b>
 *
 * <h2>⚠️ fail-closed 的实现口径</h2>
 * <p>只捕获 {@link JSQLParserException}（受检异常；checkstyle 禁止 catch Exception）。
 * 解析器的**运行时崩溃**（罕见输入触发的解析器内部错误）不在此处吞 —— 异常向上传播为 500，
 * 但仍然 <b>fail-closed</b>（没有执行任何东西，只是状态码不是 400）。
 */
public final class ReadOnlySqlValidator {

    /** R1：MySQL 可执行注释（解析器与数据库理解不一致的经典绕过面）。 */
    public static final String RULE_EXECUTABLE_COMMENT = "R1";

    /** R2：必须恰好一条语句（`parse()` 会静默截断——只能走 `parseStatements`）。 */
    public static final String RULE_SINGLE_STATEMENT = "R2";

    /** R3：顶层语句类型必须落在白名单（SELECT / EXPLAIN(内层) ；解析失败同归本条）。 */
    public static final String RULE_STATEMENT_TYPE = "R3";

    /** R4：语句会修改数据 / 结构 / 会话 / 事务（含数据修改型 CTE）。 */
    public static final String RULE_MODIFIES = "R4";

    /** R5：锁定子句（FOR UPDATE 族）或写文件（SELECT INTO / MySQL INTO OUTFILE）。 */
    public static final String RULE_LOCK_OR_FILE = "R5";

    /** R6：嵌套形状（WITH 项递归 / 深度上限）。 */
    public static final String RULE_NESTING = "R6";

    /** 特性位中「一票否决」的 certain 集合（{@code 04} §3.6 规则 4）。 */
    private static final Set<StmtFeature> FORBIDDEN_CERTAIN = Set.of(
            StmtFeature.MODIFIES_DATA,
            StmtFeature.MODIFIES_SCHEMA,
            StmtFeature.MODIFIES_SESSION,
            StmtFeature.MODIFIES_TRANSACTION,
            StmtFeature.OPAQUE);

    /** 递归深度上限（防恶意深嵌套拖垮解析器；正常 SQL 远不会接近）。 */
    private static final int MAX_DEPTH = 12;

    /** 解析失败消息的截断长度（面向用户的诊断信息，不吐整段内部栈）。 */
    private static final int MAX_MESSAGE_LENGTH = 160;

    private ReadOnlySqlValidator() {
    }

    /**
     * 检查器违规（{@code rule} ∈ R1–R6；{@code detail} 为面向用户的中文说明）。
     *
     * @param rule   规则号
     * @param detail 说明
     */
    public record Violation(String rule, String detail) {

        /** 面向 API message 的组合形态：{@code "R4 会改数据：..."}。 */
        public String display() {
            return rule + " " + detail;
        }
    }

    /**
     * 校验一条 SQL 是否为白名单内的只读语句。
     *
     * @param sql SQL 原文（调用方已完成非空与长度校验 —— {@code SqlText} 值对象）
     * @return 空 = 通过；否则 = 第一条命中的违规
     */
    public static Optional<Violation> validate(String sql) {
        if (sql == null || sql.isBlank()) {
            return Optional.of(new Violation(RULE_SINGLE_STATEMENT, "SQL 为空"));
        }
        // R1：在解析之前看**原文** —— 注释形态在 AST 里已经消失，来不及了
        if (sql.contains("/*!")) {
            return Optional.of(new Violation(
                    RULE_EXECUTABLE_COMMENT,
                    "含 MySQL 可执行注释 /*!（解析器与数据库对它的理解不一致）"));
        }
        Statements statements;
        try {
            statements = CCJSqlParserUtil.parseStatements(sql);
        } catch (JSQLParserException e) {
            return Optional.of(new Violation(RULE_STATEMENT_TYPE, parseFailureDetail(e)));
        }
        // R2：**恰好一条**。⚠️ 不用 parse()：5.x 会静默截断多语句（E1 实测）
        if (statements.size() != 1) {
            return Optional.of(new Violation(
                    RULE_SINGLE_STATEMENT, "只允许单条语句（实际 " + statements.size() + " 条）"));
        }
        Violation violation = checkStatement(statements.get(0), 0);
        return Optional.ofNullable(violation);
    }

    /**
     * 单条语句校验（递归入口）。
     *
     * @param stmt  语句
     * @param depth 当前深度
     * @return 空 = 通过；否则 = 违规
     */
    private static Violation checkStatement(Statement stmt, int depth) {
        if (depth > MAX_DEPTH) {
            return new Violation(RULE_NESTING, "嵌套过深");
        }
        // R3（EXPLAIN）：按**内层**判 —— wrapper 自身的不确定位（EXPLAIN 的
        // uncertain=[MODIFIES_DATA]）不参与判定；内层是 DML 时递归返回 R3
        if (stmt instanceof ExplainStatement explain) {
            Statement inner = explain.getStatement();
            if (inner == null) {
                return new Violation(RULE_STATEMENT_TYPE, "EXPLAIN 无目标语句");
            }
            Violation innerViolation = checkStatement(inner, depth + 1);
            return innerViolation == null
                    ? null
                    : new Violation(innerViolation.rule(), "EXPLAIN 内层：" + innerViolation.detail());
        }
        // R3：Values 也是 Select 子类，但不在 §27 白名单
        if (stmt.getClass().getSimpleName().equals("Values")) {
            return new Violation(RULE_STATEMENT_TYPE, "VALUES 语句不在白名单（SELECT / WITH / EXPLAIN）");
        }
        if (!(stmt instanceof Select select)) {
            return new Violation(
                    RULE_STATEMENT_TYPE, "非 SELECT 语句：" + stmt.getClass().getSimpleName());
        }
        // R5：显式结构项（放在特性位之前 —— 让 FOR/INTO 这类**精确形状**报精确的规则号）
        Violation lockOrFile = checkLockAndFile(select);
        if (lockOrFile != null) {
            return lockOrFile;
        }
        // R4：特性位（certain）—— DML-CTE / SET / OPAQUE 等在此拦下
        StatementFeatures features = stmt.getFeatures();
        for (StmtFeature feature : features.getCertain()) {
            if (FORBIDDEN_CERTAIN.contains(feature)) {
                return new Violation(RULE_MODIFIES, "语句会修饰状态：" + feature);
            }
        }
        if (features.isOpaque()) {
            return new Violation(RULE_MODIFIES, "语句特性不可判定（opaque）");
        }
        // R6：WITH 项递归（双保险：特性位已覆盖 DML-CTE，这里留显式防线）
        return checkWithItems(select, depth);
    }

    /** R5：锁定子句与写文件（特性位的盲区：MySQL INTO OUTFILE 不在特性位里）。 */
    private static Violation checkLockAndFile(Select select) {
        if (select.getForClause() != null || select.getForMode() != null) {
            return new Violation(RULE_LOCK_OR_FILE, "锁定子句（FOR UPDATE / FOR SHARE）");
        }
        if (select instanceof PlainSelect plain) {
            if (plain.getForUpdateTable() != null || plain.isNoWait() || plain.isSkipLocked()) {
                return new Violation(RULE_LOCK_OR_FILE, "锁定子句（FOR UPDATE 变体）");
            }
            if (plain.getIntoTables() != null && !plain.getIntoTables().isEmpty()) {
                return new Violation(RULE_LOCK_OR_FILE, "SELECT INTO（建表）");
            }
            if (plain.getIntoTempTable() != null) {
                return new Violation(RULE_LOCK_OR_FILE, "SELECT INTO TEMP（建表）");
            }
            if (plain.getMySqlSelectIntoClause() != null) {
                return new Violation(
                        RULE_LOCK_OR_FILE, "MySQL INTO OUTFILE/DUMPFILE（写目标机文件系统）");
            }
        }
        return null;
    }

    /** R6：WITH 项递归（{@code getStatement()} 与 {@code getSelect()} 两条路径都走）。 */
    private static Violation checkWithItems(Select select, int depth) {
        List<? extends WithItem<?>> withItems = select.getWithItemsList();
        if (withItems == null) {
            return null;
        }
        for (WithItem<?> withItem : withItems) {
            Statement inner = withItem.getStatement();
            if (inner != null && inner != withItem) {
                Violation violation = checkStatement(inner, depth + 1);
                if (violation != null) {
                    return new Violation(violation.rule(), "WITH 项：" + violation.detail());
                }
            }
            Object innerSelect = withItem.getSelect();
            if (innerSelect instanceof Statement innerStatement && innerStatement != withItem) {
                Violation violation = checkStatement(innerStatement, depth + 1);
                if (violation != null) {
                    return new Violation(violation.rule(), "WITH 项：" + violation.detail());
                }
            }
        }
        return null;
    }

    /** 把解析器的异常消息揉成一句可用于 UI 的短说明（去掉内部类名前缀、截断）。 */
    private static String parseFailureDetail(JSQLParserException e) {
        String message = e.getMessage() == null ? "" : e.getMessage().replace('\n', ' ');
        int marker = message.indexOf("Encountered");
        if (marker >= 0) {
            message = message.substring(marker);
        } else if (message.length() > MAX_MESSAGE_LENGTH) {
            message = message.substring(0, MAX_MESSAGE_LENGTH) + "…";
        }
        if (message.length() > MAX_MESSAGE_LENGTH) {
            message = message.substring(0, MAX_MESSAGE_LENGTH) + "…";
        }
        return "解析失败（无法判定为白名单语句）：" + message;
    }
}
