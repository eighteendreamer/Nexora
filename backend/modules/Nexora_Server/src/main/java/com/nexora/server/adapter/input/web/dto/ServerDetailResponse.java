package com.nexora.server.adapter.input.web.dto;

import com.nexora.server.application.query.ServerDetailView;
import com.nexora.server.application.query.ServerListView;
import com.nexora.server.domain.model.HostKeyFingerprint;
import java.time.Instant;
import java.util.List;

/**
 * 服务器详情响应（{@code 04-api-contract.md} §2.3）。
 *
 * <h2>⚠️ 它是<u>扁平</u>的：summary 的 16 个字段 + 详情专属字段</h2>
 * <p>契约把详情写成「在 summary 之上增加」，因此 JSON 是<strong>一层</strong>。
 * 用嵌套的 {@code {"summary": {...}, ...}} 会与契约不一致 ——
 * 而前端已经按扁平形状写了（{@code 07-ui-pages.md}）。
 *
 * <p>⚠️ <strong>扁平化靠本类的 {@code from} 一处完成</strong>，
 * 不是让两个 record 各自维护一份字段清单 ——
 * 那样「加一个字段要记得改两处」，而漏改的表现是
 * <strong>详情页少一个字段，不报错</strong>。
 *
 * <h2>⚠️ 没有 {@code hostKey.changed}</h2>
 * <p>契约原写了 {@code "changed": false}，<strong>已删除</strong>：
 * 本模块<strong>不持久化</strong>「有待确认的变更」这个状态 ——
 * 指纹变更时连接被直接拒绝，库里仍是旧指纹。
 * 「有变更」是<strong>瞬时观测结果</strong>，由
 * {@code POST /servers/{id}/connection-test} 的 {@code hostKeyChanged} 给出。
 *
 * @param id                  服务器标识
 * @param name                名称
 * @param host                地址
 * @param port                SSH 端口
 * @param sshUser             SSH 用户名
 * @param environment         环境
 * @param onlineStatus        在线状态
 * @param lastSeenAt          最近心跳，可为 {@code null}
 * @param groupId             分组标识，可为 {@code null}
 * @param groupName           分组名，可为 {@code null}
 * @param credentialId        凭据标识，可为 {@code null}
 * @param credentialName      凭据名，可为 {@code null}
 * @param tagIds              标签标识
 * @param hostKeyFingerprint  指纹（用户可读形式），可为 {@code null}
 * @param version             乐观锁版本
 * @param updatedAt           更新时间
 * @param privateIp           内网 IP，可为 {@code null}
 * @param cloudProvider       云厂商，可为 {@code null}
 * @param region              地域，可为 {@code null}
 * @param ownerName           负责人，可为 {@code null}
 * @param description         描述，可为 {@code null}
 * @param osInfo              OS 信息的 jsonb 字符串，可为 {@code null}
 * @param hostKey             主机密钥详情，可为 {@code null}（尚未连接过）
 * @param ports               监听端口
 * @param latestMetrics       最近一次指标，可为 {@code null}（**采集失败时是 null，不是 0**）
 */
public record ServerDetailResponse(
        long id,
        String name,
        String host,
        int port,
        String sshUser,
        String environment,
        String onlineStatus,
        Instant lastSeenAt,
        Long groupId,
        String groupName,
        Long credentialId,
        String credentialName,
        List<Long> tagIds,
        String hostKeyFingerprint,
        long version,
        Instant updatedAt,
        String privateIp,
        String cloudProvider,
        String region,
        String ownerName,
        String description,
        String osInfo,
        HostKeyView hostKey,
        List<ServerPortResponse> ports,
        ServerMetricSampleResponse latestMetrics) {

    /**
     * 从读模型转换（<strong>扁平化的唯一落点</strong>）。
     *
     * @param view    详情读模型
     * @param ports   监听端口
     * @param latest  最近一次指标，可为 {@code null}
     * @return 响应
     */
    public static ServerDetailResponse from(
            ServerDetailView view,
            List<ServerPortResponse> ports,
            ServerMetricSampleResponse latest) {
        ServerListView summary = view.summary();
        return new ServerDetailResponse(
                summary.id(), summary.name(), summary.host(), summary.port(), summary.sshUser(),
                summary.environment(), summary.onlineStatus(), summary.lastSeenAt(),
                summary.groupId(), summary.groupName(),
                summary.credentialId(), summary.credentialName(),
                summary.tagIds(), summary.hostKeyFingerprint(),
                summary.version(), summary.updatedAt(),
                summary.privateIp(), summary.cloudProvider(), summary.region(), summary.ownerName(),
                view.description(), view.osInfo(), HostKeyView.from(view.hostKey()),
                ports, latest);
    }

    /**
     * 主机密钥详情。
     *
     * <p>⚠️ <strong>不含公钥，也不含「是否变更」</strong> —— 见类注释。
     *
     * @param algorithm   算法名（如 {@code ssh-ed25519}）
     * @param sha256      SHA-256 的 Base64（**不含** {@code SHA256:} 前缀）
     * @param firstSeenAt 首次见到的时间
     */
    public record HostKeyView(String algorithm, String sha256, Instant firstSeenAt) {

        /**
         * 从领域对象转换。
         *
         * @param fingerprint 指纹，可为 {@code null}
         * @return 响应；入参为 {@code null} 时返回 {@code null}
         */
        public static HostKeyView from(HostKeyFingerprint fingerprint) {
            return fingerprint == null ? null : new HostKeyView(
                    fingerprint.algorithm(), fingerprint.sha256(), fingerprint.firstSeenAt());
        }
    }
}
