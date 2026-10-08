package com.nexora.storage.infrastructure;

import com.nexora.storage.adapter.output.storage.S3CompatibleStorageProvider;
import com.nexora.storage.domain.port.StorageProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * 对象存储的装配（{@code 01-module-design.md} D1）。
 *
 * <h2>⚠️⚠️ 必须有两个 bean：{@code S3Client} 与 {@code S3Presigner}</h2>
 * <p>这是核实 {@code github.com/pinpols/file-batch-system} 的
 * MinIO→AWS SDK 迁移方案时得到的第一条
 * （{@code 08-reference-projects.md} §四）：MinIO SDK 在 client 上直接 presign，
 * 而 <strong>AWS SDK v2 的 presigner 是一个<u>独立</u>对象</strong> ——
 * 已用 {@code javap} 确认 {@code S3Client} 上**没有任何 {@code presign*} 方法**。
 *
 * <h2>⚠️⚠️ {@code forcePathStyle(true)} 是「能连上」与「连不上」的分界线</h2>
 * <p>AWS SDK v2 **默认是 virtual-hosted-style**（`bucket.endpoint/key`），
 * 而 MinIO / Ceph 等**必须**用 path-style（`endpoint/bucket/key`）。
 * <p>⚠️ 同一个配置**两个地方都要设**：{@code S3Client} 与 {@code S3Presigner} ——
 * 只设一个会让「上传成功但下载 404」，而那个现象**看起来像权限问题**。
 *
 * <h2>⚠️ 未配置时不是「没有 bean」，而是 {@link UnconfiguredStorageProvider}</h2>
 * <p>没有 bean 会让**整个应用启动失败**（M19 只是 24 个模块之一），
 * 而「对象存储还没配」是一个**正常的部署状态**。
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(StorageProperties.class)
public class StorageConfiguration {

    /**
     * S3 客户端。
     *
     * @param properties 配置
     * @return 客户端
     */
    @Bean
    @ConditionalOnProperty(prefix = "nexora.storage", name = "enabled", havingValue = "true")
    public S3Client s3Client(StorageProperties properties) {
        return S3Client.builder()
                .endpointOverride(properties.getEndpoint())
                .region(Region.of(properties.getRegion()))
                .credentialsProvider(credentials(properties))
                // ⚠️ MinIO / Ceph 必须 path-style
                .forcePathStyle(properties.isPathStyle())
                .build();
    }

    /**
     * 预签名器（**独立 bean**，不是 client 上的方法）。
     *
     * @param properties 配置
     * @return 预签名器
     */
    @Bean
    @ConditionalOnProperty(prefix = "nexora.storage", name = "enabled", havingValue = "true")
    public S3Presigner s3Presigner(StorageProperties properties) {
        return S3Presigner.builder()
                .endpointOverride(properties.getEndpoint())
                .region(Region.of(properties.getRegion()))
                .credentialsProvider(credentials(properties))
                // ⚠️ 与 S3Client 必须一致 —— 只设一个会让「上传成功但下载 404」
                .serviceConfiguration(
                        S3Configuration.builder()
                                .pathStyleAccessEnabled(properties.isPathStyle())
                                .build())
                .build();
    }

    /**
     * 生产实现（唯一一个）。
     *
     * @param properties 配置
     * @param s3Client   S3 客户端
     * @param s3Presigner 预签名器
     * @return 端口实现
     */
    @Bean
    @ConditionalOnProperty(prefix = "nexora.storage", name = "enabled", havingValue = "true")
    public StorageProvider s3CompatibleStorageProvider(
            StorageProperties properties, S3Client s3Client, S3Presigner s3Presigner) {
        return new S3CompatibleStorageProvider(properties, s3Client, s3Presigner);
    }

    /**
     * 未配置时的降级实现（**读可用、写 503**）。
     *
     * <p>⚠️ {@code @ConditionalOnMissingBean} 而不是 {@code @ConditionalOnProperty}：
     * 只要**没有任何** {@code StorageProvider} 就补上它 ——
     * 这样将来加第二个实现（例如本机文件系统）时**不会有两个 bean 冲突**。
     *
     * @return 降级实现
     */
    @Bean
    @ConditionalOnMissingBean(StorageProvider.class)
    public StorageProvider unconfiguredStorageProvider() {
        return new UnconfiguredStorageProvider();
    }

    private static StaticCredentialsProvider credentials(StorageProperties properties) {
        return StaticCredentialsProvider.create(
                AwsBasicCredentials.create(properties.getAccessKey(), properties.getSecretKey()));
    }
}
