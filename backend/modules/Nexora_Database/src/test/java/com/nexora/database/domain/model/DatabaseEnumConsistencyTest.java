package com.nexora.database.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.domain.service.ReadOnlySqlValidator;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M17 的枚举守卫）。
 *
 * <h2>★★ 最值钱的一条：密文前缀必须是<strong>正则</strong>，不是 {@code LIKE}</h2>
 * <p>M10 的 {@code V1000} 曾写 {@code CHECK (encrypted_secret LIKE 'v%:')}。PG 的 {@code LIKE}
 * 是<strong>整串匹配</strong>，因此它的语义是「以 {@code v} 开头<strong>且以 {@code :} 结尾</strong>」——
 * 真实密文 {@code v1:<base64>} 末尾是 base64 字符，<strong>永远不满足</strong> ⇒
 * <strong>任何凭据都插不进去</strong>，凭据功能从交付起就是坏的。
 *
 * <p>本模块写成 {@code ~ '^v[0-9]+:'}（{@code V1700} 的注释把这段历史写在了约束旁边）。
 * 本测试因此：① 断言块里<strong>不含</strong> {@code LIKE}；② 把正则解析出来，
 * 用<strong>真实密文</strong>与<strong>明文</strong>分别探测；③ 断言领域层的
 * {@code DatabaseCredential} 同样拒绝明文。
 *
 * <h2>★ 第二值钱：查询历史的形状是<strong>三分支</strong>的条件约束</h2>
 * <p>{@code ck_database_query_history_status_shape} 把 5 个状态分成三组：
 * {@code REJECTED}（必有规则号、必无计数）/ {@code SUCCEEDED+TRUNCATED}（必无规则号、必有行数与耗时）/
 * {@code TIMEOUT+FAILED}（必无规则号、必无行数，<strong>耗时可有</strong>）。
 *
 * <p>漂移的后果<strong>不是报错</strong>：少一条 {@code IS NULL} 会让「成功的查询带着被拒规则号」
 * 这种矛盾行写进去，而界面照常渲染 —— 用户看到的「被拒原因」与「成功」同时成立。
 *
 * <h2>⚠️ 两处「库层单侧」，如实登记</h2>
 * <p>{@code tenant_id > 0} 与 {@code version >= 0} <strong>只在库层</strong>：租户来自上下文、
 * version 由仓储维护，请求体里都没有它们 ⇒ {@code 0} 不可达（同 M14 的判据）。
 * 本测试用 {@code accepts(...) == true} 把「领域层不校验」这个<strong>现状</strong>钉住。
 */
class DatabaseEnumConsistencyTest {

    private static final String V1700 = "db/migration/database/V1700__database_core.sql";

    /** 按版本升序——顺序即语义，后出现的定义覆盖先出现的。 */
    private static final List<String> MIGRATIONS = List.of(V1700);

    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");
    private static final Pattern REGEX_LITERAL = Pattern.compile("~\\*?\\s*'([^']*)'");
    private static final Pattern BETWEEN_INT = Pattern.compile("BETWEEN\\s+(\\d+)\\s+AND\\s+(\\d+)");
    private static final Pattern LESS_EQUAL_INT = Pattern.compile("<=\\s*(\\d+)");
    private static final Pattern NOT_NULL_COLUMN = Pattern.compile("(\\w+)\\s+IS NOT NULL");
    private static final Pattern NULL_COLUMN = Pattern.compile("(\\w+)\\s+IS NULL");

    /** 三分支约束的状态锚点：{@code status = 'X'} 或 {@code status IN ('X','Y')}。 */
    private static final Pattern STATUS_EQUALS = Pattern.compile("status = '([A-Z]+)'");
    private static final Pattern STATUS_IN = Pattern.compile("status IN \\(([^)]*)\\)");

    /** 形状约束涉及的列。 */
    private static final List<String> HISTORY_SHAPE_COLUMNS =
            List.of("violation_rule", "row_count", "elapsed_millis");

    private static final Instant NOW = Instant.parse("2026-10-30T00:00:00Z");

    // ──────────────────────────────────────────────── 连接

    @Test
    @DisplayName("★ 连接家族与库层一致：ck_database_connection_kind == DatabaseKind，默认端口落在合法区间")
    void 连接家族与库层一致() {
        assertThat(names(DatabaseKind.values())).isEqualTo(inList("ck_database_connection_kind"));
        assertThat(inList("ck_database_connection_kind"))
                .containsExactlyInAnyOrder("POSTGRESQL", "MYSQL");

        // 默认端口必须落在库层 port 约束的区间里（否则「不填端口」会造出一条插不进去的行）
        Matcher port = BETWEEN_INT.matcher(latestBlock("ck_database_connection_port"));
        assertThat(port.find()).isTrue();
        int minPort = Integer.parseInt(port.group(1));
        int maxPort = Integer.parseInt(port.group(2));
        assertThat(minPort).isEqualTo(1);
        assertThat(maxPort).isEqualTo(65535);
        for (DatabaseKind kind : DatabaseKind.values()) {
            assertThat(kind.defaultPort()).isBetween(minPort, maxPort);
        }
        assertThat(DatabaseKind.POSTGRESQL.defaultPort()).isEqualTo(5432);
        assertThat(DatabaseKind.MYSQL.defaultPort()).isEqualTo(3306);
    }

    @Test
    @DisplayName("★ 连接状态与库层一致：ck_database_connection_status == ConnectionStatus")
    void 连接状态与库层一致() {
        assertThat(names(ConnectionStatus.values()))
                .isEqualTo(inList("ck_database_connection_status"));
        assertThat(inList("ck_database_connection_status"))
                .containsExactlyInAnyOrder("ENABLED", "DISABLED");
        assertThat(连接().status()).isEqualTo(ConnectionStatus.ENABLED);
    }

    @Test
    @DisplayName("★ 端口两侧边界：1 与 65535 接受，0 与 65536 拒绝")
    void 端口两侧边界() {
        assertThatCode(() -> new PortNumber(1)).doesNotThrowAnyException();
        assertThatCode(() -> new PortNumber(65535)).doesNotThrowAnyException();
        assertThatThrownBy(() -> new PortNumber(0)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new PortNumber(65536)).isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 连接名：非空白 + 列宽 64 + 控制字符；两侧边界都测")
    void 连接名形状与库层一致() {
        assertThat(latestBlock("ck_database_connection_name_not_blank"))
                .contains("btrim(name) <> ''");
        assertThat(lessEqualInt("ck_database_connection_name_length")).isEqualTo(64);
        assertThat(columnWidth("infra.database_connection", "name")).isEqualTo(64);

        assertThatCode(() -> new ConnectionName("a".repeat(64))).doesNotThrowAnyException();
        assertThatThrownBy(() -> new ConnectionName("a".repeat(65)))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new ConnectionName("   ")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new ConnectionName("a\u0001b"))
                .as("控制字符会进日志与审计——库层 btrim 拦不住它")
                .isInstanceOf(NexoraException.class);
        assertThat(new ConnectionName("  生产库  ").value())
                .as("trim 之后才是库层看到的值")
                .isEqualTo("生产库");
    }

    @Test
    @DisplayName("★ 主机名注入面：? / / / 空白必须拒（领域层还多拦控制字符 = 更严）")
    void 主机名注入面与库层一致() {
        String block = latestBlock("ck_database_connection_host_shape");
        assertThat(block)
                .as("库层第二道闸：禁 ? / 与空白，并限长 255")
                .contains("host !~ '[?/\\s]'")
                .contains("char_length(host) <= 255");
        assertThat(latestBlock("ck_database_connection_host_not_blank"))
                .contains("btrim(host) <> ''");
        assertThat(columnWidth("infra.database_connection", "host")).isEqualTo(255);

        for (String injected :
                List.of("db?x", "db/x", "db x", "db\tx", "db\nx")) {
            assertThatThrownBy(() -> new HostName(injected))
                    .as("主机名 \"%s\" 会被拼进 JDBC URL —— 必须拒", injected.replace("\n", "\\n"))
                    .isInstanceOf(NexoraException.class);
        }
        // ⚠️ 刻意不对称：PG 的 `\s` 只含 ASCII 空白，领域层还拦 C0 控制字符与 DEL ⇒ 领域更严 = 400
        assertThatThrownBy(() -> new HostName("db\u0001x")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new HostName("db\u007Fx")).isInstanceOf(NexoraException.class);

        assertThatCode(() -> new HostName("db.example.com")).doesNotThrowAnyException();
        assertThatCode(() -> new HostName("127.0.0.1")).doesNotThrowAnyException();
        assertThatCode(() -> new HostName("a".repeat(255))).doesNotThrowAnyException();
        assertThatThrownBy(() -> new HostName("a".repeat(256))).isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 数据库名：可空；非空时禁引号与空白，列宽 63")
    void 数据库名形状与库层一致() {
        String block = latestBlock("ck_database_connection_database_shape");
        assertThat(block)
                .as("可空 + 非空白 + 禁引号/空白 + 限长 63")
                .contains("database_name IS NULL")
                .contains("btrim(database_name) <> ''")
                .contains("database_name !~ '[\"\\s]'")
                .contains("char_length(database_name) <= 63");
        assertThat(columnWidth("infra.database_connection", "database_name")).isEqualTo(63);

        // 可空：不指定库名是合法状态
        assertThat(连接().databaseName()).isNull();
        assertThatThrownBy(() -> new DatabaseName("a\"b"))
                .as("引号会破坏 SQL 标识符的转义")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new DatabaseName("a b")).isInstanceOf(NexoraException.class);
        assertThatCode(() -> new DatabaseName("a".repeat(63))).doesNotThrowAnyException();
        assertThatThrownBy(() -> new DatabaseName("a".repeat(64)))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 连接参数必须是 JSON 对象；键白名单只有领域层守（库层写不出子查询）")
    void 连接参数形状与库层一致() {
        assertThat(latestBlock("ck_database_connection_params_object"))
                .contains("jsonb_typeof(params) = 'object'")
                .contains("'object'");

        JsonMapper mapper = JsonMapper.builder().build();
        ConnectionParams params =
                new ConnectionParams(Map.of("sslmode", "require", "connectTimeout", "10"));
        String json = mapper.writeValueAsString(params.values());
        assertThat(mapper.readTree(json).isObject())
                .as("落库的是 values 映射，必须是 JSON 对象：%s", json)
                .isTrue();
        assertThat(json).contains("\"sslmode\"");

        // ⚠️ 白名单是**应用层**的：PG 的 CHECK 不能用子查询，库层拦不住「多一个键」
        assertThatThrownBy(() -> new ConnectionParams(Map.of("password", "x")))
                .as("白名单外的键会变成 JDBC 参数注入面")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new ConnectionParams(Map.of("sslmode", "yes")))
                .isInstanceOf(NexoraException.class);
        assertThat(ConnectionParams.empty().isEmpty()).isTrue();
    }

    @Test
    @DisplayName("★ 连接标识：凭据必正、服务器可空且为正；租户与 version 只有库层守（如实登记）")
    void 连接标识与库层一致() {
        assertThat(latestBlock("ck_database_connection_tenant_positive"))
                .contains("tenant_id > 0");
        assertThat(latestBlock("ck_database_connection_credential_positive"))
                .contains("credential_id > 0");
        assertThat(latestBlock("ck_database_connection_server_positive"))
                .contains("server_id IS NULL OR server_id > 0");
        assertThat(latestBlock("ck_database_connection_version_non_negative"))
                .contains("version >= 0");

        assertThatThrownBy(() -> 连接(1L, 0L)).isInstanceOf(NexoraException.class);
        assertThatCode(() -> 连接(1L, 1L)).doesNotThrowAnyException();

        // ⚠️ 库层单侧：tenantId 来自租户上下文、version 由仓储维护 ⇒ 请求体里没有它们，0 不可达
        assertThat(accepts(() -> 连接(0L, 1L)))
                .as("领域层不校验 tenantId —— 库层 tenant_id > 0 是兜底（上下文不会给出 0）")
                .isTrue();
    }

    // ──────────────────────────────────────────────── 凭据

    @Test
    @DisplayName("★ 凭据账号形状：列宽 128、禁引号/空白、非空白")
    void 凭据账号形状与库层一致() {
        assertThat(latestBlock("ck_database_credential_username_shape"))
                .contains("btrim(username) <> ''")
                .contains("username !~ '[\"\\s]'")
                .contains("char_length(username) <= 128");
        assertThat(columnWidth("infra.database_credential", "username")).isEqualTo(128);

        assertThatThrownBy(() -> new CredentialUsername("a\"b"))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new CredentialUsername("a b")).isInstanceOf(NexoraException.class);
        assertThatCode(() -> new CredentialUsername("a".repeat(128))).doesNotThrowAnyException();
        assertThatThrownBy(() -> new CredentialUsername("a".repeat(129)))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★★ 密文前缀必须是正则（V1003 的 LIKE 事故）：真实密文放行、明文拒绝")
    void 密文前缀与密钥格式一致() {
        String block = latestBlock("ck_database_credential_secret_prefix");
        assertThat(block)
                .as("必须用正则：LIKE 'v%:' 是整串匹配且要求以冒号结尾，真实密文永远不满足")
                .doesNotContain("LIKE")
                .contains("^v[0-9]+:");
        assertThat(latestBlock("ck_database_credential_secret_not_blank"))
                .contains("btrim(encrypted_secret) <> ''");

        String regex = regexLiteral("ck_database_credential_secret_prefix");
        Pattern db = Pattern.compile(regex);
        String ciphertext = "v1:q83vAAECAwQFBgcICQoLDA0ODw==";
        assertThat(db.matcher(ciphertext).find())
                .as("Core SecretCipher 的真实产物形态必须被库层放行")
                .isTrue();
        assertThat(ciphertext.endsWith(":"))
                .as("旧写法 LIKE 'v%:' 要求以冒号结尾 —— 真实密文末尾是 base64 字符")
                .isFalse();
        assertThat(db.matcher("plaintext-password").find()).isFalse();
        assertThat(db.matcher("V1:abc").find()).as("前缀必须是小写 v").isFalse();

        // 领域层：同样只收密文形态
        assertThatCode(() -> 凭据(ciphertext)).doesNotThrowAnyException();
        assertThatThrownBy(() -> 凭据("plaintext-password"))
                .as("明文密码进库 = 凭据泄露面，领域层必须与库层同判据")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 凭据("   ")).isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 凭据轮换次数与 version 非负；replace 只递增 rotation_no")
    void 凭据轮换与版本非负() {
        assertThat(latestBlock("ck_database_credential_rotation_non_negative"))
                .contains("rotation_no >= 0");
        assertThat(latestBlock("ck_database_credential_version_non_negative"))
                .contains("version >= 0");
        assertThat(latestBlock("ck_database_credential_tenant_positive"))
                .contains("tenant_id > 0");
        assertThat(latestBlock("ck_database_credential_connection_positive"))
                .contains("connection_id > 0");

        DatabaseCredential credential = 凭据("v1:abc");
        assertThat(credential.rotationNo()).isZero();
        credential.replace(
                new CredentialUsername("app"), "v2:def", "2", "alice", NOW);
        assertThat(credential.rotationNo()).isEqualTo(1);
        assertThat(credential.keyVersion()).isEqualTo("2");
        credential.replace(new CredentialUsername("app"), "v2:ghi", "2", "alice", NOW);
        assertThat(credential.rotationNo()).isEqualTo(2);
        assertThat(credential.version())
                .as("轮换不推进乐观锁版本（那是仓储的事）")
                .isZero();

        assertThatThrownBy(() -> 凭据(1L, 0L)).isInstanceOf(NexoraException.class);
        assertThat(accepts(() -> 凭据(0L, 1L)))
                .as("同连接：tenantId 由上下文给出，领域层不校验（库层 tenant_id > 0 兜底）")
                .isTrue();
    }

    // ──────────────────────────────────────────────── 查询历史

    @Test
    @DisplayName("★ 历史状态与库层一致：ck_database_query_history_status == QueryHistoryStatus")
    void 历史状态与库层一致() {
        assertThat(names(QueryHistoryStatus.values()))
                .isEqualTo(inList("ck_database_query_history_status"));
        assertThat(inList("ck_database_query_history_status"))
                .containsExactlyInAnyOrder("SUCCEEDED", "TRUNCATED", "TIMEOUT", "REJECTED", "FAILED");
    }

    @Test
    @DisplayName("★★ 历史状态形状：三分支穷举 2^3，再走五个工厂验证产出行落在放行集合")
    void 历史状态形状与库层一致() {
        String block = latestBlock("ck_database_query_history_status_shape");
        assertThat(block)
                .as("成功族必须要求「行数与耗时非负」")
                .contains("row_count >= 0")
                .contains("elapsed_millis >= 0");

        Map<QueryHistoryStatus, Clause> shape = historyShape(block);
        assertThat(shape)
                .as("5 个状态必须全部被三分支覆盖")
                .containsOnlyKeys(
                        QueryHistoryStatus.SUCCEEDED,
                        QueryHistoryStatus.TRUNCATED,
                        QueryHistoryStatus.TIMEOUT,
                        QueryHistoryStatus.REJECTED,
                        QueryHistoryStatus.FAILED);

        List<Set<String>> all = subsets(HISTORY_SHAPE_COLUMNS);
        for (Map.Entry<QueryHistoryStatus, Clause> entry : shape.entrySet()) {
            Set<String> required = entry.getValue().required();
            Set<String> forbidden = entry.getValue().forbidden();
            if (!forbidden.isEmpty()) {
                assertThat(required).doesNotContainAnyElementsOf(forbidden);
            }
            List<Set<String>> accepted =
                    all.stream()
                            .filter(present -> present.containsAll(required))
                            .filter(present -> present.stream().noneMatch(forbidden::contains))
                            .toList();
            int optional = HISTORY_SHAPE_COLUMNS.size() - required.size() - forbidden.size();
            assertThat(accepted)
                    .as("%s 必须恰好放行 2^%d 种组合", entry.getKey(), optional)
                    .hasSize(1 << optional);
        }

        // 真实工厂：五个状态各造一条，产出的非空列必须落在放行集合里
        assertAccepted(shape, 被拒历史());
        assertAccepted(shape, 成功历史());
        assertAccepted(shape, 截断历史());
        assertAccepted(shape, 超时历史(true));
        assertAccepted(shape, 超时历史(false));
        assertAccepted(shape, 失败历史());

        // ⚠️ TIMEOUT/FAILED 的 elapsed_millis **可有** —— 两个方向都要有例子
        assertThat(shape.get(QueryHistoryStatus.TIMEOUT).forbidden())
                .as("超时只禁行数与规则号；「在第 N ms 中止」是已知信息")
                .doesNotContain("elapsed_millis");
        assertThat(shape.get(QueryHistoryStatus.REJECTED).forbidden())
                .as("被拒：计数列全禁")
                .containsExactlyInAnyOrder("row_count", "elapsed_millis");
    }

    @Test
    @DisplayName("★★ SQL 上限按 UTF-8 字节：库层 octet_length 与 SqlText 同口径，两侧边界都测")
    void SQL上限按字节() {
        assertThat(lessEqualInt("ck_database_query_history_sql_size")).isEqualTo(65_536);
        assertThat(SqlText.MAX_BYTES).isEqualTo(65_536);

        assertThatCode(() -> new SqlText("a".repeat(SqlText.MAX_BYTES)))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> new SqlText("a".repeat(SqlText.MAX_BYTES + 1)))
                .isInstanceOf(NexoraException.class);

        // 中文 3 字节/字：按**字符数**判定会放过 3 倍的量
        // ⚠️ 65536 / 3 = 21845（余 1）⇒ 补一个 ASCII 才**恰好** 65536 字节
        String justFits = "中".repeat(SqlText.MAX_BYTES / 3) + "a";
        assertThat(justFits.getBytes(StandardCharsets.UTF_8).length)
                .isEqualTo(SqlText.MAX_BYTES);
        assertThatCode(() -> new SqlText(justFits)).doesNotThrowAnyException();
        assertThatThrownBy(() -> new SqlText(justFits + "a"))
                .as("多一个字节就越界——按字符数判定会漏掉它")
                .isInstanceOf(NexoraException.class);
        // 21846 个汉字 = 65538 字节，但只有 21846 个字符（远小于 65536）⇒ 按字符数判定会放行
        assertThat("中".repeat(21846).length()).isLessThan(SqlText.MAX_BYTES);
        assertThatThrownBy(() -> new SqlText("中".repeat(21846)))
                .as("库层是 octet_length，领域层必须同样按字节判")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ SQL 非空白只在库层（领域层不管），由只读校验器兜住 —— 如实登记")
    void SQL非空白由校验器兜住() {
        assertThat(latestBlock("ck_database_query_history_sql_not_blank"))
                .contains("btrim(sql_text) <> ''");

        // ⚠️ SqlText 只判 null 与字节数 ⇒ 空白 SQL **能构造出来**（库层会拒 = 500）
        assertThat(accepts(() -> new SqlText("   ")))
                .as("领域层不校验空白：这条守卫的意义是钉住现状，改了就说明有人补了校验")
                .isTrue();
        // 上游兜住：只读校验器把空/空白 SQL 归到「单语句」违规
        assertThat(ReadOnlySqlValidator.validate("   "))
                .as("若校验器不再拒空白，空白 SQL 就会一路走到库层变成 500")
                .isPresent();
        assertThat(ReadOnlySqlValidator.validate(null)).isPresent();
    }

    @Test
    @DisplayName("★ 历史标识为正：租户 / 连接 / 用户三处")
    void 历史标识为正() {
        assertThat(latestBlock("ck_database_query_history_tenant_positive"))
                .contains("tenant_id > 0");
        assertThat(latestBlock("ck_database_query_history_connection_positive"))
                .contains("connection_id > 0");
        assertThat(latestBlock("ck_database_query_history_user_positive"))
                .contains("user_id > 0");

        assertThatThrownBy(
                        () ->
                                QueryHistoryEntry.succeeded(
                                        1L, 0L, "c", 1L, "u", null, new SqlText("select 1"),
                                        1, 5, NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                QueryHistoryEntry.succeeded(
                                        1L, 1L, "c", 0L, "u", null, new SqlText("select 1"),
                                        1, 5, NOW))
                .isInstanceOf(NexoraException.class);
        // ⚠️ 库层单侧：tenantId 来自上下文，领域层不校验
        assertThat(accepts(
                        () ->
                                QueryHistoryEntry.succeeded(
                                        0L, 1L, "c", 1L, "u", null, new SqlText("select 1"),
                                        1, 5, NOW)))
                .as("库层 tenant_id > 0 是兜底（上下文不会给出 0）")
                .isTrue();
    }

    // ──────────────────────────────────────────────── 索引 / 结构

    @Test
    @DisplayName("★ 两处唯一索引必须是「软删后释放」的部分索引，且凭据两侧互为防呆")
    void 软删部分唯一索引() {
        assertThat(read(V1700))
                .as("连接名唯一必须带 WHERE deleted_at IS NULL —— 否则软删过的名字再也用不了")
                .containsPattern(
                        "CREATE UNIQUE INDEX uk_database_connection_name\\s+"
                                + "ON infra\\.database_connection \\(tenant_id, name\\) "
                                + "WHERE deleted_at IS NULL");
        assertThat(read(V1700))
                .as("凭据 1:1：一个凭据只能被一个未删连接引用")
                .containsPattern(
                        "CREATE UNIQUE INDEX uk_database_connection_credential\\s+"
                                + "ON infra\\.database_connection \\(credential_id\\) "
                                + "WHERE deleted_at IS NULL");
        assertThat(read(V1700))
                .as("另一侧：一个连接只能有一个未删凭据（两侧索引互为防呆）")
                .containsPattern(
                        "CREATE UNIQUE INDEX uk_database_credential_connection\\s+"
                                + "ON infra\\.database_credential \\(connection_id\\) "
                                + "WHERE deleted_at IS NULL");
    }

    @Test
    @DisplayName("★ 跨模块一律软引用（无外键）；迁移里不得出现 Flyway 占位符")
    void 软引用与占位符() {
        assertThat(read(V1700))
                .as("server_id / credential_id 指向别的模块或别的表，一致性由应用层保证（03 §二）")
                .doesNotContain("FOREIGN KEY")
                .doesNotContain("REFERENCES");
        for (String migration : MIGRATIONS) {
            assertThat(read(migration))
                    .as("%s 里出现了「美元符紧跟左花括号」—— Flyway 会当占位符，应用起不来", migration)
                    .doesNotContain("${");
        }
        String sql = read(V1700);
        int start = sql.indexOf("CREATE TABLE infra.database_query_history (");
        assertThat(start).as("找不到查询历史建表语句").isNotNegative();
        int end = sql.indexOf("\n);", start);
        assertThat(end).isGreaterThan(start);
        assertThat(sql.substring(start, end))
                .as("历史表是 append-only：没有 deleted_at（只有保留期的时间界删除）")
                .doesNotContain("deleted_at");
    }

    // ──────────────────────────────────────────────── 夹具

    private static DatabaseConnection 连接() {
        return 连接(1L, 1L);
    }

    private static DatabaseConnection 连接(long tenantId, long credentialId) {
        return new DatabaseConnection(
                tenantId,
                new ConnectionName("生产库"),
                DatabaseKind.POSTGRESQL,
                new HostName("db.example.com"),
                new PortNumber(5432),
                null,
                ConnectionParams.empty(),
                null,
                credentialId,
                "alice",
                NOW);
    }

    private static DatabaseCredential 凭据(String secret) {
        return 凭据(1L, 1L, secret);
    }

    private static DatabaseCredential 凭据(long tenantId, long connectionId) {
        return 凭据(tenantId, connectionId, "v1:abc");
    }

    private static DatabaseCredential 凭据(long tenantId, long connectionId, String secret) {
        return new DatabaseCredential(
                tenantId,
                connectionId,
                new CredentialUsername("app"),
                secret,
                "1",
                "alice",
                NOW);
    }

    private static QueryHistoryEntry 被拒历史() {
        return QueryHistoryEntry.rejected(
                1L, 1L, "生产库", 1L, "alice", null, new SqlText("delete from t"), "R2", NOW);
    }

    private static QueryHistoryEntry 成功历史() {
        return QueryHistoryEntry.succeeded(
                1L, 1L, "生产库", 1L, "alice", "app", new SqlText("select 1"), 10, 5, NOW);
    }

    private static QueryHistoryEntry 截断历史() {
        return QueryHistoryEntry.truncated(
                1L, 1L, "生产库", 1L, "alice", "app", new SqlText("select * from big"), 1000, 42, NOW);
    }

    private static QueryHistoryEntry 超时历史(boolean withElapsed) {
        return QueryHistoryEntry.timeout(
                1L, 1L, "生产库", 1L, "alice", "app", new SqlText("select pg_sleep(100)"),
                withElapsed ? 30_000L : null, NOW);
    }

    private static QueryHistoryEntry 失败历史() {
        return QueryHistoryEntry.failed(
                1L, 1L, "生产库", 1L, "alice", "app", new SqlText("select 1"), null, NOW);
    }

    private static Set<String> presentHistoryColumns(QueryHistoryEntry entry) {
        Set<String> present = new LinkedHashSet<>();
        if (entry.violationRule() != null) {
            present.add("violation_rule");
        }
        if (entry.rowCount() != null) {
            present.add("row_count");
        }
        if (entry.elapsedMillis() != null) {
            present.add("elapsed_millis");
        }
        return present;
    }

    private static void assertAccepted(
            Map<QueryHistoryStatus, Clause> shape, QueryHistoryEntry entry) {
        Clause clause = shape.get(entry.status());
        assertThat(clause).as("库层没有 %s 分支", entry.status()).isNotNull();
        Set<String> present = presentHistoryColumns(entry);
        assertThat(present)
                .as(
                        "领域层产出的 %s 行必须被库层放行：必填 %s，必空 %s",
                        entry.status(), clause.required(), clause.forbidden())
                .containsAll(clause.required());
        if (!clause.forbidden().isEmpty()) {
            assertThat(present).doesNotContainAnyElementsOf(clause.forbidden());
        }
    }

    // ──────────────────────────────────────────────── 解析

    /**
     * 解析 {@code ck_database_query_history_status_shape} 的三条分支。
     *
     * @param block 约束片段
     * @return 状态 → 子句
     */
    private static Map<QueryHistoryStatus, Clause> historyShape(String block) {
        Map<QueryHistoryStatus, Clause> result = new LinkedHashMap<>();
        for (String segment : block.split("\\s+OR\\s+\\(")) {
            Set<String> statuses = new LinkedHashSet<>();
            Matcher equals = STATUS_EQUALS.matcher(segment);
            while (equals.find()) {
                statuses.add(equals.group(1));
            }
            Matcher in = STATUS_IN.matcher(segment);
            while (in.find()) {
                statuses.addAll(quoted(in.group(1)));
            }
            if (statuses.isEmpty()) {
                continue;
            }
            Set<String> required = new LinkedHashSet<>();
            Matcher notNull = NOT_NULL_COLUMN.matcher(segment);
            while (notNull.find()) {
                required.add(notNull.group(1));
            }
            Set<String> forbidden = new LinkedHashSet<>();
            Matcher isNull = NULL_COLUMN.matcher(segment);
            while (isNull.find()) {
                forbidden.add(isNull.group(1));
            }
            required.removeAll(forbidden);
            Clause clause = new Clause(required, forbidden);
            for (String status : statuses) {
                result.put(QueryHistoryStatus.valueOf(status), clause);
            }
        }
        return result;
    }

    /**
     * 一条形状约束里的一个分支：哪些列必须有值、哪些列必须为空。
     *
     * @param required  必须有值的列
     * @param forbidden 必须为空的列
     */
    private record Clause(Set<String> required, Set<String> forbidden) {}

    private static List<Set<String>> subsets(List<String> columns) {
        List<Set<String>> all = new ArrayList<>();
        int total = 1 << columns.size();
        for (int mask = 0; mask < total; mask++) {
            Set<String> subset = new LinkedHashSet<>();
            for (int index = 0; index < columns.size(); index++) {
                if ((mask & (1 << index)) != 0) {
                    subset.add(columns.get(index));
                }
            }
            all.add(subset);
        }
        return all;
    }

    private static Set<String> inList(String constraintName) {
        Matcher list = IN_LIST.matcher(latestBlock(constraintName));
        assertThat(list.find()).as("%s 不是 IN (...) 形态", constraintName).isTrue();
        return quoted(list.group(1));
    }

    private static Set<String> quoted(String text) {
        Matcher quoted = QUOTED.matcher(text);
        Set<String> values = new LinkedHashSet<>();
        while (quoted.find()) {
            values.add(quoted.group(1));
        }
        assertThat(values).as("没有解析出任何单引号字面量：%s", text).isNotEmpty();
        return values;
    }

    private static String regexLiteral(String constraintName) {
        Matcher literal = REGEX_LITERAL.matcher(latestBlock(constraintName));
        assertThat(literal.find())
                .as("%s 不是「列 ~ '正则'」形态", constraintName)
                .isTrue();
        return literal.group(1);
    }

    private static int lessEqualInt(String constraintName) {
        Matcher matcher = LESS_EQUAL_INT.matcher(latestBlock(constraintName));
        assertThat(matcher.find()).as("%s 里没有 <= N 形态", constraintName).isTrue();
        return Integer.parseInt(matcher.group(1));
    }

    /**
     * 取某表某列的 {@code varchar(n)} / {@code char(n)} 宽度。
     *
     * @param table  表名（含 schema）
     * @param column 列名
     * @return 宽度
     */
    private static int columnWidth(String table, String column) {
        String sql = read(V1700);
        int tableStart = sql.indexOf("CREATE TABLE " + table + " (");
        assertThat(tableStart).as("找不到建表语句 %s", table).isNotNegative();
        int tableEnd = sql.indexOf("CREATE TABLE ", tableStart + 1);
        String ddl = tableEnd < 0 ? sql.substring(tableStart) : sql.substring(tableStart, tableEnd);

        Matcher matcher =
                Pattern.compile("\\b" + Pattern.quote(column) + "\\s+(?:varchar|char)\\((\\d+)\\)")
                        .matcher(ddl);
        assertThat(matcher.find()).as("%s.%s 不是定长/变长字符串列", table, column).isTrue();
        return Integer.parseInt(matcher.group(1));
    }

    /**
     * 执行一次构造，返回是否被接受。
     *
     * @param action 动作
     * @return 被接受返回 {@code true}
     */
    private static boolean accepts(Runnable action) {
        try {
            action.run();
            return true;
        } catch (NexoraException rejected) {
            return false;
        }
    }

    /**
     * 截取某个约束<strong>最后一次定义</strong>的语句块。
     *
     * @param constraintName 约束名
     * @return 约束片段
     */
    private static String latestBlock(String constraintName) {
        List<String> blocks = blocks(constraintName);
        assertThat(blocks).as("所有迁移里都找不到约束 %s", constraintName).isNotEmpty();
        return blocks.get(blocks.size() - 1);
    }

    /**
     * 取某个约束名的<strong>全部</strong>定义块。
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
                // ⚠️ 块必须在**语句边界**截断：只截到下一个 CONSTRAINT 会把
                //    紧随其后的 COMMENT ON ...（含中文单引号文本）吞进来（M20 踩过）。
                found.add(sql.substring(start, statementEnd(sql, start)));
            }
        }
        return found;
    }

    /**
     * 找出一条约束语句的结束位置（{@code ;} 与下一个 {@code CONSTRAINT} 取近者）。
     *
     * @param sql   迁移全文
     * @param start 约束起点
     * @return 结束下标（不含）
     */
    private static int statementEnd(String sql, int start) {
        int semicolon = sql.indexOf(';', start);
        int nextConstraint = sql.indexOf("CONSTRAINT ", start + 1);
        int end = sql.length();
        if (semicolon >= 0) {
            end = semicolon;
        }
        if (nextConstraint >= 0 && nextConstraint < end) {
            end = nextConstraint;
        }
        return end;
    }

    private static String read(String resource) {
        try (InputStream in =
                DatabaseEnumConsistencyTest.class
                        .getClassLoader()
                        .getResourceAsStream(resource)) {
            assertThat(in).as("测试类路径上找不到 %s", resource).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    private static <E extends Enum<E>> Set<String> names(E[] values) {
        return Arrays.stream(values)
                .map(Enum::name)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
