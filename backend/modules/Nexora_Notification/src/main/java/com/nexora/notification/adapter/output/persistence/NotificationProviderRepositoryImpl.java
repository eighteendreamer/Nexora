package com.nexora.notification.adapter.output.persistence;

import static com.nexora.notification.adapter.output.persistence.entity.table.NotificationProviderEntityTableDef.NOTIFICATION_PROVIDER_ENTITY;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.notification.adapter.output.persistence.entity.NotificationProviderEntity;
import com.nexora.notification.adapter.output.persistence.mapper.NotificationProviderMapper;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationProvider;
import com.nexora.notification.domain.model.ProviderConfig;
import com.nexora.notification.domain.model.ProviderSecret;
import com.nexora.notification.domain.repository.NotificationProviderRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * Provider 仓储实现。
 *
 * <h2>⚠️⚠️ {@code config} 是 {@code jsonb} 列</h2>
 * <p>实体上声明了 {@code JsonbStringTypeHandler}（{@code @Column(typeHandler = ...)}）——
 * <strong>不指定它会在真实数据库上直接失败</strong>
 * （{@code varchar} 不能隐式转 {@code jsonb}）。
 *
 * <p>⚠️ 本类只做「{@code Map<String,String>} ↔ JSON 文本」的互转，
 * <strong>不做「哪些键不能出现」的判断</strong> —— 那是
 * {@link ProviderConfig} 构造器的职责（同一规则只能有一个实现）。
 *
 * <h2>⚠️ {@code findUsableByChannel} 的「可用」是<u>库层条件</u></h2>
 * <p>{@code enabled = true} <strong>且</strong> {@code credential_ref IS NOT NULL}。
 * ⚠️ <strong>这条规则在本模块<u>只有这一份实现</u></strong> —— 因此它的
 * <strong>两条反例</strong>（停用 / 无凭据引用）必须由集成测试覆盖
 * （{@code NotificationPersistenceIntegrationTest.不可用的两条分支}），
 * 否则「有人删掉其中任一条件」不会有任何测试变红。
 * ⚠️ 在这里用 SQL 表达而不是「查出来再在 Java 里过滤」：后者会把
 * 「可能有多条」变成调用方的负担（它只要一个）。
 */
@Repository
public class NotificationProviderRepositoryImpl implements NotificationProviderRepository {

    /**
     * 仅用于 JSON 文本 ↔ Map 的互转。{@code ObjectMapper} 的读写操作是线程安全的，
     * 因此可以安全地作为静态常量复用（与 M07 的 {@code RequirementTemplateRepositoryImpl} 同源做法）。
     */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** {@code config} 的类型：字符串到字符串的对象。 */
    private static final TypeReference<Map<String, String>> CONFIG_TYPE =
            new TypeReference<>() {
            };

    private final NotificationProviderMapper notificationProviderMapper;

    /**
     * 构造。
     *
     * @param notificationProviderMapper Provider Mapper
     */
    public NotificationProviderRepositoryImpl(NotificationProviderMapper notificationProviderMapper) {
        this.notificationProviderMapper = notificationProviderMapper;
    }

    @Override
    public Optional<NotificationProvider> findById(long tenantId, long id) {
        NotificationProviderEntity entity =
                notificationProviderMapper.selectOneByQuery(
                        QueryWrapper.create()
                                .where(NOTIFICATION_PROVIDER_ENTITY.ID.eq(id))
                                .and(NOTIFICATION_PROVIDER_ENTITY.TENANT_ID.eq(tenantId)));
        return Optional.ofNullable(entity).map(NotificationProviderRepositoryImpl::toDomain);
    }

    @Override
    public Optional<NotificationProvider> findUsableByChannel(
            long tenantId, NotificationChannel channel) {
        NotificationProviderEntity entity =
                notificationProviderMapper.selectOneByQuery(
                        QueryWrapper.create()
                                .where(NOTIFICATION_PROVIDER_ENTITY.TENANT_ID.eq(tenantId))
                                .and(NOTIFICATION_PROVIDER_ENTITY.CHANNEL.eq(channel.name()))
                                .and(NOTIFICATION_PROVIDER_ENTITY.ENABLED.eq(true))
                                // ⚠️ 没有凭据 = 配了也发不出去 → 不算「可用」。
                                //    ⚠️ 2026-10-31（O-49）由 `credential_ref IS NOT NULL`
                                //    改为 `encrypted_secret IS NOT NULL`：前者指向一个
                                //    **不存在的密钥管理**，于是「可用」的 Provider 永远是 0 条
                                //    → 真实渠道从交付起就发不出（而界面上一切正常）。
                                .and(NOTIFICATION_PROVIDER_ENTITY.ENCRYPTED_SECRET.isNotNull())
                                // ⚠️ 稳定顺序：没有它时「多条可用」返回哪条是不确定的
                                .orderBy(NOTIFICATION_PROVIDER_ENTITY.ID.asc()));
        return Optional.ofNullable(entity).map(NotificationProviderRepositoryImpl::toDomain);
    }

    @Override
    public Optional<NotificationProvider> findByCode(
            long tenantId, NotificationChannel channel, String code) {
        // ⚠️ 刻意**不加** enabled / credential_ref 条件 ——
        //    投递行里记的是**当时**选中的 Provider（快照），重试要按它取回**那份配置**
        NotificationProviderEntity entity =
                notificationProviderMapper.selectOneByQuery(
                        QueryWrapper.create()
                                .where(NOTIFICATION_PROVIDER_ENTITY.TENANT_ID.eq(tenantId))
                                .and(NOTIFICATION_PROVIDER_ENTITY.CHANNEL.eq(channel.name()))
                                .and(NOTIFICATION_PROVIDER_ENTITY.CODE.eq(code)));
        return Optional.ofNullable(entity).map(NotificationProviderRepositoryImpl::toDomain);
    }

    @Override
    public PageSlice<NotificationProvider> list(
            long tenantId, NotificationChannel channel, int page, int pageSize) {
        // ⚠️ 计数与列表用**同一组条件**
        long total = notificationProviderMapper.selectCountByQuery(filter(tenantId, channel));
        List<NotificationProviderEntity> entities =
                notificationProviderMapper.selectListByQuery(
                        filter(tenantId, channel)
                                .orderBy(
                                        NOTIFICATION_PROVIDER_ENTITY.CREATED_AT.desc(),
                                        NOTIFICATION_PROVIDER_ENTITY.ID.desc())
                                .limit((page - 1) * pageSize, pageSize));
        return new PageSlice<>(
                entities.stream().map(NotificationProviderRepositoryImpl::toDomain).toList(),
                total, page, pageSize);
    }

    @Override
    public NotificationProvider insert(NotificationProvider provider) {
        NotificationProviderEntity entity = toEntity(provider);
        notificationProviderMapper.insert(entity);
        // ⚠️ 回填主键（MEMORY.md 2.11）
        return toDomain(entity);
    }

    @Override
    public Optional<NotificationProvider> updateWithVersion(NotificationProvider provider) {
        if (provider.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带 Provider 标识（id 不能为空）");
        }
        long expectedVersion = provider.version();
        NotificationProviderEntity entity = toEntity(provider);
        entity.setVersion(expectedVersion + 1);
        // ⚠️⚠️ 必须显式搬回库里的密文。聚合**不持有**凭据（{@code ProviderConfig} 只有
        //    两个分量），所以 {@code toEntity} 给的是 null；而下面
        //    {@code updateByQuery(entity, false, …)} 的 {@code false} 表示
        //    **不忽略 null**（`MEMORY.md`：置空要用 false）。
        //    ⇒ 不补这一行，「改一次 SMTP 端口」就会**静默清空凭据**，
        //    该 Provider 立刻变成「不可用」，投递开始失败，而没有人改过凭据。
        entity.setEncryptedSecret(existingSecret(provider.tenantId(), provider.id()));

        QueryWrapper wrapper =
                QueryWrapper.create()
                        .where(NOTIFICATION_PROVIDER_ENTITY.ID.eq(provider.id()))
                        .and(NOTIFICATION_PROVIDER_ENTITY.TENANT_ID.eq(provider.tenantId()))
                        .and(NOTIFICATION_PROVIDER_ENTITY.VERSION.eq(expectedVersion));
        int rows = notificationProviderMapper.updateByQuery(entity, false, wrapper);
        return rows == 0 ? Optional.empty() : Optional.of(toDomain(entity));
    }

    @Override
    public ProviderSecret findSecret(long tenantId, long providerId) {
        return ProviderSecret.ofNullable(existingSecret(tenantId, providerId));
    }

    @Override
    public int updateSecret(long tenantId, long providerId, String ciphertext) {
        // ⚠️ 必须**先整行读出来再改一列**，不能用一个只装了密文的空实体去 update：
        //    `updateByQuery(patch, false, …)` 的 false 是「不忽略 null」⇒ 会把
        //    channel / code / config 一起写成 null（NOT NULL 违约）。
        //    而 `updateByQuery(patch, true, …)` 又写不了 NULL ⇒ 清空凭据做不到。
        //    「读整行 → 改一列 → 整行写回」是这里唯一同时满足两者的写法。
        NotificationProviderEntity existing =
                notificationProviderMapper.selectOneByQuery(
                        QueryWrapper.create()
                                .where(NOTIFICATION_PROVIDER_ENTITY.ID.eq(providerId))
                                .and(NOTIFICATION_PROVIDER_ENTITY.TENANT_ID.eq(tenantId)));
        if (existing == null) {
            return 0;
        }
        existing.setEncryptedSecret(ciphertext);
        existing.setUpdatedAt(java.time.Instant.now());
        // ⚠️ `false`（不忽略 null）是**刻意的**：传 null 时要真的清空这一列
        return notificationProviderMapper.update(existing, false);
    }

    /**
     * 读库里现存的密文（<strong>只为「更新配置时别把它冲掉」</strong>）。
     *
     * @param tenantId 租户
     * @param providerId Provider 标识
     * @return 密文；不存在或未配置时为 {@code null}
     */
    private String existingSecret(long tenantId, long providerId) {
        NotificationProviderEntity row =
                notificationProviderMapper.selectOneByQuery(
                        QueryWrapper.create()
                                .select(NOTIFICATION_PROVIDER_ENTITY.ENCRYPTED_SECRET)
                                .where(NOTIFICATION_PROVIDER_ENTITY.ID.eq(providerId))
                                .and(NOTIFICATION_PROVIDER_ENTITY.TENANT_ID.eq(tenantId)));
        return row == null ? null : row.getEncryptedSecret();
    }

    /**
     * 构造过滤条件。
     *
     * @param tenantId 租户标识
     * @param channel  渠道，可为 {@code null}
     * @return 查询条件
     */
    private static QueryWrapper filter(long tenantId, NotificationChannel channel) {
        QueryWrapper wrapper =
                QueryWrapper.create().where(NOTIFICATION_PROVIDER_ENTITY.TENANT_ID.eq(tenantId));
        if (channel != null) {
            wrapper.and(NOTIFICATION_PROVIDER_ENTITY.CHANNEL.eq(channel.name()));
        }
        return wrapper;
    }

    /**
     * 实体 → 领域。
     *
     * @param entity 实体
     * @return 聚合
     */
    private static NotificationProvider toDomain(NotificationProviderEntity entity) {
        ProviderConfig config =
                new ProviderConfig(fromJson(entity.getConfigJson()), entity.getCredentialRef());
        return NotificationProvider.restore(
                entity.getId(),
                entity.getTenantId(),
                NotificationChannel.parse(entity.getChannel()),
                entity.getCode(),
                config,
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getCreatedBy(),
                entity.getCreatedAt(),
                entity.getUpdatedBy(),
                entity.getUpdatedAt(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                // ⚠️ 只把「有没有」带进聚合，密文本身留在实体里（聚合不持有凭据）
                entity.getEncryptedSecret() != null);
    }

    /**
     * 领域 → 实体。
     *
     * @param provider 聚合
     * @return 实体
     */
    private static NotificationProviderEntity toEntity(NotificationProvider provider) {
        NotificationProviderEntity entity = new NotificationProviderEntity();
        entity.setId(provider.id());
        entity.setTenantId(provider.tenantId());
        entity.setChannel(provider.channel().name());
        entity.setCode(provider.code());
        entity.setCredentialRef(provider.config().credentialRef());
        entity.setConfigJson(toJson(provider.config().settings()));
        entity.setEnabled(provider.enabled());
        entity.setVersion(provider.version());
        entity.setCreatedBy(provider.createdBy());
        entity.setCreatedAt(provider.createdAt());
        entity.setUpdatedBy(provider.updatedBy());
        entity.setUpdatedAt(provider.updatedAt());
        return entity;
    }

    /**
     * 把配置序列化成 JSON 文本。
     *
     * <p>⚠️ 空表序列化成 {@code {}} —— 库层 {@code ck_..._config_object} 要求
     * {@code jsonb_typeof(config) = 'object'}，而 {@code null} 或数组都会违反它。
     *
     * @param settings 非敏感配置
     * @return JSON 文本
     */
    private static String toJson(Map<String, String> settings) {
        try {
            return MAPPER.writeValueAsString(settings);
        } catch (JsonProcessingException ex) {
            throw new NexoraException(ErrorCode.INTERNAL_ERROR, "序列化 Provider 配置失败", ex);
        }
    }

    /**
     * 把 JSON 文本还原成配置。
     *
     * <p>⚠️ 列是 {@code jsonb}，因此文本必然是合法 JSON；走到解析失败说明有人
     * 绕过本仓储写了库 —— 那是**数据损坏**，必须报错而不是静默降级成空配置
     * （静默降级会让「Webhook 目标丢了」表现为「投递失败」，离原因很远）。
     *
     * @param json JSON 文本
     * @return 配置表
     */
    private static Map<String, String> fromJson(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return MAPPER.readValue(json, CONFIG_TYPE);
        } catch (JsonProcessingException ex) {
            throw new NexoraException(
                    ErrorCode.INTERNAL_ERROR, "解析 Provider 配置失败（数据可能被绕过仓储写入）", ex);
        }
    }
}
