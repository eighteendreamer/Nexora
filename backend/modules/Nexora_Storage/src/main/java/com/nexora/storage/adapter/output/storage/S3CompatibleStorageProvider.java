package com.nexora.storage.adapter.output.storage;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.domain.StorageErrorCode;
import com.nexora.storage.domain.model.ContentType;
import com.nexora.storage.domain.model.ObjectEtag;
import com.nexora.storage.domain.model.ObjectSize;
import com.nexora.storage.domain.port.ObjectStat;
import com.nexora.storage.domain.port.PresignedPart;
import com.nexora.storage.domain.port.PresignedUpload;
import com.nexora.storage.domain.port.StorageProvider;
import com.nexora.storage.domain.port.UploadedPart;
import com.nexora.storage.infrastructure.StorageProperties;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedUploadPartRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.UploadPartPresignRequest;

/**
 * S3 兼容的对象存储实现（{@code 01-module-design.md} D1 的**唯一生产实现**）。
 *
 * <h2>⚠️ 一个实现覆盖 5 个 Provider</h2>
 * <p>S3 / MinIO / OSS / COS / R2 **都提供 S3 兼容 API** —— 差别只是
 * 「端点 + 区域 + path-style」，因此这里是**一个**适配器，不是五个。
 *
 * <h2>⚠️ 本类是本模块**唯一**依赖 {@code software.amazon.awssdk} 的地方</h2>
 * <p>由 {@code StorageArchitectureTest} 的「领域层不得依赖 S3 SDK」守着 ——
 * 领域层只认 {@link StorageProvider} 这个端口。
 *
 * <h2>⚠️ 错误映射：只有两种情况</h2>
 * <table border="1">
 *   <caption>错误映射</caption>
 *   <tr><th>对象存储侧</th><th>本模块</th></tr>
 *   <tr><td>404（对象不存在）</td><td>{@code stat} → {@code Optional.empty()}（**不是错误**）</td></tr>
 *   <tr><td>其它一切（连不上 / 认证失败 / 权限不足 / 5xx）</td>
 *       <td><strong>503 STORAGE_UNAVAILABLE</strong>（可重试）</td></tr>
 * </table>
 * <p>⚠️ <strong>不把「认证失败」映射成 500</strong>：那会让「凭据配错了」
 * 看起来像「平台出 bug 了」。503 + 一条带原因的 WARN 才指向正确的排查方向。
 */
public class S3CompatibleStorageProvider implements StorageProvider {

    private static final Logger log = LoggerFactory.getLogger(S3CompatibleStorageProvider.class);

    private final StorageProperties properties;
    private final S3Client s3Client;
    private final S3Presigner presigner;

    /**
     * 构造。
     *
     * @param properties 配置
     * @param s3Client   S3 客户端
     * @param presigner  预签名器（**独立对象** —— AWS SDK v2 的 client 上没有 presign 方法）
     */
    public S3CompatibleStorageProvider(
            StorageProperties properties, S3Client s3Client, S3Presigner presigner) {
        this.properties = properties;
        this.s3Client = s3Client;
        this.presigner = presigner;
    }

    @Override
    public PresignedUpload presignUpload(
            String key, long declaredSize, ContentType contentType, Duration ttl) {
        ObjectSize size = new ObjectSize(declaredSize);

        if (!size.requiresMultipart()) {
            return singlePut(key, size, contentType, ttl);
        }
        return multipartStart(key, size, contentType, ttl);
    }

    // ── 单次上传 ────────────────────────────────────────────────

    private PresignedUpload singlePut(
            String key, ObjectSize size, ContentType contentType, Duration ttl) {
        PresignedPutObjectRequest presigned =
                call(
                        "签发上传地址",
                        () ->
                                presigner.presignPutObject(
                                        PutObjectPresignRequest.builder()
                                                .signatureDuration(ttl)
                                                .putObjectRequest(
                                                        request -> {
                                                            request.bucket(properties.getBucket()).key(key);
                                                            if (contentType != null) {
                                                                request.contentType(contentType.value());
                                                            }
                                                        })
                                                .build()));

        return new PresignedUpload(
                presigned.url().toString(),
                presigned.httpRequest().method().name(),
                clientHeaders(presigned.signedHeaders()),
                false,
                null,
                null,
                List.of(),
                Instant.now().plus(ttl));
    }

    /**
     * 把签名头转成「客户端要原样带上的头」。
     *
     * <p>⚠️⚠️ <strong>必须剔除 {@code host}</strong> —— 这是实测出来的，不是理论推断：
     * 用真实端点跑集成测试时，{@code java.net.http.HttpClient} 直接抛
     * {@code IllegalArgumentException: restricted header name: "host"}；
     * 浏览器的 {@code fetch} 则把它列为 <em>forbidden header name</em> 而<strong>静默丢弃</strong>。
     *
     * <p>剔除它是<strong>安全</strong>的：{@code host} 由 HTTP 客户端根据 URL
     * <strong>自动生成</strong>，值与签名时一致 —— 签名依然有效。
     * 让调用方去设一个它无法设、也不该设的头，只会让「照着返回值原样设置」这条
     * 最自然的用法<strong>必然失败</strong>。
     *
     * @param signedHeaders SDK 返回的签名头（HTTP 头可多值）
     * @return 客户端应带的头
     */
    private static Map<String, String> clientHeaders(Map<String, List<String>> signedHeaders) {
        Map<String, String> headers = new java.util.LinkedHashMap<>();
        signedHeaders.forEach(
                (name, values) -> {
                    if ("host".equalsIgnoreCase(name)) {
                        return;
                    }
                    // 多值用逗号连接（HTTP 的合法形式）
                    headers.put(name, String.join(", ", values));
                });
        return headers;
    }

    // ── 分片上传 ────────────────────────────────────────────────

    private PresignedUpload multipartStart(
            String key, ObjectSize size, ContentType contentType, Duration ttl) {
        // ⚠️ 第 ① 步：向对象存储**真的**创建一个分片会话，拿到 uploadId
        String uploadId =
                call(
                        "创建分片会话",
                        () ->
                                s3Client
                                        .createMultipartUpload(
                                                request -> {
                                                    request.bucket(properties.getBucket()).key(key);
                                                    if (contentType != null) {
                                                        request.contentType(contentType.value());
                                                    }
                                                })
                                        .uploadId());

        int partCount = size.partCount();
        List<PresignedPart> parts = new ArrayList<>(partCount);
        for (int partNumber = 1; partNumber <= partCount; partNumber++) {
            parts.add(presignOnePart(key, uploadId, partNumber, ttl));
        }

        return new PresignedUpload(
                null,
                "PUT",
                Map.of(),
                true,
                uploadId,
                ObjectSize.PART_SIZE,
                parts,
                Instant.now().plus(ttl));
    }

    @Override
    public List<PresignedPart> presignParts(
            String key, String uploadId, List<Integer> partNumbers, Duration ttl) {
        List<PresignedPart> parts = new ArrayList<>(partNumbers.size());
        for (Integer partNumber : partNumbers) {
            parts.add(presignOnePart(key, uploadId, partNumber, ttl));
        }
        return parts;
    }

    private PresignedPart presignOnePart(String key, String uploadId, int partNumber, Duration ttl) {
        PresignedUploadPartRequest presigned =
                call(
                        "签发分片地址",
                        () ->
                                presigner.presignUploadPart(
                                        UploadPartPresignRequest.builder()
                                                .signatureDuration(ttl)
                                                .uploadPartRequest(
                                                        request ->
                                                                request
                                                                        .bucket(properties.getBucket())
                                                                        .key(key)
                                                                        .uploadId(uploadId)
                                                                        .partNumber(partNumber))
                                                .build()));

        return new PresignedPart(
                partNumber, presigned.url().toString(), Instant.now().plus(ttl));
    }

    @Override
    public List<UploadedPart> listParts(String key, String uploadId) {
        return call(
                "列出已上传分片",
                () ->
                        s3Client
                                .listParts(
                                        request ->
                                                request
                                                        .bucket(properties.getBucket())
                                                        .key(key)
                                                        .uploadId(uploadId))
                                .parts()
                                .stream()
                                .map(
                                        part ->
                                                new UploadedPart(
                                                        part.partNumber(),
                                                        new ObjectSize(part.size()),
                                                        new ObjectEtag(part.eTag())))
                                .toList());
    }

    @Override
    public ObjectStat completeMultipart(String key, String uploadId, List<UploadedPart> parts) {
        List<CompletedPart> completed =
                parts.stream()
                        .map(
                                part ->
                                        CompletedPart.builder()
                                                .partNumber(part.partNumber())
                                                .eTag(part.etag().value())
                                                .build())
                        .toList();

        call(
                "完成分片上传",
                () ->
                        s3Client.completeMultipartUpload(
                                request ->
                                        request
                                                .bucket(properties.getBucket())
                                                .key(key)
                                                .uploadId(uploadId)
                                                .multipartUpload(upload -> upload.parts(completed))));

        // 合并后的事实以对象存储为准（**不信客户端报的大小**）
        return stat(key)
                .orElseThrow(
                        () ->
                                new NexoraException(
                                        StorageErrorCode.STORAGE_OBJECT_ABSENT,
                                        "分片上传已完成，但对象存储里找不到该对象：" + key));
    }

    @Override
    public void abortMultipart(String key, String uploadId) {
        call(
                "放弃分片上传",
                () ->
                        s3Client.abortMultipartUpload(
                                request ->
                                        request
                                                .bucket(properties.getBucket())
                                                .key(key)
                                                .uploadId(uploadId)));
    }

    // ── 下载 ────────────────────────────────────────────────────

    @Override
    public String presignDownload(String key, String downloadFileName, Duration ttl) {
        String disposition = contentDisposition(downloadFileName);

        PresignedGetObjectRequest presigned =
                call(
                        "签发下载地址",
                        () ->
                                presigner.presignGetObject(
                                        GetObjectPresignRequest.builder()
                                                .signatureDuration(ttl)
                                                .getObjectRequest(
                                                        request ->
                                                                request
                                                                        .bucket(properties.getBucket())
                                                                        .key(key)
                                                                        // ⚠️⚠️ 必须**写进签名**，不是可选的请求头
                                                                        .responseContentDisposition(disposition))
                                                .build()));

        return presigned.url().toString();
    }

    /**
     * 构造 {@code Content-Disposition} 的值。
     *
     * <h2>⚠️⚠️ 为什么必须带 {@code attachment}</h2>
     * <p>不带时浏览器会**内联渲染**它认识的内容类型 ——
     * 而 <strong>HTML / SVG 会执行脚本</strong>。
     * 于是「上传一个 {@code .html} 附件，把链接发给同事」= <strong>存储型 XSS</strong>，
     * 且<strong>全程不报错</strong>（上传成功、下载 200）。
     *
     * <p>⚠️ 用 RFC 5987 的 {@code filename*=UTF-8''…} 形式支持中文文件名，
     * 同时保留一个 ASCII 的 {@code filename=} 兜底（老浏览器）。
     * <p>⚠️ 文件名里的引号与反斜杠必须**去掉** —— 它们能**截断/篡改**这个响应头。
     *
     * @param fileName 建议文件名，可为 {@code null}
     * @return 响应头值
     */
    // ⚠️ 包级可见（不是 private）：它是**安全关键**的一段（防存储型 XSS），
    //    而它的正确性不依赖任何 SDK 调用 —— 单独测它比「起一个 mock 服务」便宜得多。
    static String contentDisposition(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return "attachment";
        }
        String sanitized = fileName.replace("\"", "").replace("\\", "");
        String encoded = URLEncoder.encode(sanitized, StandardCharsets.UTF_8).replace("+", "%20");
        return "attachment; filename=\"" + encoded + "\"; filename*=UTF-8''" + encoded;
    }

    // ── 事实与删除 ──────────────────────────────────────────────

    @Override
    public Optional<ObjectStat> stat(String key) {
        try {
            var response =
                    s3Client.headObject(
                            request -> request.bucket(properties.getBucket()).key(key));
            return Optional.of(
                    new ObjectStat(
                            new ObjectSize(response.contentLength()),
                            ContentType.orNull(response.contentType()),
                            new ObjectEtag(response.eTag())));
        } catch (NoSuchKeyException ex) {
            // ⚠️ 「对象不存在」是**正常的业务结果**，不是错误 —— 返回空
            return Optional.empty();
        } catch (S3Exception ex) {
            if (ex.statusCode() == 404) {
                return Optional.empty();
            }
            throw unavailable("查询对象", ex);
        }
    }

    @Override
    public void delete(String key) {
        call(
                "删除对象",
                () -> s3Client.deleteObject(request -> request.bucket(properties.getBucket()).key(key)));
    }

    // ── 错误映射（**唯一一处**）──────────────────────────────────

    /**
     * 把 SDK 异常映射成本模块的错误码。
     *
     * <p>⚠️ **只映射成 503** —— 不区分「连不上」与「认证失败」：
     * 对调用方来说两者都是「对象存储现在用不了，稍后重试」，
     * 而**原因写进 WARN 日志**（含 SDK 的原始 message）。
     *
     * <p>⚠️ <strong>不把原始 message 放进响应体</strong>：
     * 它可能含端点、桶名甚至凭据线索（§57）。
     *
     * @param action 正在做的动作（写进日志）
     * @param ex     原始异常
     * @return 本模块的异常
     */
    private NexoraException unavailable(String action, SdkException ex) {
        log.warn("对象存储操作失败：{}（endpoint={}）", action, properties.getEndpoint(), ex);
        return new NexoraException(
                StorageErrorCode.STORAGE_UNAVAILABLE, "对象存储暂时不可用，请稍后重试");
    }

    /**
     * 执行一次 SDK 调用并统一映射异常。
     *
     * <p>⚠️ 捕获的是 {@link SdkException} —— AWS SDK 的**公共父类**，
     * 它同时覆盖 {@code S3Exception}（服务端返回错误码）与
     * {@code SdkClientException}（连不上 / 超时 / 序列化失败）。
     * <p>⚠️ <strong>不能写成 {@code catch (RuntimeException)}</strong> ——
     * 项目的 Checkstyle 规则 {@code IllegalCatch} 禁止它，
     * 理由是那样会连「空指针」「参数写错」这类**我们自己的 bug** 也一起吞成 503，
     * 而它们应当冒泡成 500（让人看见）。
     */
    private <T> T call(String action, java.util.function.Supplier<T> supplier) {
        try {
            return supplier.get();
        } catch (SdkException ex) {
            throw unavailable(action, ex);
        }
    }
}
