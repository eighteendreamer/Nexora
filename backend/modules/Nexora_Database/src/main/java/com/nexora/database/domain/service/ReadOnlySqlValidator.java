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
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.ExpressionVisitorAdapter;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.statement.select.FromItem;
import net.sf.jsqlparser.statement.select.Join;
import net.sf.jsqlparser.statement.select.OrderByElement;
import net.sf.jsqlparser.statement.select.ParenthesedSelect;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.SelectItem;
import net.sf.jsqlparser.statement.select.SetOperationList;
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

    /**
     * R7：<strong>会改变会话 / 事务状态的表达式</strong>（{@code 01} D104 的补充）。
     *
     * <h2>⚠️⚠️ 为什么必须有它（2026-10-23 对抗性探针实测）</h2>
     * <p>本模块的只读防线是<strong>三层</strong>：① 检查器（本类）② 连接初始化时显式发
     * {@code SET … TRANSACTION READ ONLY} ③ 账号本身只读。
     * 而下面这些**语法上都是 SELECT**，因此 ① 放行 —— 但它们在<strong>执行时</strong>
     * 会改会话状态：
     *
     * <ul>
     *   <li>{@code SELECT set_config('default_transaction_read_only','off',false)} ——
     *       <strong>把 ② 关掉</strong>（同一连接内的后续写会通过）；</li>
     *   <li>{@code SELECT @@max_execution_time := 0} / {@code SELECT /*+ MAX_EXECUTION_TIME(999999999) *&#47; …} ——
     *       <strong>把超时兜底关掉 / 拉长</strong>；</li>
     *   <li>{@code SELECT @x := 1} —— MySQL 用户变量赋值（会话状态）；</li>
     *   <li>{@code SELECT nextval('s')} —— 推进序列（{@code 01} D104 原话：「会被会话只读拒」，
     *       这里再显式拒一次，不依赖 ② 是否生效）。</li>
     * </ul>
     *
     * <p>⚠️ 探针实测：原来 27 条对抗输入里<strong>放行了 8 条</strong>，其中 3 条是「拆自己的安全带」。
     * <p>⚠️ <strong>刻意保持窄</strong>：只拦「执行时产生会话副作用」的**确切形状**
     * （含副作用的函数调用 / 用户变量赋值 / 语句级提示 / 序列推进）。
     * 其它函数（{@code pg_read_file} / {@code dblink_exec} / {@code lo_import} /
     * {@code pg_terminate_backend}）是**账号权限**问题，{@code 01} D104 已明确记为①的边界，
     * 不在此处扩展 —— 否则规则会膨胀成一份维护不了的黑名单。
     */
    public static final String RULE_SESSION_SIDE_EFFECT = "R7";

    /** 特性位中「一票否决」的 certain 集合（{@code 04} §3.6 规则 4）。 */
    private static final Set<StmtFeature> FORBIDDEN_CERTAIN = Set.of(
            StmtFeature.MODIFIES_DATA,
            StmtFeature.MODIFIES_SCHEMA,
            StmtFeature.MODIFIES_SESSION,
            StmtFeature.MODIFIES_TRANSACTION,
            StmtFeature.OPAQUE);

    /**
     * 执行时会产生<strong>会话级副作用</strong>的函数名（小写，无 schema 前缀）。
     *
     * <p>⚠️ 刻意短：只收「改会话 / 事务 / 序列」的，不收「读文件 / 发连接 / 杀会话」那类
     * （那些靠账号权限兜底，见 {@link #RULE_SESSION_SIDE_EFFECT}）。
     */
    private static final Set<String> FORBIDDEN_FUNCTIONS = Set.of(
            "set_config",
            "setval",
            "nextval",
            "pg_reload_conf",
            "pg_rotate_logfile",
            "lastval");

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
        // R7：会话级副作用（⚠️ 必须在 R4 之后 —— 它只处理 R4 看不见的那些形状）
        Violation sideEffect = checkSessionSideEffect(select);
        if (sideEffect != null) {
            return sideEffect;
        }
        // R6：WITH 项递归（双保险：特性位已覆盖 DML-CTE，这里留显式防线）
        return checkWithItems(select, depth);
    }

    /**
     * R7：会话级副作用。
     *
     * <p>三条判据（任一命中即拒）：
     * <ol>
     *   <li><strong>函数</strong>：名字（去参数、去 schema 前缀、小写）落在
     *       {@link #FORBIDDEN_FUNCTIONS}；</li>
     *   <li><strong>用户变量赋值</strong>：MySQL 的 {@code @x := 1} / {@code @@var := 0}
     *       （会话状态；{@code ExpressionVisitorAdapter} 的 {@code UserVariable} 访问点）；</li>
     *   <li><strong>语句级提示</strong>：{@code /*+ … *&#47;} 形式的 optimizer hint
     *       （{@code MAX_EXECUTION_TIME(999999999)} 能把超时撑到形同没有）。</li>
     * </ol>
     *
     * <p>⚠️ 表达式扫描用<strong>白名单式的树遍历</strong>（{@code ExpressionVisitorAdapter} + 父访问器），
     * 而不是正则匹配 SQL 文本 —— 文本匹配会被注释、大小写、schema 前缀、字符串字面量绕过。
     *
     * @param select 语句
     * @return 空 = 通过；否则 = 违规
     */
    private static Violation checkSessionSideEffect(Select select) {
        // ③ 语句级提示（整条语句一处，不必下探）
        if (select instanceof PlainSelect plain && plain.getOracleHint() != null) {
            return new Violation(
                    RULE_SESSION_SIDE_EFFECT,
                    "含语句级提示（optimizer hint）—— 它可以让超时等兜底失效");
        }
        SideEffectFinder finder = new SideEffectFinder();
        finder.scan(select);
        return finder.violation;
    }

    /**
     * 会话副作用探测器（表达式树 + 子查询遍历）。
     *
     * <h2>⚠️⚠️ 为什么不能只靠 {@code ExpressionVisitorAdapter}</h2>
     * <p>判定实验（2026-10-23）得到两条<strong>与直觉相反</strong>的事实：
     * <ol>
     *   <li>{@code SELECT * FROM t WHERE x = (SELECT set_config('a','b',false))}
     *       在 {@code EqualsTo} 这一层，adapter <strong>既不访问 {@code Function}
     *       也不访问子查询节点</strong>（探针输出 {@code seen=[]}）——
     *       即「默认不向下递归」；</li>
     *   <li>要让它进子查询，必须给它一个 {@code SelectVisitor}
     *       （构造函数 {@code ExpressionVisitorAdapter(SelectVisitor)}）——
     *       探针确认：补上之后 {@code SelectVisitor.visit(PlainSelect)} 真的被调到。</li>
     * </ol>
     * <p>⚠️ 所以本类的形状是：<strong>自己管两个 visitor 的互相递归</strong>，
     * 而不是「重写几个 visit 方法就完事」—— 后者会让「藏在子查询里的
     * {@code set_config}」整条漏掉（实测：最初版本就漏了这一条）。
     */
    private static final class SideEffectFinder {

        private Violation violation;

        /** 内层 SelectVisitor：进入子查询后继续扫它的表达式与集合操作分支。 */
        private final net.sf.jsqlparser.statement.select.SelectVisitor<Void> innerSelectVisitor =
                new net.sf.jsqlparser.statement.select.SelectVisitorAdapter<>() {
                    @Override
                    public <S> Void visit(PlainSelect inner, S context) {
                        scan(inner);
                        return null;
                    }

                    @Override
                    public <S> Void visit(SetOperationList setOpList, S context) {
                        scan(setOpList);
                        return null;
                    }

                    @Override
                    public <S> Void visit(ParenthesedSelect parenthesed, S context) {
                        scan(parenthesed);
                        return null;
                    }
                };

        /** 外层表达式访问器：拿到子查询就交给 {@link #innerSelectVisitor}。 */
        private final net.sf.jsqlparser.expression.ExpressionVisitorAdapter<Void> expressionVisitor;

        SideEffectFinder() {
            this.expressionVisitor =
                    new net.sf.jsqlparser.expression.ExpressionVisitorAdapter<>(innerSelectVisitor) {
                        @Override
                        public <S> Void visit(Function function, S context) {
                            Violation hit = forbiddenFunction(function);
                            if (hit != null) {
                                violation = hit;
                                return null;
                            }
                            return super.visit(function, context);
                        }

                        @Override
                        public <S> Void visit(
                                net.sf.jsqlparser.expression.VariableAssignment assignment,
                                S context) {
                            violation = new Violation(
                                    RULE_SESSION_SIDE_EFFECT,
                                    "变量赋值（会话状态）：" + assignment);
                            return null;
                        }
                    };
        }

        /** 遍历一条语句里所有可能出现表达式的位置（含 UNION/INTERSECT/EXCEPT 与派生表子查询）。 */
        void scan(Select select) {
            if (select == null || violation != null) {
                return;
            }
            if (select instanceof SetOperationList setOp) {
                if (setOp.getSelects() != null) {
                    for (Select branch : setOp.getSelects()) {
                        scan(branch);
                        if (violation != null) {
                            return;
                        }
                    }
                }
                if (setOp.getOrderByElements() != null) {
                    for (OrderByElement element : setOp.getOrderByElements()) {
                        scanExpression(element.getExpression(), null);
                    }
                }
                return;
            }
            if (select instanceof ParenthesedSelect parenthesed) {
                scan(parenthesed.getSelect());
                return;
            }
            if (!(select instanceof PlainSelect plain)) {
                return;
            }
            if (plain.getOracleHint() != null) {
                violation = new Violation(
                        RULE_SESSION_SIDE_EFFECT,
                        "含语句级提示（optimizer hint）—— 它可以让超时等兜底失效");
                return;
            }
            if (plain.getSelectItems() != null) {
                for (SelectItem<?> item : plain.getSelectItems()) {
                    scanExpression(item.getExpression(), null);
                }
            }
            scanFromItem(plain.getFromItem());
            scanExpression(plain.getWhere(), null);
            scanExpression(plain.getHaving(), null);
            if (plain.getGroupBy() != null) {
                scanExpression(plain.getGroupBy().getGroupByExpressionList(), null);
            }
            if (plain.getOrderByElements() != null) {
                for (OrderByElement element : plain.getOrderByElements()) {
                    scanExpression(element.getExpression(), null);
                }
            }
            if (plain.getJoins() != null) {
                for (Join join : plain.getJoins()) {
                    scanFromItem(join.getRightItem());
                    // ⚠️⚠️ **`getOnExpression()` 在「没有 ON 子句」时会抛
                    //    `IndexOutOfBoundsException`**（jsqlparser 5.4 的 `Join` 里
                    //    它取的是 `onExpressions.get(0)`，而列表为空）——
                    //    实测：MySQL 家族的「超时中止」用例（一条普通 JOIN 查询）
                    //    走到这里直接炸，异常冒到控制器成 500，而不是「校验通过」。
                    //    → 没有 ON 就是**没有表达式可扫**，跳过即可（合法形态：
                    //      `CROSS JOIN`、`JOIN … USING (…)`）。
                    scanExpression(safeOnExpression(join), null);
                }
            }
        }

        private void scanFromItem(FromItem fromItem) {
            if (fromItem instanceof Select subSelect) {
                scan(subSelect);
            }
        }

        /**
         * 取 JOIN 的 ON 表达式；<strong>没有 ON 子句时返回 {@code null}</strong>。
         *
         * <p>⚠️ 不要直接调 {@code Join#getOnExpression()}：它在 {@code onExpressions} 为空时
         * 抛 {@code IndexOutOfBoundsException}（2026-10-23 实测，见调用处注释）。
         * 这里用「先看列表长度」的方式拿，避开那个实现细节。
         */
        private static Expression safeOnExpression(Join join) {
            if (join.getOnExpressions() == null || join.getOnExpressions().isEmpty()) {
                return null;
            }
            return join.getOnExpression();
        }

        private void scanExpression(Expression expression, Object context) {
            if (expression != null && violation == null) {
                expression.accept(expressionVisitor, context);
            }
        }

        /** 函数名是否在禁止集（去 schema 前缀、小写）。 */
        private static Violation forbiddenFunction(Function function) {
            String name = function.getName() == null
                    ? ""
                    : function.getName().toLowerCase(java.util.Locale.ROOT);
            // ⚠️ 去 schema 前缀（`pg_catalog.set_config(...)` 与 `set_config(...)` 是同一个函数）
            int dot = name.lastIndexOf('.');
            String bare = dot >= 0 ? name.substring(dot + 1) : name;
            return FORBIDDEN_FUNCTIONS.contains(bare)
                    ? new Violation(
                            RULE_SESSION_SIDE_EFFECT,
                            "函数 " + bare + " 在<strong>执行时</strong>会改会话 / 事务 / 序列状态")
                    : null;
        }
    }

    /** R5：锁定子句与写文件（特性位的盲区：MySQL INTO OUTFILE 不在特性位里）。 */
    private static Violation checkLockAndFile(Select select) {
        if (select.getForClause() != null || select.getForMode() != null) {
            return new Violation(RULE_LOCK_OR_FILE, "锁定子句（FOR UPDATE / FOR SHARE）");
        }
        if (select instanceof SetOperationList setOp && setOp.getSelects() != null) {
            for (Select branch : setOp.getSelects()) {
                Violation v = checkLockAndFile(branch);
                if (v != null) {
                    return v;
                }
            }
            return null;
        }
        if (select instanceof ParenthesedSelect parenthesed && parenthesed.getSelect() != null) {
            return checkLockAndFile(parenthesed.getSelect());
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
