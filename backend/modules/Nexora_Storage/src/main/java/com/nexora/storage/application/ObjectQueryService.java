package com.nexora.storage.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.storage.application.query.DownloadUrl;
import com.nexora.storage.domain.StorageErrorCode;
import com.nexora.storage.domain.model.ObjectKey;
import com.nexora.storage.domain.model.StorageObject;
import com.nexora.storage.domain.model.StorageStatus;
import com.nexora.storage.domain.port.StorageProvider;
import com.nexora.storage.domain.port.UploadedPart;
import com.nexora.storage.domain.repository.StorageObjectRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 对象的读服务（{@code 04-api-contract.md} 端点 2 / 3 / 8）。
 *
 * <h2>⚠️ 读操作<u>不碰</u>对象存储（除下载 URL 外）</h2>
 * <p>列表与详情只读数据库 —— 因此<strong>对象存储挂掉时它们仍然可用</strong>
 * （{@code 01-module-design} D9 的降级矩阵：「读可降级、写必须失败」）。
 */
@Service
public class ObjectQueryService {

    /**
     * 下载地址的有效期（{@code 01-module-design} D7）。
     *
     * <p>⚠️ <strong>5 分钟</strong>，比上传（15 分钟）短得多 ——
     * 因为下载 URL <strong>一旦泄露就是「可直接读取文件」的凭据</strong>。
     */
    private static final Duration DOWNLOAD_TTL = Duration.ofMinutes(5);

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
     * @param writeSupport 写支持（审计）
     */
    public ObjectQueryService(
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
     * 列表（本租户、未删除）。
     *
     * @param status   状态过滤，可为 {@code null}
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @Transactional(readOnly = true)
    public PageSlice<StorageObject> list(StorageStatus status, int page, int pageSize) {
        return repository.list(guard.tenantId(), status, page, pageSize);
    }

    /**
     * 详情。
     *
     * @param id 对象标识
     * @return 对象
     * @throws NexoraException 不存在或不属于本租户（**404**）
     */
    @Transactional(readOnly = true)
    public StorageObject detail(long id) {
        return require(id);
    }

    /**
     * 签发下载地址。
     *
     * <p>⚠️ <strong>只有 {@code READY} 的对象才能下载</strong> ——
     * {@code PENDING} 时存储里还没有字节，签出来的 URL 会让用户拿到 404，
     * 而那个错误来自对象存储、<strong>看起来像平台故障</strong>。
     *
     * @param id       对象标识
     * @param fileName 建议文件名，可为 {@code null}
     * @return 预签名下载 URL
     * @throws NexoraException 不存在 / 未核实 / provider 不可达
     */
    @Transactional
    public DownloadUrl downloadUrl(long id, String fileName) {
        StorageObject object = require(id);
        // ⚠️ 未 READY 时抛 409，而不是签一个必然失败的 URL
        object.requireReady();

        return sign(object, fileName);
    }

    /**
     * 按对象键签发下载地址（{@code 04-api-contract} §3.5，端点 10）。
     *
     * <p>⚠️ <strong>为什么需要「按 key」的入口</strong>：消费方（M07/M08/M09）
     * 只存了 {@code storageKey}，<strong>不持有本模块的对象 id</strong>；
     * 而本模块的 Facade <strong>刻意不提供</strong>「签发下载地址」
     * （见 {@code StorageFacade} 的类注释：两个入口迟早会在一处漏掉权限检查）。
     * 因此消费方的<strong>前端</strong>用自己已有的 {@code storageKey} 直接调本端点 ——
     * 与它调「预分配」「核实」是同一个形状，权限检查仍走本模块的拦截器。
     *
     * <p>⚠️ <strong>key 走 <u>query</u> 而不是路径</strong>：{@code 04-api-contract} §1.1
     * 已核实「含 {@code /} 的 key 不能做路径变量」（Spring 按 {@code /} 分段）。
     * ⚠️ 这是 §1.2「key 只出现在响应里」的<strong>一处显式例外</strong>，
     * 理由与边界见该节。
     *
     * @param key      对象键
     * @param fileName 建议文件名，可为 {@code null}
     * @return 预签名下载 URL
     * @throws NexoraException 不存在 / 不属于本租户（都是 404）／未核实（409）
     */
    @Transactional
    public DownloadUrl downloadUrlByKey(String key, String fileName) {
        StorageObject object =
                repository
                        .findByKey(guard.tenantId(), new ObjectKey(key))
                        .orElseThrow(
                                () ->
                                        new NexoraException(
                                                StorageErrorCode.STORAGE_OBJECT_NOT_FOUND,
                                                "对象不存在：" + key));
        // ⚠️ 与按 id 的同一条规则：未 READY 时抛 409，而不是签一个必然失败的 URL
        object.requireReady();
        return sign(object, fileName);
    }

    /**
     * 取对象（带租户过滤）。
     *
     * <p>⚠️ 不存在与「不属于本租户」<strong>都返回 404</strong> ——
     * 区分它们会外泄「这个 id 存在」（{@code MEMORY.md} 4.10）。
     *
     * @param id 对象标识
     * @return 对象
     */
    private StorageObject require(long id) {
        return repository
                .findById(guard.tenantId(), id)
                .orElseThrow(
                        () ->
                                new NexoraException(
                                        StorageErrorCode.STORAGE_OBJECT_NOT_FOUND, "对象不存在：" + id));
    }

    /**
     * 列出对象存储里<strong>已上传的分片</strong>（断点续传用）。
     *
     * <p>⚠️ 它返回的是<strong>对象存储那一侧的事实</strong>，不是本地记录 ——
     * 客户端据此**只重签缺的那些分片**（全量重签会让「续传」变成「重传」）。
     *
     * @param id 对象标识
     * @return 已上传的分片
     * @throws NexoraException 对象不存在 / 已删除 / 不是分片上传
     */
    @Transactional(readOnly = true)
    public List<UploadedPart> listParts(long id) {
        long tenantId = guard.tenantId();
        StorageObject object =
                repository.findById(tenantId, id)
                        .orElseThrow(
                                () ->
                                        new NexoraException(
                                                StorageErrorCode.STORAGE_OBJECT_NOT_FOUND,
                                                "对象不存在：" + id));
        object.requireMultipart();
        return provider.listParts(object.key().value(), object.uploadId());
    }

    /**
     * 签发下载地址并记审计（<strong>唯一的签名落点</strong>）。
     *
     * <p>⚠️ 抽出来是为了让「按 id」与「按 key」两个入口<strong>只有一份实现</strong>
     * （{@code MEMORY.md} 1.12）—— 复制一遍会让「审计里只记 key、绝不记 URL」
     * 这条纪律迟早只改一处。
     *
     * @param object   已校验过 {@code READY} 的对象
     * @param fileName 建议文件名，可为 {@code null}
     * @return 预签名下载 URL
     */
    private DownloadUrl sign(StorageObject object, String fileName) {
        String url = provider.presignDownload(object.key().value(), fileName, DOWNLOAD_TTL);
        // ⚠️ 审计里**只记 key**，绝不记 URL（01-module-design D8）
        writeSupport.audit(
                object.id(), StorageWriteSupport.ACTION_DOWNLOAD, false,
                "签发下载地址 key=" + object.key().value());
        return new DownloadUrl(url, Instant.now().plus(DOWNLOAD_TTL), fileName);
    }
}
