package com.nexora.cicd.domain.repository;

import com.nexora.cicd.domain.model.CiSecret;
import com.nexora.cicd.domain.model.SecretKey;
import java.util.List;
import java.util.Optional;

/**
 * 秘密仓储（{@code 02-domain-model.md} §五；{@code 03} 表五 —— 硬删、行内轮换）。
 *
 * <p>⚠️ 查询返回的永远是 {@link CiSecret}（**只有密文**）——「不返回明文」不是查询纪律，
 * 而是类型事实（本模块没有把明文放进仓储的类型）。
 */
public interface CiSecretRepository {

    /**
     * 插入并返回带主键的对象。
     *
     * @param secret 新秘密（值已是密文）
     * @return 落库后的秘密
     */
    CiSecret insert(CiSecret secret);

    /**
     * 按「作用域 + 键」点查（upsert 口径与跨表冲突检查共用）。
     *
     * @param tenantId   租户
     * @param pipelineId 作用域（{@code null} = 租户级）
     * @param key        键名
     * @return 秘密
     */
    Optional<CiSecret> findByKey(long tenantId, Long pipelineId, SecretKey key);

    /**
     * 分页（租户内；{@code pipelineId} 为空 = 不过滤作用域）。
     *
     * @param tenantId   租户
     * @param pipelineId 作用域筛选（可空）
     * @param offset     偏移
     * @param limit      条数
     * @return 列表
     */
    List<CiSecret> findPage(long tenantId, Long pipelineId, int offset, int limit);

    /**
     * 计数（同 {@link #findPage} 的筛选口径）。
     *
     * @param tenantId   租户
     * @param pipelineId 作用域筛选（可空）
     * @return 总数
     */
    long count(long tenantId, Long pipelineId);

    /**
     * **执行期解密用**：返回「租户级 + 指定 pipeline 级」的全部秘密
     * （仓库层只给密文；解密在应用层经 {@code SecretCipher}）。
     *
     * @param tenantId   租户
     * @param pipelineId 流水线（可空）
     * @return 列表
     */
    List<CiSecret> findForScope(long tenantId, Long pipelineId);

    /**
     * 乐观锁更新（轮换 = 新密文 + rotationNo+1 已由聚合完成；0 行 = 版本冲突）。
     *
     * @param secret 秘密（须带 id 与期望版本）
     * @return 更新后的秘密（0 行 = 空）
     */
    Optional<CiSecret> updateWithVersion(CiSecret secret);

    /**
     * 硬删。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 是否命中
     */
    boolean delete(long tenantId, long id);
}
