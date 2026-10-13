package com.nexora.cicd.domain.repository;

import com.nexora.cicd.domain.model.CiVariable;
import com.nexora.cicd.domain.model.VariableKey;
import java.util.List;
import java.util.Optional;

/**
 * 变量仓储（{@code 02-domain-model.md} §五；{@code 03} 表四 —— 硬删）。
 *
 * <p>⚠️ 作用域维度的查询统一用「可空 {@code pipelineId}」表达
 * （{@code null} = 租户级；非空 = pipeline 级）——与库层
 * {@code COALESCE(pipeline_id, 0)} 表达式索引同一语义。
 */
public interface CiVariableRepository {

    /**
     * 插入并返回带主键的对象。
     *
     * @param variable 新变量
     * @return 落库后的变量
     */
    CiVariable insert(CiVariable variable);

    /**
     * 按「作用域 + 键」点查（upsert 的「已存在」分支与唯一性预检查共用）。
     *
     * @param tenantId   租户
     * @param pipelineId 作用域（{@code null} = 租户级）
     * @param key        键名
     * @return 变量
     */
    Optional<CiVariable> findByKey(long tenantId, Long pipelineId, VariableKey key);

    /**
     * 分页（租户内；{@code pipelineId} 为空 = 不过滤作用域——列表端点的可选筛选）。
     *
     * @param tenantId   租户
     * @param pipelineId 作用域筛选（可空）
     * @param offset     偏移
     * @param limit      条数
     * @return 列表
     */
    List<CiVariable> findPage(long tenantId, Long pipelineId, int offset, int limit);

    /**
     * 计数（同 {@link #findPage} 的筛选口径）。
     *
     * @param tenantId   租户
     * @param pipelineId 作用域筛选（可空）
     * @return 总数
     */
    long count(long tenantId, Long pipelineId);

    /**
     * **执行期注入用**：返回「租户级 + 指定 pipeline 级」的全部变量（未过滤重复——
     * 同名时 pipeline 级**覆盖**租户级是调用方的解析优先级）。{@code pipelineId = null}
     * 时只返回租户级。
     *
     * @param tenantId   租户
     * @param pipelineId 流水线（可空）
     * @return 列表
     */
    List<CiVariable> findForScope(long tenantId, Long pipelineId);

    /**
     * 乐观锁更新（写入新值；0 行 = 版本冲突）。
     *
     * @param variable 变量（须带 id 与期望版本）
     * @return 更新后的变量（0 行 = 空）
     */
    Optional<CiVariable> updateWithVersion(CiVariable variable);

    /**
     * 硬删（照设计：无历史引用价值）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 是否命中
     */
    boolean delete(long tenantId, long id);
}
