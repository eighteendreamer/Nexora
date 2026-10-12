package com.nexora.monitor.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.domain.MonitorErrorCode;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Objects;

/**
 * HTTP 探测目标（{@code 02-domain-model.md} §六）。
 *
 * <p>⚠️ 与 {@link SocketProbeTarget} <strong>刻意分开</strong> ——
 * 见 {@link ProbeTarget} 的说明。
 *
 * @param url 完整 URL（{@code http://} 或 {@code https://}）
 */
public record HttpProbeTarget(String url) implements ProbeTarget {

    /** 与库层 {@code target varchar(512)} 一致。 */
    public static final int MAX_LENGTH = 512;

    /**
     * 构造并校验。
     *
     * @throws NexoraException 为空、超长、scheme 不是 http(s)、或缺少主机
     */
    public HttpProbeTarget {
        if (url == null || url.isBlank()) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_TARGET_INVALID, "探测 URL 不可为空");
        }
        url = url.trim();
        if (url.length() > MAX_LENGTH) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_TARGET_INVALID,
                    "探测 URL 不能超过 " + MAX_LENGTH + " 个字符");
        }
        // ⚠️ URI.create 抛 IllegalArgumentException，必须转成带错误码的异常 ——
        //    否则它会变成 500（MEMORY.md 4.6 的同族：不该有专属处理的异常全变 500）。
        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException e) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_TARGET_INVALID, "探测 URL 语法非法：" + url);
        }
        String scheme = uri.getScheme();
        if (scheme == null) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_TARGET_INVALID,
                    "探测 URL 必须带 http:// 或 https:// 前缀：" + url);
        }
        scheme = scheme.toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_TARGET_INVALID,
                    "只支持 http / https，实际：" + scheme);
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_TARGET_INVALID, "探测 URL 缺少主机名：" + url);
        }
    }

    /**
     * 解析一个 HTTP 目标。
     *
     * @param raw 原始 URL
     * @return 值对象
     * @throws NexoraException 形状非法
     */
    public static HttpProbeTarget of(String raw) {
        return new HttpProbeTarget(raw);
    }

    @Override
    public String value() {
        return url;
    }

    @Override
    public String host() {
        // ⚠️ 用 URI.create（抛 IllegalArgumentException，非受检）而不是 new URI ——
        //    构造器已经校验过语法，这里不可能失败；
        //    而 record 不能加实例字段缓存 URI，因此只能重解析一次。
        return Objects.requireNonNull(URI.create(url).getHost(), "已校验过，主机名不可能为空");
    }
}
