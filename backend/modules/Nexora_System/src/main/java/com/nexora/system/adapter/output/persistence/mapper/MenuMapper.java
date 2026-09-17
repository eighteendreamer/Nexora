package com.nexora.system.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.system.adapter.output.persistence.entity.MenuEntity;
import org.apache.ibatis.annotations.Mapper;
import org.springframework.stereotype.Component;

/**
 * 菜单 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 * 复杂查询通过 {@code QueryWrapper} 在仓储实现中组合。
 *
 * <p><strong>必须额外标注 {@code @Component("systemMenuMapper")} 指定 bean 名</strong>：
 * M03 也有一份同名的 {@code com.nexora.iam.adapter.output.persistence.mapper.MenuMapper}
 * （菜单迁到本模块前的旧实现），而 Mapper 的 bean 名默认取<strong>短类名</strong>，
 * 两者都会叫 {@code menuMapper}，Mapper 扫描阶段直接抛
 * {@code ConflictingBeanDefinitionException}——应用根本起不来。
 * {@code @Mapper} 本身没有 {@code value} 属性，只能用 {@code @Component} 的
 * {@code value} 提供显式名字（MyBatis 的扫描器按 Spring 的 bean 名生成规则取名，
 * 会读这个值）。这与 M02/M03 对 {@code ModuleConfiguration}、
 * {@code CurrentOperatorResolver} 的处理是同一类问题、同一套解法：
 * <strong>后加入的模块负责消歧</strong>。请勿把这个名字「清理」掉。
 */
@Mapper
@Component("systemMenuMapper")
public interface MenuMapper extends BaseMapper<MenuEntity> {
}
