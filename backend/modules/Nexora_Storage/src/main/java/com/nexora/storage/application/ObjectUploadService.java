package com.nexora.storage.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.application.command.PresignUploadCommand;
import com.nexora.storage.application.query.PresignResult;
import com.nexora.storage.domain.StorageErrorCode;
import com.nexora.storage.domain.event.StorageObjectFailedEvent;
import com.nexora.storage.domain.event.StorageObjectVerifiedEvent;
import com.nexora.storage.domain.model.ObjectKey;
import com.nexora.storage.domain.model.StorageObject;
import com.nexora.storage.domain.port.ObjectStat;
import com.nexora.storage.domain.port.PresignedUpload;
import com.nexora.storage.domain.port.StorageProvider;
import com.nexora.storage.domain.repository.StorageObjectRepository;
import com.nexora.storage.domain.service.ObjectKeyPolicy;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 上传与核实的应用服务（{@code 01-module-design.md} D4/D9 与 §2.10 的对接协议）。
 *
 * <h2>⚠️⚠️ 本模块的核心：第 ③ 步（核实）<u>不能省</u></h2>
 * <pre>
 * ① 客户端 → 本模块  presign          → { id, key, url, … }   [落 PENDING 行]
 * ② 客户端 → 对象存储 PUT {url}
 * ③ 客户端 → 本模块  verify           → { size, etag }        [stat 核实 → READY]
 * ④ 客户端 → M07   登记元数据（带 key）
 * </pre>
 * <p>若跳过 ③ 直接做 ④，附件会在<strong>「存储里没有字节」</strong>的情况下被登记为 {@code READY}。
 */
@Service
public class ObjectUploadService {

    /**
     * 上传地址的有效期（{@code 01-module-design} D7）。
     *
     * <p>⚠️ <strong>15 分钟</strong>：100 MB 在慢网络下要几分钟，太短会让大文件必然失败。
     */
    private static final Duration UPLOAD_TTL = Duration.ofMinutes(15);

    private final StorageObjectRepository repository;
    private final StorageProvider provider;
    private final StorageAccessGuard guard;
    private final StorageWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param repository   对象仓储
     * @param provider     对象存储端口
     * @param guard        上下文守卫
     * @param writeSupport 写支持（审计 / 事件）
     */
    public ObjectUploadService(
            StorageObjectRepository repository,
            StorageProvider provider,
            StorageAccessGuard guard,
            StorageWriteSupport writeSupport) {
        this.repository = repository;
        this.provider = provider;
        this.guard = guard;
        this.writeSupport = writeSupport;
    }

    /**
     * 预分配：签发一个键与上传地址，并落一行 {@code PENDING}。
     *
     * <h2>⚠️ 顺序：<u>先问 provider，再落库</u></h2>
     * <p>{@code 01-module-design} D9：「预分配失败必须 503，<strong>不能</strong>『先返回 URL 再补记录』」。
     * <p>本方法先调 {@code provider.presignUpload}（外部调用），<strong>成功后才</strong>插库 ——
     * 因此<strong>不存在「URL 已经给出去了、而记录还没落」的窗口</strong>。
     * <p>⚠️ 反过来（先插库再调 provider）会把一次<strong>网络调用包在数据库事务里</strong> ——
     * 连接被占住的时间不可控。
     *
     * @param command 命令
     * @return 预分配结果
     * @throws NexoraException provider 不可达（503）
     */
    @Transactional
    public PresignResult presign(PresignUploadCommand command) {
        long tenantId = guard.tenantId();
        Instant now = Instant.now();

        ObjectKey key = ObjectKeyPolicy.issue(tenantId, now);

        // ⚠️ 先问 provider：它失败时下面一行都不会发生
        PresignedUpload upload =
                provider.presignUpload(
                        key.value(), command.declaredSize().bytes(), command.contentType(), UPLOAD_TTL);

        StorageObject object =
                new StorageObject(
                        tenantId,
                        key,
                        command.declaredSize(),
                        command.contentType(),
                        upload.multipart() ? upload.uploadId() : null,
                        guard.operator(),
                        now,
                        null);

        StorageObject created = repository.insert(object);

        // ⚠️ **不发事件**（06-event-contract §2.2）：签发是高频的，而订阅方关心的是「字节到了」。
        //    且签发响应含预签名 URL（凭据），而事件会被持久化。
        writeSupport.audit(
                created.id(),
                StorageWriteSupport.ACTION_PRESIGN,
                false,
                "预分配 key=" + key.value() + " declaredSize=" + command.declaredSize().bytes()
                        + " multipart=" + upload.multipart());

        return new PresignResult(
                created.id(),
                key.value(),
                created.status().name(),
                upload,
                upload.expiresAt());
    }

    /**
     * 核实：调 {@code provider.stat()} 判定「字节真的在不在」。
     *
     * <h2>⚠️ 「客户端说传完了」<u>不是</u>证据</h2>
     * <p>只有 {@code stat} 能证明。它返回空时<strong>必须</strong>把对象标记为 {@code FAILED}，
     * 而不是「先当成功」。
     *
     * <h2>⚠️ 幂等</h2>
     * <p>已 {@code READY} 的对象再核实：<strong>重新 {@code stat} 并更新</strong>
     * （provider 的 ETag 可能因分片方式不同而变），但<strong>不再发事件</strong>
     * （{@code 06-event-contract} §6.2：重复发会让 M07/M08/M09 重复置位、发重复通知）。
     *
     * @param id 对象标识
     * @return 核实后的对象
     * @throws NexoraException 对象不存在 / 已删除 / 存储里没有字节
     */
    @Transactional
    public StorageObject verify(long id) {
        long tenantId = guard.tenantId();
        Instant now = Instant.now();

        StorageObject object =
                repository.findById(tenantId, id)
                        .orElseThrow(
                                () ->
                                        new NexoraException(
                                                StorageErrorCode.STORAGE_OBJECT_NOT_FOUND,
                                                "对象不存在：" + id));

        if (object.isDeleted()) {
            throw new NexoraException(StorageErrorCode.STORAGE_OBJECT_DELETED, "对象已删除，无法核实");
        }

        boolean wasReady = object.isReady();
        Optional<ObjectStat> stat = provider.stat(object.key().value());

        if (stat.isEmpty()) {
            // ⚠️ 核实失败：存储里没有字节。**只从 PENDING 转到 FAILED** ——
            //    已是 READY 的对象走到这里说明字节被人删了，那不该静默改状态（见下）
            if (wasReady) {
                throw new NexoraException(
                        StorageErrorCode.STORAGE_OBJECT_ABSENT,
                        "对象已核实过，但存储里现在找不到字节：" + object.key().value());
            }
            object.markAbsent();
            StorageObject updated = update(object);
            writeSupport.audit(
                    updated.id(),
                    StorageWriteSupport.ACTION_VERIFY,
                    false,
                    "核实失败 key=" + object.key().value() + " reason="
                            + StorageObjectFailedEvent.REASON_ABSENT);
            writeSupport.publish(List.of(StorageObjectFailedEvent.of(
                    tenantId, object.key().value(),
                    StorageObjectFailedEvent.REASON_ABSENT, now)));
            return updated;
        }

        ObjectStat fact = stat.get();
        object.markVerified(fact.size(), fact.etag(), fact.contentType(), now);
        StorageObject updated = update(object);

        writeSupport.audit(
                updated.id(),
                StorageWriteSupport.ACTION_VERIFY,
                false,
                "核实通过 key=" + object.key().value() + " size=" + fact.size().bytes());

        // ⚠️ 已 READY 再核实 → **不发事件**（§6.2）
        if (!wasReady) {
            writeSupport.publish(List.of(StorageObjectVerifiedEvent.of(
                    tenantId,
                    object.key().value(),
                    fact.size().bytes(),
                    fact.etag().value(),
                    fact.contentType() == null ? null : fact.contentType().value(),
                    now)));
        }
        return updated;
    }

    /**
     * 乐观锁更新（**冲突时抛 409**）。
     *
     * <p>⚠️ 核实接口<strong>没有</strong>客户端传来的 {@code version}
     * （{@code 04-api-contract} §3.4：请求无 body），因此这里用的是
     * <strong>刚从库里读到的版本</strong> —— 冲突意味着「读到写之间有人改了」，
     * 那是真实的并发，应当抛 409 让客户端重试。
     *
     * @param object 对象
     * @return 更新后的对象
     */
    private StorageObject update(StorageObject object) {
        return repository
                .updateWithVersion(object)
                .orElseThrow(() -> writeSupport.concurrent(object.version()));
    }
}
