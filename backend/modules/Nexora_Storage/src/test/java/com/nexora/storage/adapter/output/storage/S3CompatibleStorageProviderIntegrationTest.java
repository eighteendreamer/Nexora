package com.nexora.storage.adapter.output.storage;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.storage.domain.model.ContentType;
import com.nexora.storage.domain.model.ObjectEtag;
import com.nexora.storage.domain.model.ObjectSize;
import com.nexora.storage.domain.port.ObjectStat;
import com.nexora.storage.domain.port.PresignedPart;
import com.nexora.storage.domain.port.PresignedUpload;
import com.nexora.storage.domain.port.UploadedPart;
import com.nexora.storage.domain.port.StorageProvider;
import com.nexora.storage.infrastructure.StorageConfiguration;
import com.nexora.storage.infrastructure.StorageProperties;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * S3 兼容适配器的<strong>真实</strong>集成测试。
 *
 * <h2>⚠️⚠️ 它补的是「唯一一个用桩证明不了的东西」</h2>
 * <p>{@code 09-test-plan.md} §2.3 把「provider 从哪来」列为待定项，并明确写了
 * 选「只测桩」的代价：<strong>「预签名 URL 真的能用吗」永远没被验证过</strong>。
 * 本类用<u>本机已有的</u> S3 兼容端点（`bigdata-major` 容器里的 `rustfs`，9000）
 * 把那一条补上 —— <strong>不拉镜像、不起容器</strong>。
 *
 * <h2>为什么必须真的发一次 HTTP</h2>
 * <p>预签名的正确性<strong>不在 SDK 里</strong>，而在「URL 的签名与服务端算的是否一致」
 * —— 那是<strong>两段代码</strong>（SDK 的签名器 与 服务端的校验器）。
 * 只断言「URL 里含 X-Amz-Signature」证明不了任何事：
 * 签名可能<strong>算错</strong>、可能因为 <u>path-style 只设了一处</u> 而指向错误路径。
 * 因此这里<strong>真的 PUT 一次、真的 GET 一次</strong>。
 *
 * <h2>启用方式（默认跳过，避免在没有端点的机器上红）</h2>
 * <pre>
 * -Dnexora.test.storage.endpoint=http://127.0.0.1:9000
 * -Dnexora.test.storage.access-key=minioadmin
 * -Dnexora.test.storage.secret-key=minioadmin
 * -Dnexora.test.storage.bucket=nexora-it
 * </pre>
 */
@EnabledIfSystemProperty(named = "nexora.test.storage.endpoint", matches = ".+")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DisplayName("S3 兼容适配器 · 真实端点集成测试")
class S3CompatibleStorageProviderIntegrationTest {

    private static StorageProvider provider;
    private static String bucket;

    @BeforeAll
    static void 装配适配器() {
        StorageProperties properties = new StorageProperties();
        properties.setEnabled(true);
        properties.setEndpoint(URI.create(System.getProperty("nexora.test.storage.endpoint")));
        properties.setRegion(System.getProperty("nexora.test.storage.region", "us-east-1"));
        properties.setAccessKey(System.getProperty("nexora.test.storage.access-key", "minioadmin"));
        properties.setSecretKey(System.getProperty("nexora.test.storage.secret-key", "minioadmin"));
        bucket = System.getProperty("nexora.test.storage.bucket", "nexora-it");
        properties.setBucket(bucket);
        // ⚠️ rustfs / MinIO / Ceph 都必须 path-style
        properties.setPathStyle(true);

        StorageConfiguration configuration = new StorageConfiguration();
        S3Client client = configuration.s3Client(properties);

        // ⚠️ 桶可能不存在 —— 建一个（已存在会抛，吞掉即可）
        try {
            client.createBucket(request -> request.bucket(bucket));
        } catch (RuntimeException ignored) {
            // 已存在
        }

        provider = configuration.s3CompatibleStorageProvider(
                properties, client, configuration.s3Presigner(properties));
    }

    @Test
    @Order(1)
    @DisplayName("① 预签名上传 URL **真的能用**：PUT 上去之后 stat 能看见")
    void 预签名上传真的能用() throws Exception {
        String key = "it/upload/probe.txt";
        byte[] payload = "nexora-storage-probe".getBytes(StandardCharsets.UTF_8);

        PresignedUpload presigned =
                provider.presignUpload(key, payload.length, new ContentType("text/plain"),
                        Duration.ofMinutes(15));

        assertThat(presigned.url()).startsWith("http");
        // ⚠️ path-style：URL 路径里必须出现桶名，否则是 virtual-hosted-style（连不上 MinIO 系）
        assertThat(presigned.url()).as("path-style 的 URL 应含桶名").contains("/" + bucket + "/");
        // ⚠️⚠️ 实测换来的守卫：`host` 是**受限头** —— java.net.http 会抛异常，
        //    浏览器 fetch 会静默丢弃。适配器必须剔除它，否则「照着 headers 原样设置」
        //    这条最自然的用法必然失败。
        assertThat(presigned.headers())
                .as("返回的头里不得含 host（它由 HTTP 客户端自动设置）")
                .doesNotContainKey("host");

        HttpResponse<String> response = put(presigned.url(), presigned.headers(), payload);

        assertThat(response.statusCode())
                .as("预签名 PUT 的实际状态码：%s / %s", response.statusCode(), response.body())
                .isEqualTo(200);

        Optional<ObjectStat> stat = provider.stat(key);
        assertThat(stat).as("PUT 成功后 stat 必须看得见").isPresent();
        assertThat(stat.orElseThrow().size().bytes()).isEqualTo(payload.length);
    }

    @Test
    @Order(2)
    @DisplayName("② 预签名下载 URL **真的能用**：GET 回来字节一致")
    void 预签名下载真的能用() throws Exception {
        String key = "it/download/probe.txt";
        byte[] payload = "download-me-nexora".getBytes(StandardCharsets.UTF_8);
        上传(key, payload);

        String url = provider.presignDownload(key, "probe.txt", Duration.ofMinutes(5));

        HttpResponse<byte[]> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(url)).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());

        assertThat(response.statusCode()).as("预签名 GET 的实际状态码").isEqualTo(200);
        assertThat(response.body()).isEqualTo(payload);
        // ⚠️ D7：下载必须强制附件语义，否则 HTML/SVG 会被浏览器内联渲染（存储型 XSS）
        assertThat(response.headers().firstValue("Content-Disposition").orElse(""))
                .as("必须带 Content-Disposition: attachment")
                .contains("attachment");
    }

    @Test
    @Order(3)
    @DisplayName("③ stat 对不存在的 key 返回空（**不是抛异常**）")
    void 不存在的key返回空() {
        assertThat(provider.stat("it/absent/never-uploaded-" + System.nanoTime() + ".txt"))
                .isEmpty();
    }

    @Test
    @Order(4)
    @DisplayName("④ delete 真的删掉：删完 stat 为空")
    void 删除真的生效() throws Exception {
        String key = "it/delete/probe.txt";
        byte[] payload = "to-be-deleted".getBytes(StandardCharsets.UTF_8);
        上传(key, payload);
        assertThat(provider.stat(key)).isPresent();

        provider.delete(key);

        assertThat(provider.stat(key)).as("删除后必须看不见").isEmpty();
    }

    /**
     * ⚠️ **这是 §八 里「真实分片仍未验证」那条的消除** ——
     * 此前分片逻辑**只靠桩验证**，而桩永远返回不了真实的 uploadId / ETag / 合并结果。
     */
    @Test
    @Order(5)
    @DisplayName("⑤ 分片上传全流程：预分配 → 逐片 PUT → listParts → complete（**真实分片**）")
    void 分片上传全流程() throws Exception {
        final int partSize = 8 * 1024 * 1024;
        String key = "it/multipart/big.bin";
        long total = partSize + 1024L;

        PresignedUpload presigned =
                provider.presignUpload(
                        key, total, new ContentType("application/octet-stream"),
                        Duration.ofMinutes(15));

        assertThat(presigned.multipart()).as(">8 MiB 必须走分片").isTrue();
        assertThat(presigned.uploadId()).as("分片必须有 uploadId").isNotBlank();
        assertThat(presigned.parts()).as("8 MiB + 1 KiB 应为 2 片").hasSize(2);

        // ⚠️ 逐片 PUT，并**收集每一片的 ETag** —— 完成分片时必须原样回传，
        //    缺一个就会得到 InvalidPart（而那时错误信息不会告诉你缺哪一片）。
        List<UploadedPart> uploaded = new ArrayList<>();
        for (PresignedPart p : presigned.parts()) {
            byte[] body = new byte[p.partNumber() == 1 ? partSize : 1024];
            HttpResponse<String> response = put(p.url(), Map.of(), body);
            assertThat(response.statusCode())
                    .as("分片 %s 的 PUT：%s", p.partNumber(), response.body())
                    .isEqualTo(200);
            String etag = response.headers().firstValue("ETag").orElseThrow();
            uploaded.add(
                    new UploadedPart(p.partNumber(), new ObjectSize(body.length), new ObjectEtag(etag)));
        }

        // 断点续传：客户端据此只重签缺的那些分片
        assertThat(provider.listParts(key, presigned.uploadId()))
                .as("已上传的分片应当能列出来")
                .hasSize(2);

        ObjectStat merged = provider.completeMultipart(key, presigned.uploadId(), uploaded);

        assertThat(merged.size().bytes()).as("合并后的大小应为各片之和").isEqualTo(total);
        assertThat(provider.stat(key).orElseThrow().size().bytes())
                .as("合并后的对象必须能被 stat 看见")
                .isEqualTo(total);
    }

    /**
     * 走一次**完整的真实上传**：预签名 → 原样带上返回的头 → PUT。
     *
     * <p>⚠️ 必须带上 {@code presigned.headers()} —— 它们是签名的一部分。
     * 早先这里传了空 Map，于是 PUT 被服务端拒绝，后续的断言全部以
     * 「对象不存在」的形式失败（**而那个现象看起来像下载有问题**）。
     */
    private static void 上传(String key, byte[] payload) throws Exception {
        PresignedUpload presigned = provider.presignUpload(
                key, payload.length, new ContentType("text/plain"), Duration.ofMinutes(15));
        HttpResponse<String> response = put(presigned.url(), presigned.headers(), payload);
        assertThat(response.statusCode())
                .as("准备数据的 PUT 必须成功：%s / %s", response.statusCode(), response.body())
                .isEqualTo(200);
    }

    private static HttpResponse<String> put(
            String url, java.util.Map<String, String> headers, byte[] body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .PUT(HttpRequest.BodyPublishers.ofByteArray(body));
        headers.forEach(builder::header);
        return HttpClient.newHttpClient()
                .send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
}
