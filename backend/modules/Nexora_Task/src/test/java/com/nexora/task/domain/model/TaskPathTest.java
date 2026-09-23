package com.nexora.task.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link TaskPath} 的单元测试。
 *
 * <p><strong>为什么这个类值得单独测</strong>：{@code depth()} 曾有一个差 1 的错误
 * （把「段数」当成「段数 − 1」），而路径格式强制首尾斜杠使得
 * 斜杠数 = 段数 + 1，于是根任务的 {@code depth()} 返回 1。后果不是某个方法出错，
 * 而是<strong>整个聚合无法从数据库重建</strong>——聚合构造器要求
 * 「{@code parentId == null} ⟺ {@code depth == 0}」（库层 {@code ck_task_depth_parent}
 * 是同一条规则），表现为「任务保存成功但查询报 {@code TASK_PATH_INVALID}」。
 * 这个错误在构建、启动、代码审查里都看不出来——<strong>只有断言具体数值才能发现</strong>。
 *
 * <p>第二个重点是 {@link TaskPath#contains(TaskPath)} 的<strong>尾斜杠</strong>：
 * 没有尾斜杠时 {@code '/12/45'} 会命中 {@code '/12/450/'}，
 * 把「编号相邻」误判为「祖先关系」，从而拒绝一个合法移动——
 * 而这类误判<strong>不报错</strong>，只表现为「偶尔移不动」。
 */
class TaskPathTest {

    @Test
    @DisplayName("格式校验：合法路径构造成功")
    void 合法路径构造成功() {
        assertThat(new TaskPath("/1/").value()).isEqualTo("/1/");
        assertThat(new TaskPath("/1/2/").value()).isEqualTo("/1/2/");
        assertThat(new TaskPath("/1/2/3/").value()).isEqualTo("/1/2/3/");
        // 占位值是**格式合法**的（id 不会是 0，但格式通过）——这是刻意的中间态
        assertThat(new TaskPath("/0/").value()).isEqualTo("/0/");
    }

    @Test
    @DisplayName("格式校验：非法路径被拒")
    void 非法路径被拒() {
        for (String invalid : new String[] {"1/2/", "/1/2", "//1/", "/a/1/", "/1//", ""}) {
            assertThatThrownBy(() -> new TaskPath(invalid))
                    .as("非法路径应被拒：%s", invalid)
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(TaskErrorCode.TASK_PATH_INVALID);
        }
        assertThatThrownBy(() -> new TaskPath(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("depth()：根为 0，每下一层加 1（0-based）")
    void 深度为0基() {
        // 这是曾经出错的地方：斜杠数 = 段数 + 1，所以「段数 − 1」= 斜杠数 − 2。
        // 三份文档一致规定 0-based：02-domain-model.md §2.2.4「根 = 0」、
        // 「depth = 0 ⟺ parent_id IS NULL」、V800 的 ck_task_depth_parent。
        // 注意：§2.2.4 的示例代码写的是 -1，与同节文字描述及库层 CHECK 冲突——
        // 以文字描述与库层约束为准（见实现报告）。
        assertThat(new TaskPath("/1/").depth()).as("/1/ 是根，深度应为 0").isZero();
        assertThat(new TaskPath("/1/2/").depth()).isEqualTo(1);
        assertThat(new TaskPath("/1/2/3/").depth()).isEqualTo(2);
        // 占位路径的深度是 0（只有一个段 '0'）——它只在插入事务内短暂存在
        assertThat(TaskPath.placeholder().depth()).isZero();
    }

    @Test
    @DisplayName("depth()：兄弟编号不改变深度")
    void 兄弟编号不影响深度() {
        // /12/45/ 与 /12/450/ 是**兄弟**（同一父 /12/），深度都是 1。
        // 若 depth 按「字符串长度」或「字符数」算，两者会得到不同的深度——
        // 而它们在同一层
        assertThat(new TaskPath("/12/45/").depth()).isEqualTo(1);
        assertThat(new TaskPath("/12/450/").depth()).isEqualTo(1);
    }

    @Test
    @DisplayName("root() 与 childOf() 的拼接")
    void 路径拼接() {
        assertThat(TaskPath.root(45L).value()).isEqualTo("/45/");
        assertThat(TaskPath.childOf(new TaskPath("/12/"), 45L).value()).isEqualTo("/12/45/");
        // 拼接结果必须满足「末段 = 自身 id」与「深度 = 父深度 + 1」
        TaskPath child = TaskPath.childOf(new TaskPath("/12/"), 45L);
        assertThat(child.lastSegment()).isEqualTo("45");
        assertThat(child.depth()).isEqualTo(new TaskPath("/12/").depth() + 1);
    }

    @Test
    @DisplayName("placeholder()：占位值 /0/ 可识别")
    void 占位值() {
        assertThat(TaskPath.placeholder().isPlaceholder()).isTrue();
        assertThat(TaskPath.root(1L).isPlaceholder()).isFalse();
        assertThat(TaskPath.placeholder().value()).isEqualTo("/0/");
        assertThat(TaskPath.placeholder().subtreePrefix()).isEqualTo("/0/");
    }

    @Test
    @DisplayName("parentPath()：去掉最后一段，根返回 null")
    void 父路径() {
        assertThat(new TaskPath("/1/2/3/").parentPath().value()).isEqualTo("/1/2/");
        assertThat(new TaskPath("/1/2/").parentPath().value()).isEqualTo("/1/");
        assertThat(new TaskPath("/1/").parentPath()).isNull();
    }

    @Test
    @DisplayName("lastSegment()：返回末段（自身 id）")
    void 末段() {
        assertThat(new TaskPath("/1/2/45/").lastSegment()).isEqualTo("45");
        assertThat(new TaskPath("/45/").lastSegment()).isEqualTo("45");
        // 占位路径的末段是 "0"（id 不会是 0，因此它可被巡检 SQL 识别）
        assertThat(TaskPath.placeholder().lastSegment()).isEqualTo("0");
    }

    @Test
    @DisplayName("contains()：自身 / 真子树 / 编号相邻（尾斜杠的作用）")
    void 包含关系() {
        TaskPath node = new TaskPath("/12/45/");
        // ① 自身：本方法**包含自身**（与 M07 的 isAncestorOf 不同），
        //    因为 02-domain-model.md §8.1 第 5 项把「父是自身」也当作包含而拒绝
        assertThat(node.contains(new TaskPath("/12/45/"))).isTrue();
        // ② 真子树
        assertThat(node.contains(new TaskPath("/12/45/67/"))).isTrue();
        // ③ ★ 编号相邻**不是**祖先：'/12/45/' 不应包含 '/12/450/'。
        //    没有尾斜杠时（前缀 '/12/45'）会被误判为 true，
        //    从而把一个合法的移动拒绝掉（静默）
        assertThat(node.contains(new TaskPath("/12/450/"))).isFalse();
        assertThat(node.contains(new TaskPath("/12/450/67/"))).isFalse();
        // ④ 反向不成立：子不包含父
        assertThat(new TaskPath("/12/45/67/").contains(node)).isFalse();
    }

    @Test
    @DisplayName("relativeTo()：前缀替换的相对部分")
    void 相对路径() {
        TaskPath ancestor = new TaskPath("/12/45/");
        assertThat(new TaskPath("/12/45/67/89/").relativeTo(ancestor)).isEqualTo("67/89/");
        // 自身相对自身是空串（前缀替换里「新前缀 + 空串」= 自身的新路径）
        assertThat(ancestor.relativeTo(ancestor)).isEmpty();
        // 不是祖先时直接失败，而不是拼出一个错误路径
        assertThatThrownBy(() -> new TaskPath("/12/450/").relativeTo(ancestor))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("subtreePrefix()：就是自身（格式保证以 / 结尾）")
    void 子树前缀() {
        // 尾斜杠不是装饰：前缀必须带它，否则 '/1/5%' 会命中 '/1/50/'
        assertThat(new TaskPath("/1/5/").subtreePrefix()).isEqualTo("/1/5/");
        assertThat(new TaskPath("/1/5/").subtreePrefix()).endsWith("/");
    }

    @Test
    @DisplayName("超长路径被拒（与库层 varchar(512) 一致）")
    void 超长路径被拒() {
        // 构造一个超过 512 字符的合法格式路径
        StringBuilder builder = new StringBuilder();
        while (builder.length() <= TaskPath.MAX_LENGTH) {
            builder.append("1/");
        }
        String tooLong = "/" + builder;
        assertThat(tooLong.length()).isGreaterThan(TaskPath.MAX_LENGTH);
        assertThatThrownBy(() -> new TaskPath(tooLong))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_PATH_INVALID);
    }
}
