package com.nexora.resource.adapter.output.operation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 操作命令的拼装（{@code 09-test-plan.md} 用例 116–120）。
 *
 * <h2>⚠️⚠️ 本类守的是「命令串长什么样」—— 一个纯字符串断言</h2>
 * <p>看起来「太浅」，但它防的是<strong>几个不报错的具体后果</strong>：
 * <ul>
 *   <li>少了 {@code --tail} → 日志输出可能很大，靠输出上限截断会得到
 *       <strong>前半段日志</strong>（而用户想看的是最后几行）；</li>
 *   <li>少了 {@code 2>&1} → {@code docker logs} 的容器日志写在 stderr 上，
 *       <strong>界面显示「日志是空的」而 stderr 里全是内容</strong>；</li>
 *   <li>少了 {@code -f}（prune）→ 命令<strong>等交互式确认</strong>，
 *       而我们没有 TTY → <strong>挂死直到超时</strong>；</li>
 *   <li>把 {@code cd} 换成 {@code docker compose -f <file>} → 跳过工作目录下的
 *       {@code .env} 与 override 文件 → <strong>重建出来的容器与原来不一样</strong>。</li>
 * </ul>
 *
 * <h2>⚠️ 命令注入的防线<u>不在</u>本类</h2>
 * <p>本类<strong>不校验、也不转义</strong> —— 它只负责「拼」。
 * 防线在<strong>值的构造处</strong>：{@code ContainerName} 的白名单、
 * {@code requireSafeWorkingDir} 的路径校验。
 * <p>⚠️ 因此下面用<strong>合法值</strong>断言「名字原样出现」——
 * 若有人把校验挪进本类（或改成「转义」），这些断言会红。
 */
class OperationCommandCatalogTest {

    @Test
    @DisplayName("⚠️ 用例 119：`docker stop <name>` 的命令串逐字正确")
    void 停止命令串() {
        assertThat(OperationCommandCatalog.stop("web-1")).isEqualTo("docker stop web-1");
        assertThat(OperationCommandCatalog.start("web-1")).isEqualTo("docker start web-1");
        assertThat(OperationCommandCatalog.restart("web-1")).isEqualTo("docker restart web-1");
        assertThat(OperationCommandCatalog.remove("web-1")).isEqualTo("docker rm web-1");
    }

    @Test
    @DisplayName("⚠️ 用**容器名**而不是 64 位 id（审计里看得懂操作了什么）")
    void 用容器名而不是id() {
        String command = OperationCommandCatalog.stop("dify-api-1");

        assertThat(command).contains("dify-api-1");
        assertThat(command).as("不该出现 64 位 id 的形态").doesNotContainPattern("[0-9a-f]{64}");
    }

    @Test
    @DisplayName("⚠️ 日志必须带 `--tail` 与 `2>&1`（少了任一都会静默出错）")
    void 日志命令的两个必要选项() {
        String command = OperationCommandCatalog.logs("web-1", 200);

        assertThat(command)
                .as("⚠️ 少了 --tail，输出可能很大，靠输出上限截断会得到「前半段日志」")
                .isEqualTo("docker logs --tail 200 web-1 2>&1");
        assertThat(command).contains("2>&1");
    }

    @Test
    @DisplayName("⚠️ 重建用 `cd <dir> && docker compose -p <项目>`（**不是** `-f <file>`）")
    void 重建命令的形状() {
        String command = OperationCommandCatalog.rebuild("/opt/dify", "dify");

        assertThat(command)
                .as("⚠️ 跳过工作目录会漏掉 .env 与 override 文件 → 重建出来的容器与原来不一样")
                .isEqualTo("cd /opt/dify && docker compose -p dify up -d --force-recreate");
        assertThat(command).doesNotContain("-f ");
    }

    @Test
    @DisplayName("⚠️ 清理必须带 `-f`（不加会等交互式确认，而我们没有 TTY → 挂死直到超时）")
    void 清理命令必须带f() {
        assertThat(OperationCommandCatalog.clean()).isEqualTo("docker system prune -f");
    }

    @Test
    @DisplayName("⚠️ 拼装是**纯字符串拼接**（不做转义）—— 防线在值的构造处")
    void 不转义只拼接() {
        // ⚠️ 这不是「注入漏洞」，而是**刻意的分工**：
        //    ContainerName 的白名单在构造时就拒绝了带空格 / $ / ; / 反引号的名字，
        //    因此到这里时值已经是安全的。若改成「转义」，反而会让
        //    「同一个值在别处被使用时不校验」变成可能。
        assertThat(OperationCommandCatalog.inspect("web-1")).isEqualTo("docker inspect web-1");
        assertThat(OperationCommandCatalog.logs("web-1", 10))
                .as("名字原样出现，没有被加引号或转义")
                .contains(" web-1 ");
    }
}
