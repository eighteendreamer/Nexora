package com.nexora.storage.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.domain.StorageErrorCode;
import com.nexora.storage.domain.service.ObjectKeyPolicy;
import java.time.Instant;
import java.util.Objects;

/**
 * 对象存储中的一个对象（{@code 02-domain-model.md} §二）。
 *
 * <p><strong>本模块唯一的聚合</strong> —— 因为「归属」（这个文件属于哪个需求 / 任务 / 用例）
 * 被 {@code 00-scope} D3 排除出去了，而 Bucket / Folder 被 D2 / D4 收缩掉了
 * （一个是配置项，一个不是实体）。
 *
 * <h2>⚠️⚠️ 不变式 4：没有 {@code setStatus}</h2>
 * <p>{@code PENDING → READY} <strong>只能由 {@link #markVerified} 驱动</strong>。
 * 若给一个 {@code setStatus}，调用方（或控制器）就会用它 ——
 * 而「<strong>客户端说传完了</strong>」<strong>不是证据</strong>
 * （{@code 01-module-design} D4）。
 * <p><strong>「不给这个方法」比「给了但约定不用」可靠</strong>（{@code MEMORY.md} 1.12）。
 *
 * <h2>⚠️ 不变式 6：对象<u>不可变</u></h2>
 * <p>一旦 {@code READY}，<strong>没有「改 key」的方法</strong> ——
 * 覆盖会让「已登记的附件内容变了」而不报错（消费方存的是 key，字节换了 key 没换）。
 * <strong>改文件 = 新 key。</strong>
 */
public class StorageObject {

    /** 对象标识，数据库生成；新建时为 {@code null}。 */
    private Long id;

    /** 租户标识。**不可变**。 */
    private final long tenantId;

    /** 对象键。**构造后不可变**（见不变式 6）。 */
    private final ObjectKey key;

    /** 状态。**只能通过领域方法改变**（见不变式 4）。 */
    private StorageStatus status;

    /** 预分配时客户端申报的大小，仅用于决定单次 / 分片。 */
    private final ObjectSize declaredSize;

    /** 核实后的真实大小；{@code PENDING} / {@code FAILED} 时为 {@code null}。 */
    private ObjectSize size;

    /** MIME 类型，可空。 */
    private ContentType contentType;

    /** provider 返回的 ETag；{@code READY} 时必填。 */
    private ObjectEtag etag;

    /** 分片上传的会话 id；仅申报大小 > 8 MiB 时可能有值。 */
    private final String uploadId;

    /** 创建人。 */
    private final String createdBy;

    /** 创建时刻。**不可变**。 */
    private final Instant createdAt;

    /** 核实通过的时刻；{@code READY} 时必填。 */
    private Instant verifiedAt;

    /** 删除时刻；{@code DELETED} 时必填。 */
    private Instant deletedAt;

    /** 到期时刻；{@code null} 表示不过期。 */
    private Instant expiresAt;

    /** 乐观锁版本。 */
    private long version;

    /**
     * 新建一个「已签发未核实」的对象。
     *
     * <p>⚠️ 它<strong>只在预分配时调用</strong> —— 状态恒为 {@code PENDING}，
     * 且 {@code size} / {@code etag} / {@code verifiedAt} 恒为 {@code null}
     * （它们是「核实过」的证据，而此刻还没核实）。
     *
     * @param tenantId     租户标识
     * @param key          对象键（形状已校验，且前缀必须等于 {@code tenantId}）
     * @param declaredSize 客户端申报的大小，可为 {@code null}
     * @param contentType  MIME 类型，可为 {@code null}
     * @param uploadId     分片会话 id，可为 {@code null}
     * @param createdBy    创建人
     * @param createdAt    创建时刻
     * @param expiresAt    到期时刻，可为 {@code null}
     * @throws NexoraException 键的租户前缀与 {@code tenantId} 不符，或小文件带了分片 id
     */
    public StorageObject(
            long tenantId,
            ObjectKey key,
            ObjectSize declaredSize,
            ContentType contentType,
            String uploadId,
            String createdBy,
            Instant createdAt,
            Instant expiresAt) {
        requireTenant(tenantId);
        requireKeyTenant(key, tenantId);
        requireMultipartShape(declaredSize, uploadId);
        requireExpiresAfterCreated(expiresAt, createdAt);

        this.tenantId = tenantId;
        this.key = Objects.requireNonNull(key, "对象键不可为空");
        this.declaredSize = declaredSize;
        this.contentType = contentType;
        this.uploadId = uploadId;
        this.createdBy = Objects.requireNonNull(createdBy, "创建人不可为空");
        this.createdAt = Objects.requireNonNull(createdAt, "创建时刻不可为空");
        this.expiresAt = expiresAt;
        this.status = StorageStatus.PENDING;
        this.version = 0L;
    }

    /**
     * 从持久化状态还原。
     *
     * <p>⚠️ <strong>它不做业务校验</strong>（除了形状）—— 库里的行是「已经发生过的事实」，
     * 用它来校验只会让「历史数据不合新规则」变成启动失败。
     * 形状仍然校验，因为形状不合的行说明<strong>有人绕过领域层写了库</strong>。
     *
     * @param id           对象标识
     * @param tenantId     租户标识
     * @param key          对象键
     * @param status       状态
     * @param declaredSize 申报大小，可为 {@code null}
     * @param size         真实大小，可为 {@code null}
     * @param contentType  MIME 类型，可为 {@code null}
     * @param etag         ETag，可为 {@code null}
     * @param uploadId     分片会话 id，可为 {@code null}
     * @param createdBy    创建人
     * @param createdAt    创建时刻
     * @param verifiedAt   核实时刻，可为 {@code null}
     * @param deletedAt    删除时刻，可为 {@code null}
     * @param expiresAt    到期时刻，可为 {@code null}
     * @param version      乐观锁版本
     * @return 聚合
     */
    public static StorageObject restore(
            Long id,
            long tenantId,
            ObjectKey key,
            StorageStatus status,
            ObjectSize declaredSize,
            ObjectSize size,
            ContentType contentType,
            ObjectEtag etag,
            String uploadId,
            String createdBy,
            Instant createdAt,
            Instant verifiedAt,
            Instant deletedAt,
            Instant expiresAt,
            long version) {
        requireKeyTenant(key, tenantId);

        StorageObject object =
                new StorageObject(
                        tenantId, key, declaredSize, contentType, uploadId, createdBy, createdAt,
                        expiresAt);
        object.id = id;
        object.status = Objects.requireNonNull(status, "状态不可为空");
        object.size = size;
        object.etag = etag;
        object.verifiedAt = verifiedAt;
        object.deletedAt = deletedAt;
        object.version = version;
        return object;
    }

    // ── 领域方法（**只有这三个能改状态**）──────────────────────────

    /**
     * 核实通过：{@code PENDING → READY}。
     *
     * <p>⚠️ 参数里的 {@code size} / {@code etag} <strong>来自 provider 的 {@code stat()}</strong>，
     * <strong>不是</strong>客户端申报的值 —— 「客户端说传完了」不是证据
     * （{@code 01-module-design} D4）。
     *
     * <p>⚠️ 若当前已是 {@code READY}，本方法<strong>幂等</strong>：
     * 重新写入 {@code size} / {@code etag}（provider 的 ETag 可能因分片方式不同而变），
     * 并刷新 {@code verifiedAt}。调用方据此决定<strong>要不要发事件</strong>
     * （重复核实<strong>不</strong>发，见 {@code 06-event-contract.md} §6.2）。
     *
     * @param size        真实大小（&gt; 0）
     * @param etag        ETag
     * @param contentType MIME 类型，可为 {@code null}（provider 没返回时保持原值）
     * @param at          核实时刻
     * @throws NexoraException 当前状态不是 {@code PENDING} 也不是 {@code READY}
     */
    public void markVerified(ObjectSize size, ObjectEtag etag, ContentType contentType, Instant at) {
        requireNotDeleted("核实");
        Objects.requireNonNull(size, "真实大小不可为空");
        Objects.requireNonNull(etag, "ETag 不可为空");
        Objects.requireNonNull(at, "核实时刻不可为空");

        this.status = StorageStatus.READY;
        this.size = size;
        this.etag = etag;
        if (contentType != null) {
            this.contentType = contentType;
        }
        this.verifiedAt = at;
    }

    /**
     * 核实失败：{@code PENDING → FAILED}。
     *
     * <p>⚠️ 语义是「<strong>服务端 stat() 发现存储里没有字节</strong>」，
     * 而不是「客户端说失败了」。
     *
     * <p>⚠️ <strong>不记录失败时刻</strong> —— 库里没有这一列
     * （{@code 03-database-design} §3.1），而事件的 {@code failedAt}
     * 由发布时刻承担。
     *
     * @throws NexoraException 当前状态不是 {@code PENDING}
     */
    public void markAbsent() {
        if (status != StorageStatus.PENDING) {
            throw new NexoraException(
                    StorageErrorCode.STORAGE_OBJECT_NOT_PENDING,
                    "只有「已签发未核实」的对象才能标记为核实失败，当前：" + status);
        }
        this.status = StorageStatus.FAILED;
    }

    /**
     * 标记删除（终态）。
     *
     * <p>⚠️ <strong>它只标记，不删字节</strong> —— 真删由独立动作做
     * （{@code 03-database-design} §7.2：合并成一步会让误删<strong>无法恢复</strong>）。
     *
     * <p>⚠️ 本方法<strong>幂等</strong>：已 {@code DELETED} 再调不抛错
     * （清理任务可能重跑）。
     *
     * @param expired 是否因到期而删（区别于「有人删了它」）
     * @param at      删除时刻
     * @throws NexoraException {@code at} 为空
     */
    public void markDeleted(boolean expired, Instant at) {
        Objects.requireNonNull(at, "删除时刻不可为空");
        this.status = StorageStatus.DELETED;
        this.deletedAt = at;
    }

    // ── 只读判定 ──────────────────────────────────────────────

    /**
     * 是否已删除。
     *
     * @return {@code DELETED} 时为 {@code true}
     */
    public boolean isDeleted() {
        return status == StorageStatus.DELETED;
    }

    /**
     * 是否已核实。
     *
     * @return {@code READY} 时为 {@code true}
     */
    public boolean isReady() {
        return status == StorageStatus.READY;
    }

    /**
     * 是否需要分片上传。
     *
     * @return 申报大小超过 8 MiB 时为 {@code true}
     */
    public boolean requiresMultipart() {
        return declaredSize != null && declaredSize.requiresMultipart();
    }

    /**
     * 要求当前对象是<strong>分片上传</strong>（有 {@code uploadId}）。
     *
     * <p>⚠️ 判据是 {@code uploadId != null}，**不是** {@link #requiresMultipart()}：
     * 后者看的是「申报大小超没超过阈值」—— 而一个申报 100 MiB、实际走了单次 PUT 的对象
     * 也会让它返回 {@code true}。<strong>「应该分片」与「真的是分片」是两件事。</strong>
     *
     * @throws NexoraException 不是分片上传 / 已删除
     */
    public void requireMultipart() {
        if (status == StorageStatus.DELETED) {
            throw new NexoraException(StorageErrorCode.STORAGE_OBJECT_DELETED, "对象已删除");
        }
        if (uploadId == null) {
            throw new NexoraException(
                    StorageErrorCode.STORAGE_OBJECT_NOT_MULTIPART,
                    "该对象不是分片上传（没有分片会话），请改用单次上传");
        }
    }

    /**
     * 要求当前状态是 {@code READY}。
     *
     * @throws NexoraException 当前不是 {@code READY}
     */
    public void requireReady() {
        if (status == StorageStatus.DELETED) {
            throw new NexoraException(StorageErrorCode.STORAGE_OBJECT_DELETED, "对象已删除");
        }
        if (status != StorageStatus.READY) {
            throw new NexoraException(
                    StorageErrorCode.STORAGE_OBJECT_NOT_READY, "对象尚未核实通过，当前：" + status);
        }
    }

    // ── 私有校验（**不变式的落点**）────────────────────────────────

    private static void requireTenant(long tenantId) {
        if (tenantId <= 0) {
            throw new NexoraException(
                    StorageErrorCode.STORAGE_KEY_TENANT_MISMATCH, "租户标识必须为正数：" + tenantId);
        }
    }

    /**
     * ⚠️ 本模块<strong>最重要的一条不变式</strong>（{@code 02-domain-model} 不变式 1）。
     *
     * <p>⚠️ <strong>委托给 {@link ObjectKeyPolicy#requireMatches}，本类<u>不</u>自己实现</strong> ——
     * 同一规则只能有一处实现（{@code MEMORY.md} 1.12）：
     * 分到两处就会出现「两边规则不一致而没人发现」。
     *
     * <p>库层同源：{@code ck_storage_object_key_tenant}
     * （{@code split_part(object_key,'/',1) = 't' || tenant_id}）。
     * <p><strong>两层都要有</strong>：库层挡住「绕过领域层的写」，领域层给出<strong>可读的 400</strong>。
     */
    private static void requireKeyTenant(ObjectKey key, long tenantId) {
        ObjectKeyPolicy.requireMatches(key, tenantId);
    }

    /** 库层同源：{@code ck_storage_object_multipart_shape}（**方向是单向的**）。 */
    private static void requireMultipartShape(ObjectSize declaredSize, String uploadId) {
        if (declaredSize != null && !declaredSize.requiresMultipart() && uploadId != null) {
            throw new NexoraException(
                    StorageErrorCode.STORAGE_SIZE_OUT_OF_RANGE,
                    "申报大小不超过 8 MiB 时不得携带分片会话 id");
        }
    }

    /** 库层同源：{@code ck_storage_object_expires_after_created}。 */
    private static void requireExpiresAfterCreated(Instant expiresAt, Instant createdAt) {
        if (expiresAt != null && createdAt != null && !expiresAt.isAfter(createdAt)) {
            throw new NexoraException(
                    StorageErrorCode.STORAGE_SIZE_OUT_OF_RANGE, "到期时刻必须在创建时刻之后");
        }
    }

    private void requireNotDeleted(String action) {
        if (status == StorageStatus.DELETED) {
            throw new NexoraException(
                    StorageErrorCode.STORAGE_OBJECT_DELETED, "对象已删除，无法" + action);
        }
    }

    // ── 取值 ──────────────────────────────────────────────────

    public Long id() {
        return id;
    }

    public long tenantId() {
        return tenantId;
    }

    public ObjectKey key() {
        return key;
    }

    public StorageStatus status() {
        return status;
    }

    public ObjectSize declaredSize() {
        return declaredSize;
    }

    public ObjectSize size() {
        return size;
    }

    public ContentType contentType() {
        return contentType;
    }

    public ObjectEtag etag() {
        return etag;
    }

    public String uploadId() {
        return uploadId;
    }

    public String createdBy() {
        return createdBy;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant verifiedAt() {
        return verifiedAt;
    }

    public Instant deletedAt() {
        return deletedAt;
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    public long version() {
        return version;
    }
}
