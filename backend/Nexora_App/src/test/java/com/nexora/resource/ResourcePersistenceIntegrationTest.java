package com.nexora.resource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.resource.domain.model.ApplicationKey;
import com.nexora.resource.domain.model.ComposeProjectName;
import com.nexora.resource.domain.model.ContainerId;
import com.nexora.resource.domain.model.ContainerName;
import com.nexora.resource.domain.model.ContainerState;
import com.nexora.resource.domain.model.DiscoveredComposeProject;
import com.nexora.resource.domain.model.DiscoveredContainer;
import com.nexora.resource.domain.model.DiscoveredImage;
import com.nexora.resource.domain.model.DiscoveredNetwork;
import com.nexora.resource.domain.model.DiscoveredNginxSite;
import com.nexora.resource.domain.model.DiscoveredVolume;
import com.nexora.resource.domain.model.DiscoveryCommandKey;
import com.nexora.resource.domain.model.DiscoveryRun;
import com.nexora.resource.domain.model.DiscoveryTriggerSource;
import com.nexora.resource.domain.model.ImageId;
import com.nexora.resource.domain.model.ImageRef;
import com.nexora.resource.domain.model.NetworkName;
import com.nexora.resource.domain.model.NginxServerName;
import com.nexora.resource.domain.model.PublishedPort;
import com.nexora.resource.domain.model.ResourceApplication;
import com.nexora.resource.domain.model.ResourceContainerRef;
import com.nexora.resource.domain.model.ResourceInventory;
import com.nexora.resource.domain.model.RunCommandOutcome;
import com.nexora.resource.domain.model.VolumeName;
import com.nexora.resource.domain.repository.DiscoveryRunRepository;
import com.nexora.resource.domain.repository.ResourceApplicationRepository;
import com.nexora.resource.domain.repository.ResourceInventoryRepository;
import com.nexora.server.domain.model.HostAddress;
import com.nexora.server.domain.model.Server;
import com.nexora.server.domain.model.ServerEnvironment;
import com.nexora.server.domain.model.ServerName;
import com.nexora.server.domain.model.SshPort;
import com.nexora.server.domain.model.SshUser;
import com.nexora.server.domain.repository.ServerRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * M11 持久化层集成测试（{@code 09-test-plan} 的集成段）。
 *
 * <h2>⚠️⚠️ 为什么必须写这一类测试（本模块<u>真的</u>需要它）</h2>
 * <p>M11 收尾时把契约逐条对着实现核了一遍，发现 <strong>6 处静默缺口</strong>
 * （见 {@code 04-api-contract.md} §八）—— 它们<strong>全部通过了构建、
 * Checkstyle 与 71 个单测</strong>。
 * <p>本类覆盖的是它们所属的那一类：<strong>「构建通过 + 抽查代码」看不出来的故障</strong>。
 *
 * <h2>⚠️ 本类覆盖的四类（与 M10 同源）</h2>
 * <table border="1">
 *   <caption>四类静默故障与对应用例</caption>
 *   <tr><th>类别</th><th>用例</th></tr>
 *   <tr><td>数据写不进</td><td>{@link #六类资源一次写一次读}、
 *       {@link #端口的jsonb往返}（**jsonb 列** —— M04 在这里出过事）</td></tr>
 *   <tr><td>查询返回空</td><td>{@link #跨租户互不可见}、
 *       {@link #按服务器整体替换而不是追加}</td></tr>
 *   <tr><td>约束误拦 / 漏拦</td><td>{@link #容器的12位短id被库层拒绝}、
 *       {@link #应用与项目的关联形状约束}、
 *       {@link #同一服务器同一应用身份唯一}、
 *       {@link #同一服务器同时只能有一个进行中的轮次}、
 *       {@link #OK状态必须有退出码0}</td></tr>
 *   <tr><td>归属算错（静默）</td><td>{@link #容器按应用身份挂到应用上}、
 *       {@link #空服务器集合不会生成非法SQL}</td></tr>
 * </table>
 *
 * <h2>⚠️ 刻意<u>不用</u>类级 {@code @Transactional}</h2>
 * <p>与 M09/M10 的持久化测试同源（{@code MEMORY.md} §2.13）：本类大量断言
 * 「影响行数」与「跨语句可见性」，而这两件事在类级回滚事务 +
 * MyBatis / 原生 {@code JdbcTemplate} 混用时会出现<strong>假失败</strong>。
 * <p>因此改为「每条语句自动提交 + {@code @BeforeEach} 清理」。
 *
 * <h2>⚠️ 本类不碰 SSH</h2>
 * <p>发现流程的「真实执行」需要一台真实（或假的）SSH 服务器 ——
 * 那属于 {@code 09-test-plan} 的传输层用例。
 * 本类覆盖「领域 + 迁移 + 仓储」这一层：<strong>写进去、读出来、约束生效</strong>。
 */
class ResourcePersistenceIntegrationTest extends AbstractIntegrationTest {

    /** 本类专用租户，避免与其它测试互相干扰。 */
    private static final long TENANT = 9_911_001L;

    /** 另一个租户，用于跨租户隔离断言。 */
    private static final long OTHER_TENANT = 9_911_002L;

    /** 合法的 64 位容器 id（**库层的 ck_resource_container_id_format 要求 64 位**）。 */
    private static final String CONTAINER_ID =
            "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90";

    @Autowired
    private ResourceInventoryRepository inventoryRepository;

    @Autowired
    private ResourceApplicationRepository applicationRepository;

    @Autowired
    private DiscoveryRunRepository runRepository;

    /** ⚠️ 只用于造「服务器」这个外键目标 —— 服务器是 **M10 的对象**。 */
    @Autowired
    private ServerRepository serverRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * 清理本类租户的数据。
     *
     * <p>⚠️ <strong>删除顺序不可颠倒</strong>（M11 的表都有指向
     * {@code infra.resource_application} / {@code infra.server} 的复合外键）：
     * 容器 / 差异 / 逐条命令 → 6 类观测表 → 应用 / 轮次 → 服务器。
     * <p>顺序错会在 {@code @BeforeEach} 报外键错，表现为<strong>整个类全部 ERROR</strong>，
     * 极易被误读成「被测代码坏了」。
     */
    @BeforeEach
    void 清理本类租户的测试数据() {
        for (long tenant : new long[] {TENANT, OTHER_TENANT}) {
            jdbcTemplate.update("DELETE FROM infra.resource_container WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM infra.discovery_change WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM infra.discovery_run_command WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM infra.resource_image WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM infra.resource_volume WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM infra.resource_network WHERE tenant_id = ?", tenant);
            jdbcTemplate.update(
                    "DELETE FROM infra.resource_compose_project WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM infra.resource_nginx_site WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM infra.resource_application WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM infra.discovery_run WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM infra.server WHERE tenant_id = ?", tenant);
        }
    }

    // ────────────────────────────────────────────────────────────
    // 写入可查
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("六类资源一次写、一次读（含 jsonb 列）")
    void 六类资源一次写一次读() {
        long serverId = newServer(TENANT, "res-01");

        inventoryRepository.replaceForServer(TENANT, serverId, inventory(), Instant.now());
        ResourceInventory loaded = inventoryRepository.loadByServer(TENANT, serverId);

        assertThat(loaded.containers()).as("容器").hasSize(1);
        assertThat(loaded.images()).as("镜像").hasSize(1);
        assertThat(loaded.volumes()).as("卷").hasSize(1);
        assertThat(loaded.networks()).as("网络").hasSize(1);
        assertThat(loaded.composeProjects()).as("Compose 项目").hasSize(1);
        assertThat(loaded.nginxSites()).as("Nginx 站点").hasSize(1);
        assertThat(loaded.total()).isEqualTo(6);

        // ⚠️ 容器状态是**小写**存库（ck_resource_container_state 的取值就是小写），
        //    而接口下发的是**大写枚举名** —— 两处形态不同是刻意的，别当成 bug
        String storedState = jdbcTemplate.queryForObject(
                "SELECT state FROM infra.resource_container WHERE tenant_id = ? AND server_id = ?",
                String.class, TENANT, serverId);
        assertThat(storedState).isEqualTo("running");
    }

    @Test
    @DisplayName("⚠️ 端口的 jsonb 往返：宿主端口与容器端口都不丢，端口范围的原文也保住")
    void 端口的jsonb往返() {
        long serverId = newServer(TENANT, "jsonb-01");
        inventoryRepository.replaceForServer(TENANT, serverId, inventory(), Instant.now());

        ResourceContainerRef ref = inventoryRepository
                .listContainers(TENANT, serverId, null, null, 1, 10)
                .get(0);

        assertThat(ref.container().publishedPorts()).hasSize(2);
        PublishedPort first = ref.container().publishedPorts().get(0);
        assertThat(first.hostPort()).as("实测 2222->22 两者**不相等**，都要留下").isEqualTo(2222);
        assertThat(first.containerPort()).isEqualTo(22);
        assertThat(first.rawText()).isEqualTo("0.0.0.0:2222->22/tcp");

        PublishedPort range = ref.container().publishedPorts().get(1);
        assertThat(range.hostPort()).as("范围形态机器可读值取第一个").isEqualTo(2181);
        assertThat(range.rawText())
                .as("⚠️ rawText 必须保住范围 —— 否则 2181-2182 会被显示成 2181")
                .isEqualTo("0.0.0.0:2181-2182->2181-2182/tcp");

        // ⚠️ 让**数据库自己**比 jsonb —— 字符串相等会被键序与空白打败（MEMORY §2.14）
        Boolean isJson = jdbcTemplate.queryForObject(
                "SELECT jsonb_typeof(published_ports) = 'array' FROM infra.resource_container "
                        + "WHERE tenant_id = ? AND server_id = ?",
                Boolean.class, TENANT, serverId);
        assertThat(isJson).as("published_ports 必须是 jsonb 数组，而不是一段被存成文本的字符串")
                .isTrue();
    }

    @Test
    @DisplayName("按服务器整体替换而不是追加（否则「已删掉的容器」永远留着）")
    void 按服务器整体替换而不是追加() {
        long serverId = newServer(TENANT, "replace-01");

        inventoryRepository.replaceForServer(
                TENANT, serverId, new ResourceInventory(
                        List.of(container(CONTAINER_ID, "web-1"), container(OTHER_ID, "web-0")),
                        List.of(), List.of(), List.of(), List.of(), List.of()),
                Instant.now());
        assertThat(inventoryRepository.countContainers(TENANT, serverId, null, null)).isEqualTo(2);

        inventoryRepository.replaceForServer(
                TENANT, serverId, new ResourceInventory(
                        List.of(container(CONTAINER_ID, "web-1")),
                        List.of(), List.of(), List.of(), List.of(), List.of()),
                Instant.now());
        assertThat(inventoryRepository.countContainers(TENANT, serverId, null, null))
                .as("替换后只应剩 1 条 —— 追加式实现会让已消失的容器永远留着")
                .isEqualTo(1);
    }

    @Test
    @DisplayName("findContainerById 按**行 id** 查，且带回 serverId（操作端点要靠它）")
    void 按行id查容器() {
        long serverId = newServer(TENANT, "byrowid-01");
        inventoryRepository.replaceForServer(
                TENANT, serverId, new ResourceInventory(
                        List.of(container(CONTAINER_ID, "web-1")),
                        List.of(), List.of(), List.of(), List.of(), List.of()),
                Instant.now());

        ResourceContainerRef byName = inventoryRepository
                .listContainers(TENANT, serverId, null, null, 1, 10).get(0);
        assertThat(byName.rowId()).as("行 id 必须非空 —— 操作端点用它做路径参数").isNotNull();

        ResourceContainerRef loaded = inventoryRepository
                .findContainerById(TENANT, byName.rowId()).orElseThrow();
        assertThat(loaded.serverId()).as("执行命令要用它").isEqualTo(serverId);
        assertThat(loaded.name()).isEqualTo("web-1");
        // ⚠️ Docker 的 64 位 id 与行 id 是**两个不同的东西**（前者是自然键）
        assertThat(loaded.container().containerId().value()).isEqualTo(CONTAINER_ID);
    }

    // ────────────────────────────────────────────────────────────
    // 跨租户隔离
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("跨租户互不可见（应用与资源都是）—— 且**不报错**")
    void 跨租户互不可见() {
        long serverId = newServer(TENANT, "tenant-a-01");
        inventoryRepository.replaceForServer(TENANT, serverId, inventory(), Instant.now());
        ResourceApplication application = applicationRepository.insert(
                newApplication(TENANT, serverId, "compose:dify", "dify"));

        assertThat(applicationRepository.findById(TENANT, application.id())).isPresent();
        assertThat(applicationRepository.findById(OTHER_TENANT, application.id()))
                .as("另一个租户按同一个 id 查不到 —— 且**不报错**，只是空")
                .isEmpty();
        assertThat(inventoryRepository.loadByServer(OTHER_TENANT, serverId).total())
                .as("资源同样跨租户不可见")
                .isZero();
        assertThat(applicationRepository.listByTenant(OTHER_TENANT, null, null, null, 1, 20))
                .isEmpty();
        assertThat(applicationRepository.countByTenant(OTHER_TENANT, null, null, null)).isZero();
    }

    // ────────────────────────────────────────────────────────────
    // 约束（库层是唯一不依赖应用代码的防线）
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("⚠️⚠️ 容器的 12 位短 id 被库层拒绝（12 位不保证唯一 → 去重与差异会静默出错）")
    void 容器的12位短id被库层拒绝() {
        long serverId = newServer(TENANT, "shortid-01");
        String shortId = CONTAINER_ID.substring(0, 12);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO infra.resource_container "
                        + "(tenant_id, server_id, container_id, name, image_ref, state, published_ports) "
                        + "VALUES (?, ?, ?, 'web-1', 'app:1', 'running', '[]'::jsonb)",
                TENANT, serverId, shortId))
                .as("ck_resource_container_id_format 必须拦住它 —— 这正是命令要带 --no-trunc 的原因")
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    @DisplayName("⚠️⚠️ 复合外键拦**跨租户写入**：租户 A 的资源不能指向租户 B 的服务器")
    void 复合外键拦跨租户写入() {
        // ⚠️ 这一条与「跨租户读不到」是**两件事**（09-test-plan 用例 127–130）：
        //    读路径靠 `WHERE tenant_id = ?`，而**写路径靠库层的复合外键**
        //    `(tenant_id, server_id) → infra.server (tenant_id, id)`。
        //    没有这条约束时，一个 bug（或一次手工 SQL）就能让 A 的资源挂到 B 的服务器上 ——
        //    而那会让**跨租户的读取路径**把 B 的机器显示给 A。
        long otherTenantServerId = newServer(OTHER_TENANT, "tenant-b-01");

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO infra.resource_container "
                        + "(tenant_id, server_id, container_id, name, image_ref, state, published_ports) "
                        + "VALUES (?, ?, ?, 'web-1', 'app:1', 'running', '[]'::jsonb)",
                // 租户 A 的 tenant_id + **租户 B 的** server_id
                TENANT, otherTenantServerId, CONTAINER_ID))
                .as("fk_resource_container_server 必须拦住它 —— 否则 A 的资源会挂到 B 的机器上")
                .isInstanceOf(DataAccessException.class);

        // 应用表同理（它是「用户确认过的关联」，跨租户写入的后果更重）
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO infra.resource_application "
                        + "(tenant_id, server_id, app_key, display_name, version) "
                        + "VALUES (?, ?, 'compose:dify', 'dify', 0)",
                TENANT, otherTenantServerId))
                .as("fk_resource_app_server 必须拦住它")
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    @DisplayName("应用与项目的关联形状：project_id 与 confirmed_at 必须同生共死")
    void 应用与项目的关联形状约束() {
        long serverId = newServer(TENANT, "shape-01");

        // 「有关联但没有确认时间」是不允许的形状
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO infra.resource_application "
                        + "(tenant_id, server_id, app_key, display_name, project_id, confirmed_at, version) "
                        + "VALUES (?, ?, 'compose:bad', 'bad', 7, NULL, 0)",
                TENANT, serverId))
                .as("ck_resource_app_link_shape 必须拦住它")
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    @DisplayName("⚠️ 取消关联把两个字段**一起**清空（不变式 3，不是只清 project_id）")
    void 取消关联清空两个字段() {
        long serverId = newServer(TENANT, "unlink-01");
        ResourceApplication application = applicationRepository.insert(
                newApplication(TENANT, serverId, "compose:dify", "dify"));

        application.confirmLink(7L, "it-tester");
        ResourceApplication linked = applicationRepository
                .updateWithVersion(application).orElseThrow();
        assertThat(linked.projectId()).isEqualTo(7L);
        assertThat(linked.confirmedAt()).isNotNull();
        assertThat(linked.version()).as("版本递增只能有一处定义").isEqualTo(1L);

        linked.unlink("it-tester");
        ResourceApplication unlinked = applicationRepository
                .updateWithVersion(linked).orElseThrow();

        assertThat(unlinked.projectId()).isNull();
        assertThat(unlinked.confirmedAt())
                .as("⚠️ 只清 project_id 会撞上 ck_resource_app_link_shape（两个字段同生共死）")
                .isNull();

        // ⚠️ 用**数据库自己**确认，而不是只信返回值
        Integer mismatched = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM infra.resource_application "
                        + "WHERE tenant_id = ? AND id = ? "
                        + "AND ((project_id IS NULL) <> (confirmed_at IS NULL))",
                Integer.class, TENANT, application.id());
        assertThat(mismatched).as("库里的形状必须仍然自洽").isZero();
    }

    @Test
    @DisplayName("同一服务器同一应用身份唯一（发现重跑不该插出第二行）")
    void 同一服务器同一应用身份唯一() {
        long serverId = newServer(TENANT, "uk-01");
        applicationRepository.insert(newApplication(TENANT, serverId, "compose:dify", "dify"));

        assertThatThrownBy(() -> applicationRepository.insert(
                newApplication(TENANT, serverId, "compose:dify", "dify")))
                .as("uk_resource_app_key 必须拦住它 —— 否则每次发现都会多一个应用")
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    @DisplayName("⚠️ 同一服务器同时只能有一个**进行中**的轮次（部分唯一索引）")
    void 同一服务器同时只能有一个进行中的轮次() {
        long serverId = newServer(TENANT, "run-01");

        DiscoveryRun first = runRepository.insert(
                new DiscoveryRun(TENANT, serverId, DiscoveryTriggerSource.MANUAL, "it-tester"));
        assertThat(first.id()).as("insert 必须回填主键（前端要用它轮询）").isNotNull();
        assertThat(runRepository.findRunning(TENANT, serverId)).isPresent();

        assertThatThrownBy(() -> runRepository.insert(
                new DiscoveryRun(TENANT, serverId, DiscoveryTriggerSource.MANUAL, "it-tester")))
                .as("uk_discovery_run_running 必须拦住第二次并发触发（否则前端会轮询到错的那一次）")
                .isInstanceOf(DataAccessException.class);

        // ⚠️ 终态后**可以**再开一轮 —— 这条断言防的是「把索引写成全表唯一」
        DiscoveryRun reloaded = runRepository.findById(TENANT, first.id()).orElseThrow();
        reloaded.finish(9, 0, java.util.Map.of());
        runRepository.update(reloaded);

        assertThat(runRepository.findRunning(TENANT, serverId)).isEmpty();
        DiscoveryRun second = runRepository.insert(
                new DiscoveryRun(TENANT, serverId, DiscoveryTriggerSource.MANUAL, "it-tester"));
        assertThat(second.id()).isNotEqualTo(first.id());
    }

    @Test
    @DisplayName("⚠️ 逐条命令的形状：OK 必须有退出码 0，SKIPPED 必须没有退出码")
    void OK状态必须有退出码0() {
        long serverId = newServer(TENANT, "cmd-shape-01");
        DiscoveryRun run = runRepository.insert(
                new DiscoveryRun(TENANT, serverId, DiscoveryTriggerSource.MANUAL, "it-tester"));

        assertThatThrownBy(() -> runRepository.replaceCommandOutcomes(TENANT, run.id(), List.of(
                new RunCommandOutcome(DiscoveryCommandKey.CONTAINERS,
                        RunCommandOutcome.CommandStatus.OK, 1, null, 3, 10, null))))
                .as("ck_run_command_ok_shape 必须拦住「成功但退出码非 0」")
                .isInstanceOf(DataAccessException.class);

        assertThatThrownBy(() -> runRepository.replaceCommandOutcomes(TENANT, run.id(), List.of(
                new RunCommandOutcome(DiscoveryCommandKey.NGINX_SITES,
                        RunCommandOutcome.CommandStatus.SKIPPED, 0, null, 0, 0, null))))
                .as("ck_run_command_skipped_shape 必须拦住「没执行却有退出码」")
                .isInstanceOf(DataAccessException.class);

        // 合法形状：写进去、读得回
        runRepository.replaceCommandOutcomes(TENANT, run.id(), List.of(
                new RunCommandOutcome(DiscoveryCommandKey.CONTAINERS,
                        RunCommandOutcome.CommandStatus.OK, 0, null, 3, 210, null),
                new RunCommandOutcome(DiscoveryCommandKey.NGINX_SITES,
                        RunCommandOutcome.CommandStatus.FAILED, 1,
                        RunCommandOutcome.FailureKind.OTHER, 0, 5, "nginx: [alert] ..."),
                new RunCommandOutcome(DiscoveryCommandKey.PROCESSES,
                        RunCommandOutcome.CommandStatus.SKIPPED, null, null, 0, 0, null)));
        assertThat(runRepository.listCommandOutcomes(TENANT, run.id())).hasSize(3);
    }

    // ────────────────────────────────────────────────────────────
    // 归属（**最容易静默算错的一处**）
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("容器按应用身份挂到应用上（compose:<项目> / container:<名> 两种形态）")
    void 容器按应用身份挂到应用上() {
        long serverId = newServer(TENANT, "relink-01");

        // ① 一个 Compose 应用 + 一个普通容器应用
        ResourceApplication composeApp = applicationRepository.insert(
                newApplication(TENANT, serverId, "compose:dify", "dify"));
        ResourceApplication plainApp = applicationRepository.insert(
                newApplication(TENANT, serverId, "container:redis-cache", "redis-cache"));

        inventoryRepository.replaceForServer(
                TENANT, serverId, new ResourceInventory(
                        List.of(
                                composeContainer(COMPOSE_ID, "dify-api-1", "dify"),
                                container(PLAIN_ID, "redis-cache")),
                        List.of(), List.of(), List.of(), List.of(), List.of()),
                Instant.now());

        int relinked = inventoryRepository.relinkContainersToApplications(TENANT, serverId);
        assertThat(relinked).as("两行都应被挂上（0 行说明匹配规则对不上，而它不报错）").isEqualTo(2);

        Integer composeLinked = jdbcTemplate.queryForObject(
                "SELECT application_id FROM infra.resource_container "
                        + "WHERE tenant_id = ? AND container_id = ?",
                Integer.class, TENANT, COMPOSE_ID);
        assertThat(composeLinked.longValue()).isEqualTo(composeApp.id());

        Integer plainLinked = jdbcTemplate.queryForObject(
                "SELECT application_id FROM infra.resource_container "
                        + "WHERE tenant_id = ? AND container_id = ?",
                Integer.class, TENANT, PLAIN_ID);
        assertThat(plainLinked.longValue()).isEqualTo(plainApp.id());
    }

    @Test
    @DisplayName("⚠️⚠️ Compose 容器的键是「项目」不是「名字」—— 只有一个同名普通容器应用时不该挂上去")
    void Compose容器不会被误挂到同名普通容器应用上() {
        long serverId = newServer(TENANT, "relink-ambiguous");

        // 库里**只有** container:beta 这个应用（**没有** compose:beta）
        applicationRepository.insert(
                newApplication(TENANT, serverId, "container:beta", "beta"));

        // 而容器是 **Compose 管理**的：name = beta、compose_project = beta
        // → 按规则它的键是 compose:beta；库里没有这个应用 → **不该挂到任何应用上**
        inventoryRepository.replaceForServer(
                TENANT, serverId, new ResourceInventory(
                        List.of(composeContainer(COMPOSE_ID, "beta", "beta")),
                        List.of(), List.of(), List.of(), List.of(), List.of()),
                Instant.now());

        int relinked = inventoryRepository.relinkContainersToApplications(TENANT, serverId);

        // ⚠️ 修 TD-8 之前这里是 1：旧 SQL 缺判别条件（写成了 OR），
        //    于是 Compose 容器同时匹配 compose:beta 与 container:beta，被挂到了后者上。
        assertThat(relinked)
                .as("Compose 容器的键是 compose:beta；库里没有它，就不该匹配 container:beta")
                .isZero();

        Long linked = jdbcTemplate.queryForObject(
                "SELECT application_id FROM infra.resource_container "
                        + "WHERE tenant_id = ? AND container_id = ?",
                Long.class, TENANT, COMPOSE_ID);
        assertThat(linked)
                .as("挂到同名的普通容器应用上 = 归属算错，而它<不报错>（读路径算出来是「不归属」）")
                .isNull();
    }

    @Test
    @DisplayName("⚠️ 空的服务器集合不会生成非法 SQL（`IN ()` 会让整页 500）")
    void 空服务器集合不会生成非法SQL() {
        assertThat(inventoryRepository.listContainersByServers(TENANT, List.of())).isEmpty();
        assertThat(inventoryRepository.listContainersByServers(TENANT, null)).isEmpty();
    }

    @Test
    @DisplayName("listContainersByServers 一次取回多台服务器的容器（跨服务器应用页要用）")
    void 一次取回多台服务器的容器() {
        long first = newServer(TENANT, "multi-01");
        long second = newServer(TENANT, "multi-02");
        inventoryRepository.replaceForServer(
                TENANT, first, new ResourceInventory(
                        List.of(container(CONTAINER_ID, "web-1")),
                        List.of(), List.of(), List.of(), List.of(), List.of()),
                Instant.now());
        inventoryRepository.replaceForServer(
                TENANT, second, new ResourceInventory(
                        List.of(container(OTHER_ID, "web-2")),
                        List.of(), List.of(), List.of(), List.of(), List.of()),
                Instant.now());

        List<ResourceContainerRef> refs =
                inventoryRepository.listContainersByServers(TENANT, List.of(first, second));

        assertThat(refs).hasSize(2);
        assertThat(refs).extracting(ResourceContainerRef::serverId)
                .as("必须带回 serverId —— 否则调用方无法把容器归到应用上")
                .containsExactlyInAnyOrder(first, second);
    }

    // ────────────────────────────────────────────────────────────
    // 乐观锁
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("乐观锁：拿过期副本更新返回空，且**不静默覆盖**")
    void 乐观锁版本不匹配() {
        long serverId = newServer(TENANT, "optimistic-01");
        ResourceApplication created = applicationRepository.insert(
                newApplication(TENANT, serverId, "compose:dify", "dify"));

        ResourceApplication first = applicationRepository.findById(TENANT, created.id()).orElseThrow();
        first.rename("dify-renamed");
        ResourceApplication updated = applicationRepository
                .updateWithVersion(first).orElseThrow();
        assertThat(updated.version()).isEqualTo(first.version() + 1);

        // 拿**过期副本**（版本还是旧的）再改一次
        ResourceApplication stale = applicationRepository
                .findById(TENANT, created.id()).orElseThrow();
        stale.rename("stale-write");
        ResourceEntityProbe.rewindVersion(stale, updated.version() - 1);

        assertThat(applicationRepository.updateWithVersion(stale))
                .as("版本不匹配必须返回空，而不是覆盖别人刚写的值")
                .isEmpty();
        assertThat(applicationRepository.findById(TENANT, created.id()).orElseThrow().displayName())
                .isEqualTo("dify-renamed");
    }

    // ────────────────────────────────────────────────────────────
    // 夹具
    // ────────────────────────────────────────────────────────────

    /** 第二个合法的 64 位容器 id（`uk_resource_container` 是 (server_id, container_id)）。 */
    private static final String OTHER_ID =
            "b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90a1";

    /** 第三个合法的 64 位容器 id。 */
    private static final String COMPOSE_ID =
            "c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2";

    /** 第四个合法的 64 位容器 id。 */
    private static final String PLAIN_ID =
            "d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3";

    /**
     * 造一台服务器（**M10 的对象**）。
     *
     * <p>⚠️ M11 的表有指向 {@code infra.server (tenant_id, id)} 的复合外键，
     * 因此必须有真实服务器行 —— 而服务器的定义属于 M10，
     * 所以这里用 M10 的仓储而不是手拼 SQL
     * （手拼会把 M10 的表结构抄进 M11 的测试里，那是同一规则的第二份实现）。
     *
     * @param tenantId 租户标识
     * @param name     服务器名
     * @return 服务器标识
     */
    private long newServer(long tenantId, String name) {
        Server server = new Server(
                tenantId, new ServerName(name),
                new HostAddress("10.0.0." + (Math.abs(name.hashCode()) % 250 + 1)),
                new SshPort(22), new SshUser("deploy"), ServerEnvironment.DEV, null);
        return serverRepository.insert(server).id();
    }

    /**
     * 一份「每类各一条」的清单。
     *
     * @return 清单
     */
    private static ResourceInventory inventory() {
        return new ResourceInventory(
                List.of(container(CONTAINER_ID, "web-1")),
                List.of(new DiscoveredImage(
                        new ImageId("sha256:" + "1".repeat(64)),
                        "langgenius/dify-api", "0.15.3", "1.92GB", "2 weeks ago")),
                List.of(new DiscoveredVolume(new VolumeName("dify_data"), "local", "local",
                        "/var/lib/docker/volumes/dify_data/_data")),
                List.of(new DiscoveredNetwork(
                        "n1", new NetworkName("dify_default"), "bridge", "local", false)),
                List.of(new DiscoveredComposeProject(
                        new ComposeProjectName("dify"), "running", List.of("/opt/dify/docker-compose.yml"))),
                List.of(new DiscoveredNginxSite(
                        // ⚠️ siteKey 是**裸的 64 位十六进制**，**没有** `sha256:` 前缀 ——
                        //    列宽是 varchar(64) 且 ck_resource_nginx_site_key 要求 ^[0-9a-f]{64}$。
                        //    （初稿的夹具写了 `sha256:` + 64 位 = 71 字符，**被库层拒绝** ——
                        //     约束按设计工作，错的是测试数据。）
                        "2".repeat(64),
                        List.of(new NginxServerName("dify.example.com")),
                        List.of("443 ssl"), "/etc/nginx/conf.d/dify.conf", null,
                        List.of("http://127.0.0.1:5001"))));
    }

    /**
     * 造一个容器（带两个端口：一个普通映射、一个范围）。
     *
     * @param containerId 64 位容器 id
     * @param name        容器名
     * @return 容器
     */
    private static DiscoveredContainer container(String containerId, String name) {
        return new DiscoveredContainer(
                new ContainerId(containerId), new ContainerName(name), new ImageRef("app:1"),
                ContainerState.RUNNING, "Up 2 days", null, null, null,
                List.of(
                        new PublishedPort("0.0.0.0", 2222, 22, "tcp", "0.0.0.0:2222->22/tcp"),
                        new PublishedPort("0.0.0.0", 2181, 2181, "tcp",
                                "0.0.0.0:2181-2182->2181-2182/tcp")));
    }

    /**
     * 造一个 Compose 管理的容器。
     *
     * @param containerId 64 位容器 id
     * @param name        容器名
     * @param project     Compose 项目名
     * @return 容器
     */
    private static DiscoveredContainer composeContainer(
            String containerId, String name, String project) {
        return new DiscoveredContainer(
                new ContainerId(containerId), new ContainerName(name), new ImageRef("app:1"),
                ContainerState.RUNNING, "Up 2 days",
                new ComposeProjectName(project), "api", "/opt/" + project, List.of());
    }

    /**
     * 造一个「未关联」的应用。
     *
     * @param tenantId    租户标识
     * @param serverId    服务器标识
     * @param appKey      应用身份
     * @param displayName 展示名
     * @return 应用
     */
    private static ResourceApplication newApplication(
            long tenantId, long serverId, String appKey, String displayName) {
        return new ResourceApplication(
                tenantId, serverId, ApplicationKey.parse(appKey).orElseThrow(),
                displayName, "it-tester");
    }

    /**
     * 把聚合的乐观锁版本退回旧值（模拟「另一个请求已经改过」）。
     *
     * <p>⚠️ 刻意用反射而不是给生产代码开一个 setter ——
     * 「设置版本号」在生产里是<strong>仓储的职责</strong>，
     * 为了测试而暴露它等于让「谁能改版本」这个问题的答案变得模糊。
     */
    private static final class ResourceEntityProbe {

        /**
         * 工具类，不实例化。
         */
        private ResourceEntityProbe() {
        }

        /**
         * 把版本字段退回指定值。
         *
         * @param application 应用
         * @param version     目标版本
         */
        static void rewindVersion(ResourceApplication application, long version) {
            try {
                java.lang.reflect.Field field =
                        ResourceApplication.class.getDeclaredField("version");
                field.setAccessible(true);
                field.setLong(application, version);
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("无法回退版本号", ex);
            }
        }
    }
}
