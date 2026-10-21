package com.nexora.ai.domain.repository;

import com.nexora.ai.domain.model.AiProvider;
import java.util.List;
import java.util.Optional;

/** 模型配置仓储（{@code platform.ai_provider}，平台级）。 */
public interface AiProviderStore {

    /**
     * 全部配置（按 code 升序）。
     *
     * @return 列表
     */
    List<AiProvider> findAll();

    /**
     * 按标识查。
     *
     * @param id 标识
     * @return 配置
     */
    Optional<AiProvider> findById(long id);

    /**
     * 按 code 查。
     *
     * @param code 编码
     * @return 配置
     */
    Optional<AiProvider> findByCode(String code);

    /**
     * 取一个**可用**的配置（启用的、按 code 升序第一条）。
     *
     * <p>⚠️ 调用方没指定 provider 时用它 —— 「平台配了哪些就用第一个」比
     * 「让前端必须选一个」更简单，且前端不该知道平台有几种模型。
     *
     * @return 配置（没有 → 空）
     */
    Optional<AiProvider> findFirstEnabled();

    /**
     * 插入。
     *
     * @param provider 聚合
     * @return 带标识的聚合
     */
    AiProvider insert(AiProvider provider);

    /**
     * 乐观锁更新。
     *
     * @param provider 聚合
     * @return 更新后的聚合；版本不匹配 → 空
     */
    Optional<AiProvider> updateWithVersion(AiProvider provider);
}
