package com.nexora.artifact.application;

import com.nexora.artifact.domain.ArtifactErrorCode;
import com.nexora.cicd.api.CiRunFacade;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.api.StorageFacade;
import com.nexora.storage.api.StorageObjectSnapshot;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 本模块对外的两个依赖（M19 对象存储 / M14 构建）的<b>唯一</b>收敛点。
 *
 * <h2>⚠️⚠️ 写失败、读降级 —— 两类依赖的处置<u>不同</u></h2>
 * <table border="1">
 *   <caption>依赖缺失时的行为</caption>
 *   <tr><th>依赖</th><th>缺失时</th><th>为什么</th></tr>
 *   <tr>
 *     <td>M19 {@code requireIssued} / {@code findSnapshot}</td>
 *     <td><b>写失败</b>（502 {@code ARTIFACT_STORAGE_UNAVAILABLE}）</td>
 *     <td>不校验就登记 = 「把任意 key 记成制品」，而那个 key 可能属于别人
 *         （{@code MEMORY.md} 4.3：fail-closed；4.8：三段式的第三段必须能证明第一段发生过）</td>
 *   </tr>
 *   <tr>
 *     <td>M14 {@code findResult}（{@code sourceRunId} 归属）</td>
 *     <td><b>跳过 + WARN</b></td>
 *     <td>它是<b>溯源信息</b>，不是安全边界（{@code 01} §三 的表格）。缺了它，
 *         最坏结果是「来源构建填了个不存在的 id」—— 不泄漏、不越权</td>
 *   </tr>
 * </table>
 *
 * <h2>⚠️ 502 与 400 的分界</h2>
 * <p>「平台缺了一个模块」（502，用户改不了）与「你还没把字节传完」（400，用户下一步不同）
 * 是两件事（{@code MEMORY.md} 4.5）。
 *
 * <h2>⚠️ M19 的错误码原样透出</h2>
 * <p>{@code STORAGE_KEY_NOT_ISSUED} / {@code STORAGE_OBJECT_DELETED} 等<b>不翻译</b>：
 * 「这个键不是我们签发的」这件事的唯一权威是 M19，翻译会让同一件事有两个码。
 */
@Component("artifactDependencyGateway")
public class ArtifactDependencyGateway {

    private static final Logger log = LoggerFactory.getLogger(ArtifactDependencyGateway.class);

    private final ObjectProvider<StorageFacade> storageFacadeProvider;

    private final ObjectProvider<CiRunFacade> ciRunFacadeProvider;

    /**
     * 构造。
     *
     * @param storageFacadeProvider M19 门面（可选依赖 —— 缺失时写失败）
     * @param ciRunFacadeProvider   M14 门面（可选依赖 —— 缺失时跳过校验）
     */
    public ArtifactDependencyGateway(
            ObjectProvider<StorageFacade> storageFacadeProvider,
            ObjectProvider<CiRunFacade> ciRunFacadeProvider) {
        this.storageFacadeProvider = storageFacadeProvider;
        this.ciRunFacadeProvider = ciRunFacadeProvider;
    }

    /**
     * 要求这个键是 M19 签发的（写路径的<b>第一道</b>）。
     *
     * @param tenantId   租户
     * @param storageKey 存储键
     * @throws NexoraException M19 缺失（502）/ 键未签发或不属于本租户（M19 的码，原样透出）
     */
    public void requireIssuedKey(long tenantId, String storageKey) {
        StorageFacade facade = storageFacadeProvider.getIfAvailable();
        if (facade == null) {
            throw storageUnavailable("登记文件类制品需要对象存储模块");
        }
        facade.requireIssued(storageKey, tenantId);
    }

    /**
     * 读对象快照（写路径的<b>第二道</b>：字节到了没有）。
     *
     * @param tenantId   租户
     * @param storageKey 存储键
     * @return 快照（不存在 / 不属于本租户 → 空）
     * @throws NexoraException M19 缺失（502）
     */
    public Optional<StorageObjectSnapshot> snapshot(long tenantId, String storageKey) {
        StorageFacade facade = storageFacadeProvider.getIfAvailable();
        if (facade == null) {
            throw storageUnavailable("核对字节需要对象存储模块");
        }
        return facade.findSnapshot(tenantId, storageKey);
    }

    /**
     * 要求字节已到齐（{@code isReady()}）。
     *
     * <p>⚠️ 只查「快照存在」是不够的：上传是<b>三段式</b>，中间态（{@code PENDING}）
     * 也有快照 —— 而它对应的字节<b>还不存在</b>（{@code MEMORY.md} 4.8）。
     *
     * @param tenantId   租户
     * @param storageKey 存储键
     * @throws NexoraException 没到齐（400）/ M19 缺失（502）
     */
    public void requireBytesReady(long tenantId, String storageKey) {
        StorageObjectSnapshot snapshot = snapshot(tenantId, storageKey)
                .orElseThrow(() -> new NexoraException(
                        ArtifactErrorCode.ARTIFACT_STORAGE_NOT_READY,
                        "存储里找不到这个键对应的对象 —— 请先完成上传再登记"));
        if (!snapshot.isReady()) {
            throw new NexoraException(
                    ArtifactErrorCode.ARTIFACT_STORAGE_NOT_READY,
                    "字节还没到齐（当前状态 " + snapshot.status() + "）—— 请等上传完成后重试");
        }
    }

    /**
     * 校验 {@code sourceRunId} 的归属（<b>不</b>校验它的状态）。
     *
     * <p>⚠️ M14 缺失 → <b>跳过 + WARN</b>（不是失败）：它是溯源信息，不是安全边界。
     *
     * @param tenantId 租户
     * @param runId    构建 id（可空 —— 空表示不填）
     * @return {@code true} 表示可以登记；{@code false} 表示这个 run 不存在 / 不属于本租户
     */
    public boolean sourceRunAcceptable(long tenantId, Long runId) {
        if (runId == null) {
            return true;
        }
        CiRunFacade facade = ciRunFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn(
                    "构建模块不可用 —— 未校验制品来源 run {} 的归属（租户 {}，按溯源信息降级处理）",
                    runId, tenantId);
            return true;
        }
        return facade.findResult(tenantId, runId).isPresent();
    }

    /**
     * M19 是否可用（下载端点的提示文案要用）。
     *
     * @return {@code true} 表示可用
     */
    public boolean storageAvailable() {
        return storageFacadeProvider.getIfAvailable() != null;
    }

    private static NexoraException storageUnavailable(String detail) {
        return new NexoraException(
                ArtifactErrorCode.ARTIFACT_STORAGE_UNAVAILABLE,
                detail + "（平台缺少 Nexora_Storage 模块，请联系平台管理员）");
    }
}
