package com.nexora.storage.adapter.output.persistence;

import static com.nexora.storage.adapter.output.persistence.entity.table.StorageObjectEntityTableDef.STORAGE_OBJECT_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.storage.adapter.output.persistence.entity.StorageObjectEntity;
import com.nexora.storage.adapter.output.persistence.mapper.StorageObjectMapper;
import com.nexora.storage.domain.model.ContentType;
import com.nexora.storage.domain.model.ObjectEtag;
import com.nexora.storage.domain.model.ObjectKey;
import com.nexora.storage.domain.model.ObjectSize;
import com.nexora.storage.domain.model.StorageObject;
import com.nexora.storage.domain.model.StorageStatus;
import com.nexora.storage.domain.repository.StorageObjectRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 对象仓储实现。
 *
 * <p>⚠️ <strong>所有「按业务查」的方法都在 SQL 里带 {@code tenant_id}</strong> ——
 * 不靠应用层过滤。判据（{@code MEMORY.md} 4.10）：应用层过滤会被某一次忘记调用而失效，
 * 而 SQL 里的条件<strong>只要写了就在</strong>。
 *
 * <p>⚠️ <strong>{@code existsByKey} 是唯一的例外</strong>（刻意跨租户）——
 * 它只返回布尔，不返回任何内容，用途见 {@link StorageObjectRepository#existsByKey}。
 */
@Repository
public class StorageObjectRepositoryImpl implements StorageObjectRepository {

    private final StorageObjectMapper storageObjectMapper;

    /**
     * 构造。
     *
     * @param storageObjectMapper 对象 Mapper
     */
    public StorageObjectRepositoryImpl(StorageObjectMapper storageObjectMapper) {
        this.storageObjectMapper = storageObjectMapper;
    }

    @Override
    public Optional<StorageObject> findById(long tenantId, long id) {
        StorageObjectEntity entity =
                storageObjectMapper.selectOneByQuery(
                        QueryWrapper.create()
                                .where(STORAGE_OBJECT_ENTITY.ID.eq(id))
                                .and(STORAGE_OBJECT_ENTITY.TENANT_ID.eq(tenantId)));
        return Optional.ofNullable(entity).map(StorageObjectRepositoryImpl::toDomain);
    }

    @Override
    public Optional<StorageObject> findByKey(long tenantId, ObjectKey key) {
        StorageObjectEntity entity =
                storageObjectMapper.selectOneByQuery(
                        QueryWrapper.create()
                                .where(STORAGE_OBJECT_ENTITY.OBJECT_KEY.eq(key.value()))
                                .and(STORAGE_OBJECT_ENTITY.TENANT_ID.eq(tenantId)));
        return Optional.ofNullable(entity).map(StorageObjectRepositoryImpl::toDomain);
    }

    @Override
    public boolean existsByKey(ObjectKey key) {
        // ⚠️ 刻意**不带** tenant_id —— 只用于区分 400（未签发）与 404（别的租户的）
        //    它只返回布尔，不返回任何内容，因此「跨租户读到别人的数据」在形状上不可能
        return storageObjectMapper.selectCountByQuery(
                        QueryWrapper.create().where(STORAGE_OBJECT_ENTITY.OBJECT_KEY.eq(key.value())))
                > 0;
    }

    @Override
    public PageSlice<StorageObject> list(long tenantId, StorageStatus status, int page, int pageSize) {
        // ⚠️ 计数与列表用**同一组条件**（否则「列表 3 条、总数 10 条」）
        //    两次都新建 wrapper —— selectCountByQuery 会临时改写查询列
        long total = storageObjectMapper.selectCountByQuery(filter(tenantId, status));
        List<StorageObjectEntity> entities =
                storageObjectMapper.selectListByQuery(
                        filter(tenantId, status)
                                // 排序：最近创建优先；id 参与排序给同一 created_at 一个稳定顺序，
                                // 否则分页时它们可能重复或遗漏
                                .orderBy(
                                        STORAGE_OBJECT_ENTITY.CREATED_AT.desc(),
                                        STORAGE_OBJECT_ENTITY.ID.desc())
                                .limit((page - 1) * pageSize, pageSize));
        return new PageSlice<>(
                entities.stream().map(StorageObjectRepositoryImpl::toDomain).toList(),
                total, page, pageSize);
    }

    @Override
    public StorageObject insert(StorageObject object) {
        StorageObjectEntity entity = toEntity(object);
        storageObjectMapper.insert(entity);
        // ⚠️ 回填主键（MEMORY.md 2.11：调用方拿这个返回值要能继续干活）
        return toDomain(entity);
    }

    @Override
    public Optional<StorageObject> updateWithVersion(StorageObject object) {
        if (object.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带对象标识（id 不能为空）");
        }
        long expectedVersion = object.version();
        StorageObjectEntity entity = toEntity(object);
        entity.setVersion(expectedVersion + 1);

        QueryWrapper wrapper =
                QueryWrapper.create()
                        .where(STORAGE_OBJECT_ENTITY.ID.eq(object.id()))
                        .and(STORAGE_OBJECT_ENTITY.TENANT_ID.eq(object.tenantId()))
                        .and(STORAGE_OBJECT_ENTITY.VERSION.eq(expectedVersion));
        // ⚠️ ignoreNulls = false：本模块的更新**必须**把 null 写进去
        //    （例如 markDeleted 之后 size/etag 仍为空、而 verifiedAt 保持原值）
        int rows = storageObjectMapper.updateByQuery(entity, false, wrapper);
        return rows == 0 ? Optional.empty() : Optional.of(toDomain(entity));
    }

    @Override
    public List<StorageObject> findExpired(Instant before, int limit) {
        return storageObjectMapper.selectListByQuery(
                        QueryWrapper.create()
                                .where(STORAGE_OBJECT_ENTITY.EXPIRES_AT.le(before))
                                .and(STORAGE_OBJECT_ENTITY.DELETED_AT.isNull())
                                .orderBy(STORAGE_OBJECT_ENTITY.EXPIRES_AT.asc())
                                .limit(limit))
                .stream()
                .map(StorageObjectRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public List<StorageObject> findOrphans(Instant before, int limit) {
        return storageObjectMapper.selectListByQuery(
                        QueryWrapper.create()
                                .where(STORAGE_OBJECT_ENTITY.STATUS.eq(StorageStatus.PENDING.name()))
                                .and(STORAGE_OBJECT_ENTITY.CREATED_AT.lt(before))
                                .orderBy(STORAGE_OBJECT_ENTITY.CREATED_AT.asc())
                                .limit(limit))
                .stream()
                .map(StorageObjectRepositoryImpl::toDomain)
                .toList();
    }

    /**
     * 构造列表 / 计数的筛选条件（**唯一一处** —— 两次查询共用它）。
     *
     * @param tenantId 租户标识
     * @param status   状态过滤，{@code null} 表示全部
     * @return wrapper
     */
    private static QueryWrapper filter(long tenantId, StorageStatus status) {
        QueryWrapper wrapper =
                QueryWrapper.create()
                        .where(STORAGE_OBJECT_ENTITY.TENANT_ID.eq(tenantId))
                        // ⚠️ 已删除的行不出现在列表里
                        .and(STORAGE_OBJECT_ENTITY.DELETED_AT.isNull());
        if (status != null) {
            wrapper.and(STORAGE_OBJECT_ENTITY.STATUS.eq(status.name()));
        }
        return wrapper;
    }

    /**
     * 领域对象 → 实体。
     *
     * @param object 对象
     * @return 实体
     */
    private static StorageObjectEntity toEntity(StorageObject object) {
        StorageObjectEntity entity = new StorageObjectEntity();
        entity.setId(object.id());
        entity.setTenantId(object.tenantId());
        entity.setObjectKey(object.key().value());
        entity.setStatus(object.status().name());
        entity.setDeclaredSize(object.declaredSize() == null ? null : object.declaredSize().bytes());
        entity.setSize(object.size() == null ? null : object.size().bytes());
        entity.setContentType(object.contentType() == null ? null : object.contentType().value());
        entity.setEtag(object.etag() == null ? null : object.etag().value());
        entity.setUploadId(object.uploadId());
        entity.setCreatedBy(object.createdBy());
        entity.setCreatedAt(object.createdAt());
        entity.setVerifiedAt(object.verifiedAt());
        entity.setDeletedAt(object.deletedAt());
        entity.setExpiresAt(object.expiresAt());
        entity.setVersion(object.version());
        return entity;
    }

    /**
     * 实体 → 领域对象。
     *
     * <p>⚠️ 走 {@code restore} 而不是构造器 —— 后者会做<strong>业务校验</strong>
     * （例如「小文件不得带分片 id」），而库里可能有历史数据不该在这里被拒。
     * <strong>形状仍然校验</strong>（键的租户前缀），因为形状不合说明
     * <strong>有人绕过领域层写了库</strong>。
     *
     * @param entity 实体
     * @return 对象
     */
    private static StorageObject toDomain(StorageObjectEntity entity) {
        return StorageObject.restore(
                entity.getId(),
                entity.getTenantId(),
                new ObjectKey(entity.getObjectKey()),
                StorageStatus.valueOf(entity.getStatus()),
                ObjectSize.orNull(entity.getDeclaredSize()),
                ObjectSize.orNull(entity.getSize()),
                ContentType.orNull(entity.getContentType()),
                entity.getEtag() == null ? null : new ObjectEtag(entity.getEtag()),
                entity.getUploadId(),
                entity.getCreatedBy(),
                entity.getCreatedAt(),
                entity.getVerifiedAt(),
                entity.getDeletedAt(),
                entity.getExpiresAt(),
                entity.getVersion() == null ? 0L : entity.getVersion());
    }
}
