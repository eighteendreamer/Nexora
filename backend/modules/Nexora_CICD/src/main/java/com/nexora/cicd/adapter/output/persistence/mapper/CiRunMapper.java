package com.nexora.cicd.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.cicd.adapter.output.persistence.entity.CiRunEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 运行 Mapper（仅数据访问）。
 *
 * <p>⚠️ 并发闸门（{@code uk_ci_run_active}）与条件更新（{@code WHERE status='PENDING'}）
 * 由仓储实现层用 QueryWrapper 表达——本接口不额外定义方法。
 */
@Mapper
public interface CiRunMapper extends BaseMapper<CiRunEntity> {
}
