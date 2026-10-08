package com.nexora.storage.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.api.StorageFacade;
import com.nexora.storage.api.StorageObjectSnapshot;
import com.nexora.storage.domain.StorageErrorCode;
import com.nexora.storage.domain.model.ObjectKey;
import com.nexora.storage.domain.model.StorageObject;
import com.nexora.storage.domain.repository.StorageObjectRepository;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 对象存储门面的实现（{@code 01-module-design.md} §一）。
 *
 * <p>⚠️ 它<strong>只做委托与拼装</strong>，不含业务规则 ——
 * 规则在 {@code domain}（{@code ObjectKeyPolicy} 与聚合）。
 * 本类存在的原因是<strong>跨模块调用的落点必须在 {@code infrastructure}</strong>
 * （AGENTS.md：模块只通过 Facade / 事件 / Adapter 通信）。
 */
@Component
public class StorageFacadeImpl implements StorageFacade {

    private final StorageObjectRepository repository;

    /**
     * 构造。
     *
     * @param repository 对象仓储
     */
    public StorageFacadeImpl(StorageObjectRepository repository) {
        this.repository = repository;
    }

    @Override
    public void requireIssued(String key, long tenantId) {
        // ① 形状先过一遍 —— 形状不合时不必查库，且能给出可读的 400
        ObjectKey objectKey = new ObjectKey(key);

        // ② 本租户下找得到 → 通过（但**已删除的不能通过**）
        Optional<StorageObject> own = repository.findByKey(tenantId, objectKey);
        if (own.isPresent()) {
            StorageObject object = own.get();
            if (object.isDeleted()) {
                throw new NexoraException(
                        StorageErrorCode.STORAGE_OBJECT_DELETED, "对象已删除，无法再登记：" + key);
            }
            return;
        }

        // ③ 本租户找不到 —— 区分「压根没签发过」与「别的租户的」
        //    ⚠️ 后者返回 404 而不是 403：403 会外泄「这个键存在」（MEMORY.md 4.10）
        if (repository.existsByKey(objectKey)) {
            throw new NexoraException(
                    StorageErrorCode.STORAGE_OBJECT_NOT_FOUND, "对象不存在：" + key);
        }
        throw new NexoraException(
                StorageErrorCode.STORAGE_KEY_NOT_ISSUED,
                "对象键不是本平台签发的，请先申请上传：" + key);
    }

    @Override
    public Optional<StorageObjectSnapshot> findSnapshot(long tenantId, String key) {
        ObjectKey objectKey = new ObjectKey(key);
        return repository.findByKey(tenantId, objectKey).map(StorageFacadeImpl::toSnapshot);
    }

    /**
     * 聚合 → 对外快照。
     *
     * <p>⚠️ <strong>不暴露预签名 URL</strong>（{@code 01-module-design} D8）——
     * 快照里根本没有这个字段。
     *
     * @param object 对象
     * @return 快照
     */
    private static StorageObjectSnapshot toSnapshot(StorageObject object) {
        return new StorageObjectSnapshot(
                object.key().value(),
                object.status().name(),
                object.size() == null ? null : object.size().bytes(),
                object.etag() == null ? null : object.etag().value(),
                object.contentType() == null ? null : object.contentType().value(),
                object.verifiedAt(),
                object.expiresAt());
    }
}
