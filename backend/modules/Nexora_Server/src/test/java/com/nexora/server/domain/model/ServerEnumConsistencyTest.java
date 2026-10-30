package com.nexora.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.secret.SecretFormat;
import com.nexora.server.adapter.input.web.dto.CreateServerGroupRequest;
import com.nexora.server.adapter.input.web.dto.UpdateServerGroupRequest;
import com.nexora.server.adapter.output.transport.HostMetrics;
import com.nexora.server.adapter.output.transport.HostMetricsParser;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M10 的枚举守卫）。
 *
 * <h2>★★ 最值钱的一条：{@code V1003} 是一个「守卫本该拦住」的真实事故</h2>
 * <p>{@code V1000} 把密文前缀写成 {@code CHECK (encrypted_secret LIKE 'v%:')}，
 * 而 PostgreSQL 的 {@code LIKE} 是<strong>整串匹配</strong>，因此它的语义是
 * 「以 {@code v} 开头<u>且以 {@code :} 结尾</u>」——真实密文 {@code v1:<base64>}
 * 末尾是 base64 字符，<strong>永远不满足</strong>。
 * 后果是<strong>任何凭据都插不进去</strong>：创建、轮换、以及所有依赖凭据的功能
 * 全部在第一次写库时报约束违反。而它编译通过、迁移通过、读代码也像对的。
 *
 * <p>本测试的 {@code 密文前缀与 SecretFormat 一致} 一条，把
 * {@link SecretFormat#encode} 的<strong>真实产物</strong>拿去与库层正则比对，
 * 并额外证明<strong>旧写法会拒绝它</strong>——若这条守卫当初就在，
 * {@code V1003} 那个迁移根本不需要存在。
 *
 * <h2>★ 三条「形状」约束</h2>
 * <ul>
 *   <li>{@code ck_server_credential_fingerprint_by_type}：只有 {@code SSH_KEY} 有指纹；</li>
 *   <li>{@code ck_server_host_key_all_or_none}：指纹三元组同生同灭；</li>
 *   <li>{@code ck_metric_{disk,io,net}_is_array}：三个 jsonb 列必须是<strong>数组</strong>
 *       ——它们是跨模块契约（M12 要 {@code jsonb_array_elements} 展开），
 *       写成对象<strong>不会报错</strong>，只会让 M12 静默返回空数组。</li>
 * </ul>
 *
 * <h2>★ 一条「DTO 上的约束」</h2>
 * <p>{@code ck_server_group_name_length} 是 64，而聚合层用的是
 * {@link ServerName}（上限 128）——<strong>聚合层没有 64 这条</strong>。
 * 拦住它的是请求 DTO 的 {@code @Size(max = 64)}。因此本测试把
 * <strong>DTO 注解的 max 与库层 CHECK 的数字</strong>对齐：谁改了 DTO 而没改迁移
 * （或反之），这条就会红。
 *
 * <h2>⚠️ 三处「同名约束落在两张表」</h2>
 * <p>{@code ck_server_port_range} 在 {@code infra.server} 与 {@code infra.server_port}
 * 各定义一次。取「最后一次定义」只能看到后者，因此本测试用 {@link #blocks} 取<strong>全部</strong>，
 * 并断言两处<strong>内容一致</strong>——否则「服务器端口」与「监听端口」会用两套范围。
 */
class ServerEnumConsistencyTest {

    private static final String V1000 = "db/migration/server/V1000__server_identity.sql";
    private static final String V1001 = "db/migration/server/V1001__server_observation.sql";
    private static final String V1002 = "db/migration/server/V1002__server_command_log.sql";
    private static final String V1003 = "db/migration/server/V1003__fix_credential_secret_prefix_check.sql";
    private static final String V1004 = "db/migration/server/V1004__server_metric_extension.sql";

    /** 按版本升序——顺序即语义，后出现的定义覆盖先出现的。 */
    private static final List<String> MIGRATIONS = List.of(V1000, V1001, V1002, V1003, V1004);

    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");
    private static final Pattern REGEX_LITERAL = Pattern.compile("~\\*?\\s*'([^']*)'");
    private static final Pattern EQUALS_LITERAL = Pattern.compile("=\\s*'([^']*)'");
    private static final Pattern BETWEEN = Pattern.compile("BETWEEN\\s+(-?\\d+)\\s+AND\\s+(-?\\d+)");
    private static final Pattern LESS_EQUAL_INT = Pattern.compile("<=\\s*(\\d+)");
    private static final Pattern REQUIRED_COLUMN = Pattern.compile("(\\w+)\\s+IS NOT NULL");
    private static final Pattern FORBIDDEN_COLUMN = Pattern.compile("(\\w+)\\s+IS NULL");
    private static final Pattern COLUMN_WIDTH = Pattern.compile("varchar\\((\\d+)\\)");

    /** 12 字节 nonce（NIST SP 800-38D）与 16 字节认证标签——够 encode 用。 */
    private static final byte[] NONCE = new byte[SecretFormat.NONCE_LENGTH];

    private static final byte[] PAYLOAD = new byte[SecretFormat.TAG_LENGTH];

    private static final Instant NOW = Instant.parse("2026-10-30T00:00:00Z");

    /** 真实采集输出样本（取自 {@code HostMetricsParserTest}，源头是实测）。 */
    private static final String METRIC_SAMPLE = String.join("\n",
            "== loadavg ==",
            "0.42 0.38 0.31 1/234 5678",
            "== cpu ==",
            "cpu  1000 10 500 8000 200 0 50 0 0 0",
            "== disk ==",
            "/dev/sda1         41943040 12582912  27262976      32% /",
            "== net ==",
            "  eth0: 123456789  100000    0    0    0     0          0         0"
                    + " 98765432   90000    0    0    0     0       0          0",
            "== diskstats ==",
            "   8       0 sda 1291 447 424490 813 0 0 0 0 0 312 813 0 0 0 0 0 0",
            "== tcp ==",
            "37");

    // ------------------------------------------------------------ 枚举集合

    @Test
    @DisplayName("CredentialType 的取值集合 == ck_server_credential_type，且 requiresFingerprint 只对 SSH_KEY")
    void 凭据类型与库层一致() {
        assertThat(names(CredentialType.values())).isEqualTo(inList("ck_server_credential_type"));
        assertThat(inList("ck_server_credential_type"))
                .as("只有两种（02 D1：不加 SSH_CERTIFICATE）")
                .containsExactlyInAnyOrder("SSH_KEY", "PASSWORD");

        // 指纹约束里钉住的那个类型必须恰好是 requiresFingerprint() 为真的类型
        assertThat(equalsLiterals("ck_server_credential_fingerprint_by_type"))
                .as("库层写成 (type = 'SSH_KEY' AND ...) OR (type = 'PASSWORD' AND ...)")
                .isEqualTo(names(CredentialType.values()));
        Set<String> requiring = new LinkedHashSet<>();
        for (CredentialType type : CredentialType.values()) {
            if (type.requiresFingerprint()) {
                requiring.add(type.name());
            }
        }
        assertThat(requiring).containsExactly("SSH_KEY");
    }

    @Test
    @DisplayName("CredentialStatus 的取值集合 == ck_server_credential_status（两态）")
    void 凭据状态与库层一致() {
        assertThat(names(CredentialStatus.values())).isEqualTo(inList("ck_server_credential_status"));
        assertThat(inList("ck_server_credential_status"))
                .containsExactlyInAnyOrder("ACTIVE", "RETIRED");
        assertThat(CredentialStatus.RETIRED.isTerminal()).isTrue();
        assertThat(CredentialStatus.ACTIVE.isTerminal()).isFalse();
        assertThat(CredentialStatus.ACTIVE.isUsable()).isTrue();
        assertThat(CredentialStatus.RETIRED.isUsable()).isFalse();
    }

    @Test
    @DisplayName("ServerEnvironment 的取值集合 == ck_server_environment，且 isProduction 只对 PROD")
    void 服务器环境与库层一致() {
        assertThat(names(ServerEnvironment.values())).isEqualTo(inList("ck_server_environment"));
        assertThat(inList("ck_server_environment"))
                .containsExactlyInAnyOrder("DEV", "STAGING", "PROD");
        assertThat(ServerEnvironment.PROD.isProduction()).isTrue();
        assertThat(ServerEnvironment.DEV.isProduction()).isFalse();
        assertThat(ServerEnvironment.STAGING.isProduction()).isFalse();
    }

    @Test
    @DisplayName("OnlineStatus 的取值集合 == ck_server_online_status，且 isProbed 只排除 UNKNOWN")
    void 在线状态与库层一致() {
        assertThat(names(OnlineStatus.values())).isEqualTo(inList("ck_server_online_status"));
        assertThat(inList("ck_server_online_status"))
                .as("三态：UNKNOWN 是「从未探测」，与 OFFLINE（探测过但不可达）不是一回事")
                .containsExactlyInAnyOrder("ONLINE", "OFFLINE", "UNKNOWN");

        Set<String> probed = new LinkedHashSet<>();
        for (OnlineStatus status : OnlineStatus.values()) {
            if (status.isProbed()) {
                probed.add(status.name());
            }
        }
        Set<String> notProbed = new LinkedHashSet<>(names(OnlineStatus.values()));
        notProbed.removeAll(probed);
        assertThat(notProbed).containsExactly("UNKNOWN");
    }

    // ------------------------------------------------------------ ★★ 密文前缀

    @Test
    @DisplayName("★★ 密文前缀与 SecretFormat 一致：V1003 那个「凭据功能从交付起就是坏的」事故")
    void 密文前缀与密钥格式一致() {
        String block = latestBlock("ck_server_credential_secret_prefix");
        assertThat(block)
                .as("必须取 V1003 重建后的定义（V1000 的 LIKE 'v%%:' 是坏的）")
                .doesNotContain("LIKE")
                .contains("^v[0-9]+:");
        Pattern db = Pattern.compile(regexLiteral("ck_server_credential_secret_prefix"));

        // ① 真实产物必须被库层接受
        String ciphertext = SecretFormat.encode("v1", NONCE, PAYLOAD);
        assertThat(ciphertext).startsWith("v1:");
        assertThat(db.matcher(ciphertext).find())
                .as("SecretFormat.encode 的产物 %s 必须被库层正则 %s 接受——否则任何凭据都插不进去",
                        ciphertext, db.pattern())
                .isTrue();

        // ② 旧写法会拒绝它 —— 这条断言把 V1003 的成因钉死，防止有人把判定改回 LIKE
        assertThat(ciphertext.endsWith(":"))
                .as("真实密文末尾是 base64 字符，因此 LIKE 'v%%:' 必然为假")
                .isFalse();

        // ③ 密钥版本的形状两侧一致（`v` + 一位以上数字）
        for (String version : List.of("v1", "v10", "v0", "v", "v1a", "V1", "1", "v-1", "")) {
            boolean dbAccepts = db.matcher(version + ":" + "AAAA").find();
            boolean domainAccepts = accepts(() -> SecretFormat.encode(version, NONCE, PAYLOAD));
            assertThat(domainAccepts)
                    .as(
                            "密钥版本 \"%s\"：库层判定 %s，SecretFormat 判定 %s。"
                                    + "领域层放行而库层拒绝 = 凭据写不进去（500）",
                            version, dbAccepts, domainAccepts)
                    .isEqualTo(dbAccepts);
        }
    }

    @Test
    @DisplayName("★ 指纹按类型双向：只有 SSH_KEY 有指纹，PASSWORD 必须没有")
    void 指纹与凭据类型一致() {
        assertThat(assertAllOrNone("ck_server_credential_fingerprint_by_type", "fingerprint"))
                .as("库层写成 (type = 'SSH_KEY' AND fingerprint IS NOT NULL) OR (... IS NULL)")
                .isTrue();

        String ciphertext = SecretFormat.encode("v1", NONCE, PAYLOAD);
        // 正向：SSH_KEY 有指纹 → 接受
        assertThatCode(() -> 凭据(CredentialType.SSH_KEY, ciphertext, "SHA256:abc"))
                .doesNotThrowAnyException();
        // 反向：SSH_KEY 没有指纹 → 库层要求非空
        assertThatThrownBy(() -> 凭据(CredentialType.SSH_KEY, ciphertext, null))
                .isInstanceOf(NexoraException.class);
        // 反向：PASSWORD 带指纹 → 库层要求为空
        assertThatThrownBy(() -> 凭据(CredentialType.PASSWORD, ciphertext, "SHA256:abc"))
                .isInstanceOf(NexoraException.class);
        // 正向：PASSWORD 没有指纹 → 接受
        assertThatCode(() -> 凭据(CredentialType.PASSWORD, ciphertext, null))
                .doesNotThrowAnyException();
    }

    // ------------------------------------------------------------ 端口

    @Test
    @DisplayName("★ ck_server_port_range 落在两张表上，两处定义必须一致且 == SshPort 的 1–65535")
    void 端口范围与库层一致() {
        List<String> blocks = blocks("ck_server_port_range");
        assertThat(blocks)
                .as("infra.server 与 infra.server_port 各定义一次同名约束")
                .hasSize(2);
        // ⚠️ 不能直接比原始块：块会一直截到下一个 "CONSTRAINT "，
        // 因此第二块会带上后面那一大段注释。比**判定本身**才是对的。
        for (String block : blocks) {
            assertThat(block)
                    .as("两处必须同范围——否则「服务器端口」与「监听端口」用两套判据")
                    .contains("port BETWEEN 1 AND 65535");
        }

        int[] bounds = betweenBounds("ck_server_port_range");
        assertThat(bounds[0]).isEqualTo(1);
        assertThat(bounds[1]).isEqualTo(65535);

        assertThatCode(() -> new SshPort(bounds[0])).doesNotThrowAnyException();
        assertThatCode(() -> new SshPort(bounds[1])).doesNotThrowAnyException();
        assertThatThrownBy(() -> new SshPort(bounds[0] - 1)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new SshPort(bounds[1] + 1)).isInstanceOf(NexoraException.class);
    }

    // ------------------------------------------------------------ SSH 用户

    @Test
    @DisplayName("★ SSH 用户名：不以 - 开头（防参数注入）且 ≤ 64")
    void ssh用户名与库层一致() {
        String block = latestBlock("ck_server_ssh_user_no_dash_prefix");
        assertThat(block)
                .as("库层用 ~ '^-' 前缀匹配（~ 是包含匹配，但正则自带 ^ 锚点）")
                .contains("'^-'");

        int limit = lessEqualInt("ck_server_ssh_user_length");
        assertThat(limit).isEqualTo(64);

        // 值对象是**归一后**校验的（trim 之后），库层看到的是归一后的值
        assertThat(new SshUser("  deploy  ").value()).isEqualTo("deploy");
        for (String probe : List.of("deploy", "root", "svc_1", "-oProxyCommand=evil", "-", "a")) {
            boolean dbAccepts = !probe.startsWith("-") && !probe.isBlank();
            assertThat(accepts(() -> new SshUser(probe)))
                    .as("SSH 用户名 \"%s\"：库层判定 %s", probe, dbAccepts)
                    .isEqualTo(dbAccepts);
        }
        assertThatThrownBy(() -> new SshUser("a".repeat(limit + 1)))
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> new SshUser("a".repeat(limit))).doesNotThrowAnyException();
    }

    // ------------------------------------------------------------ 名称长度

    @Test
    @DisplayName("★ 四处名称长度：分组/标签/凭据 64、服务器 128，与值对象上限一一对应")
    void 名称长度与库层一致() {
        assertThat(lessEqualInt("ck_server_group_name_length")).isEqualTo(64);
        assertThat(lessEqualInt("ck_server_tag_name_length")).isEqualTo(64);
        assertThat(lessEqualInt("ck_server_credential_name_length")).isEqualTo(64);
        assertThat(lessEqualInt("ck_server_name_length")).isEqualTo(128);

        assertThatThrownBy(() -> new CredentialName("a".repeat(65)))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new ServerName("a".repeat(129)))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new ServerTag(1L, "a".repeat(65), null, 0))
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> new CredentialName("a".repeat(64))).doesNotThrowAnyException();
        assertThatCode(() -> new ServerName("a".repeat(128))).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ DTO 上的 @Size 必须与库层 CHECK 的数字一致（聚合层没有分组名 64 这条）")
    void 请求体的长度约束与库层一致() {
        int groupNameLimit = lessEqualInt("ck_server_group_name_length");
        assertThat(sizeMaxOn(CreateServerGroupRequest.class, "name"))
                .as("创建分组：聚合层用的是 ServerName（128），只有 DTO 拦 64")
                .isEqualTo(groupNameLimit);
        assertThat(sizeMaxOn(UpdateServerGroupRequest.class, "name"))
                .as("更新分组同理")
                .isEqualTo(groupNameLimit);

        // 描述列宽：分组 500、服务器 2000
        assertThat(sizeMaxOn(CreateServerGroupRequest.class, "description")).isEqualTo(500);
        assertThat(columnWidth("infra.server_group", "description")).isEqualTo(500);
        int serverDescriptionLimit = columnWidth("infra.server", "description");
        assertThat(serverDescriptionLimit).isEqualTo(2000);
        assertThatThrownBy(() -> 服务器(serverDescriptionLimit + 1))
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> 服务器(serverDescriptionLimit)).doesNotThrowAnyException();

        // 这条断言是本用例存在的理由：聚合层**没有**分组名长度校验
        assertThatCode(() -> new ServerGroup(
                1L, new ServerName("a".repeat(groupNameLimit + 1)), null, 0))
                .as("若这里开始抛，说明有人给聚合层补了校验——请把本断言改成「抛」并删掉这条注释")
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("HostAddress 长度 ≤ 253，与 ck_server_host_length 一致")
    void 主机地址长度与库层一致() {
        int limit = lessEqualInt("ck_server_host_length");
        assertThat(limit).isEqualTo(253);
        assertThat(latestBlock("ck_server_host_not_blank")).contains("btrim(host)");

        // ⚠️ 边界必须**两侧**都测：只测「超限被拒」时，把领域层上限收窄
        //    （253→250）仍然全绿——而那是「合法输入被 400」的反向漂移。
        assertThatCode(() -> new HostAddress(点分主机名(limit)))
                .as("恰好 %d 字符的合法主机名必须被接受（库层放行它）", limit)
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> new HostAddress(点分主机名(limit + 1)))
                .isInstanceOf(NexoraException.class);

        assertThatThrownBy(() -> new HostAddress("   ")).isInstanceOf(NexoraException.class);
        assertThatCode(() -> new HostAddress("10.0.0.1")).doesNotThrowAnyException();
        assertThatCode(() -> new HostAddress("prod-web-01.example.com"))
                .doesNotThrowAnyException();
    }

    // ------------------------------------------------------------ 标签颜色

    @Test
    @DisplayName("★ ServerTag 颜色正则与 ck_server_tag_color_format 逐串一致（#RGB 与 #RRGGBB 都收）")
    void 标签颜色与库层一致() {
        Pattern db = regexOf("ck_server_tag_color_format");
        assertProbesAgree(
                "ck_server_tag_color_format",
                db,
                value -> accepts(() -> new ServerTag(1L, "prod", value, 0)),
                List.of(
                        "#fff",
                        "#FFF",
                        "#1a2b3c",
                        "#1A2B3C",
                        // 位数不对
                        "#ff",
                        "#ffff",
                        "#fffffff",
                        // 缺 #
                        "fff",
                        "1a2b3c",
                        // 非十六进制
                        "#ggg",
                        "red"));

        // 空白被归一为 null（库层放行 NULL），因此不能把 "" 放进探针列表——
        // 那会得到「领域放行、库层拒绝」的假红，实际写进列的是 NULL。
        assertThat(new ServerTag(1L, "prod", "   ", 0).color()).isNull();
        assertThat(new ServerTag(1L, "prod", "#fff", 0).color()).isEqualTo("#fff");
    }

    // ------------------------------------------------------------ 主机密钥

    @Test
    @DisplayName("★ 主机密钥三元组同生同灭，与 ck_server_host_key_all_or_none 一致")
    void 主机密钥三元组与库层一致() {
        List<String> required = new ArrayList<>();
        List<String> forbidden = new ArrayList<>();
        Matcher req = REQUIRED_COLUMN.matcher(latestBlock("ck_server_host_key_all_or_none"));
        while (req.find()) {
            required.add(req.group(1));
        }
        Matcher forb = FORBIDDEN_COLUMN.matcher(latestBlock("ck_server_host_key_all_or_none"));
        while (forb.find()) {
            forbidden.add(forb.group(1));
        }
        assertThat(required)
                .as("「全有」分支要求三列都非空")
                .containsExactlyInAnyOrder(
                        "host_key_algorithm", "host_key_sha256", "host_key_first_seen_at");
        assertThat(forbidden)
                .as("「全无」分支要求三列都为空——同一组列，因此是 all-or-none 而不是各自独立")
                .containsExactlyInAnyOrderElementsOf(required);

        // 值对象把「三个都在」变成类型约束：任一为空即构造失败，因此「半个指纹」不可表示
        assertThatThrownBy(() -> new HostKeyFingerprint("ssh-ed25519", null, NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new HostKeyFingerprint(null, "abc", NOW))
                .isInstanceOf(NexoraException.class);

        // 聚合的还原路径：三值不齐就当作「没有指纹」，因此写回时三列一起为 NULL
        assertThat(服务器(null, null, null).hostKey()).isNull();
        assertThat(服务器("ssh-ed25519", VALID_FINGERPRINT, null).hostKey())
                .as("有算法与指纹但没有首次见到时间 = 半个指纹，库层会拒绝；聚合层当作「没有」")
                .isNull();
        assertThat(服务器("ssh-ed25519", null, NOW).hostKey()).isNull();
        assertThat(服务器("ssh-ed25519", VALID_FINGERPRINT, NOW).hostKey()).isNotNull();
    }

    // ------------------------------------------------------------ 命令日志

    @Test
    @DisplayName("CommandText.sha256() 与 ck_command_log_sha256_format 一致（64 位小写十六进制）")
    void 命令哈希与库层一致() {
        Pattern db = regexOf("ck_command_log_sha256_format");
        assertThat(columnWidth("infra.server_command_log", "command_sha256"))
                .as("定长 char(64)：SHA-256 的十六进制恒为 64 字符，长度 63 只能是数据损坏")
                .isEqualTo(64);
        assertThat(db.pattern()).isEqualTo("^[0-9a-f]{64}$");

        // CommandText 拒绝空白命令，因此探针里不放 "" 与 "   "
        for (String command : List.of("uptime", "ls -l /var/log", "中文命令", "a".repeat(1000))) {
            String hash = new CommandText(command).sha256();
            assertThat(db.matcher(hash).matches())
                    .as("命令 %s 的哈希 %s 必须匹配 %s", command, hash, db.pattern())
                    .isTrue();
            assertThat(hash).hasSize(64);
        }
    }

    @Test
    @DisplayName("CommandText.digest() 非空且 ≤ 128，与 ck_command_log_digest_not_blank 一致")
    void 命令摘要与库层一致() {
        assertThat(columnWidth("infra.server_command_log", "command_digest")).isEqualTo(128);
        assertThat(latestBlock("ck_command_log_digest_not_blank")).contains("btrim(command_digest)");

        for (String command : List.of("uptime", "a".repeat(1000), "mysql -pS3cret db")) {
            String digest = new CommandText(command).digest();
            assertThat(digest)
                    .as("摘要不能为空（库层 btrim <> ''）")
                    .isNotBlank();
            assertThat(digest.length())
                    .as("摘要长度必须 ≤ 128（库层 varchar(128)）")
                    .isLessThanOrEqualTo(128);
        }

        // ⚠️ 摘要不是安全边界，但它必须真的遮住最常见的凭据形态
        assertThat(new CommandText("mysql -uroot -pS3cret db").digest())
                .doesNotContain("S3cret");
    }

    // ------------------------------------------------------------ 指标

    @Test
    @DisplayName("★ 三个 jsonb 列必须是 JSON 数组，与 ck_metric_{disk,io,net}_is_array 一致")
    void 指标数组形状与库层一致() {
        for (String constraint : List.of(
                "ck_metric_disk_is_array", "ck_metric_io_is_array", "ck_metric_net_is_array")) {
            assertThat(latestBlock(constraint))
                    .as("%s 必须用 jsonb_typeof（immutable，可用于 CHECK）", constraint)
                    .contains("jsonb_typeof")
                    .contains("'array'");
        }

        // 真实产物：心跳任务用 writeValueAsString(List) 序列化这三列。
        // 一旦有人改成写对象，库里会静默存下一个对象，而 M12 的 jsonb_array_elements
        // 会返回空数组、两边都不报错。
        JsonMapper mapper = JsonMapper.builder().build();
        HostMetrics metrics = HostMetricsParser.parse(METRIC_SAMPLE);
        for (String json : List.of(
                mapper.writeValueAsString(metrics.disks()),
                mapper.writeValueAsString(metrics.diskIo()),
                mapper.writeValueAsString(metrics.networks()))) {
            assertThat(mapper.readTree(json).isArray())
                    .as("序列化结果必须是 JSON 数组：%s", json)
                    .isTrue();
        }
    }

    @Test
    @DisplayName("★ 指标数值范围：CPU 0–100 与解析器一致；运行中 ≤ 总数是库层独有的跨列约束")
    void 指标数值范围与库层一致() {
        int[] cpu = betweenBounds("ck_metric_cpu_range");
        assertThat(cpu[0]).isZero();
        assertThat(cpu[1]).isEqualTo(100);

        HostMetrics metrics = HostMetricsParser.parse(METRIC_SAMPLE);
        assertThat(metrics.cpuUsagePct())
                .as("解析器把 idle+iowait 都算空闲，因此结果必然落在 0–100；"
                        + "若改成「各核相加」就会超 100 而被库层拒绝（500）")
                .isBetween(java.math.BigDecimal.ZERO, java.math.BigDecimal.valueOf(100));
        assertThat(metrics.procRunning()).isLessThanOrEqualTo(metrics.procTotal());

        // ⚠️ ck_metric_proc_running_le_total 是**跨列**约束，领域层没有对应校验。
        // 这不是遗漏：库层那条约束的存在意义就是「解析器把两个字段取反时大声报错」，
        // 领域层补一条会把这种解析器缺陷静默吞掉。如实登记为「库层独有」。
        assertThat(latestBlock("ck_metric_proc_running_le_total"))
                .contains("proc_running <= proc_total");
    }

    // ------------------------------------------------------------ 租户正数

    @Test
    @DisplayName("六处 *_tenant_positive 与领域层的 tenantId > 0 同向")
    void 租户正数与领域层一致() {
        List<String> constraints = List.of(
                "ck_server_group_tenant_positive",
                "ck_server_tag_tenant_positive",
                "ck_server_credential_tenant_positive",
                "ck_server_tenant_positive",
                "ck_tag_link_tenant_positive",
                "ck_server_port_tenant_positive",
                "ck_metric_tenant_positive",
                "ck_command_log_tenant_positive");
        for (String constraint : constraints) {
            assertThat(latestBlock(constraint))
                    .as("%s 必须是 tenant_id > 0（无 DEFAULT 0：漏带租户应直接插入失败）", constraint)
                    .contains("tenant_id > 0");
        }

        // 领域层：四个聚合都拒绝非正数租户
        assertThatThrownBy(() -> new ServerGroup(0L, new ServerName("g"), null, 0))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new ServerTag(0L, "t", null, 0))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new ServerCredential(
                0L, new CredentialName("c"), CredentialType.PASSWORD,
                SecretFormat.encode("v1", NONCE, PAYLOAD), "v1", null))
                .isInstanceOf(NexoraException.class);
    }

    // ------------------------------------------------------------ 夹具

    private static ServerCredential 凭据(
            CredentialType type, String encryptedSecret, String fingerprint) {
        return new ServerCredential(
                1L, new CredentialName("deploy"), type, encryptedSecret, "v1", fingerprint);
    }

    private static Server 服务器(String hostKeyAlg, String hostKeySha, Instant hostKeySeen) {
        return Server.restore(
                null, 1L, "web-01", "10.0.0.1", 22, "deploy",
                null, null, "DEV", null, "UNKNOWN", null,
                hostKeyAlg, hostKeySha, hostKeySeen,
                null, 0L, NOW, NOW, null, "tester", "tester");
    }

    /** 43 个 'A' 是 32 字节全零的 Base64（去掉 '=' 填充）——合法的 SHA-256 指纹。 */
    private static final String VALID_FINGERPRINT = "A".repeat(43);

    /**
     * 造一个「形状合法且恰好 length 字符」的点分主机名。
     *
     * <p>不能用 {@code "a".repeat(n)}：那是单个 253 字符的标签，违反「标签 ≤ 63」，
     * 会因<strong>另一个原因</strong>被拒绝，从而把长度边界测成假绿。
     *
     * @param length 目标长度
     * @return 点分主机名
     */
    private static String 点分主机名(int length) {
        StringBuilder host = new StringBuilder(length);
        while (host.length() < length) {
            if (!host.isEmpty()) {
                host.append('.');
            }
            int label = Math.min(63, length - host.length());
            host.append("a".repeat(label));
        }
        return host.toString();
    }

    private static Server 服务器(int descriptionLength) {
        return new Server(
                1L, new ServerName("web-01"), new HostAddress("10.0.0.1"), new SshPort(22),
                new SshUser("deploy"), ServerEnvironment.DEV, "a".repeat(descriptionLength));
    }

    // ------------------------------------------------------------ 解析

    /**
     * 断言某个形状约束是「同一列既出现 required 又出现 forbidden」的 all-or-none 形态。
     *
     * @param constraintName 约束名
     * @param column         被约束的列
     * @return 形态成立时返回 {@code true}
     */
    private static boolean assertAllOrNone(String constraintName, String column) {
        String block = latestBlock(constraintName);
        Matcher req = REQUIRED_COLUMN.matcher(block);
        Matcher forb = FORBIDDEN_COLUMN.matcher(block);
        boolean required = false;
        while (req.find()) {
            required |= req.group(1).equals(column);
        }
        boolean forbidden = false;
        while (forb.find()) {
            forbidden |= forb.group(1).equals(column);
        }
        return required && forbidden;
    }

    /**
     * 取某个 {@code @Size} 注解的 {@code max}（先看 record 访问器，再看字段）。
     *
     * @param type      请求 DTO 类型
     * @param component 组件名
     * @return {@code max} 值
     */
    private static int sizeMaxOn(Class<?> type, String component) {
        for (RecordComponent candidate : type.getRecordComponents()) {
            if (!candidate.getName().equals(component)) {
                continue;
            }
            Size size = candidate.getAccessor().getAnnotation(Size.class);
            assertThat(size)
                    .as("%s.%s 上必须有 @Size", type.getSimpleName(), component)
                    .isNotNull();
            return size.max();
        }
        throw new AssertionError(type.getSimpleName() + " 没有组件 " + component);
    }

    /**
     * 取某表某列的 {@code varchar(n)} 宽度。
     *
     * @param table  表名（含 schema）
     * @param column 列名
     * @return 宽度
     */
    private static int columnWidth(String table, String column) {
        String sql = read(V1000) + read(V1001) + read(V1002);
        int tableStart = sql.indexOf("CREATE TABLE " + table + " (");
        assertThat(tableStart).as("找不到建表语句 %s", table).isNotNegative();
        int tableEnd = sql.indexOf("CREATE TABLE ", tableStart + 1);
        String ddl = tableEnd < 0 ? sql.substring(tableStart) : sql.substring(tableStart, tableEnd);

        Matcher matcher = Pattern.compile("\\b" + Pattern.quote(column) + "\\s+(varchar|char)\\((\\d+)\\)")
                .matcher(ddl);
        assertThat(matcher.find())
                .as("%s.%s 不是定长/变长字符串列", table, column)
                .isTrue();
        return Integer.parseInt(matcher.group(2));
    }

    /**
     * 逐个探针断言「领域层判定 == 库层正则判定」。
     *
     * @param constraintName 约束名
     * @param db             库层正则（自带 {@code ^...$}）
     * @param domain         领域层判定
     * @param probes         探针
     */
    private static void assertProbesAgree(
            String constraintName,
            Pattern db,
            Function<String, Boolean> domain,
            List<String> probes) {
        for (String probe : probes) {
            boolean dbAccepts = db.matcher(probe).matches();
            assertThat(domain.apply(probe))
                    .as(
                            "%s：\"%s\" 领域层与库层判定不一致（库层正则 %s）。"
                                    + "领域层放行而库层拒绝 = 用户看到 500；反之 = 合法输入被 400",
                            constraintName, probe, db.pattern())
                    .isEqualTo(dbAccepts);
        }
    }

    /**
     * 执行一次构造，返回是否被接受。
     *
     * @param construction 构造动作
     * @return 构造成功返回 {@code true}
     */
    private static boolean accepts(Runnable construction) {
        try {
            construction.run();
            return true;
        } catch (NexoraException e) {
            return false;
        }
    }

    private static Set<String> inList(String constraintName) {
        Matcher list = IN_LIST.matcher(latestBlock(constraintName));
        assertThat(list.find()).as("%s 不是 IN (...) 形态", constraintName).isTrue();
        Matcher quoted = QUOTED.matcher(list.group(1));
        Set<String> values = new LinkedHashSet<>();
        while (quoted.find()) {
            values.add(quoted.group(1));
        }
        assertThat(values).as("%s 的 IN 列表解析为空", constraintName).isNotEmpty();
        return values;
    }

    private static Set<String> equalsLiterals(String constraintName) {
        Matcher matcher = EQUALS_LITERAL.matcher(latestBlock(constraintName));
        Set<String> values = new LinkedHashSet<>();
        while (matcher.find()) {
            values.add(matcher.group(1));
        }
        assertThat(values).as("%s 里没有 = 'XXX' 形态", constraintName).isNotEmpty();
        return values;
    }

    private static String regexLiteral(String constraintName) {
        Matcher literal = REGEX_LITERAL.matcher(latestBlock(constraintName));
        assertThat(literal.find())
                .as("%s 不是「列 ~ '正则'」形态", constraintName)
                .isTrue();
        return literal.group(1);
    }

    private static Pattern regexOf(String constraintName) {
        String regex = regexLiteral(constraintName);
        assertThat(regex)
                .as("%s 的正则必须自带锚点，否则 ~ 会变成包含匹配", constraintName)
                .startsWith("^")
                .endsWith("$");
        return Pattern.compile(regex);
    }

    private static int[] betweenBounds(String constraintName) {
        Matcher matcher = BETWEEN.matcher(latestBlock(constraintName));
        assertThat(matcher.find())
                .as("%s 不是 BETWEEN a AND b 形态", constraintName)
                .isTrue();
        return new int[] {
            Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2))
        };
    }

    private static int lessEqualInt(String constraintName) {
        Matcher matcher = LESS_EQUAL_INT.matcher(latestBlock(constraintName));
        assertThat(matcher.find())
                .as("%s 里没有 <= N 形态", constraintName)
                .isTrue();
        return Integer.parseInt(matcher.group(1));
    }

    /**
     * 截取某个约束<strong>最后一次定义</strong>的语句块。
     *
     * <p>⚠️ 约束名还会出现在 {@code DROP CONSTRAINT} 与 {@code COMMENT ON CONSTRAINT} 里
     * （{@code V1003} 两种都有）。若不排除它们，「最后一次出现」会落到
     * {@code COMMENT ON CONSTRAINT} 上，取到的块里根本没有 {@code CHECK}。
     *
     * @param constraintName 约束名
     * @return 约束片段
     */
    private static String latestBlock(String constraintName) {
        List<String> found = blocks(constraintName);
        assertThat(found).as("所有迁移里都找不到约束 %s", constraintName).isNotEmpty();
        return found.get(found.size() - 1);
    }

    /**
     * 取某个约束名的<strong>全部</strong>定义块（同名约束可能落在多张表上）。
     *
     * @param constraintName 约束名
     * @return 按出现顺序的块列表
     */
    private static List<String> blocks(String constraintName) {
        Pattern marker =
                Pattern.compile(
                        "(?<!ON\\s)(?<!DROP\\s)CONSTRAINT\\s+"
                                + Pattern.quote(constraintName) + "\\b");
        List<String> found = new ArrayList<>();
        for (String migration : MIGRATIONS) {
            String sql = read(migration);
            Matcher matcher = marker.matcher(sql);
            while (matcher.find()) {
                int start = matcher.start();
                int next = sql.indexOf("CONSTRAINT ", start + 1);
                found.add(next < 0 ? sql.substring(start) : sql.substring(start, next));
            }
        }
        return found;
    }

    private static String read(String resource) {
        try (InputStream in =
                ServerEnumConsistencyTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertThat(in).as("测试类路径上找不到 %s", resource).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static <E extends Enum<E>> Set<String> names(E[] values) {
        return Arrays.stream(values)
                .map(Enum::name)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
