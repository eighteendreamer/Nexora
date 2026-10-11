package com.nexora.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.server.domain.model.CredentialName;
import com.nexora.server.domain.model.CredentialType;
import com.nexora.server.domain.model.HostAddress;
import com.nexora.server.domain.model.Server;
import com.nexora.server.domain.model.ServerCredential;
import com.nexora.server.domain.model.ServerEnvironment;
import com.nexora.server.domain.model.ServerName;
import com.nexora.server.domain.model.SshPort;
import com.nexora.server.domain.model.SshUser;
import com.nexora.server.domain.repository.ServerCommandLogRepository;
import com.nexora.server.domain.repository.ServerCredentialRepository;
import com.nexora.server.domain.repository.ServerMetricSampleRepository;
import com.nexora.server.domain.repository.ServerPortRepository;
import com.nexora.server.domain.repository.ServerRepository;
import com.nexora.server.domain.repository.ServerSecretPort;
import com.nexora.server.infrastructure.ServerSecretAdapter;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * M10 持久化层 + 加解密集成测试。
 *
 * <h2>⚠️ 本类覆盖的四类「不报错的静默故障」</h2>
 * <table border="1">
 *   <caption>四类静默故障与对应用例</caption>
 *   <tr><th>类别</th><th>用例</th></tr>
 *   <tr><td>数据写不进</td><td>{@link #密文往返且明文不落库}（text 列）、
 *       {@link #osInfo写的是合法JSON}（**jsonb 列**）</td></tr>
 *   <tr><td>查询返回空</td><td>{@link #跨租户互不可见}、
 *       {@link #软删除后读不到但行仍在}</td></tr>
 *   <tr><td>约束误拦</td><td>{@link #端口替换是整体替换}、
 *       {@link #指标样本同一时刻只能有一条}</td></tr>
 *   <tr><td>敏感值不外泄</td><td>{@link #明文不会出现在库里的任何位置}、
 *       {@link #明文直接入库被库层约束拒绝}、
 *       {@link #命令日志只存哈希与摘要}</td></tr>
 * </table>
 *
 * <h2>⚠️ 刻意<u>不用</u>类级 {@code @Transactional}</h2>
 * <p>与 M09 的持久化测试同源（{@code MEMORY.md} §2.13）：本类大量断言
 * 「影响行数」与「跨语句可见性」，而这两件事在类级回滚事务 +
 * MyBatis / 原生 {@code JdbcTemplate} 混用时会出现<strong>假失败</strong> ——
 * 失败信息指向一个不存在的实现缺陷。
 * <p>因此改为「每条语句自动提交 + {@code @BeforeEach} 清理」。
 *
 * <h2>⚠️ 本类不碰 SSH</h2>
 * <p>SSH 传输需要一台真实（或假的）SSH 服务器，
 * 那是 {@code 09-test-plan.md} §3.7 的用例 188–190 的范围。
 * 本类只覆盖「领域 + 迁移 + 仓储 + 加解密」这一层。
 */
class ServerPersistenceIntegrationTest extends AbstractIntegrationTest {

    /** 本类专用租户，避免与其它测试互相干扰。 */
    private static final long TENANT = 9_910_001L;

    /** 另一个租户，用于跨租户隔离断言。 */
    private static final long OTHER_TENANT = 9_910_002L;

    /** 明文密码（用于断言它<strong>不</strong>出现在库里的任何位置）。 */
    private static final String PLAINTEXT = "Sup3r-Secret-Passw0rd!";

    @Autowired
    private ServerRepository serverRepository;

    @Autowired
    private ServerCredentialRepository credentialRepository;

    @Autowired
    private ServerMetricSampleRepository metricRepository;

    @Autowired
    private ServerPortRepository portRepository;

    @Autowired
    private ServerCommandLogRepository commandLogRepository;

    @Autowired
    private ServerSecretAdapter secretAdapter;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * 清理本类租户的数据。
     *
     * <p>⚠️ <strong>删除顺序不可颠倒</strong>（子表有指向 {@code infra.server} 的复合外键）：
     * 标签关联 / 命令日志 / 端口 / 指标 → 服务器 → 标签 / 分组 / 凭据。
     * 顺序错会在 {@code @BeforeEach} 报外键错，表现为<strong>整个类全部 ERROR</strong>，
     * 极易被误读成「被测代码坏了」。
     */
    @BeforeEach
    void 清理本类租户的测试数据() {
        for (long tenant : new long[] {TENANT, OTHER_TENANT}) {
            jdbcTemplate.update("DELETE FROM infra.server_tag_link WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM infra.server_command_log WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM infra.server_port WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM infra.server_metric_sample WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM infra.server WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM infra.server_tag WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM infra.server_group WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM infra.server_credential WHERE tenant_id = ?", tenant);
        }
    }

    // ────────────────────────────────────────────────────────────
    // 凭据：密文往返 + 明文不落库
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("密文往返：加密 → 落库 → 读回 → 解密，等于原文")
    void 密文往返且明文不落库() {
        ServerSecretPort.EncryptedSecret encrypted = secretAdapter.encrypt(PLAINTEXT);
        ServerCredential saved = credentialRepository.insert(newCredential(TENANT, "prod-key", encrypted));

        assertThat(saved.id()).as("insert 必须回填主键").isNotNull();

        ServerCredential loaded = credentialRepository
                .findById(TENANT, saved.id())
                .orElseThrow();

        // ⚠️ 密文是自描述的：v<版本>:base64(...)
        assertThat(loaded.encryptedSecret())
                .as("密文必须带版本前缀（库层的 ck_server_credential_secret_prefix 同源）")
                .startsWith("v")
                .contains(":");
        assertThat(loaded.keyVersion()).isEqualTo(encrypted.keyVersion());
        assertThat(secretAdapter.decrypt(loaded.encryptedSecret(), loaded.keyVersion()))
                .as("解密必须回到原文")
                .isEqualTo(PLAINTEXT);
    }

    @Test
    @DisplayName("明文不会出现在库里的任何位置")
    void 明文不会出现在库里的任何位置() {
        ServerSecretPort.EncryptedSecret encrypted = secretAdapter.encrypt(PLAINTEXT);
        credentialRepository.insert(newCredential(TENANT, "leak-check", encrypted));

        // ⚠️ 用 SQL 自己找，而不是「读出来看看」——
        //    后者只能覆盖代码读取的那一列，而泄漏可能出现在任何列
        Integer hits = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM infra.server_credential "
                        + "WHERE tenant_id = ? AND ("
                        + "  encrypted_secret LIKE ? OR key_version LIKE ? "
                        + "  OR name LIKE ? OR coalesce(fingerprint, '') LIKE ?)",
                Integer.class,
                TENANT, "%" + PLAINTEXT + "%", "%" + PLAINTEXT + "%",
                "%" + PLAINTEXT + "%", "%" + PLAINTEXT + "%");

        assertThat(hits).as("明文不得出现在凭据表的任何列里").isZero();
    }

    @Test
    @DisplayName("明文直接入库被库层约束拒绝（库层是唯一不依赖应用代码的防线）")
    void 明文直接入库被库层约束拒绝() {
        // 模拟「有人绕过 SecretCipher 手工拼 SQL」——密文列没有 v<数字>: 前缀
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO infra.server_credential "
                        + "(tenant_id, name, type, encrypted_secret, key_version, status, version) "
                        + "VALUES (?, ?, 'PASSWORD', ?, 'v1', 'ACTIVE', 0)",
                TENANT, "raw-plaintext", PLAINTEXT))
                .as("ck_server_credential_secret_prefix 必须拦住它")
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    @DisplayName("轮换后 rotationNo 递增且密文变化")
    void 轮换后密文变化() {
        ServerCredential credential = credentialRepository.insert(
                newCredential(TENANT, "rotating", secretAdapter.encrypt(PLAINTEXT)));
        String before = credential.encryptedSecret();

        ServerSecretPort.EncryptedSecret rotated = secretAdapter.encrypt(PLAINTEXT + "-v2");
        credential.rotate(rotated.ciphertext(), rotated.keyVersion(), null);
        ServerCredential saved = credentialRepository.updateWithVersion(credential).orElseThrow();

        assertThat(saved.rotationNo()).isEqualTo(1);
        // ⚠️ 同一明文两次加密也必须得到不同密文（GCM 的随机 nonce）
        assertThat(saved.encryptedSecret()).isNotEqualTo(before);
        assertThat(secretAdapter.decrypt(saved.encryptedSecret(), saved.keyVersion()))
                .isEqualTo(PLAINTEXT + "-v2");
    }

    // ────────────────────────────────────────────────────────────
    // 跨租户隔离
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("密文前缀约束的**定义**必须是正则形式（防被改回 LIKE 'v%:'）")
    void 密文前缀约束的定义不能被改回LIKE() {
        String definition = jdbcTemplate.queryForObject(
                "SELECT pg_get_constraintdef(oid) FROM pg_constraint "
                        + "WHERE conname = 'ck_server_credential_secret_prefix'",
                String.class);

        // ⚠️ 这是一条**守卫测试**，守的是「库层约束的定义」而不是「某次插入的结果」。
        //    原因：V1000 原写 `LIKE 'v%:'`，而 PostgreSQL 的 LIKE 是**整串匹配**，
        //    `'v%:'` 的语义是「以 v 开头且**以冒号结尾**」——
        //    真实密文 `v1:<base64>` 末尾是 base64 字符，因此**永远不满足**。
        //    后果是**任何凭据都插不进去**（M10 凭据功能从交付起就是坏的）。
        //    修复见 V1003。若有人「顺手」把它改回去，这条断言会红。
        assertThat(definition)
                .as("约束定义：%s", definition)
                .contains("~")
                .contains("^v[0-9]+:")
                .doesNotContain("LIKE");
    }

    @Test
    @DisplayName("跨租户互不可见（服务器与凭据都是）")
    void 跨租户互不可见() {
        ServerCredential credential = credentialRepository.insert(
                newCredential(TENANT, "tenant-a-key", secretAdapter.encrypt(PLAINTEXT)));
        Server server = serverRepository.insert(newServer(TENANT, "a-01", credential.id()));

        assertThat(serverRepository.findById(TENANT, server.id())).isPresent();
        assertThat(serverRepository.findById(OTHER_TENANT, server.id()))
                .as("另一个租户按同一个 id 查不到 —— 且**不报错**")
                .isEmpty();
        assertThat(credentialRepository.findById(OTHER_TENANT, credential.id())).isEmpty();
        assertThat(serverRepository.list(listQuery(OTHER_TENANT)).items()).isEmpty();
    }

    @Test
    @DisplayName("同租户重名被唯一约束拒绝")
    void 同租户重名被拒() {
        serverRepository.insert(newServer(TENANT, "dup-name", null));
        assertThatThrownBy(() -> serverRepository.insert(newServer(TENANT, "dup-name", null)))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    @DisplayName("软删除后读不到，但行仍在（不物理删除）")
    void 软删除后读不到但行仍在() {
        Server server = serverRepository.insert(newServer(TENANT, "to-delete", null));

        boolean deleted = serverRepository.softDelete(
                TENANT, server.id(), server.version(), Instant.now(), "it-tester");
        assertThat(deleted).as("影响行数必须是 1（0 行会让调用方以为删成功了）").isTrue();
        assertThat(serverRepository.findById(TENANT, server.id())).isEmpty();

        Integer rows = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM infra.server WHERE tenant_id = ? AND id = ? AND deleted_at IS NOT NULL",
                Integer.class, TENANT, server.id());
        assertThat(rows).as("行必须还在，只是带了删除标记").isEqualTo(1);
    }

    // ────────────────────────────────────────────────────────────
    // 乐观锁
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("乐观锁：版本不匹配时更新返回空，且不改数据")
    void 乐观锁版本不匹配() {
        Server created = serverRepository.insert(newServer(TENANT, "optimistic", null));
        Server first = serverRepository.findById(TENANT, created.id()).orElseThrow();

        first.rename(new ServerName("optimistic-renamed"));
        Server updated = serverRepository.updateWithVersion(first).orElseThrow();
        assertThat(updated.version()).isEqualTo(first.version() + 1);

        // 拿着**过期副本**再改一次
        Server stale = serverRepository.findById(TENANT, created.id()).orElseThrow();
        stale.rename(new ServerName("stale-write"));
        // 把版本退回旧值，模拟「另一个请求已经改过」
        ServerEntityProbe.rewindVersion(stale, updated.version() - 1);

        assertThat(serverRepository.updateWithVersion(stale))
                .as("版本不匹配必须返回空，而不是静默覆盖")
                .isEmpty();
        assertThat(serverRepository.findById(TENANT, created.id()).orElseThrow().name().value())
                .isEqualTo("optimistic-renamed");
    }

    // ────────────────────────────────────────────────────────────
    // jsonb / 观测表
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("osInfo 写的是合法 JSON（jsonb 列拒绝非 JSON 文本）")
    void osInfo写的是合法JSON() {
        Server server = serverRepository.insert(newServer(TENANT, "os-json", null));
        String osJson = "{\"id\":\"ubuntu\",\"versionId\":\"24.04\",\"hostname\":\"web-01\"}";

        Server loaded = serverRepository.findById(TENANT, server.id()).orElseThrow();
        loaded.updateOsInfo(osJson);
        serverRepository.updateWithVersion(loaded).orElseThrow();

        // ⚠️ 让**数据库自己**比 jsonb —— 字符串相等会被键序与空白打败（MEMORY §2.14）
        Boolean equal = jdbcTemplate.queryForObject(
                "SELECT os_info = ?::jsonb FROM infra.server WHERE tenant_id = ? AND id = ?",
                Boolean.class, osJson, TENANT, server.id());
        assertThat(equal).isTrue();
    }

    @Test
    @DisplayName("osInfo 写入非 JSON 文本会被 PostgreSQL 拒绝")
    void osInfo写入非JSON被拒() {
        Server server = serverRepository.insert(newServer(TENANT, "os-bad", null));
        // 这正是 HostMetricsParser 产出的形态（os-release 的原文）——
        // 直接塞进 jsonb 列会被静默拒绝，因此心跳任务必须包装成对象
        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE infra.server SET os_info = ? WHERE tenant_id = ? AND id = ?",
                "NAME=\"Ubuntu\"\nVERSION=\"24.04\"", TENANT, server.id()))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    @DisplayName("指标样本：同一 (服务器, 采样时刻) 只能有一条")
    void 指标样本同一时刻只能有一条() {
        Server server = serverRepository.insert(newServer(TENANT, "metrics", null));
        Instant sampledAt = Instant.now();

        metricRepository.append(TENANT, server.id(), sample(sampledAt, new BigDecimal("12.50")));
        assertThatThrownBy(() -> metricRepository.append(
                TENANT, server.id(), sample(sampledAt, new BigDecimal("99.99"))))
                .as("uk_metric_server_time 必须拦住重复采样（防心跳重试写两条）")
                .isInstanceOf(DataAccessException.class);

        Optional<ServerMetricSampleRepository.MetricSampleView> latest =
                metricRepository.findLatest(TENANT, server.id());
        assertThat(latest).isPresent();
        assertThat(latest.orElseThrow().cpuUsagePct()).isEqualByComparingTo("12.50");
    }

    @Test
    @DisplayName("⚠️⚠️ V1004 的四列：写一行 → <u>读回来</u>（IO / TCP / Process）")
    void 新四列往返() {
        Server server = serverRepository.insert(newServer(TENANT, "metrics-v1004", null));
        metricRepository.append(TENANT, server.id(), sample(Instant.now(), new BigDecimal("12.34")));

        // ⚠️ 「写一行再读回来」—— 只断言「插入成功」证明不了那四列真的落了库
        ServerMetricSampleRepository.MetricSampleView loaded =
                metricRepository.findLatest(TENANT, server.id()).orElseThrow();

        assertThat(loaded.diskIoJson()).as("磁盘 IO").contains("sda").contains("readBytes");
        assertThat(loaded.tcpEstablished()).as("TCP 连接数").isEqualTo(37);
        assertThat(loaded.procRunning()).as("运行中的进程数").isEqualTo(1);
        assertThat(loaded.procTotal()).as("进程总数").isEqualTo(234);
        // ⚠️ 反例：旧列不受影响（证明新列是**追加**而不是替换了别的东西）
        assertThat(loaded.diskJson()).contains("mount");
        assertThat(loaded.netJson()).as("包数落在 net_json 里，不另开一列").contains("rxPackets");
    }

    @Test
    @DisplayName("⚠️⚠️ 反例：运行中的进程数 > 总数 → 被 ck_metric_proc_running_le_total 拒")
    void 进程数倒置被拒() {
        Server server = serverRepository.insert(newServer(TENANT, "metrics-proc-bad", null));

        // ⚠️ 这条约束防的是「解析器把分子分母取反了」—— 那种错误**不报错**，
        //    只会让 M12 画出一条倒置的曲线（运行中 1420 / 总数 1）。
        assertThatThrownBy(() -> metricRepository.append(
                        TENANT,
                        server.id(),
                        new ServerMetricSampleRepository.MetricSampleView(
                                Instant.now(), null, null, null, null, null, null, null, null,
                                null, null, null, null, null, 1420, 1)))
                .as("运行中(1420) > 总数(1) 必须被库层拒")
                .isInstanceOf(Exception.class);
    }

    @Test
    @DisplayName("指标样本的数值字段可以为 null（采不到 ≠ 0）")
    void 指标样本允许null() {
        Server server = serverRepository.insert(newServer(TENANT, "metrics-null", null));
        metricRepository.append(TENANT, server.id(), new ServerMetricSampleRepository.MetricSampleView(
                Instant.now(), null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null));

        ServerMetricSampleRepository.MetricSampleView loaded =
                metricRepository.findLatest(TENANT, server.id()).orElseThrow();
        assertThat(loaded.cpuUsagePct())
                .as("「采不到」必须读出来还是 null —— 写成 0 会让曲线把「没采到」画成「空闲」")
                .isNull();
    }

    @Test
    @DisplayName("端口替换是整体替换，不是追加")
    void 端口替换是整体替换() {
        Server server = serverRepository.insert(newServer(TENANT, "ports", null));

        portRepository.replaceForServer(TENANT, server.id(), List.of(
                new ServerPortRepository.PortView(22, "tcp", "0.0.0.0", null),
                new ServerPortRepository.PortView(443, "tcp", "0.0.0.0", null)));
        assertThat(portRepository.findByServerId(TENANT, server.id())).hasSize(2);

        portRepository.replaceForServer(TENANT, server.id(), List.of(
                new ServerPortRepository.PortView(8080, "tcp", "127.0.0.1", null)));
        assertThat(portRepository.findByServerId(TENANT, server.id()))
                .as("替换后只应剩 1 条 —— 追加式实现会让「已关闭的端口」永远留着")
                .hasSize(1);
    }

    // ────────────────────────────────────────────────────────────
    // 命令日志
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("命令日志只存哈希与摘要，不存全文")
    void 命令日志只存哈希与摘要() {
        Server server = serverRepository.insert(newServer(TENANT, "cmd-log", null));
        String fullCommand = "mysql -u root -pSup3rSecret -e 'select 1'";

        ServerCommandLogRepository.CommandLogView logged = commandLogRepository.append(
                new ServerCommandLogRepository.CommandLogView(
                        null, TENANT, server.id(),
                        sha256Of(fullCommand),
                        "mysql -u root -p*** -e 'select 1'",
                        0, 120, 42, false, false, null, "it-tester", Instant.now()));

        assertThat(logged.id()).as("append 必须回填主键（事件载荷要用它做幂等键）").isNotNull();

        Integer leak = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM infra.server_command_log "
                        + "WHERE tenant_id = ? AND (command_sha256 LIKE ? OR command_digest LIKE ?)",
                Integer.class, TENANT, "%" + fullCommand + "%", "%" + fullCommand + "%");
        assertThat(leak).as("命令全文不得出现在命令日志里").isZero();

        String storedSha = jdbcTemplate.queryForObject(
                "SELECT command_sha256 FROM infra.server_command_log WHERE id = ?",
                String.class, logged.id());
        assertThat(storedSha).matches("^[0-9a-f]{64}$");
    }

    @Test
    @DisplayName("命令日志的 denied 形状约束：被拒绝时不得有退出码")
    void 命令日志denied形状约束() {
        Server server = serverRepository.insert(newServer(TENANT, "cmd-denied", null));
        // 「被拒绝」与「有退出码」互斥（ck_command_log_denied_shape）
        assertThatThrownBy(() -> commandLogRepository.append(
                new ServerCommandLogRepository.CommandLogView(
                        null, TENANT, server.id(), sha256Of("rm -rf /"), "rm -rf /",
                        0, 10, 0, false, true, "RM_RECURSIVE_ROOT", "it-tester", Instant.now())))
                .as("denied=true 时 exit_code 必须为 null")
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    @DisplayName("命令日志按时间倒序返回，且被拒绝的记录 exitCode 为 null")
    void 命令日志倒序与被拒绝记录() {
        Server server = serverRepository.insert(newServer(TENANT, "cmd-history", null));
        commandLogRepository.append(new ServerCommandLogRepository.CommandLogView(
                null, TENANT, server.id(), sha256Of("ls"), "ls", 0, 5, 10, false, false, null,
                "it-tester", Instant.now().minusSeconds(60)));
        commandLogRepository.append(new ServerCommandLogRepository.CommandLogView(
                null, TENANT, server.id(), sha256Of("rm -rf /"), "rm -rf /", null, null, null,
                false, true, "RM_RECURSIVE_ROOT", "it-tester", Instant.now()));

        List<ServerCommandLogRepository.CommandLogView> history =
                commandLogRepository.findByServerId(TENANT, server.id(), 0, 10);
        assertThat(history).hasSize(2);
        assertThat(history.get(0).denied()).as("最近的在前").isTrue();
        assertThat(history.get(0).exitCode()).isNull();
        assertThat(history.get(1).exitCode()).isEqualTo(0);
        assertThat(commandLogRepository.countByServerId(TENANT, server.id())).isEqualTo(2);
    }

    // ────────────────────────────────────────────────────────────
    // 夹具
    // ────────────────────────────────────────────────────────────

    private static ServerCredential newCredential(
            long tenantId, String name, ServerSecretPort.EncryptedSecret encrypted) {
        return new ServerCredential(
                tenantId, new CredentialName(name), CredentialType.PASSWORD,
                encrypted.ciphertext(), encrypted.keyVersion(), null);
    }

    private static Server newServer(long tenantId, String name, Long credentialId) {
        Server server = new Server(
                tenantId, new ServerName(name), new HostAddress("10.0.0." + (name.hashCode() & 0xFF)),
                new SshPort(22), new SshUser("deploy"), ServerEnvironment.DEV, null);
        if (credentialId != null) {
            server.assignCredential(credentialId);
        }
        return server;
    }

    private static ServerMetricSampleRepository.MetricSampleView sample(
            Instant sampledAt, BigDecimal cpu) {
        return new ServerMetricSampleRepository.MetricSampleView(
                sampledAt, cpu, new BigDecimal("0.42"), new BigDecimal("0.38"), new BigDecimal("0.31"),
                8192000L, 5242880L, null, null,
                "[{\"mount\":\"/\",\"totalKb\":41943040,\"usedKb\":12582912}]",
                "[{\"device\":\"sda\",\"readBytes\":217338880,\"writeBytes\":0}]",
                "[{\"iface\":\"eth0\",\"rxBytes\":123,\"txBytes\":456,"
                        + "\"rxPackets\":7,\"txPackets\":8}]",
                1234567L, 37, 1, 234);
    }

    private static com.nexora.server.application.query.ServerQuery listQuery(long tenantId) {
        return new com.nexora.server.application.query.ServerQuery(
                tenantId, 1, 20, null, null, null, null, null);
    }

    /**
     * 计算 SHA-256（<strong>测试自己的实现</strong>，不复用生产代码）。
     *
     * <p>⚠️ 若复用 {@code CommandText.sha256()}，这条断言就变成
     * 「生产代码等于它自己」——那是 MEMORY §1.3 说的「两处写同样的内容不构成交叉验证」。
     *
     * @param value 文本
     * @return 64 位小写十六进制
     */
    private static String sha256Of(String value) {
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16))
                        .append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /**
     * 把聚合的乐观锁版本退回旧值（模拟「另一个请求已经改过」）。
     *
     * <p>⚠️ 刻意用反射而不是给生产代码开一个 setter ——
     * 「设置版本号」在生产里是<strong>仓储的职责</strong>，
     * 为了测试而暴露它等于让「谁能改版本」这个问题的答案变得模糊。
     */
    private static final class ServerEntityProbe {

        /**
         * 工具类，不实例化。
         */
        private ServerEntityProbe() {
        }

        /**
         * 把版本字段退回指定值。
         *
         * @param server  服务器
         * @param version 目标版本
         */
        static void rewindVersion(Server server, long version) {
            try {
                java.lang.reflect.Field field = Server.class.getDeclaredField("version");
                field.setAccessible(true);
                field.setLong(server, version);
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("无法回退版本号", ex);
            }
        }
    }
}
