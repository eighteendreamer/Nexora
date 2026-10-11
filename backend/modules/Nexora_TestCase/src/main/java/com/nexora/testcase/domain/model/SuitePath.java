package com.nexora.testcase.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.tree.MaterializedPaths;
import com.nexora.testcase.domain.TestCaseErrorCode;

/**
 * 测试套件层级路径值对象（与 M07 的 {@code RequirementPath} / M08 的 {@code TaskPath} 同一形状）。
 *
 * <p>格式：{@code ^/(\d+/)+$}，例如 {@code /12/45/}——<strong>首尾都有斜杠</strong>。
 * 与 M02 的 {@code department.path}、M07 的 {@code requirement.path}、
 * M08 的 {@code task.path} 完全一致。
 *
 * <p>⚠️⚠️ <strong>形状规则（格式正则、尾斜杠、{@code depth} 推导、{@code /0/} 中间态）
 * 的「家」在 {@link MaterializedPaths}</strong>（{@code ROADMAP.md} §5.5 的 TD-1）——
 * 本类只保留<strong>领域名与领域错误码</strong>，形状运算一律委托，不再各写一份。
 * {@code 00-scope.md} §5 的坑 #2（{@code depth} 差 1）与坑 #4（尾斜杠）的完整说明在那里。
 *
 * @param value 路径文本，如 {@code /12/45/}
 */
public record SuitePath(String value) {

    /**
     * 构造并校验。
     *
     * @param value 路径文本
     * @throws NexoraException 为空、超长或不匹配格式
     */
    public SuitePath {
        if (value == null || value.isBlank()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_SUITE_PATH_INVALID, "套件路径不能为空");
        }
        // ⚠️ 长度上限（512）与库层 test_suite.path varchar(512) 是同一条规则。
        if (!MaterializedPaths.isValid(value)) {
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
        return new SuitePath(MaterializedPaths.root(id));
    }

    /**
     * 占位路径 {@code /0/}（<strong>两步插入的中间态</strong>）。
     *
     * <p>新建套件时先以本值插入并拿到主键，再在同一事务内回填真实路径
     * （根为 {@code /id/}，子为父路径 + id + {@code /}）。
     * 「为什么用 {@code /0/} 而不是 {@code null}」见 {@link MaterializedPaths} 的类注释。
     *
     * @return 占位路径 {@code /0/}
     */
    public static SuitePath placeholder() {
        return new SuitePath(MaterializedPaths.PLACEHOLDER);
    }

    /**
     * 子节点路径（父路径 + 自身 id + 斜杠）。
     *
     * @param parentPath 父路径（根节点传 {@code null}）
     * @param id         套件标识
     * @return 路径
     */
    public static SuitePath childOf(SuitePath parentPath, long id) {
        String prefix = parentPath == null ? "/" : parentPath.value();
        return new SuitePath(MaterializedPaths.childOf(prefix, id));
    }

    /**
     * 深度（<strong>0-based：根 = 0</strong>）。
     *
     * <p>⚠️ {@code 00-scope.md} §5 坑 #2「差 1」的落点 —— 推导与后果见
     * {@link MaterializedPaths#depth} 的注释。
     *
     * <p><strong>测试必须断言</strong>：{@code new SuitePath("/12/").depth() == 0}
     * （{@code 09-test-plan.md} §2.2）。
     *
     * @return 深度，根为 0
     */
    public int depth() {
        return MaterializedPaths.depth(value);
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
     * <p>环检测用：移动套件前断言 {@code !target.contains(moving)}。
     * ⚠️ 与 M07 的 {@code isAncestorOf} 语义相反（那处<strong>不含</strong>自身）——
     * 两个语义都由 {@link MaterializedPaths} 提供，<strong>本类刻意选「含自身」那个</strong>。
     *
     * @param other 另一路径
     * @return 本路径是 other 的祖先或等于 other 时返回 {@code true}
     */
    public boolean contains(SuitePath other) {
        return other != null && MaterializedPaths.isAncestorOrSelf(value, other.value());
    }

    /**
     * 父路径（去掉末段）。
     *
     * @return 父路径；根节点返回 {@code null}
     */
    public SuitePath parent() {
        String parent = MaterializedPaths.parentOf(value);
        return parent == null ? null : new SuitePath(parent);
    }

    /**
     * 末段的 id（自身 id）。
     *
     * @return 末段解析出的标识
     * @throws NumberFormatException 末段不是数字（不应发生，由格式保证）
     */
    public long tailId() {
        return MaterializedPaths.tailId(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
