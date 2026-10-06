package com.nexora.resource.adapter.output.discovery;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.resource.domain.model.ContainerState;
import com.nexora.resource.domain.model.DiscoveredComposeProject;
import com.nexora.resource.domain.model.DiscoveredContainer;
import com.nexora.resource.domain.model.DiscoveredImage;
import com.nexora.resource.domain.model.DiscoveredNetwork;
import com.nexora.resource.domain.model.DiscoveredNginxSite;
import com.nexora.resource.domain.model.DiscoveredVolume;
import com.nexora.resource.domain.model.DiscoveryCommandKey;
import com.nexora.resource.domain.model.NginxServerName;
import com.nexora.resource.domain.model.ProcessEntry;
import com.nexora.resource.domain.model.PublishedPort;
import com.nexora.resource.adapter.output.discovery.DiscoveryOutputParser.ParsedSection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 发现解析器的单测（{@code 09-test-plan.md} 用例 1–50）。
 *
 * <h2>⚠️⚠️ 样本来源<u>必须区分</u>（本文件逐条标注）</h2>
 * <table border="1">
 *   <caption>核实程度</caption>
 *   <tr><th>样本</th><th>来源</th></tr>
 *   <tr><td>{@code {{.Ports}}} 的 ①②③、{@code docker ps} 的制表符行、
 *       {@code docker compose ls} 的 JSON</td>
 *       <td>✅ <strong>本机实测</strong>（Docker 29.3.1，2026-10-03）</td></tr>
 *   <tr><td>{@code {{.Ports}}} 的 <strong>④ 仅暴露未发布</strong>（{@code 443/tcp}）</td>
 *       <td>⚠️ <strong>按文档构造</strong> —— 本机未复现（容器都是 exited，Ports 列为空）</td></tr>
 * </table>
 * <p>⚠️ 把两者的来源混在一起，会让下一个人以为「④ 也被实测过」——
 * 而它没有。
 */
class DiscoveryParserTest {

    /** 实测的容器 id（64 位）。 */
    private static final String REAL_ID =
            "e09812135a097e18c1272b9d41b3cd2e836f7aab11698e5c211b64b0dc36bd6d";

    @Nested
    @DisplayName("PortParser：四条文法逐条")
    class PortParserTest {

        @Test
        @DisplayName("① 宿主端口 ≠ 容器端口（**本机实测**）")
        void 宿主端口不等于容器端口() {
            List<PublishedPort> ports = PortParser.parse("0.0.0.0:2222->22/tcp");

            assertThat(ports).hasSize(1);
            PublishedPort port = ports.get(0);
            assertThat(port.hostIp()).isEqualTo("0.0.0.0");
            assertThat(port.hostPort()).as("从外面连的是 2222").isEqualTo(2222);
            assertThat(port.containerPort()).as("容器里监听的是 22").isEqualTo(22);
            assertThat(port.protocol()).isEqualTo("tcp");
            assertThat(port.rawText()).isEqualTo("0.0.0.0:2222->22/tcp");
        }

        @Test
        @DisplayName("③ 端口范围（**本机实测**）：取第一个，但 rawText 保留范围")
        void 端口范围() {
            List<PublishedPort> ports = PortParser.parse("0.0.0.0:2181-2182->2181-2182/tcp");

            assertThat(ports).hasSize(1);
            PublishedPort port = ports.get(0);
            assertThat(port.hostPort()).as("机器可读的值取第一个").isEqualTo(2181);
            assertThat(port.containerPort()).isEqualTo(2181);
            assertThat(port.rawText())
                    .as("⚠️ 界面显示用 rawText —— 否则 2181-2182 会被显示成 2181")
                    .isEqualTo("0.0.0.0:2181-2182->2181-2182/tcp");
        }

        @Test
        @DisplayName("③ IPv6（**本机实测**）：方括号被去掉")
        void ipv6() {
            List<PublishedPort> ports = PortParser.parse("[::]:3306->3306/tcp");

            assertThat(ports).hasSize(1);
            assertThat(ports.get(0).hostIp()).isEqualTo("::");
            assertThat(ports.get(0).hostPort()).isEqualTo(3306);
        }

        @Test
        @DisplayName("⚠️⚠️ ④ 仅暴露、未发布（**按文档构造，本机未复现**）")
        void 仅暴露未发布() {
            List<PublishedPort> ports = PortParser.parse("443/tcp");

            assertThat(ports).hasSize(1);
            PublishedPort port = ports.get(0);
            assertThat(port.isExposedOnly()).as("没有宿主端口映射").isTrue();
            assertThat(port.hostIp()).isNull();
            assertThat(port.hostPort()).isNull();
            assertThat(port.containerPort()).isEqualTo(443);
            assertThat(port.protocol()).isEqualTo("tcp");
        }

        @Test
        @DisplayName("混合：一行里多种形态并存（**本机实测的真实串**）")
        void 混合形态() {
            String real = "0.0.0.0:2181-2182->2181-2182/tcp, [::]:2181-2182->2181-2182/tcp, "
                    + "0.0.0.0:3306->3306/tcp, [::]:3306->3306/tcp, 0.0.0.0:2222->22/tcp";

            List<PublishedPort> ports = PortParser.parse(real);

            assertThat(ports).hasSize(5);
            assertThat(ports).extracting(PublishedPort::containerPort)
                    .containsExactly(2181, 2181, 3306, 3306, 22);
        }

        @Test
        @DisplayName("空 / null → 空列表（exited 容器的 Ports 列就是空）")
        void 空输入() {
            assertThat(PortParser.parse(null)).isEmpty();
            assertThat(PortParser.parse("")).isEmpty();
            assertThat(PortParser.parse("   ")).isEmpty();
        }

        @Test
        @DisplayName("⚠️ 单条失败**不让整个解析失败**（跳过它，保留其余）")
        void 单条失败被跳过() {
            List<PublishedPort> ports = PortParser.parse("0.0.0.0:2222->22/tcp, 这不是端口, 80/tcp");

            assertThat(ports).hasSize(2);
            assertThat(ports).extracting(PublishedPort::containerPort).containsExactly(22, 80);
        }
    }

    @Nested
    @DisplayName("ContainerSectionParser")
    class ContainerSectionParserTest {

        @Test
        @DisplayName("⚠️⚠️ 非 Compose 容器的行**末尾 3 个字段为空**（本机实测）")
        void 非compose容器的行尾为空字段() {
            // ⚠️ 实测：行尾以制表符结束（最后 3 个字段全空）
            String line = REAL_ID + "\tbigdata-major\teighteenyear/bigdata-pytorch:2.6.1"
                    + "\trunning\t0.0.0.0:2222->22/tcp\t\t\t";

            List<DiscoveredContainer> containers = ContainerSectionParser.parse(line);

            assertThat(containers)
                    .as("⚠️ 用 split(\"\\t\")（不带 -1）会得到 5 个元素 → ArrayIndexOutOfBounds")
                    .hasSize(1);
            DiscoveredContainer container = containers.get(0);
            assertThat(container.name().value()).isEqualTo("bigdata-major");
            assertThat(container.state()).isEqualTo(ContainerState.RUNNING);
            assertThat(container.composeProject()).as("不是 Compose 容器").isNull();
            assertThat(container.publishedPorts()).hasSize(1);
            assertThat(container.isComposeManaged()).isFalse();
        }

        @Test
        @DisplayName("Compose 容器的行**带项目与服务**（本机实测）")
        void compose容器的行() {
            // ⚠️ 用**合法的 64 位 id**：初稿手拼的 id 是 74 位，
            //    而 `ContainerId` **正确地拒绝了它** → 整行被跳过 → 用例变红。
            //    **那是解析器按设计工作**，错的是测试数据。
            //    （也说明「12/74 位被拒」这条校验真的在跑。）
            String line = REAL_ID + "\tknowforge-monitoring-grafana-1"
                    + "\tgrafana/grafana@sha256:ac461f\texited\t"
                    + "\tknowforge-monitoring\tgrafana\tG:\\Code_Warehouse\\KnowForge\\deploy";

            List<DiscoveredContainer> containers = ContainerSectionParser.parse(line);

            assertThat(containers).hasSize(1);
            DiscoveredContainer container = containers.get(0);
            assertThat(container.isComposeManaged()).isTrue();
            assertThat(container.composeProject().value()).isEqualTo("knowforge-monitoring");
            assertThat(container.composeService()).isEqualTo("grafana");
            assertThat(container.composeWorkingDir())
                    .as("⚠️ 实测：working_dir 的格式取决于宿主 OS（本机是 Windows 路径）")
                    .isEqualTo("G:\\Code_Warehouse\\KnowForge\\deploy");
            assertThat(container.state()).isEqualTo(ContainerState.EXITED);
        }

        @Test
        @DisplayName("⚠️ 字段数不足的行被跳过（不让整节失败）")
        void 字段不足被跳过() {
            String content = REAL_ID + "\tweb-1\teighteenyear/app:1\trunning\t\t\t\t\n"
                    + "只有两个字段\tweb-2\n";

            List<DiscoveredContainer> containers = ContainerSectionParser.parse(content);

            assertThat(containers).hasSize(1);
            assertThat(containers.get(0).name().value()).isEqualTo("web-1");
        }

        @Test
        @DisplayName("⚠️ 不认识的 state → UNKNOWN（**不抛错**）")
        void 不认识的state() {
            String line = REAL_ID + "\tweb-1\tapp:1\tbrand-new-state\t\t\t\t";

            List<DiscoveredContainer> containers = ContainerSectionParser.parse(line);

            assertThat(containers).hasSize(1);
            assertThat(containers.get(0).state()).isEqualTo(ContainerState.UNKNOWN);
        }

        @Test
        @DisplayName("⚠️ {{.Names}} 逗号分隔时**取第一个**")
        void 名字取第一个() {
            String line = REAL_ID + "\tweb-1,web-1-alias\tapp:1\trunning\t\t\t\t";

            List<DiscoveredContainer> containers = ContainerSectionParser.parse(line);

            assertThat(containers.get(0).name().value()).isEqualTo("web-1");
        }
    }

    @Nested
    @DisplayName("DiscoveryOutputParser：分节与逐条退出码")
    class OutputParserTest {

        @Test
        @DisplayName("按标记切分，并取回每节的退出码")
        void 分节与退出码() {
            String composite = """
                    ==NEXORA:CONTAINERS==
                    line-a
                    rc=0
                    ==NEXORA:NGINX_SITES==
                    nginx: [alert] could not open error log file
                    rc=1
                    """;

            Map<DiscoveryCommandKey, ParsedSection> sections = DiscoveryOutputParser.parse(composite);

            assertThat(sections).hasSize(2);
            assertThat(sections.get(DiscoveryCommandKey.CONTAINERS).exitCode()).isZero();
            assertThat(sections.get(DiscoveryCommandKey.CONTAINERS).output()).contains("line-a");
            assertThat(sections.get(DiscoveryCommandKey.NGINX_SITES).exitCode()).isEqualTo(1);
            assertThat(sections.get(DiscoveryCommandKey.NGINX_SITES).output())
                    .doesNotContain("rc=")
                    .as("rc= 行**不进**该节的输出").contains("could not open error log file");
        }

        @Test
        @DisplayName("标记之前的输出被丢弃（shell 启动横幅）")
        void 标记之前的输出被丢弃() {
            String composite = """
                    Welcome to Ubuntu 24.04
                    ==NEXORA:IMAGES==
                    {}
                    rc=0
                    """;

            Map<DiscoveryCommandKey, ParsedSection> sections = DiscoveryOutputParser.parse(composite);

            assertThat(sections).hasSize(1);
            assertThat(sections.get(DiscoveryCommandKey.IMAGES).output())
                    .doesNotContain("Welcome");
        }

        @Test
        @DisplayName("⚠️ 不认识的标记被忽略（不抛错）")
        void 不认识的标记() {
            String composite = """
                    ==NEXORA:BRAND_NEW_KEY==
                    x
                    rc=0
                    ==NEXORA:VOLUMES==
                    y
                    rc=0
                    """;

            Map<DiscoveryCommandKey, ParsedSection> sections = DiscoveryOutputParser.parse(composite);

            assertThat(sections).hasSize(1);
            assertThat(sections).containsKey(DiscoveryCommandKey.VOLUMES);
        }

        @Test
        @DisplayName("⚠️ 空输入 → 空 map（不抛错）")
        void 空输入() {
            assertThat(DiscoveryOutputParser.parse(null)).isEmpty();
            assertThat(DiscoveryOutputParser.parse("")).isEmpty();
        }
    }

    @Nested
    @DisplayName("DiscoveryCommandCatalog：守卫（用例 200）")
    class CatalogTest {

        @Test
        @DisplayName("恰好 9 条命令，与 DiscoveryCommandKey 一一对应")
        void 九条命令() {
            assertThat(DiscoveryCommandCatalog.all()).hasSize(9);
            assertThat(DiscoveryCommandCatalog.all())
                    .extracting(command -> command.key())
                    .containsExactly(DiscoveryCommandKey.values());
        }

        @Test
        @DisplayName("⚠️⚠️ 每条命令都带它声明的**稳定选项**")
        void 每条命令都带稳定选项() {
            for (DiscoveryCommandCatalog.DiscoveryCommand command : DiscoveryCommandCatalog.all()) {
                for (String option : command.requiredOptions()) {
                    assertThat(command.command())
                            .as("命令 %s 必须带 %s（否则解析器会绑在默认输出上）",
                                    command.key().code(), option)
                            .contains(option);
                }
            }
        }

        @Test
        @DisplayName("⚠️ compose 命令必须带 -a（实测：不带时返回 []）")
        void compose必须带a() {
            String compose = DiscoveryCommandCatalog.all().stream()
                    .filter(c -> c.key() == DiscoveryCommandKey.COMPOSE_PROJECTS)
                    .findFirst().orElseThrow().command();
            assertThat(compose).contains("-a");
        }

        @Test
        @DisplayName("⚠️ systemctl 必须带 --no-pager（不加会卡在分页器里直到超时）")
        void systemctl必须带noPager() {
            String services = DiscoveryCommandCatalog.all().stream()
                    .filter(c -> c.key() == DiscoveryCommandKey.SERVICES)
                    .findFirst().orElseThrow().command();
            assertThat(services).contains("--no-pager");
        }

        @Test
        @DisplayName("复合脚本：每节都是「标记 → 命令 → rc=$?」，且 rc 紧跟命令")
        void 复合脚本形状() {
            String script = DiscoveryCommandCatalog.buildCompositeScript();

            assertThat(script).contains("==NEXORA:CONTAINERS==");
            assertThat(script).contains("==NEXORA:PROCESSES==");
            assertThat(script).contains("rc=$?");
            // ⚠️ rc=$? 必须紧跟命令 —— 中间插入别的命令会让它变成上一条的退出码
            assertThat(script.split("rc=\\$\\?", -1)).hasSize(10);
        }

        @Test
        @DisplayName("⚠️⚠️ 进程命令的**列选择**与 ProcessParser 的取值位置一致（列的顺序即协议）")
        void 进程命令的列与解析器一致() {
            String command = DiscoveryCommandCatalog.processesCommand(500);

            // ⚠️ 这条断言是**字面量**，故意不引用 PROCESS_COLUMNS 常量 ——
            //    引用常量会让「改了列顺序」时断言跟着改，守卫就失效了。
            //    ProcessParser 按位置取 [0]=pid [1]=user [2]=%cpu [3]=%mem [4]=args，
            //    调换顺序会得到「用户名叫 2.1」这类错位，而**不报错**。
            assertThat(command)
                    .as("列的顺序被改动会让解析器静默错位")
                    .contains("pid,user,%cpu,%mem,args");
            assertThat(command).contains("--no-headers");
            assertThat(command).as("必须有条数上限，否则输出可达数百 KB").contains("head 500");
        }

        @Test
        @DisplayName("⚠️ processesCommand(n) 的条数只接受 int（拼不出 shell 元字符）")
        void 进程命令的条数() {
            assertThat(DiscoveryCommandCatalog.processesCommand(101)).endsWith("head 101");
            assertThat(DiscoveryCommandCatalog.processesCommand(1)).endsWith("head 1");
        }
    }

    @Nested
    @DisplayName("ProcessParser：ps 的列（用例 47–50）")
    class ProcessParserTest {

        @Test
        @DisplayName("⚠️ 命令行含空格时**完整保留**（不按空格切开）")
        void 命令行含空格() {
            String line = "  1234 root       2.1  3.4 /usr/bin/dockerd -H fd:// --containerd=/run/x.sock";

            List<ProcessEntry> entries = ProcessParser.parse(line);

            assertThat(entries).hasSize(1);
            ProcessEntry entry = entries.get(0);
            assertThat(entry.pid()).isEqualTo(1234);
            assertThat(entry.user()).isEqualTo("root");
            assertThat(entry.cpuPct()).isEqualTo(2.1);
            assertThat(entry.memPct()).isEqualTo(3.4);
            assertThat(entry.command())
                    .as("⚠️ args 是第 5 段起，含空格，必须整段保留")
                    .isEqualTo("/usr/bin/dockerd -H fd:// --containerd=/run/x.sock");
        }

        @Test
        @DisplayName("多行 + 前导空格（ps 右对齐 pid）")
        void 多行与前导空格() {
            String output = """
                        1 root       0.0  0.1 /sbin/init
                    12345 www-data   0.0  0.5 nginx: worker process
                    """;

            List<ProcessEntry> entries = ProcessParser.parse(output);

            assertThat(entries).hasSize(2);
            assertThat(entries).extracting(ProcessEntry::pid).containsExactly(1L, 12345L);
            assertThat(entries.get(1).user()).isEqualTo("www-data");
        }

        @Test
        @DisplayName("⚠️ 用户列是**数字 uid** 时原样保留（用户名查不到时 ps 就给数字）")
        void 数字uid() {
            List<ProcessEntry> entries = ProcessParser.parse("  789 1000 1.5 0.2 [kworker/0:1]");

            assertThat(entries).hasSize(1);
            assertThat(entries.get(0).user()).isEqualTo("1000");
            assertThat(entries.get(0).command()).isEqualTo("[kworker/0:1]");
        }

        @Test
        @DisplayName("⚠️⚠️ %cpu / %mem 读不到时是 null，**不是 0**（采不到 ≠ 0）")
        void 百分比读不到是null() {
            // 模拟 locale 让小数变成逗号、或列被换成非数字
            List<ProcessEntry> entries = ProcessParser.parse("  42 root n/a n/a some-command");

            assertThat(entries).hasSize(1);
            assertThat(entries.get(0).cpuPct()).as("0% 与「不知道」在界面上是两件事").isNull();
            assertThat(entries.get(0).memPct()).isNull();
            assertThat(entries.get(0).command()).isEqualTo("some-command");
        }

        @Test
        @DisplayName("⚠️ 没带 --no-headers 时的表头行被跳过（不让整节失败）")
        void 表头行被跳过() {
            String output = """
                    PID USER     %CPU %MEM COMMAND
                      1 root      0.0  0.1 /sbin/init
                    """;

            List<ProcessEntry> entries = ProcessParser.parse(output);

            assertThat(entries).as("表头 PID 不是数字 → 跳过").hasSize(1);
            assertThat(entries.get(0).pid()).isEqualTo(1);
        }

        @Test
        @DisplayName("⚠️ 列数不足的行被跳过，其余保留")
        void 列数不足被跳过() {
            String output = "  1 root 0.0 0.1 /sbin/init\n只有两列 什么\n  2 root 1.0 2.0 other\n";

            List<ProcessEntry> entries = ProcessParser.parse(output);

            assertThat(entries).hasSize(2);
            assertThat(entries).extracting(ProcessEntry::pid).containsExactly(1L, 2L);
        }

        @Test
        @DisplayName("空 / null → 空列表")
        void 空输入() {
            assertThat(ProcessParser.parse(null)).isEmpty();
            assertThat(ProcessParser.parse("")).isEmpty();
            assertThat(ProcessParser.parse("   \n  \n")).isEmpty();
        }
    }

    @Nested
    @DisplayName("ImageSectionParser：docker images 的 {{json .}}（用例 21–28）")
    class ImageSectionParserTest {

        /** ⚠️ **本机实测**的一行（`docker images --no-trunc --format '{{json .}}'`）。 */
        private static final String REAL_ROW =
                "{\"Containers\":\"1\",\"CreatedAt\":\"2026-09-14 21:01:48 +0800 CST\","
                        + "\"CreatedSince\":\"2 weeks ago\",\"Digest\":\"<none>\","
                        + "\"ID\":\"sha256:ac461fb352abc50da10a51c7d02462e9c05488f11f53f14b3ad79a8145f638a0\","
                        + "\"Repository\":\"grafana/grafana\",\"SharedSize\":\"N/A\","
                        + "\"Size\":\"1.92GB\",\"Tag\":\"latest\",\"UniqueSize\":\"N/A\"}";

        @Test
        @DisplayName("⚠️ 实测行：ID 带 sha256: 前缀，Size / CreatedSince **原样保留**")
        void 实测行() {
            List<DiscoveredImage> images = ImageSectionParser.parse(REAL_ROW);

            assertThat(images).hasSize(1);
            DiscoveredImage image = images.get(0);
            assertThat(image.imageId().value())
                    .as("⚠️ ID 带 sha256: 前缀 —— 与 docker ps 的 Image（是引用）不能混用")
                    .startsWith("sha256:");
            assertThat(image.repository()).isEqualTo("grafana/grafana");
            assertThat(image.tag()).isEqualTo("latest");
            assertThat(image.sizeText())
                    .as("⚠️ Size 是人读串，且 Docker 有 Size/SharedSize/UniqueSize 三列 —— 语义有歧义，不解析")
                    .isEqualTo("1.92GB");
            assertThat(image.createdText())
                    .as("相对时间，绝不进差异判定（它每天都在变）")
                    .isEqualTo("2 weeks ago");
        }

        @Test
        @DisplayName("⚠️⚠️ Tag 缺失 / `<none>` 时归一成字面量 `<none>`（不能变成 null）")
        void 无标签时归一() {
            // Docker 无标签时给 "<none>"（带尖括号），而 JsonSectionSupport.value
            // 会把它去掉（**其它字段希望被去掉**）—— 因此 Tag 这一处要单独归一。
            String noTag = REAL_ROW.replace("\"Tag\":\"latest\"", "\"Tag\":\"<none>\"");
            assertThat(ImageSectionParser.parse(noTag).get(0).tag()).isEqualTo("<none>");

            String missingTag = REAL_ROW.replace(",\"Tag\":\"latest\"", "");
            assertThat(ImageSectionParser.parse(missingTag).get(0).tag()).isEqualTo("<none>");
        }

        @Test
        @DisplayName("⚠️ ID 不带 sha256: 前缀 → 该行被跳过（不让整节失败）")
        void 非法id被跳过() {
            String bad = REAL_ROW.replace("sha256:ac461f", "ac461f");

            assertThat(ImageSectionParser.parse(bad)).isEmpty();
        }

        @Test
        @DisplayName("⚠️ 缺少 ID / Repository → 跳过该行；坏 JSON 行也跳过，其余保留")
        void 缺字段与坏行() {
            String content = REAL_ROW + "\n" + "{\"Tag\":\"latest\"}\n" + "这不是 JSON\n" + REAL_ROW;

            assertThat(ImageSectionParser.parse(content))
                    .as("缺 Repository 的行 + 坏 JSON 行都被跳过，两条实测行保留")
                    .hasSize(2);
        }

        @Test
        @DisplayName("空 / null → 空列表")
        void 空输入() {
            assertThat(ImageSectionParser.parse(null)).isEmpty();
            assertThat(ImageSectionParser.parse("")).isEmpty();
        }
    }

    @Nested
    @DisplayName("ComposeProjectParser：docker compose ls -a --format json（用例 29–34）")
    class ComposeProjectParserTest {

        /** ⚠️ **本机实测**的完整输出（3 个真实项目，路径已简化）。 */
        private static final String REAL_JSON =
                "[{\"Name\":\"ack-nestjs-boilerplate\",\"Status\":\"exited(1)\","
                        + "\"ConfigFiles\":\"/opt/ack/docker-compose.yml\"},"
                        + "{\"Name\":\"dify\",\"Status\":\"exited(14)\","
                        + "\"ConfigFiles\":\"/opt/dify/docker-compose.yaml,/opt/dify/docker-compose.external.yaml\"},"
                        + "{\"Name\":\"knowforge-monitoring\",\"Status\":\"exited(2)\","
                        + "\"ConfigFiles\":\"/opt/mon/docker-compose.monitoring.yaml\"}]";

        @Test
        @DisplayName("⚠️ 整个输出是**一个数组**（与其它 JSON 解析器不同）")
        void 整个输出是数组() {
            List<DiscoveredComposeProject> projects = ComposeProjectParser.parse(REAL_JSON);

            assertThat(projects).hasSize(3);
            assertThat(projects).extracting(project -> project.name().value())
                    .containsExactly("ack-nestjs-boilerplate", "dify", "knowforge-monitoring");
        }

        @Test
        @DisplayName("⚠️⚠️ Status 是**带退出码的串**（`exited(14)`），原样保留 —— 不是枚举")
        void status是带退出码的串() {
            List<DiscoveredComposeProject> projects = ComposeProjectParser.parse(REAL_JSON);

            assertThat(projects).extracting(DiscoveredComposeProject::status)
                    .containsExactly("exited(1)", "exited(14)", "exited(2)");
        }

        @Test
        @DisplayName("⚠️ ConfigFiles：单文件**不拆**（最常见的情况），多文件按逗号拆")
        void 配置文件的拆分() {
            List<DiscoveredComposeProject> projects = ComposeProjectParser.parse(REAL_JSON);

            assertThat(projects.get(0).configFiles())
                    .as("单文件不拆 —— 拆它没有收益，还可能把含逗号的路径拆坏")
                    .containsExactly("/opt/ack/docker-compose.yml");
            assertThat(projects.get(1).configFiles())
                    .as("多文件按逗号拆（「按逗号切」只在这一处发生一次）")
                    .containsExactly(
                            "/opt/dify/docker-compose.yaml",
                            "/opt/dify/docker-compose.external.yaml");
        }

        @Test
        @DisplayName("⚠️ Status 缺失 → 归一成 `unknown`（不是 null）")
        void status缺失归一() {
            String noStatus = "[{\"Name\":\"dify\",\"ConfigFiles\":\"/opt/dify/docker-compose.yml\"}]";

            assertThat(ComposeProjectParser.parse(noStatus).get(0).status()).isEqualTo("unknown");
        }

        @Test
        @DisplayName("⚠️ `[]`（不带 -a 时的真实返回）→ 空列表，**不抛错**")
        void 空数组() {
            assertThat(ComposeProjectParser.parse("[]")).isEmpty();
        }

        @Test
        @DisplayName("⚠️ 整体不是合法 JSON → 返回空（**不抛错**），由调用方判 UNPARSEABLE")
        void 坏JSON返回空() {
            assertThat(ComposeProjectParser.parse("这不是 JSON")).isEmpty();
            assertThat(ComposeProjectParser.parse(null)).isEmpty();
        }

        @Test
        @DisplayName("Name 缺失的行被跳过，其余保留")
        void 缺名字的行被跳过() {
            String content = "[{\"Status\":\"running\"},{\"Name\":\"dify\",\"Status\":\"running\"}]";

            List<DiscoveredComposeProject> projects = ComposeProjectParser.parse(content);

            assertThat(projects).hasSize(1);
            assertThat(projects.get(0).name().value()).isEqualTo("dify");
        }
    }

    @Nested
    @DisplayName("NginxConfigParser：nginx -T 的输出（用例 35–42）")
    class NginxConfigParserTest {

        /**
         * ⚠️⚠️ <strong>本组的样本是「按文档构造的」，<u>不是</u>本机实测</strong>
         * （本机没装 nginx）—— 因此 {@code NginxConfigParser} 的正确性在本阶段是
         * 「按文档实现」而不是「按实测实现」，与 {@code ContainerParser} 不是一个可信度等级。
         * <p>⚠️ 这一标注是 {@code 09-test-plan.md} §八 第 3 条**明确要求**的：
         * 把两者混在一起会让下一个人以为「nginx 也被实测过」。
         */
        private static final String SINGLE_BLOCK = """
                # configuration file /etc/nginx/conf.d/dify.conf:
                server {
                    listen 443 ssl default_server;
                    server_name dify.example.com;
                    root /var/www/dify;
                    location / {
                        proxy_pass http://127.0.0.1:5001;
                    }
                }
                """;

        @Test
        @DisplayName("⚠️⚠️ 嵌套块（location {...}）不能截断 —— 必须用**花括号计数**")
        void 嵌套块不被截断() {
            // ⚠️ 这是本组最重要的一条：用正则匹配「server {...}」会在**第一个 }** 处停下，
            //    而那是 location 块的结尾 → proxy_pass 与后面的内容全部丢失。
            List<DiscoveredNginxSite> sites = NginxConfigParser.parse(SINGLE_BLOCK);

            assertThat(sites).hasSize(1);
            DiscoveredNginxSite site = sites.get(0);
            assertThat(site.serverNames()).extracting(NginxServerName::value)
                    .containsExactly("dify.example.com");
            assertThat(site.proxyPasses())
                    .as("⚠️ proxy_pass 在**嵌套块里** —— 截断了就取不到它")
                    .containsExactly("http://127.0.0.1:5001");
            assertThat(site.rootPath()).isEqualTo("/var/www/dify");
        }

        @Test
        @DisplayName("`# configuration file …:` 行给出 configFile")
        void 配置文件行() {
            assertThat(NginxConfigParser.parse(SINGLE_BLOCK).get(0).configFile())
                    .isEqualTo("/etc/nginx/conf.d/dify.conf");
        }

        @Test
        @DisplayName("多个 server_name 全部保留；`_`（catch-all）与 `*.example.com` **都不能误拒**")
        void 多个serverName与通配符() {
            String block = """
                    server {
                        listen 80;
                        server_name _ *.example.com ~^www\\d+\\.example\\.net$;
                    }
                    """;

            List<NginxServerName> names = NginxConfigParser.parse(block).get(0).serverNames();

            assertThat(names).extracting(NginxServerName::value)
                    .containsExactly("_", "*.example.com", "~^www\\d+\\.example\\.net$");
        }

        @Test
        @DisplayName("listen 多个端口全部保留（含 `ssl` / `default_server` 后缀）")
        void 多个listen() {
            String block = """
                    server {
                        listen 80;
                        listen 443 ssl default_server;
                        server_name a.example.com;
                    }
                    """;

            assertThat(NginxConfigParser.parse(block).get(0).listenPorts())
                    .containsExactly("80", "443 ssl default_server");
        }

        @Test
        @DisplayName("多个 server 块 → 多个站点，且各自带自己的 configFile")
        void 多个块() {
            String content = """
                    # configuration file /etc/nginx/conf.d/a.conf:
                    server {
                        listen 80;
                        server_name a.example.com;
                    }
                    # configuration file /etc/nginx/conf.d/b.conf:
                    server {
                        listen 80;
                        server_name b.example.com;
                    }
                    """;

            List<DiscoveredNginxSite> sites = NginxConfigParser.parse(content);

            assertThat(sites).hasSize(2);
            assertThat(sites.get(0).configFile()).isEqualTo("/etc/nginx/conf.d/a.conf");
            assertThat(sites.get(1).configFile()).isEqualTo("/etc/nginx/conf.d/b.conf");
        }

        @Test
        @DisplayName("⚠️ 没有 server_name 的块被跳过（它没有可读的自然键）")
        void 没有serverName被跳过() {
            String content = """
                    server {
                        listen 80;
                        root /var/www;
                    }
                    """;

            assertThat(NginxConfigParser.parse(content)).isEmpty();
        }

        @Test
        @DisplayName("⚠️ siteKey 是**确定性哈希**：与 server_name / listen 的**书写顺序无关**")
        void siteKey与顺序无关() {
            String first = """
                    server {
                        listen 80;
                        server_name a.example.com b.example.com;
                    }
                    """;
            String reordered = """
                    server {
                        listen 80;
                        server_name b.example.com a.example.com;
                    }
                    """;

            String keyA = NginxConfigParser.parse(first).get(0).siteKey();
            String keyB = NginxConfigParser.parse(reordered).get(0).siteKey();

            assertThat(keyA)
                    .as("⚠️ 顺序不同必须是**同一个** siteKey —— 否则同一站点每轮发现都被算成「新增」")
                    .isEqualTo(keyB);
            assertThat(keyA).matches("^[0-9a-f]{64}$");
        }

        @Test
        @DisplayName("空 / null → 空列表")
        void 空输入() {
            assertThat(NginxConfigParser.parse(null)).isEmpty();
            assertThat(NginxConfigParser.parse("")).isEmpty();
        }
    }

    @Nested
    @DisplayName("VolumeSectionParser / NetworkSectionParser（用例 43–46）")
    class JsonSectionParsersTest {

        @Test
        @DisplayName("卷：Name 是自然键；人读字段原样保留")
        void 卷() {
            String row = "{\"Driver\":\"local\",\"Labels\":\"\",\"Links\":\"N/A\","
                    + "\"Mountpoint\":\"/var/lib/docker/volumes/dify_data/_data\","
                    + "\"Name\":\"dify_data\",\"Scope\":\"local\",\"Size\":\"N/A\"}";

            List<DiscoveredVolume> volumes = VolumeSectionParser.parse(row);

            assertThat(volumes).hasSize(1);
            assertThat(volumes.get(0).name().value()).isEqualTo("dify_data");
            assertThat(volumes.get(0).driver()).isEqualTo("local");
            assertThat(volumes.get(0).scope()).isEqualTo("local");
        }

        @Test
        @DisplayName("⚠️ 网络：自然键是 Name 而不是 ID（ID 不加 --no-trunc 时只有 12 位）")
        void 网络的自然键是名字() {
            String row = "{\"Driver\":\"bridge\",\"ID\":\"a1b2c3d4e5f6\",\"IPv6\":\"false\","
                    + "\"Internal\":\"false\",\"Labels\":\"\",\"Name\":\"dify_default\","
                    + "\"Scope\":\"local\"}";

            List<DiscoveredNetwork> networks = NetworkSectionParser.parse(row);

            assertThat(networks).hasSize(1);
            assertThat(networks.get(0).name().value()).isEqualTo("dify_default");
            assertThat(networks.get(0).driver()).isEqualTo("bridge");
            assertThat(networks.get(0).internal()).isFalse();
        }

        @Test
        @DisplayName("⚠️ 网络的 Internal 是**字符串** `\"true\"` / `\"false\"`，不是布尔")
        void 网络的internal是字符串() {
            String row = "{\"Driver\":\"bridge\",\"Internal\":\"true\",\"Name\":\"internal_net\"}";

            assertThat(NetworkSectionParser.parse(row).get(0).internal()).isTrue();
        }

        @Test
        @DisplayName("⚠️ 名字缺失的行被跳过；坏 JSON 行也跳过，其余保留")
        void 缺名字与坏行() {
            String content = "{\"Driver\":\"local\"}\n" + "坏行\n"
                    + "{\"Name\":\"vol-1\",\"Driver\":\"local\"}";

            assertThat(VolumeSectionParser.parse(content))
                    .as("第一条缺 Name、第二条不是 JSON —— 都被跳过")
                    .hasSize(1);
            assertThat(NetworkSectionParser.parse(content)).hasSize(1);
        }

        @Test
        @DisplayName("空 / null → 空列表")
        void 空输入() {
            assertThat(VolumeSectionParser.parse(null)).isEmpty();
            assertThat(NetworkSectionParser.parse("")).isEmpty();
        }
    }
}
