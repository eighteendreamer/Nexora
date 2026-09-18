package com.nexora.audit.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.audit.adapter.output.persistence.entity.AuditLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 审计记录 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 * 复杂查询通过 {@code QueryWrapper} 在仓储实现中组合。
 *
 * <p><strong>本 Mapper 只有「插入 + 查询」被调用</strong>：
 * 它继承的 {@code BaseMapper} 天然带有 {@code update} / {@code delete} 系列方法，
 * 这是框架给的，不是本模块的接口承诺——仓储接口
 * {@link com.nexora.audit.domain.repository.AuditLogRepository} 刻意不暴露它们。
 * <strong>任何在仓储之外注入本 Mapper 并调用 {@code update} / {@code delete} 的代码
 * 都绕过了不可变性设计</strong>，评审时必须拦下。
 *
 * <p><strong>刻意不指定显式 bean 名</strong>：Mapper 的 bean 名默认取<strong>短类名</strong>，
 * 同名的第二个 Mapper 会让组件扫描抛 {@code ConflictingBeanDefinitionException}
 * （M04 的 {@code MenuMapper} 就为此显式命名为 {@code systemMenuMapper}）。
 * 本模块的两个 Mapper 类名在全仓唯一，因此不需要——但若将来出现同名类，
 * 按既有约定由<strong>后加入的模块</strong>负责消歧。
 */
@Mapper
public interface AuditLogMapper extends BaseMapper<AuditLogEntity> {
}
