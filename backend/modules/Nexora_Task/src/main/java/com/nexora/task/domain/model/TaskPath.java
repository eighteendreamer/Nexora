package com.nexora.task.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 任务物化路径（<strong>本模块最重要的值对象</strong>，照抄 M07 的
 * {@code RequirementPath}）。
 *
 * <p>格式 {@code ^/(\d+/)+$}：<strong>首尾都有斜杠</strong>，末段是自身 id
 * （例：{@code id = 45} → {@code path = '/12/45/'}）。
 * 与 M02 的 {@code department.path}、M07 的 {@code requirement.path} 同一约定。
 *
 * <p><strong>尾斜杠不是装饰</strong>：前缀匹配与祖先判定都依赖它。
 * 不带尾斜杠时 {@code '/12/45'} 会同时命中 {@code '/12/450/'}——
 * 在 M06 是「匹配数据行」的场景（误判 → <strong>越权</strong>），
 * 在 M07 / M08 是「判定祖先关系」的场景（误判 → <strong>过严</strong>，拒绝合法移动）。
 * <strong>同一条尾斜杠规则，在不同场景下的失败方向相反</strong>，
 * 因此 {@link #contains(TaskPath)} 必须有专门用例锁住
 * （{@code 02-domain-model.md} §2.2.4 的三个用例）。
 *
 * <p><strong>中间态占位值 {@code /0/}</strong>：{@code path} 的末段必须等于自身 id，
 * 而 id 由序列在 {@code INSERT} 时生成，因此创建走<strong>两步插入</strong>
 * （先插入 {@code path = '/0/'}，再在同一事务内回填，{@code 03-database-design.md} §3.5）。
 * {@code '/0/'} 是<strong>格式合法但语义非法</strong>的值（id 不会是 0）：
 * 若第二步漏执行，{@code SELECT ... WHERE path = '/0/'} 能把它查出来；
 * 用 {@code NULL} 则会被索引跳过，漏执行时无迹可寻。
 * 它<strong>能通过库层 CHECK</strong>——这是刻意的：「中间态不能有约束」。
 *
 * @param value 路径字符串
 */
public record TaskPath(String value) {

    /** 路径最大长度，与库层 {@code task.path varchar(512)} 一致。 */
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
    public TaskPath {
        Objects.requireNonNull(value, "路径不可为空");
        if (value.length() > MAX_LENGTH || !FORMAT.matcher(value).matches()) {
            throw new NexoraException(
                    TaskErrorCode.TASK_PATH_INVALID,
                    "物化路径格式非法：" + value + "（应为 /id/id/…/ 形式，首尾都有斜杠）");
        }
    }

    /**
     * 未持久化时的占位路径 {@code /0/}。
     *
     * @return 占位路径
     */
    public static TaskPath placeholder() {
        return new TaskPath(PLACEHOLDER_VALUE);
    }

    /**
     * 是否为占位路径。
     *
     * @return 占位返回 {@code true}
     */
    public boolean isPlaceholder() {
        return PLACEHOLDER_VALUE.equals(value);
    }

    /**
     * 根任务路径：{@code /{自己id}/}。
     *
     * @param selfId 自身 id
     * @return 根路径
     */
    public static TaskPath root(long selfId) {
        return new TaskPath("/" + selfId + "/");
    }

    /**
     * 子任务路径：父路径 + 自己 id + {@code /}。
     *
     * @param parentPath 父路径
     * @param selfId     自身 id
     * @return 子路径
     */
    public static TaskPath childOf(TaskPath parentPath, long selfId) {
        Objects.requireNonNull(parentPath, "父路径不可为空");
        return new TaskPath(parentPath.value + selfId + "/");
    }

    /**
     * 层级深度（0-based，<strong>根 = 0</strong>）。
     *
     * <p><strong>深度 = 斜杠数 − 2</strong>（不是 − 1）：路径格式
     * {@code ^/(\d+/)+$} 强制<strong>首尾都有斜杠</strong>，因此
     * <strong>斜杠数 = 段数 + 1</strong>，于是「段数 − 1」= 斜杠数 − 2。
     *
     * <p><strong>这是 M07 踩过的一个真实缺陷，本类刻意复现其注释</strong>：
     * 写成 {@code - 1} 等于「段数」而不是「段数 − 1」，后果是
     * 根任务 {@code /45/} 的 {@code depth()} 返回 1，而聚合构造器要求
     * 「{@code parentId == null} ⟺ {@code depth == 0}」（库层
     * {@code ck_task_depth_parent} 同一条规则），于是<strong>任何已持久化的行都无法
     * 通过构造器重建</strong>——聚合读不回来，表现为「任务保存成功但查询报错」。
     *
     * <p>三份文档一致规定 0-based：{@code 02-domain-model.md} §2.2.4 的「根 = 0」、
     * 「{@code depth = 0} ⟺ {@code parent_id IS NULL}」、{@code V800} 的
     * {@code ck_task_depth_parent}。
     *
     * <p><strong>注意</strong>：{@code 02-domain-model.md} §2.2.4 的示例代码写的是
     * {@code - 1}，与本节文字描述（「根 = 0」）及库层 CHECK 不一致——
     * 以文字描述与库层约束为准（见实现报告）。
     *
     * @return 深度，根为 0
     */
    public int depth() {
        // 路径格式 ^/(\d+/)+$ 强制首尾都有斜杠 ⇒ 斜杠数 = 段数 + 1
        // ⇒ 深度 = 段数 − 1 = 斜杠数 − 2
        return (int) value.chars().filter(c -> c == '/').count() - 2;
    }

    /**
     * 父路径（去掉最后一段）。根返回 {@code null}。
     *
     * @return 父路径
     */
    public TaskPath parentPath() {
        int lastSlash = value.lastIndexOf('/', value.length() - 2);
        return lastSlash <= 0 ? null : new TaskPath(value.substring(0, lastSlash + 1));
    }

    /**
     * 本路径是否包含（或等于）另一条路径——<strong>环检测用</strong>。
     *
     * <p>与 M07 的 {@code RequirementPath.isAncestorOf} 的差异：本方法
     * <strong>包含自身</strong>（{@code this.equals(other)} 返回 {@code true}），
     * 因为 {@code 02-domain-model.md} §8.1 第 5 项的判据写作
     * 「合法 ⇔ {@code !parent.path.contains(this.path)}」——把「父是自身」
     * 也当作「包含」而拒绝，与第 4 项（{@code TASK_PARENT_SELF}）互为补充。
     *
     * <p><strong>三个必须成立的用例</strong>：
     *
     * <table border="1">
     *   <caption>contains 的边界</caption>
     *   <tr><th>this</th><th>other</th><th>期望</th><th>为什么</th></tr>
     *   <tr><td>{@code /12/45/}</td><td>{@code /12/45/}</td><td>{@code true}</td>
     *       <td>自身（含自身语义）</td></tr>
     *   <tr><td>{@code /12/45/}</td><td>{@code /12/45/67/}</td><td>{@code true}</td>
     *       <td>真子树</td></tr>
     *   <tr><td>{@code /12/45/}</td><td>{@code /12/450/}</td><td>{@code false}</td>
     *       <td><strong>编号相邻，不是祖先</strong>。没有尾斜杠时会被误判为
     *           {@code true}，从而把一个合法的移动拒绝掉（<strong>静默</strong>）</td></tr>
     * </table>
     *
     * @param other 另一条路径
     * @return 包含或等于返回 {@code true}
     */
    public boolean contains(TaskPath other) {
        Objects.requireNonNull(other, "被比较的路径不可为空");
        return other.value.startsWith(this.value);
    }

    /**
     * 子树前缀（<strong>就是自身</strong>，因为格式保证以 {@code /} 结尾）。
     *
     * <p>SQL 只做 {@code LIKE :prefix || '%'}，前缀字符串由本方法在
     * <strong>Java 里</strong>给出——「必须带尾斜杠」这条规则留在 Java 里可以写单测。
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
    public String relativeTo(TaskPath ancestor) {
        Objects.requireNonNull(ancestor, "祖先路径不可为空");
        if (!value.startsWith(ancestor.value)) {
            throw new IllegalArgumentException("不是祖先路径：" + ancestor.value + " → " + value);
        }
        return value.substring(ancestor.value.length());
    }

    /**
     * 路径的末段（自身 id 的字符串形式）；占位路径返回 {@code "0"}。
     *
     * @return 末段
     */
    public String lastSegment() {
        return value.substring(value.lastIndexOf('/', value.length() - 2) + 1, value.length() - 1);
    }
}
