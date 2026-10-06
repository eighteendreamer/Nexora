package com.nexora.testcase.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import java.util.regex.Pattern;

/**
 * 测试套件层级路径值对象（<strong>照抄 M07 的 {@code RequirementPath} / M08 的 {@code TaskPath}</strong>）。
 *
 * <p>格式：{@code ^/(\d+/)+$}，例如 {@code /12/45/}——<strong>首尾都有斜杠</strong>。
 * 与 M02 的 {@code department.path}、M07 的 {@code requirement.path}、
 * M08 的 {@code task.path} 完全一致。
 *
 * <p><strong>尾斜杠不是装饰，是正确性的一部分</strong>
 * （{@code 00-scope.md} §5 坑 #4）：
 * 若路径写成 {@code /12/45}（无尾斜杠），
 * {@link #contains(SuitePath)} 会把 {@code /12/450/} 判成 {@code /12/45} 的子树
 * ——{@code "/12/450/".startsWith("/12/45")} 是 {@code true}。
 * <strong>这个错误是静默的</strong>（多查到东西而不是报错），
 * 且<strong>链式测试测不出来</strong>（只有兄弟节点才暴露它：
 * {@code 45} 与 {@code 450} 的父都是 {@code 12}）。
 *
 * <p><strong>{@code /0/} 是合法的中间态</strong>：两步插入的第一步写入占位路径
 * {@code /0/}，第二步在同一事务内回填。因此本值对象<strong>接受</strong> {@code /0/}
 * ——若在这里拒绝它，第一步就会失败。库层的
 * {@code ck_test_suite_path_format} 同样接受它。
 *
 * @param value 路径文本，如 {@code /12/45/}
 */
public record SuitePath(String value) {

    /**
     * 路径格式（<strong>必须与 V900 的 {@code ck_test_suite_path_format} 逐字一致</strong>）。
     */
    private static final Pattern PATTERN = Pattern.compile("^/(\\d+/)+$");

    /**
     * 构造并校验。
     *
     * @param value 路径文本
     * @throws NexoraException 为空或不匹配格式
     */
    public SuitePath {
        if (value == null || value.isBlank()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_SUITE_PATH_INVALID, "套件路径不能为空");
        }
        if (!PATTERN.matcher(value).matches()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_SUITE_PATH_INVALID,
                    "套件路径格式不合法：" + value + "（应为 /N/N/.../ 形态，首尾都有斜杠）");
        }
    }

    /**
     * 根节点路径（由自身 id 构成）。
     *
     * @param id 套件标识
     * @return 路径 {@code /id/}
     */
    public static SuitePath rootOf(long id) {
        return new SuitePath("/" + id + "/");
    }

    /**
     * 占位路径 {@code /0/}（<strong>两步插入的中间态</strong>）。
     *
     * <p>新建套件时先以本值插入并拿到主键，再在同一事务内回填真实路径
     * （根为 {@code /id/}，子为父路径 + id + {@code /}）。
     *
     * <p><strong>为什么用 {@code /0/} 而不是 {@code null}</strong>
     * （照抄 M07 / M08 的取舍）：{@code '/0/'} 是<strong>格式合法但语义非法</strong>的中间态——
     * 若用 {@code NULL} 占位，漏执行第二步时该行会被索引跳过、<strong>无迹可寻</strong>；
     * 用 {@code '/0/'} 则可以用 {@code SELECT ... WHERE path = '/0/'} 巡检出来。
     *
     * <p>这也是本值对象的正则<strong>接受</strong> {@code /0/} 的原因：
     * 若在这里拒绝它，两步插入的第一步就会失败。
     *
     * @return 占位路径 {@code /0/}
     */
    public static SuitePath placeholder() {
        return new SuitePath("/0/");
    }

    /**
     * 子节点路径（父路径 + 自身 id + 斜杠）。
     *
     * @param parentPath 父路径（根节点传 {@code null} 或 {@code ""}）
     * @param id         套件标识
     * @return 路径
     */
    public static SuitePath childOf(SuitePath parentPath, long id) {
        String prefix = parentPath == null ? "/" : parentPath.value();
        return new SuitePath(prefix + id + "/");
    }

    /**
     * 深度（<strong>0-based：根 = 0</strong>）。
     *
     * <p><strong>推导</strong>：路径形如 {@code /12/} 时只有 1 个段、2 个斜杠；
     * {@code /12/45/} 有 2 个段、3 个斜杠。
     * 即 <strong>段数 = 斜杠数 − 1</strong>，而 <strong>depth = 段数 − 1</strong>，
     * 因此 <strong>depth = 斜杠数 − 2</strong>。
     *
     * <p><strong>{@code 00-scope.md} §5 坑 #2「差 1」的落点</strong>：
     * M07 曾把深度算成「斜杠数 − 1」（得 1 而不是 0）。
     * 这个错误<strong>不会报错</strong>，只会让树的缩进与库层
     * {@code ck_test_suite_depth_range} 的判定错位。
     *
     * <p><strong>测试必须断言</strong>：{@code new SuitePath("/12/").depth() == 0}
     * （{@code 09-test-plan.md} §2.2）。
     *
     * @return 深度，根为 0
     */
    public int depth() {
        long slashes = value.chars().filter(c -> c == '/').count();
        // 段数 = 斜杠数 - 1；depth = 段数 - 1 = 斜杠数 - 2
        return (int) Math.max(0, slashes - 2);
    }

    /**
     * 子树查询的前缀（带尾斜杠，供 {@code LIKE 'prefix%'}）。
     *
     * <p>返回的字符串<strong>末尾保留斜杠</strong>——
     * 这正是「防相邻编号误命中」的关键。
     *
     * @return 前缀，如 {@code /12/45/}
     */
    public String descendantPrefix() {
        return value;
    }

    /**
     * 是否为另一个路径的祖先（或等于它）。
     *
     * <p>环检测用：移动套件前断言
     * {@code !target.contains(moving)}。因为尾斜杠的存在，
     * {@code /12/45/} <strong>不</strong>包含 {@code /12/450/}——这是正确行为。
     *
     * @param other 另一路径
     * @return 本路径是 other 的祖先或等于 other 时返回 {@code true}
     */
    public boolean contains(SuitePath other) {
        return other != null && other.value().startsWith(value);
    }

    /**
     * 父路径（去掉末段）。
     *
     * @return 父路径；根节点返回 {@code null}
     */
    public SuitePath parent() {
        // /12/45/ → 去掉末尾的 "45/" → /12/
        String trimmed = value.substring(0, value.length() - 1);      // /12/45
        int lastSlash = trimmed.lastIndexOf('/');
        if (lastSlash <= 0) {
            return null;
        }
        return new SuitePath(trimmed.substring(0, lastSlash + 1));    // /12/
    }

    /**
     * 末段的 id（自身 id）。
     *
     * @return 末段解析出的标识
     * @throws NexoraException 末段不是数字（不应发生，由格式保证）
     */
    public long tailId() {
        String trimmed = value.substring(0, value.length() - 1);
        int lastSlash = trimmed.lastIndexOf('/');
        return Long.parseLong(trimmed.substring(lastSlash + 1));
    }

    @Override
    public String toString() {
        return value;
    }
}
