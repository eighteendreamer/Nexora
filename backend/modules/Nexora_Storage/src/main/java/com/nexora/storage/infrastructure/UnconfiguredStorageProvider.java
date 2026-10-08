package com.nexora.storage.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.domain.StorageErrorCode;
import com.nexora.storage.domain.model.ContentType;
import com.nexora.storage.domain.port.ObjectStat;
import com.nexora.storage.domain.port.PresignedPart;
import com.nexora.storage.domain.port.PresignedUpload;
import com.nexora.storage.domain.port.StorageProvider;
import com.nexora.storage.domain.port.UploadedPart;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 对象存储**未配置**时的实现（{@code nexora.storage.enabled=false}）。
 *
 * <h2>⚠️⚠️ 为什么需要它，而不是「没有 bean」</h2>
 * <p>{@code ObjectUploadService} / {@code ObjectQueryService} 都<strong>构造注入</strong>
 * {@link StorageProvider} —— 若容器里没有这个 bean，
 * <strong>整个应用<u>启动失败</u></strong>（而 M19 只是 24 个模块之一）。
 *
 * <p>而「对象存储还没配」是一个**正常的部署状态**（本机开发、CI、演示环境）。
 * 它**不应该**让整个平台起不来。
 *
 * <h2>⚠️ 降级行为：<u>读可用、写 503</u></h2>
 * <table border="1">
 *   <caption>未配置时各端点的表现</caption>
 *   <tr><th>端点</th><th>结果</th></tr>
 *   <tr><td>列表 / 详情</td><td>✅ <strong>照常可用</strong>（只读数据库，不碰对象存储）</td></tr>
 *   <tr><td>预分配 / 核实 / 下载地址 / 删除</td>
 *       <td>❌ <strong>503 STORAGE_UNAVAILABLE</strong></td></tr>
 * </table>
 *
 * <p>⚠️ 这与 {@code 01-module-design} D9 的降级矩阵<strong>逐条一致</strong>：
 * 「<strong>读可降级、写必须失败</strong>」—— 而且这里给的是**可重试**的信号（503），
 * 不是「假装成功」。
 *
 * <p>⚠️ 每个方法都<strong>记一条 WARN</strong>：静默的 503 会让人以为是对象存储挂了，
 * 而实际原因是「压根没配」。
 */
public class UnconfiguredStorageProvider implements StorageProvider {

    private static final Logger log = LoggerFactory.getLogger(UnconfiguredStorageProvider.class);

    /** 统一的说明 —— 它要能让运维一眼看出「该去配什么」。 */
    private static final String HINT =
            "对象存储未配置（nexora.storage.enabled=false）—— "
                    + "请设置 NEXORA_STORAGE_ENDPOINT / BUCKET / ACCESS_KEY / SECRET_KEY 后重启";

    @Override
    public PresignedUpload presignUpload(
            String key, long declaredSize, ContentType contentType, Duration ttl) {
        throw unavailable("签发上传地址");
    }

    @Override
    public List<PresignedPart> presignParts(
            String key, String uploadId, List<Integer> partNumbers, Duration ttl) {
        throw unavailable("续签分片地址");
    }

    @Override
    public List<UploadedPart> listParts(String key, String uploadId) {
        throw unavailable("列出已上传分片");
    }

    @Override
    public ObjectStat completeMultipart(String key, String uploadId, List<UploadedPart> parts) {
        throw unavailable("完成分片上传");
    }

    @Override
    public void abortMultipart(String key, String uploadId) {
        throw unavailable("放弃分片上传");
    }

    @Override
    public String presignDownload(String key, String downloadFileName, Duration ttl) {
        throw unavailable("签发下载地址");
    }

    @Override
    public Optional<ObjectStat> stat(String key) {
        // ⚠️ 核实也失败 —— 「读可降级」指的是**不碰对象存储的读**（列表 / 详情），
        //    而 stat 是**必须问对象存储**的，不能返回 empty（那会被当成「字节不存在」，
        //    于是对象被标记 FAILED —— 一个**错误的结论**）
        throw unavailable("核实对象");
    }

    @Override
    public void delete(String key) {
        throw unavailable("删除对象");
    }

    private NexoraException unavailable(String action) {
        log.warn("对象存储未配置，拒绝「{}」。{}", action, HINT);
        return new NexoraException(StorageErrorCode.STORAGE_UNAVAILABLE, HINT);
    }
}
