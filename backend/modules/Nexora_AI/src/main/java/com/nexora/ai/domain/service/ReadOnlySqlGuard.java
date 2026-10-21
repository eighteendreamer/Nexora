package com.nexora.ai.domain.service;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 只读 SQL 裁判（{@code 01} D2210 —— <b>第一层</b>；M17 的检查器是第二层）。
 *
 * <h2>⚠️ 为什么本类<b>不</b>把 M17 的检查器抄过来</h2>
 * <p>那是「同一规则两套实现」（`MEMORY.md` 1.8①）。两层的目的不同：
 * <ul>
 *   <li><b>本类</b>：在**花掉一次数据库连接之前**拒掉，并给用户一句能看懂的话；</li>
 *   <li><b>M17</b>：语义裁判（`pg_sleep` / `nextval` / 只读会话）。</li>
 * </ul>
 * 所以本类只做一件 M17 不替我们做的事：**首关键字白名单 + 写关键字扫描**。
 *
 * <h2>⚠️⚠️ 为什么只看首关键字不够（这是本类存在的第二个理由）</h2>
 * <p>{@code WITH x AS (INSERT INTO t VALUES(1) RETURNING *) SELECT * FROM x} ——
 * 首关键字是 {@code WITH}，**写操作藏在 CTE 里**。
 * → 必须再扫一遍写关键字（去注释、去字符串字面量之后）。
 *
 * <h2>⚠️ 已知的假阳性（如实登记）</h2>
 * <p>列名/别名恰好叫 {@code update} / {@code delete} 的 SQL 会被拒。
 * 这是**保守**方向的误判（拒掉一条本来合法的只读查询），代价是用户改个写法；
 * 反方向的误判（放行一条写）代价是数据没了。→ 接受。
 */
public final class ReadOnlySqlGuard {

    /** 允许的首关键字。 */
    private static final List<String> ALLOWED_LEADING = List.of("SELECT", "WITH", "EXPLAIN");

    /**
     * 写/改结构的关键字（作为**独立单词**出现就拒）。
     *
     * <p>⚠️ 这不是「完整黑名单」（函数名级黑名单永不完备 —— M17 的注释也这么说），
     * 而是「CTE 里藏写」这一类**语法级**漏洞的补丁。
     */
    private static final Pattern WRITE_KEYWORDS = Pattern.compile(
            "\\b(INSERT|UPDATE|DELETE|MERGE|UPSERT|DROP|ALTER|CREATE|TRUNCATE|GRANT|REVOKE"
                    + "|COPY|CALL|VACUUM|REINDEX|REFRESH|LOCK|SET)\\b",
            Pattern.CASE_INSENSITIVE);

    /** 行注释（{@code -- ...} 到行尾）。 */
    private static final Pattern LINE_COMMENT = Pattern.compile("--[^\n]*");

    /** 块注释（{@code /* ... *}{@code /}，非贪婪、可跨行）。 */
    private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);

    /** 单引号字符串字面量（{@code '...'}，支持 {@code ''} 转义）。 */
    private static final Pattern STRING_LITERAL = Pattern.compile("'(?:[^']|'')*'");

    /** 双引号标识符（{@code "..."}）。 */
    private static final Pattern QUOTED_IDENT = Pattern.compile("\"(?:[^\"]|\"\")*\"");

    private ReadOnlySqlGuard() {
    }

    /**
     * 校验一条 SQL。
     *
     * @param sql 模型生成的 SQL
     * @return 结果（不抛异常 —— 校验不通过是**正常结果**，要落库给人看）
     */
    public static Result check(String sql) {
        if (sql == null || sql.isBlank()) {
            return Result.reject("模型没有生成任何 SQL");
        }
        String normalized = normalize(sql);
        if (normalized.isEmpty()) {
            return Result.reject("SQL 去掉注释后为空");
        }
        // ⚠️ 多语句：末尾单个分号允许（psql 习惯），中间再有分号就拒
        String withoutTrailing = normalized.endsWith(";")
                ? normalized.substring(0, normalized.length() - 1)
                : normalized;
        if (withoutTrailing.contains(";")) {
            return Result.reject("不允许多条语句（检测到多个分号）");
        }
        String upper = withoutTrailing.toUpperCase(Locale.ROOT);
        String leading = firstWord(upper);
        if (!ALLOWED_LEADING.contains(leading)) {
            return Result.reject(
                    "只允许 SELECT / WITH / EXPLAIN 开头，实际以 " + leading + " 开头");
        }
        var writeMatch = WRITE_KEYWORDS.matcher(upper);
        if (writeMatch.find()) {
            return Result.reject(
                    "检测到写操作关键字 " + writeMatch.group(1) + "（含 CTE 内的写）");
        }
        return Result.pass();
    }

    /**
     * 规范化：去注释、去字符串字面量与引号标识符、压空白、去首尾。
     *
     * @param sql 原始 SQL
     * @return 规范化结果
     */
    private static String normalize(String sql) {
        String text = BLOCK_COMMENT.matcher(sql).replaceAll(" ");
        text = LINE_COMMENT.matcher(text).replaceAll(" ");
        // ⚠️ 先替换字面量再压空白：否则 `where a = 'x  y'` 里的空格会参与压缩（无害但会改变内容）
        text = STRING_LITERAL.matcher(text).replaceAll("''");
        text = QUOTED_IDENT.matcher(text).replaceAll("\"\"");
        return text.trim().replaceAll("\\s+", " ");
    }

    /**
     * 取首关键字。
     *
     * @param upper 已大写的文本
     * @return 首词（没有 → 空串）
     */
    private static String firstWord(String upper) {
        int end = 0;
        while (end < upper.length() && (Character.isLetter(upper.charAt(end))
                || upper.charAt(end) == '_')) {
            end++;
        }
        return upper.substring(0, end);
    }

    /**
     * 校验结果。
     *
     * @param passed  {@code true} = 只读
     * @param message 不通过的原因（通过时为 {@code null}）
     */
    public record Result(boolean passed, String message) {

        /**
         * 通过。
         *
         * @return 结果
         */
        public static Result pass() {
            return new Result(true, null);
        }

        /**
         * 拒绝。
         *
         * @param message 原因
         * @return 结果
         */
        public static Result reject(String message) {
            return new Result(false, message);
        }

        /**
         * 不通过就抛（执行路径用）。
         *
         * @throws NexoraException 不通过（400）
         */
        public void requirePassed() {
            if (!passed) {
                throw new NexoraException(AiErrorCode.AI_SQL_NOT_READ_ONLY, message);
            }
        }
    }
}
