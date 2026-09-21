package com.nexora.requirement.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 需求物化路径（<strong>本模块最重要的值对象</strong>）。
 *
 * <p>格式 {@code ^/(\d+/)+$}：<strong>首尾都有斜杠</strong>，末段是自身 id
 * （例：{@code id = 45} → {@code path = '/12/45/'}）。
 * 与 M02 的 {@code department.path}、M06 的 {@code project_member.department_path} 同一约定。
 *
 * <p><strong>尾斜杠不是装饰</strong>：前缀匹配与祖先判定都依赖它。
 * 不带尾斜杠时 {@code '/12/45'} 会同时命中 {@code '/12/450/'}——
 * 在 M06 是「匹配数据行」的场景（误判 → <strong>越权</strong>），
 * 在 M07 是「判定祖先关系」的场景（误判 → <strong>过严</strong>，拒绝合法移动）。
 * <strong>同一条尾斜杠规则，在两个场景下的失败方向相反</strong>，
 * 因此 {@link #isAncestorOf(RequirementPath)} 必须有专门用例锁住。
 *
 * <p><strong>中间态占位值 {@code /0/}</strong>（决策 D53）：{@code path} 的末段必须等于自身 id，
 * 而 id 由序列在 {@code INSERT} 时生成，因此创建走<strong>两步插入</strong>
 * （先插入 {@code path = '/0/'}，再在同一事务内回填）。
 * {@code '/0/'} 是<strong>格式合法但语义非法</strong>的值（id 不会是 0）：
 * 若第二步漏执行，{@code SELECT ... WHERE path = '/0/'} 能把它查出来；
 * 用 {@code NULL} 则会被索引跳过，漏执行时无迹可寻。
 * 它<strong>能通过库层 CHECK</strong>——这是刻意的：「中间态不能有约束」，
 * 任何两步写入的第一步都必须能落库。
 *
 * @param value 路径字符串
 */
public record RequirementPath(String value) {

    /** 路径最大长度，与库层 {@code requirement.path varchar(512)} 一致。 */
    public static final int MAX_LENGTH = 512;

    /** 未持久化时的占位路径（中间态，见类注释）。 */
    private static final String PLACEHOLDER_VALUE = "/0/";

    private static final Pattern FORMAT = Pattern.compile("^/(\\d+/)+$");

    /**
     * 构造路径并校验格式。
     *
     * @param value 路径字符串
     * @throws NexoraException 为空、超长或格式非法
     */
    public RequirementPath {
        Objects.requireNonNull(value, "路径不可为空");
        if (value.length() > MAX_LENGTH || !FORMAT.matcher(value).matches()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PATH_INVALID,
                    "物化路径格式非法：" + value + "（应为 /id/id/…/ 形式，首尾都有斜杠）");
        }
    }

    /**
     * 未持久化时的占位路径 {@code /0/}。
     *
     * <p>只用于「已插入但尚未回填 path」的中间态，见类注释（决策 D53）。
     *
     * @return 占位路径
     */
    public static RequirementPath placeholder() {
        return new RequirementPath(PLACEHOLDER_VALUE);
    }

    /**
     * 是否为占位路径。
     *
     * <p>{@link com.nexora.requirement.domain.model.Requirement} 用它区分
     * 「尚未回填」与「已回填」，从而只对后者强制「末段 = 自身 id」。
     *
     * @return 占位返回 {@code true}
     */
    public boolean isPlaceholder() {
        return PLACEHOLDER_VALUE.equals(value);
    }

    /**
     * 根需求路径：{@code /{自己id}/}。
     *
     * @param selfId 自身 id
     * @return 根路径
     */
    public static RequirementPath root(long selfId) {
        return new RequirementPath("/" + selfId + "/");
    }

    /**
     * 子需求路径：父路径 + 自己 id + {@code /}。
     *
     * @param parentPath 父路径
     * @param selfId     自身 id
     * @return 子路径
     */
    public static RequirementPath childOf(RequirementPath parentPath, long selfId) {
        Objects.requireNonNull(parentPath, "父路径不可为空");
        return new RequirementPath(parentPath.value + selfId + "/");
    }

    /**
     * 层级深度（段数 − 1）。
     *
     * @return 深度，根为 0
     */
    public int depth() {
        // 路径格式 ^/(\d+/)+$ 强制**首尾都有斜杠**，因此
        // 斜杠数 = 段数 + 1，于是「段数 − 1」= 斜杠数 − 2。
        //
        // 这里曾写成 `- 1`（等于「段数」而不是「段数 − 1」），后果是：
        // 根需求 /45/ 的 depth() 返回 1，而聚合构造器要求
        // 「parentId == null ⟺ depth == 0」（库层 ck_requirement_depth_parent 同一条规则），
        // 于是**任何已持久化的行都无法通过构造器重建**——聚合读不回来，
        // 表现为「需求保存成功但查询报 PATH_INVALID」。
        // 三份文档一致规定 0-based：09-test-plan.md:203（/1/ → 0）、
        // 02-domain-model.md「depth = 0 ⟺ parent_id IS NULL」、V700 的 CHECK。
        return (int) value.chars().filter(c -> c == '/').count() - 2;
    }

    /**
     * 父路径（去掉最后一段）。根返回 {@code null}。
     *
     * @return 父路径
     */
    public RequirementPath parentPath() {
        int lastSlash = value.lastIndexOf('/', value.length() - 2);
        return lastSlash <= 0 ? null : new RequirementPath(value.substring(0, lastSlash + 1));
    }

    /**
     * 自己是否是 {@code other} 的祖先。
     *
     * <p><strong>三个必须成立的用例</strong>：
     *
     * <table border="1">
     *   <caption>isAncestorOf 的边界</caption>
     *   <tr><th>this</th><th>other</th><th>期望</th><th>为什么</th></tr>
     *   <tr><td>{@code /12/45/}</td><td>{@code /12/45/78/}</td><td>{@code true}</td>
     *       <td>45 是 78 的祖先</td></tr>
     *   <tr><td>{@code /12/45/}</td><td>{@code /12/450/}</td><td>{@code false}</td>
     *       <td><strong>编号相邻，不是祖先</strong>。没有尾斜杠时会被误判为 {@code true}，
     *           从而把一个合法的移动拒绝掉</td></tr>
     *   <tr><td>{@code /12/45/}</td><td>{@code /12/45/}</td><td>{@code false}</td>
     *       <td>自己不是自己的祖先（{@code !this.equals(other)} 保证）</td></tr>
     * </table>
     *
     * @param other 另一条路径
     * @return 是祖先返回 {@code true}
     */
    public boolean isAncestorOf(RequirementPath other) {
        Objects.requireNonNull(other, "被比较的路径不可为空");
        return !this.equals(other) && other.value.startsWith(this.value);
    }

    /**
     * 子树前缀（<strong>就是自身</strong>，因为格式保证以 {@code /} 结尾）。
     *
     * <p>SQL 只做 {@code LIKE :prefix || '%'}，前缀字符串由本方法在
     * <strong>Java 里</strong>给出——「必须带尾斜杠」这条规则留在 Java 里可以写单测，
     * 放在 SQL 拼接里则只能靠集成测试发现（而集成测试的数据往往不含「编号相邻」的边界）。
     *
     * @return 子树前缀
     */
    public String subtreePrefix() {
        return value;
    }

    /**
     * 相对路径（用于前缀替换：{@code newPrefix + relativeTo(oldPrefix)}）。
     *
     * @param ancestor 祖先路径
     * @return 相对部分
     * @throws IllegalArgumentException 本路径不在 {@code ancestor} 之下
     */
    public String relativeTo(RequirementPath ancestor) {
        Objects.requireNonNull(ancestor, "祖先路径不可为空");
        if (!value.startsWith(ancestor.value)) {
            throw new IllegalArgumentException("不是祖先路径：" + ancestor.value + " → " + value);
        }
        return value.substring(ancestor.value.length());
    }

    /**
     * 路径的末段（自身 id 的字符串形式）；占位路径返回 {@code "0"}。
     *
     * <p>供「两步插入」回填后的自检使用（{@code path 末段 == id}）。
     *
     * @return 末段
     */
    public String lastSegment() {
        return value.substring(value.lastIndexOf('/', value.length() - 2) + 1, value.length() - 1);
    }
}
