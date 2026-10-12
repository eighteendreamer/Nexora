package com.nexora.monitor.adapter.output.metric;

import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.model.MetricSample;
import com.nexora.monitor.domain.model.MetricValue;
import com.nexora.monitor.domain.port.MetricQueryPort;
import com.nexora.monitor.domain.service.MetricCatalog;
import com.nexora.server.api.MetricSampleSnapshot;
import com.nexora.server.api.ServerQueryFacade;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 指标读取适配器：把 {@link MetricQueryPort} 接到 M10 的 {@code api} 上。
 *
 * <h2>⚠️⚠️ 它是「jsonb 解析」的<u>唯一</u>落点</h2>
 * <p>M10 的 {@code MetricSampleSnapshot} 把 {@code diskJson} / {@code diskIoJson} /
 * {@code netJson} 作为<strong>原始字符串</strong>给出来（刻意的 —— 那三个字段的 javadoc
 * 逐字写着「刻意不在这里解析成结构化类型」）。
 * <strong>把它解析成「某一条维度的读数」是本类的职责</strong> ——
 * 领域层<strong>不认识</strong> {@code disk_json} 这种列名。
 *
 * <p>⚠️ <strong>字段名取自 {@link MetricCatalog}</strong>（唯一映射表），
 * 不在本类里硬编码第二份 —— 那会让「加一个指标要改几处」没有答案。
 *
 * <h2>⚠️⚠️ 形状不符时<u>留 WARN</u>，不静默降级</h2>
 * <p>M10 一旦改名（或加一个派生 getter，见 {@code MEMORY.md} 5.7），
 * 本类的解析会<strong>返回空数组</strong> —— 而「两边都不报错」。
 * 因此：① 不是数组时留 <strong>WARN</strong>；② 元素缺字段时<strong>跳过该元素</strong>
 * （一个元素坏掉不该让整条曲线消失），但同样留 WARN。
 */
@Component("monitorServerMetricQueryAdapter")
public class ServerMetricQueryAdapter implements MetricQueryPort {

    private static final Logger LOG = LoggerFactory.getLogger(ServerMetricQueryAdapter.class);

    /**
     * 一次最多取多少条原始样本。
     *
     * <p>⚠️ M10 的 {@code metricSamples} <strong>必须给 limit</strong>（它的 javadoc 逐字说明：
     * 不给会让「过去 7 天」返回 10 080 条 × 16 列）。
     * 本模块的稳态只回看 3 个 5 分钟桶，因此按<strong>窗口长度</strong>推算上限即可 ——
     * 心跳周期是 60 秒，窗口秒数就是样本数的上界（再加一倍余量）。
     */
    private static final int MAX_RAW_SAMPLES = 20_000;

    private final ServerQueryFacade serverQueryFacade;
    private final JsonMapper jsonMapper;

    /**
     * 构造。
     *
     * @param serverQueryFacade M10 的服务器查询门面
     * @param jsonMapper        JSON 解码器（解析 jsonb 原文）
     */
    public ServerMetricQueryAdapter(ServerQueryFacade serverQueryFacade, JsonMapper jsonMapper) {
        this.serverQueryFacade = serverQueryFacade;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public Map<String, List<MetricSample>> rawSamplesByDimension(
            long tenantId, long serverId, MetricKind kind, Instant from, Instant to) {
        long windowSeconds = Math.max(Duration.between(from, to).getSeconds(), 1L);
        int limit = (int) Math.min(MAX_RAW_SAMPLES, Math.max(100L, windowSeconds * 2));
        List<MetricSampleSnapshot> snapshots =
                serverQueryFacade.metricSamples(tenantId, serverId, from, to, limit);

        MetricCatalog.Source source = MetricCatalog.sourceOf(kind);
        Map<String, List<MetricSample>> byDimension = new LinkedHashMap<>();
        if (source.storage() == MetricCatalog.Storage.SCALAR) {
            // 标量：一条样本一个读数，维度是空串（与库层 dimension NOT NULL DEFAULT '' 一致）。
            List<MetricSample> samples = new ArrayList<>(snapshots.size());
            for (MetricSampleSnapshot snapshot : snapshots) {
                samples.add(new MetricSample(
                        snapshot.sampledAt().getEpochSecond(), scalarValue(snapshot, kind)));
            }
            byDimension.put("", samples);
            return byDimension;
        }
        // jsonb 数组：展开每个元素，按 dimension 分组。
        for (MetricSampleSnapshot snapshot : snapshots) {
            String rawJson = jsonColumnOf(snapshot, source.column());
            if (rawJson == null || rawJson.isBlank()) {
                continue;
            }
            forEachElement(rawJson, source, kind, snapshot.sampledAt(), byDimension);
        }
        return byDimension;
    }

    @Override
    public Optional<LatestSample> latest(
            long tenantId, long serverId, Collection<MetricKind> kinds) {
        return serverQueryFacade
                .latestSample(tenantId, serverId)
                .map(snapshot -> {
                    Map<MetricKind, MetricValue> values = new LinkedHashMap<>();
                    for (MetricKind kind : kinds) {
                        values.put(kind, latestValue(snapshot, kind));
                    }
                    return new LatestSample(snapshot.sampledAt(), values);
                });
    }

    @Override
    public List<Long> serversWithSamples(long tenantId, Instant from, Instant to) {
        return serverQueryFacade.serverIdsWithSamples(tenantId, from, to);
    }

    /**
     * 取标量指标在某条样本里的值。
     *
     * @param snapshot 样本
     * @param kind     指标
     * @return 值，<strong>采不到时为 {@code null}</strong>（不是 0）
     */
    private static BigDecimal scalarValue(MetricSampleSnapshot snapshot, MetricKind kind) {
        return switch (kind) {
            case CPU_USAGE -> snapshot.cpuUsagePct();
            case LOAD_1 -> snapshot.load1();
            case LOAD_5 -> snapshot.load5();
            case LOAD_15 -> snapshot.load15();
            case MEMORY_AVAILABLE -> toDecimal(snapshot.memAvailableKb());
            case SWAP_FREE -> toDecimal(snapshot.swapFreeKb());
            case TCP_CONNECTIONS -> toDecimal(snapshot.tcpEstablished());
            case PROCESS_COUNT -> toDecimal(snapshot.procTotal());
            // ⚠️ 需要维度的指标没有「单个值」—— 走到这里说明调用方用错了方法。
            //    返回 null（未知）而不是抛异常：一条坏请求不该让整个聚合轮次失败。
            default -> null;
        };
    }

    /**
     * 取某个指标在最新样本里的读数。
     *
     * <p>⚠️ 需要维度的指标（磁盘用量 / 网络 / IO）在<strong>总览页</strong>没有唯一值 ——
     * 它们返回<strong>未知</strong>，而不是「随便取一条维度」或「求和」。
     * 后两者都是<strong>看起来合理但语义不对</strong>的答案（求和会把
     * 「/」与「/data」的用量混成一个没有意义的数）。
     *
     * @param snapshot 样本
     * @param kind     指标
     * @return 读数（可能未知）
     */
    private static MetricValue latestValue(MetricSampleSnapshot snapshot, MetricKind kind) {
        if (kind.needsDimension()) {
            return MetricValue.unknown();
        }
        BigDecimal value = scalarValue(snapshot, kind);
        return value == null ? MetricValue.unknown() : MetricValue.of(value);
    }

    /**
     * 按列名取 jsonb 原文。
     *
     * @param snapshot 样本
     * @param column   列名（来自 {@link MetricCatalog}）
     * @return jsonb 原文，可为 {@code null}
     */
    private static String jsonColumnOf(MetricSampleSnapshot snapshot, String column) {
        return switch (column) {
            case "disk_json" -> snapshot.diskJson();
            case "disk_io_json" -> snapshot.diskIoJson();
            case "net_json" -> snapshot.netJson();
            default -> throw new IllegalStateException(
                    "MetricCatalog 给出了本适配器不认识的 jsonb 列：" + column);
        };
    }

    /**
     * 展开一个 jsonb 数组，把每个元素折进「维度 → 样本」。
     *
     * @param rawJson      jsonb 原文
     * @param source       来源描述（提供 jsonField 与 dimensionKey）
     * @param kind         指标（仅用于日志）
     * @param sampledAt    采样时刻
     * @param byDimension  累加目标
     */
    private void forEachElement(
            String rawJson,
            MetricCatalog.Source source,
            MetricKind kind,
            Instant sampledAt,
            Map<String, List<MetricSample>> byDimension) {
        JsonNode root;
        try {
            root = jsonMapper.readTree(rawJson);
        } catch (JacksonException ex) {
            // ⚠️ 留 WARN：解析失败**不能静默**（否则曲线会静默变成空）。
            // ⚠️ 只捕 Jackson 解析异常（Jackson 3 里它是**非受检**的基类，
            //    与 M10 `ServerTerminalWebSocketHandler` 同款）；
            //    `null` / 空白由调用方在进本方法前挡掉（见 `byDimensionOf`）。
            LOG.warn("M12 解析 {} 的 {} 失败：{}", kind, source.column(), ex.getMessage());
            return;
        }
        if (root == null || !root.isArray()) {
            // ⚠️⚠️ 这是**跨模块契约漂移**的信号：M10 把 jsonb 从数组改成了对象。
            //    不报出来，症状只是「曲线没有数据」。
            LOG.warn("M12 期望 {} 是 JSON 数组，实际是 {}（M10 的形状可能变了）",
                    source.column(), root == null ? "null" : root.getNodeType());
            return;
        }
        for (int i = 0; i < root.size(); i++) {
            JsonNode element = root.get(i);
            if (element == null || !element.isObject()) {
                LOG.warn("M12 跳过 {} 的第 {} 个元素：不是对象", source.column(), i);
                continue;
            }
            String dimension = element.path(source.dimensionKey()).asString("");
            JsonNode valueNode = element.get(source.jsonField());
            // ⚠️ 元素缺字段 → 该维度这一条记「采不到」（null），而不是跳过整个元素 ——
            //    「这个挂载点这次没读到」与「这个挂载点不存在」是两件事。
            BigDecimal value = valueNode == null || valueNode.isNull() || !valueNode.isNumber()
                    ? null
                    : valueNode.decimalValue();
            byDimension
                    .computeIfAbsent(dimension, ignored -> new ArrayList<>())
                    .add(new MetricSample(sampledAt.getEpochSecond(), value));
        }
    }

    /**
     * 长整型 → {@code BigDecimal}。
     *
     * @param value 值，可为 {@code null}
     * @return 十进制值，入参为 {@code null} 时返回 {@code null}
     */
    private static BigDecimal toDecimal(Long value) {
        return value == null ? null : BigDecimal.valueOf(value);
    }

    /**
     * 整型 → {@code BigDecimal}。
     *
     * @param value 值，可为 {@code null}
     * @return 十进制值，入参为 {@code null} 时返回 {@code null}
     */
    private static BigDecimal toDecimal(Integer value) {
        return value == null ? null : BigDecimal.valueOf(value);
    }
}
