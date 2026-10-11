package com.nexora.core.common.tree;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 物化路径（materialized path）的<strong>形状工具</strong>。
 *
 * <h2>⚠️⚠️ 它为什么在 Core（而不是各模块各写一份）</h2>
 * <p>同一条「{@code /数字/数字/…/}」规则曾在<strong>四个模块里各有一份实现</strong>
 * （M02 {@code DepartmentPath}、M07 {@code RequirementPath}、M08 {@code TaskPath}、
 * M09 {@code SuitePath}），而 <strong>M08 / M09 的类注释写着「照抄 M07」</strong> ——
 * 于是「{@code depth} 差 1」这个真实缺陷的说明被<strong>抄了三遍</strong>。
 *
 * <p>这是 {@code ROADMAP.md} §5.5 的 <strong>TD-1</strong>：
 * 「每多一份就多一次漂移机会（尾斜杠、{@code depth} 差 1 都是已踩过的坑）」。
 * 它也违反 {@code AGENTS.md} 的硬约束「<strong>同一规则只能有一个可信实现</strong>」。
 *
 * <h2>⚠️ 各模块仍然保留自己的值对象</h2>
 * <p>本类只承载<strong>形状</strong>（解析、构造、拆解、前缀判定），
 * <strong>不</strong>承载领域语义 —— 因此：
 * <ul>
 *   <li>每个模块保留自己的 {@code XxxPath} 记录（领域名 + 自己的错误码）；
 *       它们的<strong>公开 API 一字未改</strong>，只是内部改为委托到本类；</li>
 *   <li>⚠️ <strong>形状相同 ≠ 概念相同</strong>：M07 的 {@code isAncestorOf}
 *       <strong>不含自身</strong>，而 M08/M09 的 {@code contains} <strong>含自身</strong>
 *       （环检测要拒「父是自身」）—— 因此本类提供<strong>两个</strong>祖先判定，
 *       由各模块按自己的语义选一个，<strong>不合并</strong>。</li>
 * </ul>
 *
 * <h2>格式约定（{@code ^/(\d+/)+$}）</h2>
 * <p><strong>首尾都有斜杠</strong>，末段是自身 id（例：{@code id = 45} → {@code /12/45/}）。
 *
 * <p><strong>⚠️⚠️ 尾斜杠不是装饰，是正确性的一部分。</strong>
 * 不带尾斜杠时 {@code '/12/45'} 会同时命中 {@code '/12/450/'}
 * （{@code "/12/450/".startsWith("/12/45")} 为 {@code true}）：
 * <ul>
 *   <li>在「匹配数据行」的场景（M06 的可见性过滤）→ 误判 → <strong>越权</strong>；</li>
 *   <li>在「判定祖先关系」的场景（M07/M08/M09 的移动环检测）→ 误判 → <strong>过严</strong>，
 *       拒绝一个合法移动（<strong>静默</strong>，只有编号相邻的兄弟节点才暴露：
 *       {@code 45} 与 {@code 450} 的父都是 {@code 12}）。</li>
 * </ul>
 * <strong>同一条尾斜杠规则，在不同场景下的失败方向相反</strong> ——
 * 因此 {@link #isStrictAncestorOf} 与 {@link #isAncestorOrSelf} 都必须有用例锁住。
 *
 * <h2>中间态占位值 {@code /0/}</h2>
 * <p>{@code path} 的末段必须等于自身 id，而 id 由序列在 {@code INSERT} 时生成，
 * 因此创建走<strong>两步插入</strong>（先插入 {@code path = '/0/'}，再在同一事务内回填）。
 * {@code '/0/'} 是<strong>格式合法但语义非法</strong>的值（id 不会是 0）：
 * 若第二步漏执行，{@code SELECT … WHERE path = '/0/'} 能把它查出来；
 * 用 {@code NULL} 则会被索引跳过，漏执行时<strong>无迹可寻</strong>。
 * 它<strong>能通过库层 CHECK</strong> —— 这是刻意的：「中间态不能有约束」，
 * 任何两步写入的第一步都必须能落库。
 *
 * <h2>⚠️ 用法：委托，不要当值对象用</h2>
 * <pre>{@code
 * public record RequirementPath(String value) {
 *     public RequirementPath {
 *         Objects.requireNonNull(value, "路径不可为空");
 *         if (!MaterializedPaths.isValid(value)) {
 *             throw new NexoraException(REQUIREMENT_PATH_INVALID, "物化路径格式非法：" + value);
 *         }
 *     }
 *     public int depth() {
 *         return MaterializedPaths.depth(value);
 *     }
 * }
 * }</pre>
 * <p>⚠️ 它是<strong>工具</strong>（复数名 + 私有构造器），<strong>不是</strong>领域概念 ——
 * 业务代码应当依赖自己模块的 {@code XxxPath}，而不是本类。
 */
public final class MaterializedPaths {

    /** 路径最大长度，与各模块库层的 {@code varchar(512)} 一致。 */
    public static final int MAX_LENGTH = 512;

    /** 中间态占位路径（两步插入的第一步写入它）。 */
    public static final String PLACEHOLDER = "/0/";

    /**
     * 路径格式：{@code /数字/数字/…/}，必须以斜杠开头<strong>并</strong>以斜杠结尾。
     *
     * <p>⚠️ 各模块库层的 CHECK 约束（{@code ck_*_path_format}）必须与本正则<strong>逐字一致</strong>。
     */
    private static final Pattern FORMAT = Pattern.compile("^/(\\d+/)+$");

    private MaterializedPaths() {
    }

    /**
     * 是否为合法的物化路径。
     *
     * <p>三条一起判：非 {@code null}、长度不超过 {@link #MAX_LENGTH}、匹配 {@link #FORMAT}。
     * ⚠️ <strong>不</strong>校验「末段 = 自身 id」—— 那需要 id，且{@link #PLACEHOLDER}
     * 刻意不满足它（见类注释）。
     *
     * @param value 待校验的路径
     * @return 合法返回 {@code true}
     */
    public static boolean isValid(String value) {
        return value != null && value.length() <= MAX_LENGTH && FORMAT.matcher(value).matches();
    }

    /**
     * 根路径：{@code /{自身id}/}。
     *
     * @param selfId 自身 id
     * @return 根路径
     */
    public static String root(long selfId) {
        return "/" + selfId + "/";
    }

    /**
     * 子路径：父路径 + 自身 id + {@code /}。
     *
     * @param parentPath 父路径（形如 {@code /12/}）
     * @param selfId     自身 id
     * @return 子路径
     */
    public static String childOf(String parentPath, long selfId) {
        Objects.requireNonNull(parentPath, "父路径不可为空");
        return parentPath + selfId + "/";
    }

    /**
     * 层级深度（<strong>0-based：根 = 0</strong>）。
     *
     * <p><strong>推导</strong>：{@code /12/} 有 1 个段、2 个斜杠；{@code /12/45/} 有 2 个段、3 个斜杠。
     * 即 <strong>段数 = 斜杠数 − 1</strong>，而 <strong>深度 = 段数 − 1</strong>，
     * 因此 <strong>深度 = 斜杠数 − 2</strong>。
     *
     * <p><strong>⚠️⚠️ 这里曾写成 {@code - 1}（即「段数」而不是「段数 − 1」）</strong>，
     * 后果：根 {@code /45/} 的 {@code depth()} 返回 {@code 1}，而聚合构造器要求
     * 「{@code parentId == null} ⟺ {@code depth == 0}」（库层 {@code ck_*_depth_parent} 同一条规则），
     * 于是<strong>任何已持久化的行都无法通过构造器重建</strong> —— 聚合读不回来，
     * 表现为「保存成功但查询报 {@code *_PATH_INVALID}」。
     *
     * <p>⚠️ 三份文档一致规定 0-based（{@code 09-test-plan} 的「{@code /1/ → 0}」、
     * {@code 02-domain-model} 的「{@code depth = 0} ⟺ {@code parent_id IS NULL}」、库层 CHECK）。
     * <strong>测试必须断言 {@code depth("/12/") == 0}</strong>。
     *
     * @param value 合法路径
     * @return 深度，根为 0
     */
    public static int depth(String value) {
        // 路径格式 ^/(\d+/)+$ 强制**首尾都有斜杠**，因此
        // 斜杠数 = 段数 + 1，于是「段数 − 1」= 斜杠数 − 2。
        return (int) value.chars().filter(c -> c == '/').count() - 2;
    }

    /**
     * 父路径（去掉最后一段）。
     *
     * @param value 合法路径
     * @return 父路径；<strong>根节点返回 {@code null}</strong>
     */
    public static String parentOf(String value) {
        int lastSlash = value.lastIndexOf('/', value.length() - 2);
        return lastSlash <= 0 ? null : value.substring(0, lastSlash + 1);
    }

    /**
     * 路径的末段（自身 id 的字符串形式）；占位路径返回 {@code "0"}。
     *
     * <p>供「两步插入」回填后的自检使用（{@code path 末段 == id}）。
     *
     * @param value 合法路径
     * @return 末段
     */
    public static String lastSegment(String value) {
        return value.substring(value.lastIndexOf('/', value.length() - 2) + 1, value.length() - 1);
    }

    /**
     * 末段解析出的 id。
     *
     * @param value 合法路径
     * @return 末段 id
     * @throws NumberFormatException 末段不是数字（不应发生，由格式保证）
     */
    public static long tailId(String value) {
        return Long.parseLong(lastSegment(value));
    }

    /**
     * 前缀判定：{@code candidate} 是否以 {@code prefix} 开头。
     *
     * <p>⚠️ <strong>安全性完全依赖调用方给的 {@code prefix} 带尾斜杠</strong>
     * —— 见类注释的「尾斜杠不是装饰」。本方法只做字符串判定，<strong>不</strong>补斜杠。
     *
     * @param prefix    前缀（应当带尾斜杠）
     * @param candidate 被判定者
     * @return 是前缀返回 {@code true}
     */
    public static boolean isPrefixOf(String prefix, String candidate) {
        return candidate != null && candidate.startsWith(prefix);
    }

    /**
     * 严格祖先判定：{@code ancestor} 是 {@code candidate} 的祖先，
     * <strong>不含自身</strong>（{@code ancestor.equals(candidate)} → {@code false}）。
     *
     * <p><strong>三个必须成立的用例</strong>：
     *
     * <table border="1">
     *   <caption>isStrictAncestorOf 的边界</caption>
     *   <tr><th>ancestor</th><th>candidate</th><th>期望</th><th>为什么</th></tr>
     *   <tr><td>{@code /12/45/}</td><td>{@code /12/45/78/}</td><td>{@code true}</td>
     *       <td>45 是 78 的祖先</td></tr>
     *   <tr><td>{@code /12/45/}</td><td>{@code /12/450/}</td><td>{@code false}</td>
     *       <td><strong>编号相邻，不是祖先</strong>。没有尾斜杠时会被误判为 {@code true}，
     *           从而把一个合法的移动拒绝掉（<strong>静默</strong>）</td></tr>
     *   <tr><td>{@code /12/45/}</td><td>{@code /12/45/}</td><td>{@code false}</td>
     *       <td>自己不是自己的祖先</td></tr>
     * </table>
     *
     * @param ancestor  候选祖先
     * @param candidate 被判定者
     * @return 严格祖先返回 {@code true}
     */
    public static boolean isStrictAncestorOf(String ancestor, String candidate) {
        Objects.requireNonNull(ancestor, "祖先路径不可为空");
        return candidate != null && !ancestor.equals(candidate) && candidate.startsWith(ancestor);
    }

    /**
     * 祖先<strong>或自身</strong>判定：{@code ancestor.equals(candidate)} → {@code true}。
     *
     * <p>环检测用：移动节点前断言 {@code !target.isAncestorOrSelf(moving)} ——
     * 把「父是自身」也当作「包含」而拒绝。
     *
     * <p>⚠️ 与 {@link #isStrictAncestorOf} 的差异<strong>只有</strong>「含不含自身」，
     * 而两者都依赖尾斜杠（{@code /12/45/} <strong>不</strong>包含 {@code /12/450/}）。
     * <strong>各模块按自己的语义选一个，不要合并</strong>（见类注释）。
     *
     * @param ancestor  候选祖先
     * @param candidate 被判定者
     * @return 祖先或自身返回 {@code true}
     */
    public static boolean isAncestorOrSelf(String ancestor, String candidate) {
        Objects.requireNonNull(ancestor, "祖先路径不可为空");
        return candidate != null && candidate.startsWith(ancestor);
    }

    /**
     * 相对路径：{@code value} 去掉 {@code ancestor} 前缀后的部分。
     *
     * <p>用于前缀替换：{@code newPrefix + relativeTo(oldPrefix, value)}。
     *
     * @param ancestor 祖先路径
     * @param value    本路径
     * @return 相对部分
     * @throws IllegalArgumentException 本路径不在 {@code ancestor} 之下
     */
    public static String relativeTo(String ancestor, String value) {
        Objects.requireNonNull(ancestor, "祖先路径不可为空");
        if (!isPrefixOf(ancestor, value)) {
            throw new IllegalArgumentException("不是祖先路径：" + ancestor + " → " + value);
        }
        return value.substring(ancestor.length());
    }

    /**
     * 前缀替换：把 {@code value} 的 {@code oldPrefix} 换成 {@code newPrefix}。
     *
     * <p>⚠️ <strong>不做「是否以旧前缀开头」的校验</strong> ——
     * 那是<strong>领域层的数据一致性守卫</strong>（各模块用 {@link #isPrefixOf} 自己判并抛
     * 自己的错误码）。本方法只是形状运算。
     *
     * @param value     本路径
     * @param oldPrefix 旧前缀
     * @param newPrefix 新前缀
     * @return 替换后的路径
     */
    public static String replacePrefix(String value, String oldPrefix, String newPrefix) {
        return newPrefix + value.substring(oldPrefix.length());
    }
}
