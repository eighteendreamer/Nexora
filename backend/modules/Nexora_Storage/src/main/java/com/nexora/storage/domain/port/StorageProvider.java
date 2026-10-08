package com.nexora.storage.domain.port;

import com.nexora.storage.domain.model.ContentType;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * 对象存储的<strong>端口</strong>（hexagonal 的 port）（{@code 01-module-design.md} D1）。
 *
 * <p>实现放在 {@code adapter/output/storage}，<strong>只有一个生产实现</strong>
 * （S3 兼容；{@code 00-scope} D1）。
 *
 * <h2>⚠️⚠️ 刻意<u>没有</u> {@code put(byte[])} / {@code get(): InputStream}</h2>
 * <p><strong>一旦有了这两个方法，调用方会开始用它，而应用服务器会成为大文件通道。</strong>
 * <p>「<strong>不给</strong>」比「<strong>给了但不用</strong>」可靠（{@code MEMORY.md} 1.12）。
 * 字节一律走预签名 URL <strong>直传</strong>（{@code 00-scope} D5/D6）。
 *
 * <h2>⚠️ 为什么是 8 个方法而不是设计稿写的 4 个</h2>
 * <p>{@code 01-module-design} D10 的初稿只列了 4 个
 * （{@code presignUpload} / {@code presignDownload} / {@code stat} / {@code delete}）——
 * <p>⚠️ <strong>那个初稿漏掉了分片上传的完整生命周期</strong>。
 * 分片不是「签一次 URL」，而是 <strong>S3 的一条状态机</strong>：
 * <pre>
 * CreateMultipartUpload → UploadPart×N → CompleteMultipartUpload
 *                       ↘ ListParts（断点续传）/ AbortMultipartUpload（放弃）
 * </pre>
 * <p>而 {@code 04-api-contract} 的端点 4/5/6 分别要「续签分片 / 列出已上传分片 / 完成分片」——
 * <strong>没有对应的端口方法，那三个端点就无处落地</strong>。
 * <p>→ <strong>本稿把端口扩到 8 个方法，并回写 D10</strong>
 * （{@code MEMORY.md} 2.16：文档里逐条列出的清单要逐条问「落点在哪个文件」）。
 *
 * <h2>⚠️ 所有方法都<u>不</u>接收 tenantId</h2>
 * <p>租户隔离由 {@code ObjectKeyPolicy} 在<strong>键的形状</strong>里保证 ——
 * 键的前缀就是租户，而本端口只认键。
 * <strong>多一个 tenantId 参数会让「调用方传错租户」变成一件可能的事</strong>，
 * 而那是本模块最贵的错误。
 */
public interface StorageProvider {

    /**
     * 签发上传地址。
     *
     * <p>申报大小 ≤ 8 MiB 时返回<strong>单次 PUT</strong>；
     * 超过时<strong>先调 provider 的 {@code CreateMultipartUpload}</strong>，
     * 再为每个分片签发地址，一并返回（{@code PresignedUpload.parts}）。
     *
     * @param key         对象键
     * @param declaredSize 申报大小（决定单次还是分片）
     * @param contentType MIME 类型，可为 {@code null}
     * @param ttl         有效期（{@code 01-module-design} D7：上传 15 分钟）
     * @return 上传地址
     * @throws com.nexora.core.common.exception.NexoraException provider 不可达时
     *         （{@code STORAGE_UNAVAILABLE}，503）
     */
    PresignedUpload presignUpload(String key, long declaredSize, ContentType contentType, Duration ttl);

    /**
     * 为<strong>已存在的分片会话</strong>续签地址。
     *
     * <p>用途：TTL 过期后<strong>只重签要重传的那几个分片</strong>，不必全部重来。
     *
     * @param key         对象键
     * @param uploadId    分片会话 id
     * @param partNumbers 要签的分片序号（从 1 开始）
     * @param ttl         有效期
     * @return 分片地址
     */
    List<PresignedPart> presignParts(String key, String uploadId, List<Integer> partNumbers, Duration ttl);

    /**
     * 列出<strong>已上传</strong>的分片（断点续传用）。
     *
     * @param key      对象键
     * @param uploadId 分片会话 id
     * @return 已上传的分片（可能为空）
     */
    List<UploadedPart> listParts(String key, String uploadId);

    /**
     * 完成分片上传，合并为一个对象。
     *
     * <p>⚠️ {@code parts} 里的 ETag 由<strong>客户端</strong>在上传每个分片时从响应头收集 ——
     * 本模块<strong>不</strong>代为记录（那是客户端与服务端之间的一次往返）。
     *
     * @param key      对象键
     * @param uploadId 分片会话 id
     * @param parts    每个分片的序号与 ETag
     * @return 合并后的事实
     */
    ObjectStat completeMultipart(String key, String uploadId, List<UploadedPart> parts);

    /**
     * 放弃分片会话，释放已上传的分片。
     *
     * <p>⚠️ <strong>没有它，失败的分片上传会在对象存储里留下<u>不可见的残留</u></strong>
     * —— 它们占空间、计费，而<strong>本模块的 {@code storage_object} 表里看不出来</strong>。
     *
     * @param key      对象键
     * @param uploadId 分片会话 id
     */
    void abortMultipart(String key, String uploadId);

    /**
     * 签发下载地址。
     *
     * <p>⚠️ <strong>必须带上 {@code Content-Disposition: attachment}</strong>
     * （{@code 01-module-design} D7）—— 不带的话浏览器会<strong>内联渲染</strong>
     * （HTML / SVG 会执行脚本）→ <strong>存储型 XSS</strong>，且<strong>全程不报错</strong>。
     * <p>⚠️ 它<strong>写进签名</strong>，<strong>不是</strong>客户端可选的参数。
     *
     * @param key              对象键
     * @param downloadFileName 建议文件名（用于 {@code filename*=UTF-8''…}）
     * @param ttl              有效期（下载 <strong>5 分钟</strong>，比上传短）
     * @return 预签名 URL
     */
    String presignDownload(String key, String downloadFileName, Duration ttl);

    /**
     * 对象在 provider 侧的事实。
     *
     * <p>⚠️ 这是「字节真的在」的<strong>唯一证据来源</strong>（{@code 01-module-design} D4）。
     *
     * @param key 对象键
     * @return 事实；对象不存在时为空
     */
    Optional<ObjectStat> stat(String key);

    /**
     * 删除对象（<strong>真删字节</strong>）。
     *
     * <p>⚠️ 调用方必须先把它标记为 {@code DELETED}（可审计、可回滚），
     * 再调本方法 —— <strong>合并成一步会让误删无法恢复</strong>
     * （{@code 03-database-design} §7.2）。
     *
     * @param key 对象键
     */
    void delete(String key);
}
