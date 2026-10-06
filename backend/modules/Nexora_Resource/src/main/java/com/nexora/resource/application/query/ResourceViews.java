package com.nexora.resource.application.query;

import com.nexora.resource.domain.model.DiscoveredComposeProject;
import com.nexora.resource.domain.model.DiscoveredContainer;
import com.nexora.resource.domain.model.DiscoveredImage;
import com.nexora.resource.domain.model.DiscoveredNetwork;
import com.nexora.resource.domain.model.DiscoveredNginxSite;
import com.nexora.resource.domain.model.DiscoveredVolume;
import com.nexora.resource.domain.model.ProcessEntry;
import java.time.Instant;
import java.util.List;

/**
 * 资源模块的<strong>读模型</strong>（{@code 04-api-contract} §3）。
 *
 * <h2>⚠️ 为什么集中在一个文件里（多个 record）</h2>
 * <p>它们都是「一次请求的返回形状」，且<strong>互相引用</strong>
 * （{@code ServerResourceView} 里嵌 {@code ApplicationView}）。
 * 拆成 10 个文件会让「这次返回了什么」看不出来。
 *
 * <h2>⚠️⚠️ 「建议」只在<u>未确认</u>时出现</h2>
 * <p>{@link ApplicationView#suggestion()} 在 {@code projectId} 非空时恒为 {@code null} ——
 * 因为已确认的应用**不该再显示建议**（那会让用户以为「平台想改我的选择」）。
 * <p><strong>判据：一个已经做了决定的字段，不该再显示「建议值」。</strong>
 */
public final class ResourceViews {

    /** 工具类，不实例化。 */
    private ResourceViews() {
    }

    /**
     * 一条「应用 → 项目」的建议（{@code 02-domain-model} §6）。
     *
     * @param projectId   建议的项目
     * @param projectName 项目名（**给人看**）
     * @param reason      <strong>为什么这么建议</strong> ——
     *                    它是用户能否<strong>信任</strong>这条建议的唯一依据
     * @param confidence  {@code HIGH} / {@code MEDIUM}
     */
    public record SuggestionView(
            long projectId, String projectName, String reason, String confidence) {
    }

    /**
     * 一个应用（{@code 04-api-contract} §3.3）。
     *
     * @param id             标识
     * @param appKey         应用身份
     * @param displayName    展示名
     * @param serverId       所属服务器标识
     * @param serverName     所属服务器名（**「应用」页的「来源」列**）
     * @param projectId      已确认的项目（可为 {@code null}）
     * @param projectName    项目名（可为 {@code null}）——
     *                       ⚠️ <strong>已确认时必须有值</strong>，
     *                       否则界面只能显示一个项目 id
     * @param confirmedAt    确认时间（可为 {@code null}）
     * @param suggestion     **建议**（仅在未确认时非空）
     * @param containerCount 容器数
     * @param version        乐观锁版本
     */
    public record ApplicationView(
            long id, String appKey, String displayName,
            long serverId, String serverName,
            Long projectId, String projectName, Instant confirmedAt,
            SuggestionView suggestion, int containerCount, long version) {
    }

    /**
     * 一台服务器的完整资源（{@code 04-api-contract} §3.3）。
     *
     * <p>⚠️ <strong>6 类一次给</strong> —— 拆成 6 次请求会让页面**逐块闪烁**，
     * 且 6 次之间数据可能不一致。
     *
     * @param serverId         服务器标识
     * @param lastRunId        最近一轮的标识（可为 {@code null} —— 从未发现过）
     * @param lastRunStatus    最近一轮的状态（可为 {@code null}）
     * @param discoveredAt     最近一次发现的时间（可为 {@code null}）
     * @param applications     应用
     * @param containers       容器
     * @param images           镜像
     * @param volumes          卷
     * @param networks         网络
     * @param composeProjects  Compose 项目
     * @param nginxSites       Nginx 站点
     */
    public record ServerResourceView(
            long serverId, Long lastRunId, String lastRunStatus, Instant discoveredAt,
            List<ApplicationView> applications,
            List<DiscoveredContainer> containers,
            List<DiscoveredImage> images,
            List<DiscoveredVolume> volumes,
            List<DiscoveredNetwork> networks,
            List<DiscoveredComposeProject> composeProjects,
            List<DiscoveredNginxSite> nginxSites) {
    }

    /**
     * 一轮发现的详情（{@code 04-api-contract} §3.2）。
     *
     * @param id                  标识
     * @param serverId            服务器标识
     * @param status              状态
     * @param startedAt           开始时间
     * @param finishedAt          结束时间（可为 {@code null}）
     * @param triggerSource       触发来源
     * @param triggeredBy         触发者
     * @param counts              各类资源的数量
     * @param commands            逐条命令的结果
     * @param changes             差异（**直接内联** —— 一轮的变更量是单机级的）
     */
    public record DiscoveryRunView(
            long id, long serverId, String status,
            Instant startedAt, Instant finishedAt,
            String triggerSource, String triggeredBy,
            java.util.Map<String, Integer> counts,
            List<RunCommandView> commands,
            List<ChangeView> changes) {
    }

    /**
     * 一条命令的结果（{@code 04-api-contract} §3.2）。
     *
     * @param key           命令键
     * @param status        状态
     * @param exitCode      退出码（可为 {@code null}）
     * @param failureKind   失败分类（可为 {@code null}）
     * @param itemCount     解析出的条目数
     * @param stderrExcerpt stderr 摘要（可为 {@code null}）
     */
    public record RunCommandView(
            String key, String status, Integer exitCode,
            String failureKind, int itemCount, String stderrExcerpt) {
    }

    /**
     * 一条差异（{@code 04-api-contract} §3.2）。
     *
     * @param resourceType  资源类型
     * @param changeType    变化类型
     * @param naturalKey    自然键
     * @param displayName   展示名
     * @param changedFields 字段变化（{@code CHANGED} 时非空）
     */
    public record ChangeView(
            String resourceType, String changeType, String naturalKey,
            String displayName, java.util.Map<String, ?> changedFields) {
    }

    /**
     * 一台服务器上的进程快照（{@code 04-api-contract} §3.7）。
     *
     * <h2>⚠️⚠️ 它不是分页结果</h2>
     * <p>进程<strong>不落库</strong>（{@code 00-scope} D6），因此没有「第 2 页」——
     * 每拉一次都是一份<strong>新的即时快照</strong>，页码没有意义。
     * <p>⚠️ 用 {@code PageResult} 包装会暗示「可以翻页」，而那是做不到的。
     *
     * <h2>⚠️⚠️ {@code truncated} 必须给</h2>
     * <p>{@code ps … | head N} 会<strong>截断</strong>。
     * 用户必须知道「这不是全部」—— 否则他会以为「那个进程不见了」。
     * <p><strong>判据：一个会丢数据的展示，必须自己说出来。</strong>
     *
     * @param serverId   服务器标识
     * @param limit      本次最多返回多少条
     * @param truncated  **是否被截断**（输出行数 &gt; {@code limit}）
     * @param processes  进程列表（**最多 {@code limit} 条**）
     */
    public record ProcessListView(
            long serverId, int limit, boolean truncated, List<ProcessEntry> processes) {
    }
}
