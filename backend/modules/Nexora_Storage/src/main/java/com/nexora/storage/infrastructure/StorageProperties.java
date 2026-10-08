package com.nexora.storage.infrastructure;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 对象存储的配置（{@code 01-module-design.md} D1）。
 *
 * <h2>⚠️ 一份配置覆盖 5 个 Provider</h2>
 * <p>§29 列了 S3 / MinIO / OSS / COS / R2 —— 它们**都提供 S3 兼容 API**，
 * 因此差别只是「端点 + 区域 + 是否 path-style」，**不是五份代码**。
 *
 * <h2>⚠️⚠️ 密钥只从环境变量读，绝不入仓库</h2>
 * <p>与 M10 的 `NEXORA_SECRET_MASTER_KEY` 同一纪律（§57）：
 * <ul>
 *   <li>`access-key` / `secret-key` 的默认值都是**空串**；</li>
 *   <li>未配置时**不会**产生一个「用空凭据去连」的 bean —— 见 {@link StorageConfiguration}。</li>
 * </ul>
 */
@ConfigurationProperties(prefix = "nexora.storage")
public class StorageProperties {

    /**
     * 是否启用对象存储。
     *
     * <p>⚠️ 默认 **{@code false}** —— 未配置时 M19 的**写端点返回 503**，
     * 而**读端点照常可用**（它们不碰对象存储）。见 {@link UnconfiguredStorageProvider}。
     */
    private boolean enabled = false;

    /**
     * 端点（S3 兼容地址）。
     *
     * <p>例：`http://127.0.0.1:9000`（MinIO）或 `https://s3.amazonaws.com`。
     */
    private URI endpoint;

    /**
     * 区域。
     *
     * <p>⚠️ MinIO / R2 对区域不敏感，但 SDK **要求非空** —— 默认 `us-east-1`。
     */
    private String region = "us-east-1";

    /** 桶名（**平台级**，租户不可见 —— `00-scope` D2）。 */
    private String bucket;

    /**
     * 访问密钥。
     *
     * <p>⚠️ **只从环境变量注入**（`NEXORA_STORAGE_ACCESS_KEY`）——
     * 写进本文件的默认值等于把凭据提交进仓库。
     */
    private String accessKey = "";

    /** 密钥。⚠️ 同上，只从环境变量注入。 */
    private String secretKey = "";

    /**
     * 是否强制 path-style 寻址。
     *
     * <p>⚠️ <strong>默认 {@code true}</strong> —— MinIO / Ceph 等**必须**用 path-style，
     * 而 AWS SDK v2 **默认是 virtual-hosted-style**。
     * 这是「本机 9000 端点能连上」与「连不上」的分界线。
     */
    private boolean pathStyle = true;

    /**
     * 上传地址的有效期（`01-module-design` D7）。
     *
     * <p>⚠️ **15 分钟**：100 MB 在慢网络下要几分钟，太短会让大文件必然失败。
     */
    private Duration uploadTtl = Duration.ofMinutes(15);

    /**
     * 下载地址的有效期。
     *
     * <p>⚠️ **5 分钟**，比上传短 —— 因为下载 URL
     * **一旦泄露就是「可直接读取文件」的凭据**。
     */
    private Duration downloadTtl = Duration.ofMinutes(5);

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public URI getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(URI endpoint) {
        this.endpoint = endpoint;
    }

    public String getRegion() {
        return region;
    }

    public void setRegion(String region) {
        this.region = region;
    }

    public String getBucket() {
        return bucket;
    }

    public void setBucket(String bucket) {
        this.bucket = bucket;
    }

    public String getAccessKey() {
        return accessKey;
    }

    public void setAccessKey(String accessKey) {
        this.accessKey = accessKey;
    }

    public String getSecretKey() {
        return secretKey;
    }

    public void setSecretKey(String secretKey) {
        this.secretKey = secretKey;
    }

    public boolean isPathStyle() {
        return pathStyle;
    }

    public void setPathStyle(boolean pathStyle) {
        this.pathStyle = pathStyle;
    }

    public Duration getUploadTtl() {
        return uploadTtl;
    }

    public void setUploadTtl(Duration uploadTtl) {
        this.uploadTtl = uploadTtl;
    }

    public Duration getDownloadTtl() {
        return downloadTtl;
    }

    public void setDownloadTtl(Duration downloadTtl) {
        this.downloadTtl = downloadTtl;
    }
}
