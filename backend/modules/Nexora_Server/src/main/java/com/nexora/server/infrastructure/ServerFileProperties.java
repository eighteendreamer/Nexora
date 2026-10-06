package com.nexora.server.infrastructure;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 文件管理配置（{@code 00-scope.md} D8）。
 *
 * <h2>⚠️ 白名单的默认值刻意「小而具体」</h2>
 * <p>默认放行 {@code /tmp} / {@code /var/tmp} / {@code /home} / {@code /opt/nexora} ——
 * 它们覆盖了「临时投放」与「部署目录」两类真实用途。
 *
 * <p>⚠️ <strong>刻意不放行 {@code /etc} / {@code /usr} / {@code /var/lib}</strong>：
 * 往那些地方写文件等价于改系统配置，而那是<strong>命令执行</strong>该干的事
 * （有 {@code CommandPolicy} 与审计）。
 * <p>若确实需要，运维显式加到配置里即可 —— <strong>收紧是默认，放宽要显式</strong>
 * （与 {@code 00-scope.md} §2.3 的策略同源）。
 *
 * <h2>⚠️ 配置项写成 {@code /tmp/} 也能生效</h2>
 * <p>归一化在 {@code ServerFilePathPolicy} 里做 —— 让用户因为多写一个斜杠
 * 而发现上传被拒，是最没必要的一类故障。
 */
@ConfigurationProperties(prefix = "nexora.server.file")
public class ServerFileProperties {

    /** 允许上传的目录前缀（**空列表 = 拒绝一切上传**，见策略类的 fail-closed 说明）。 */
    private List<String> uploadAllowedPrefixes = List.of("/tmp", "/var/tmp", "/home", "/opt/nexora");

    /** 单次上传的字节上限（默认 32 MiB）。 */
    private int maxUploadBytes = 32 * 1024 * 1024;

    /** 单次文本预览的字节上限（默认 256 KiB）。 */
    private int maxPreviewBytes = 256 * 1024;

    /**
     * 取允许上传的目录前缀。
     *
     * @return 前缀列表
     */
    public List<String> getUploadAllowedPrefixes() {
        return uploadAllowedPrefixes;
    }

    /**
     * 设置允许上传的目录前缀。
     *
     * @param uploadAllowedPrefixes 前缀列表
     */
    public void setUploadAllowedPrefixes(List<String> uploadAllowedPrefixes) {
        this.uploadAllowedPrefixes = uploadAllowedPrefixes;
    }

    /**
     * 取单次上传字节上限。
     *
     * @return 上限
     */
    public int getMaxUploadBytes() {
        return maxUploadBytes;
    }

    /**
     * 设置单次上传字节上限。
     *
     * @param maxUploadBytes 上限
     */
    public void setMaxUploadBytes(int maxUploadBytes) {
        this.maxUploadBytes = maxUploadBytes;
    }

    /**
     * 取单次预览字节上限。
     *
     * @return 上限
     */
    public int getMaxPreviewBytes() {
        return maxPreviewBytes;
    }

    /**
     * 设置单次预览字节上限。
     *
     * @param maxPreviewBytes 上限
     */
    public void setMaxPreviewBytes(int maxPreviewBytes) {
        this.maxPreviewBytes = maxPreviewBytes;
    }
}
