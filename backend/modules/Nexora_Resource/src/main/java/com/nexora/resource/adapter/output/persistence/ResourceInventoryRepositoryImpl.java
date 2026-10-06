package com.nexora.resource.adapter.output.persistence;

import static com.nexora.resource.adapter.output.persistence.entity.table.ResourceComposeProjectEntityTableDef.RESOURCE_COMPOSE_PROJECT_ENTITY;
import static com.nexora.resource.adapter.output.persistence.entity.table.ResourceContainerEntityTableDef.RESOURCE_CONTAINER_ENTITY;
import static com.nexora.resource.adapter.output.persistence.entity.table.ResourceImageEntityTableDef.RESOURCE_IMAGE_ENTITY;
import static com.nexora.resource.adapter.output.persistence.entity.table.ResourceNetworkEntityTableDef.RESOURCE_NETWORK_ENTITY;
import static com.nexora.resource.adapter.output.persistence.entity.table.ResourceNginxSiteEntityTableDef.RESOURCE_NGINX_SITE_ENTITY;
import static com.nexora.resource.adapter.output.persistence.entity.table.ResourceVolumeEntityTableDef.RESOURCE_VOLUME_ENTITY;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.resource.adapter.output.persistence.entity.ResourceComposeProjectEntity;
import com.nexora.resource.adapter.output.persistence.entity.ResourceContainerEntity;
import com.nexora.resource.adapter.output.persistence.entity.ResourceImageEntity;
import com.nexora.resource.adapter.output.persistence.entity.ResourceNetworkEntity;
import com.nexora.resource.adapter.output.persistence.entity.ResourceNginxSiteEntity;
import com.nexora.resource.adapter.output.persistence.entity.ResourceVolumeEntity;
import com.nexora.resource.adapter.output.persistence.mapper.ResourceComposeProjectMapper;
import com.nexora.resource.adapter.output.persistence.mapper.ResourceContainerMapper;
import com.nexora.resource.adapter.output.persistence.mapper.ResourceImageMapper;
import com.nexora.resource.adapter.output.persistence.mapper.ResourceNetworkMapper;
import com.nexora.resource.adapter.output.persistence.mapper.ResourceNginxSiteMapper;
import com.nexora.resource.adapter.output.persistence.mapper.ResourceVolumeMapper;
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
import com.nexora.resource.domain.model.ImageId;
import com.nexora.resource.domain.model.ImageRef;
import com.nexora.resource.domain.model.NetworkName;
import com.nexora.resource.domain.model.NginxServerName;
import com.nexora.resource.domain.model.PublishedPort;
import com.nexora.resource.domain.model.ResourceContainerRef;
import com.nexora.resource.domain.model.ResourceInventory;
import com.nexora.resource.domain.model.VolumeName;
import com.nexora.resource.domain.repository.ResourceInventoryRepository;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 资源清单仓储实现（MyBatis-Flex + 少量原生 SQL）。
 *
 * <h2>⚠️⚠️ 它覆盖 6 张表，这是刻意的</h2>
 * <p>6 类资源<strong>永远是「一起写、一起读」的</strong> ——
 * 做成 6 个仓储会让「写一次发现」变成 6 次调用 + 6 个事务边界，
 * 而它们<strong>必须在一个事务里</strong>。
 * <p><strong>判据：仓储的边界应当对齐「事务边界」，而不是「表边界」。</strong>
 * （{@code 01-module-design} §1.3）
 *
 * <h2>⚠️ jsonb 列靠 {@code JsonbStringTypeHandler} 写（在实体上声明）</h2>
 * <p>本类只负责「领域对象 ↔ JSON 字符串」的转换；
 * <strong>把字符串绑成 jsonb 是实体的 {@code @Column(typeHandler=…)} 的事</strong>。
 * <p>⚠️ 若忘了那个注解，MyBatis 会用 {@code setString} 绑定 → PostgreSQL 声明为 {@code varchar}
 * → <strong>不能隐式转成 {@code jsonb}</strong> → 插入直接失败（M04 踩过）。
 *
 * <h2>⚠️ 解析失败的容错</h2>
 * <p>JSON 反序列化失败时<strong>返回空集合而不是抛错</strong> ——
 * 一行坏数据不该让整个资源页打不开。
 */
@Repository
public class ResourceInventoryRepositoryImpl implements ResourceInventoryRepository {

    private static final Logger log =
            LoggerFactory.getLogger(ResourceInventoryRepositoryImpl.class);

    /** ⚠️ {@code ObjectMapper} 的读写是线程安全的（配置完成后）。 */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ResourceContainerMapper containerMapper;
    private final ResourceImageMapper imageMapper;
    private final ResourceVolumeMapper volumeMapper;
    private final ResourceNetworkMapper networkMapper;
    private final ResourceComposeProjectMapper composeMapper;
    private final ResourceNginxSiteMapper nginxSiteMapper;
    private final JdbcTemplate jdbcTemplate;

    /**
     * 构造。
     *
     * @param containerMapper 容器 Mapper
     * @param imageMapper     镜像 Mapper
     * @param volumeMapper    卷 Mapper
     * @param networkMapper   网络 Mapper
     * @param composeMapper   Compose 项目 Mapper
     * @param nginxSiteMapper Nginx 站点 Mapper
     * @param jdbcTemplate    JDBC 模板（**只用于 {@code relinkContainersToApplications}**，见该方法的说明）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public ResourceInventoryRepositoryImpl(
            ResourceContainerMapper containerMapper,
            ResourceImageMapper imageMapper,
            ResourceVolumeMapper volumeMapper,
            ResourceNetworkMapper networkMapper,
            ResourceComposeProjectMapper composeMapper,
            ResourceNginxSiteMapper nginxSiteMapper,
            JdbcTemplate jdbcTemplate) {
        this.containerMapper = containerMapper;
        this.imageMapper = imageMapper;
        this.volumeMapper = volumeMapper;
        this.networkMapper = networkMapper;
        this.composeMapper = composeMapper;
        this.nginxSiteMapper = nginxSiteMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public ResourceInventory loadByServer(long tenantId, long serverId) {
        List<ResourceContainerEntity> containers = containerMapper.selectListByQuery(
                byServer(RESOURCE_CONTAINER_ENTITY.TENANT_ID, RESOURCE_CONTAINER_ENTITY.SERVER_ID,
                        tenantId, serverId));
        List<ResourceImageEntity> images = imageMapper.selectListByQuery(
                byServer(RESOURCE_IMAGE_ENTITY.TENANT_ID, RESOURCE_IMAGE_ENTITY.SERVER_ID,
                        tenantId, serverId));
        List<ResourceVolumeEntity> volumes = volumeMapper.selectListByQuery(
                byServer(RESOURCE_VOLUME_ENTITY.TENANT_ID, RESOURCE_VOLUME_ENTITY.SERVER_ID,
                        tenantId, serverId));
        List<ResourceNetworkEntity> networks = networkMapper.selectListByQuery(
                byServer(RESOURCE_NETWORK_ENTITY.TENANT_ID, RESOURCE_NETWORK_ENTITY.SERVER_ID,
                        tenantId, serverId));
        List<ResourceComposeProjectEntity> composeProjects = composeMapper.selectListByQuery(
                byServer(RESOURCE_COMPOSE_PROJECT_ENTITY.TENANT_ID,
                        RESOURCE_COMPOSE_PROJECT_ENTITY.SERVER_ID, tenantId, serverId));
        List<ResourceNginxSiteEntity> nginxSites = nginxSiteMapper.selectListByQuery(
                byServer(RESOURCE_NGINX_SITE_ENTITY.TENANT_ID, RESOURCE_NGINX_SITE_ENTITY.SERVER_ID,
                        tenantId, serverId));

        return new ResourceInventory(
                containers.stream().map(ResourceInventoryRepositoryImpl::containerToDomain).toList(),
                images.stream().map(ResourceInventoryRepositoryImpl::imageToDomain).toList(),
                volumes.stream().map(ResourceInventoryRepositoryImpl::volumeToDomain).toList(),
                networks.stream().map(ResourceInventoryRepositoryImpl::networkToDomain).toList(),
                composeProjects.stream()
                        .map(ResourceInventoryRepositoryImpl::composeToDomain).toList(),
                nginxSites.stream().map(ResourceInventoryRepositoryImpl::nginxToDomain).toList());
    }

    @Override
    public void replaceForServer(
            long tenantId, long serverId, ResourceInventory inventory, Instant discoveredAt) {
        // ── 先删（6 张表，只删这台服务器的）────────────────────────
        deleteByServer(containerMapper, RESOURCE_CONTAINER_ENTITY.TENANT_ID,
                RESOURCE_CONTAINER_ENTITY.SERVER_ID, tenantId, serverId);
        deleteByServer(imageMapper, RESOURCE_IMAGE_ENTITY.TENANT_ID,
                RESOURCE_IMAGE_ENTITY.SERVER_ID, tenantId, serverId);
        deleteByServer(volumeMapper, RESOURCE_VOLUME_ENTITY.TENANT_ID,
                RESOURCE_VOLUME_ENTITY.SERVER_ID, tenantId, serverId);
        deleteByServer(networkMapper, RESOURCE_NETWORK_ENTITY.TENANT_ID,
                RESOURCE_NETWORK_ENTITY.SERVER_ID, tenantId, serverId);
        deleteByServer(composeMapper, RESOURCE_COMPOSE_PROJECT_ENTITY.TENANT_ID,
                RESOURCE_COMPOSE_PROJECT_ENTITY.SERVER_ID, tenantId, serverId);
        deleteByServer(nginxSiteMapper, RESOURCE_NGINX_SITE_ENTITY.TENANT_ID,
                RESOURCE_NGINX_SITE_ENTITY.SERVER_ID, tenantId, serverId);

        // ── 再插（新清单）──────────────────────────────────────────
        for (DiscoveredContainer container : inventory.containers()) {
            containerMapper.insert(containerToEntity(tenantId, serverId, container, discoveredAt));
        }
        for (DiscoveredImage image : inventory.images()) {
            imageMapper.insert(imageToEntity(tenantId, serverId, image, discoveredAt));
        }
        for (DiscoveredVolume volume : inventory.volumes()) {
            volumeMapper.insert(volumeToEntity(tenantId, serverId, volume, discoveredAt));
        }
        for (DiscoveredNetwork network : inventory.networks()) {
            networkMapper.insert(networkToEntity(tenantId, serverId, network, discoveredAt));
        }
        for (DiscoveredComposeProject project : inventory.composeProjects()) {
            composeMapper.insert(composeToEntity(tenantId, serverId, project, discoveredAt));
        }
        for (DiscoveredNginxSite site : inventory.nginxSites()) {
            nginxSiteMapper.insert(nginxToEntity(tenantId, serverId, site, discoveredAt));
        }
    }

    @Override
    public List<ResourceContainerRef> listContainers(
            long tenantId, Long serverId, String state, String keyword,
            int pageNumber, int pageSize) {
        int offset = Math.max(0, (Math.max(1, pageNumber) - 1) * Math.max(1, pageSize));
        return containerMapper.selectListByQuery(containerFilter(tenantId, serverId, state, keyword)
                        .orderBy(RESOURCE_CONTAINER_ENTITY.SERVER_ID.asc(),
                                RESOURCE_CONTAINER_ENTITY.ID.asc())
                        .limit(Math.max(1, pageSize)).offset(offset))
                .stream()
                .map(row -> new ResourceContainerRef(
                        row.getId(), row.getServerId(), containerToDomain(row)))
                .toList();
    }

    @Override
    public long countContainers(
            long tenantId, Long serverId, String state, String keyword) {
        return containerMapper.selectCountByQuery(containerFilter(tenantId, serverId, state, keyword));
    }

    @Override
    public List<ResourceContainerRef> listContainersByServers(
            long tenantId, java.util.Collection<Long> serverIds) {
        if (serverIds == null || serverIds.isEmpty()) {
            // ⚠️ `IN ()` 是非法 SQL —— 空集合必须在**进 SQL 之前**短路
            return List.of();
        }
        return containerMapper.selectListByQuery(QueryWrapper.create()
                        .where(RESOURCE_CONTAINER_ENTITY.TENANT_ID.eq(tenantId))
                        .and(RESOURCE_CONTAINER_ENTITY.SERVER_ID.in(serverIds)))
                .stream()
                .map(row -> new ResourceContainerRef(
                        row.getId(), row.getServerId(), containerToDomain(row)))
                .toList();
    }

    /**
     * 构造容器筛选条件（{@link #listContainers} 与 {@link #countContainers} 共用）。
     *
     * <p>⚠️ <strong>共用同一个方法</strong> —— 若两处各写一遍，
     * 「总数」与「列表」会在筛条件上分叉，表现为「翻页翻到空页但总数还有」。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识（可为 {@code null}）
     * @param state    状态（可为 {@code null}）
     * @param keyword  关键字（可为 {@code null}）
     * @return 查询条件
     */
    private static QueryWrapper containerFilter(
            long tenantId, Long serverId, String state, String keyword) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(RESOURCE_CONTAINER_ENTITY.TENANT_ID.eq(tenantId));
        if (serverId != null) {
            wrapper.and(RESOURCE_CONTAINER_ENTITY.SERVER_ID.eq(serverId));
        }
        if (state != null && !state.isBlank()) {
            wrapper.and(RESOURCE_CONTAINER_ENTITY.STATE.eq(state));
        }
        if (keyword != null && !keyword.isBlank()) {
            // ⚠️ ILIKE：容器名**大小写敏感**（Docker 允许大写），
            //    而用户搜的时候不该在意大小写
            wrapper.and(com.mybatisflex.core.query.QueryMethods.raw(
                    "name ILIKE ?", "%" + keyword + "%"));
        }
        return wrapper;
    }

    @Override
    public java.util.Optional<ResourceContainerRef> findContainerById(
            long tenantId, long containerRowId) {
        ResourceContainerEntity entity = containerMapper.selectOneByQuery(QueryWrapper.create()
                .where(RESOURCE_CONTAINER_ENTITY.TENANT_ID.eq(tenantId))
                .and(RESOURCE_CONTAINER_ENTITY.ID.eq(containerRowId)));
        return java.util.Optional.ofNullable(entity)
                .map(row -> new ResourceContainerRef(
                        row.getId(), row.getServerId(), containerToDomain(row)));
    }

    /**
     * 把容器重新挂到应用上。
     *
     * <h2>⚠️⚠️ 为什么用原生 SQL（而不是 QueryWrapper）</h2>
     * <p>要表达的是 {@code UPDATE … FROM …}（用另一张表的值更新本表）——
     * 那是<strong>「列 = 另一张表的表达式」</strong>，而 QueryWrapper 表达的是
     * 「列 = 固定值 / 常量表达式」。
     * <p><strong>判据（与 M10 的 {@code detachFromSuite} / {@code moveSubtree} 同源）：
     * 当 SQL 的形状是「列 = 表达式」而非「列 = 固定值」时，QueryWrapper 表达不了 ——
     * 原生 SQL 是正确选择。</strong>
     *
     * <p>⚠️ 它是<strong>同模块内的两表关联</strong>（都是 M11 的表），
     * 因此<strong>不违反</strong>「不跨模块读表」。
     *
     * <p>⚠️ 匹配规则与 {@code DiscoveredContainer.isComposeManaged()} **逐字对应** ——
     * 这是一个 <strong>{@code if/else}，不是一个 {@code OR}</strong>：
     * <ul>
     *   <li>{@code compose_project IS NOT NULL} → 键是 {@code compose:<compose_project>}；</li>
     *   <li>{@code compose_project IS NULL} → 键是 {@code container:<name>}。</li>
     * </ul>
     *
     * <p>⚠️⚠️ <strong>2026-10-06 修正（原为 TD-8）</strong>：本方法原先写的是
     * {@code a.app_key = 'compose:' || c.compose_project OR a.app_key = 'container:' || c.name}，
     * <strong>缺了判别条件</strong>。后果是：一个 <strong>Compose 管理</strong>的容器
     * （{@code name = 'web'}、{@code compose_project = 'web'}）会<strong>同时</strong>匹配
     * {@code compose:web} 与 {@code container:web} 两个应用 ——
     * 而 {@code UPDATE … FROM} 在<strong>多行匹配时结果不可预测</strong>（PostgreSQL 取任意一行）。
     * <p>更隐蔽的一种：容器 {@code name = 'beta'} 属于项目 {@code beta}，
     * 而库<strong>只有</strong> {@code container:beta} 这个应用时，旧 SQL 会把它
     * <strong>挂到那个普通容器应用上</strong> —— 而读路径（Java）算出来的是「不归属任何应用」。
     * <strong>两条路径给出两个答案，且都不报错。</strong>
     *
     * <p>⚠️ 为什么原来的测试没抓到：它用的是<strong>不相交</strong>的名字
     * （{@code dify-api-1} 在项目 {@code dify} 下、{@code redis-cache}），
     * 歧义从未被触发 —— <strong>「两种形态都测了」不等于「歧义情形测了」</strong>。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 更新的行数
     */
    @Override
    public int relinkContainersToApplications(long tenantId, long serverId) {
        return jdbcTemplate.update("""
                UPDATE infra.resource_container c
                   SET application_id = a.id
                  FROM infra.resource_application a
                 WHERE c.tenant_id = ?
                   AND c.server_id = ?
                   AND a.tenant_id = c.tenant_id
                   AND a.server_id = c.server_id
                   AND ((c.compose_project IS NOT NULL
                         AND a.app_key = 'compose:' || c.compose_project)
                        OR (c.compose_project IS NULL
                            AND a.app_key = 'container:' || c.name))
                """, tenantId, serverId);
    }

    // ────────────────────────────────────────────────────────────
    // 删除（6 张表共用）
    // ────────────────────────────────────────────────────────────

    /**
     * 按服务器删除一张表的行。
     *
     * @param mapper   Mapper
     * @param tenant  租户列
     * @param server  服务器列
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     */
    private static void deleteByServer(
            com.mybatisflex.core.BaseMapper<?> mapper,
            com.mybatisflex.core.query.QueryColumn tenant,
            com.mybatisflex.core.query.QueryColumn server,
            long tenantId, long serverId) {
        mapper.deleteByQuery(QueryWrapper.create()
                .where(tenant.eq(tenantId)).and(server.eq(serverId)));
    }

    /**
     * 构造「按服务器查」的 QueryWrapper。
     *
     * @param tenant  租户列
     * @param server  服务器列
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 查询条件
     */
    private static QueryWrapper byServer(
            com.mybatisflex.core.query.QueryColumn tenant,
            com.mybatisflex.core.query.QueryColumn server,
            long tenantId, long serverId) {
        return QueryWrapper.create().where(tenant.eq(tenantId)).and(server.eq(serverId));
    }

    // ────────────────────────────────────────────────────────────
    // 容器
    // ────────────────────────────────────────────────────────────

    private static ResourceContainerEntity containerToEntity(
            long tenantId, long serverId, DiscoveredContainer container, Instant discoveredAt) {
        ResourceContainerEntity entity = new ResourceContainerEntity();
        entity.setTenantId(tenantId);
        entity.setServerId(serverId);
        entity.setContainerId(container.containerId().value());
        entity.setName(container.name().value());
        entity.setImageRef(container.imageRef().value());
        entity.setState(container.state().code());
        entity.setStatusText(container.statusText());
        entity.setComposeProject(
                container.composeProject() == null ? null : container.composeProject().value());
        entity.setComposeService(container.composeService());
        entity.setComposeWorkingDir(container.composeWorkingDir());
        entity.setPublishedPorts(toJson(container.publishedPorts()));
        entity.setDiscoveredAt(discoveredAt);
        return entity;
    }

    private static DiscoveredContainer containerToDomain(ResourceContainerEntity entity) {
        return new DiscoveredContainer(
                new ContainerId(entity.getContainerId()),
                new ContainerName(entity.getName()),
                new ImageRef(entity.getImageRef()),
                ContainerState.fromCode(entity.getState()).orElse(ContainerState.UNKNOWN),
                entity.getStatusText(),
                entity.getComposeProject() == null
                        ? null : new ComposeProjectName(entity.getComposeProject()),
                entity.getComposeService(),
                entity.getComposeWorkingDir(),
                fromJsonList(entity.getPublishedPorts(), new TypeReference<List<PublishedPort>>() {}));
    }

    // ────────────────────────────────────────────────────────────
    // 镜像
    // ────────────────────────────────────────────────────────────

    private static ResourceImageEntity imageToEntity(
            long tenantId, long serverId, DiscoveredImage image, Instant discoveredAt) {
        ResourceImageEntity entity = new ResourceImageEntity();
        entity.setTenantId(tenantId);
        entity.setServerId(serverId);
        entity.setImageId(image.imageId().value());
        entity.setRepository(image.repository());
        entity.setTag(image.tag());
        entity.setSizeText(image.sizeText());
        entity.setCreatedText(image.createdText());
        entity.setDiscoveredAt(discoveredAt);
        return entity;
    }

    private static DiscoveredImage imageToDomain(ResourceImageEntity entity) {
        return new DiscoveredImage(
                new ImageId(entity.getImageId()), entity.getRepository(), entity.getTag(),
                entity.getSizeText(), entity.getCreatedText());
    }

    // ────────────────────────────────────────────────────────────
    // 卷
    // ────────────────────────────────────────────────────────────

    private static ResourceVolumeEntity volumeToEntity(
            long tenantId, long serverId, DiscoveredVolume volume, Instant discoveredAt) {
        ResourceVolumeEntity entity = new ResourceVolumeEntity();
        entity.setTenantId(tenantId);
        entity.setServerId(serverId);
        entity.setName(volume.name().value());
        entity.setDriver(volume.driver());
        entity.setScope(volume.scope());
        entity.setMountpoint(volume.mountpoint());
        entity.setDiscoveredAt(discoveredAt);
        return entity;
    }

    private static DiscoveredVolume volumeToDomain(ResourceVolumeEntity entity) {
        return new DiscoveredVolume(
                new VolumeName(entity.getName()), entity.getDriver(), entity.getScope(),
                entity.getMountpoint());
    }

    // ────────────────────────────────────────────────────────────
    // 网络
    // ────────────────────────────────────────────────────────────

    private static ResourceNetworkEntity networkToEntity(
            long tenantId, long serverId, DiscoveredNetwork network, Instant discoveredAt) {
        ResourceNetworkEntity entity = new ResourceNetworkEntity();
        entity.setTenantId(tenantId);
        entity.setServerId(serverId);
        entity.setNetworkId(network.networkId());
        entity.setName(network.name().value());
        entity.setDriver(network.driver());
        entity.setScope(network.scope());
        entity.setInternal(network.internal());
        entity.setDiscoveredAt(discoveredAt);
        return entity;
    }

    private static DiscoveredNetwork networkToDomain(ResourceNetworkEntity entity) {
        return new DiscoveredNetwork(
                entity.getNetworkId(), new NetworkName(entity.getName()),
                entity.getDriver(), entity.getScope(),
                Boolean.TRUE.equals(entity.getInternal()));
    }

    // ────────────────────────────────────────────────────────────
    // Compose 项目
    // ────────────────────────────────────────────────────────────

    private static ResourceComposeProjectEntity composeToEntity(
            long tenantId, long serverId, DiscoveredComposeProject project, Instant discoveredAt) {
        ResourceComposeProjectEntity entity = new ResourceComposeProjectEntity();
        entity.setTenantId(tenantId);
        entity.setServerId(serverId);
        entity.setName(project.name().value());
        entity.setStatus(project.status());
        entity.setConfigFiles(toJson(project.configFiles()));
        entity.setDiscoveredAt(discoveredAt);
        return entity;
    }

    private static DiscoveredComposeProject composeToDomain(ResourceComposeProjectEntity entity) {
        return new DiscoveredComposeProject(
                new ComposeProjectName(entity.getName()), entity.getStatus(),
                fromJsonList(entity.getConfigFiles(), new TypeReference<List<String>>() {}));
    }

    // ────────────────────────────────────────────────────────────
    // Nginx 站点
    // ────────────────────────────────────────────────────────────

    private static ResourceNginxSiteEntity nginxToEntity(
            long tenantId, long serverId, DiscoveredNginxSite site, Instant discoveredAt) {
        ResourceNginxSiteEntity entity = new ResourceNginxSiteEntity();
        entity.setTenantId(tenantId);
        entity.setServerId(serverId);
        entity.setSiteKey(site.siteKey());
        entity.setServerNames(
                toJson(site.serverNames().stream().map(NginxServerName::value).toList()));
        entity.setListenPorts(toJson(site.listenPorts()));
        entity.setConfigFile(site.configFile());
        entity.setRootPath(site.rootPath());
        entity.setProxyPasses(toJson(site.proxyPasses()));
        entity.setDiscoveredAt(discoveredAt);
        return entity;
    }

    private static DiscoveredNginxSite nginxToDomain(ResourceNginxSiteEntity entity) {
        return new DiscoveredNginxSite(
                entity.getSiteKey(),
                fromJsonList(entity.getServerNames(), new TypeReference<List<String>>() {}).stream()
                        .map(NginxServerName::new).toList(),
                fromJsonList(entity.getListenPorts(), new TypeReference<List<String>>() {}),
                entity.getConfigFile(), entity.getRootPath(),
                fromJsonList(entity.getProxyPasses(), new TypeReference<List<String>>() {}));
    }

    // ────────────────────────────────────────────────────────────
    // JSON 转换
    // ────────────────────────────────────────────────────────────

    /**
     * 领域列表 → JSON 字符串（供 jsonb 列写入）。
     *
     * @param value 值
     * @return JSON；序列化失败时返回 {@code "[]"}
     */
    private static String toJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            // ⚠️ 序列化失败**不该让整次发现失败** —— 落一个空数组，
            //    而「少了一段数据」比「整轮发现挂掉」可恢复得多
            return "[]";
        }
    }

    /**
     * JSON 字符串 → 领域列表。
     *
     * <p>⚠️ 反序列化失败时<strong>返回空列表而不是抛错</strong> ——
     * 一行坏数据不该让整个资源页打不开。
     *
     * <h2>⚠️⚠️ 但它<u>必须记 WARN</u>（这条是补的）</h2>
     * <p>初稿只 {@code return List.of()} —— 于是
     * {@code published_ports} 的反序列化失败（多了一个派生字段 {@code exposedOnly}）
     * 表现为<strong>「所有容器的端口列永远是空的」</strong>，
     * 而日志里<strong>一个字都没有</strong>。
     * <p><strong>判据：一个「吞掉异常并降级」的分支，必须留下痕迹</strong> ——
     * 否则它就从「容错」变成了「静默丢数据」。
     *
     * @param json  JSON 字符串
     * @param type  目标类型
     * @param <T>   元素类型
     * @return 列表；失败时为空列表
     */
    private static <T> List<T> fromJsonList(String json, TypeReference<List<T>> type) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return MAPPER.readValue(json, type);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            log.warn("jsonb 列反序列化失败，已降级为空列表（这是静默丢数据，需排查）：{}", ex.getMessage());
            return List.of();
        }
    }
}
