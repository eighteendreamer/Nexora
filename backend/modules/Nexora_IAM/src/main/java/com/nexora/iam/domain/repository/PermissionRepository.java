package com.nexora.iam.domain.repository;

import com.nexora.iam.domain.model.Permission;
import com.nexora.iam.domain.model.PermissionCode;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 权限点仓储。
 *
 * <p><strong>不带 {@code tenantId}</strong>：{@code iam_permission} 是平台级元数据
 * （决策 D3），权限点是代码契约的一部分，由各业务模块声明、随发布更新，
 * 不由租户各自定义。这是本模块租户隔离的唯一例外之一（另一个是菜单）。
 */
public interface PermissionRepository {

    /**
     * 按编码查询权限点。
     *
     * @param code 权限编码
     * @return 权限点，不存在时为空
     */
    Optional<Permission> findByCode(PermissionCode code);

    /**
     * 查询全部权限点。
     *
     * @return 权限点列表
     */
    List<Permission> findAll();

    /**
     * 判断权限点是否已注册。
     *
     * @param code 权限编码
     * @return 已注册返回 {@code true}
     */
    boolean existsByCode(PermissionCode code);

    /**
     * 幂等注册权限点：已存在则更新说明与高危标记，不存在则插入。
     *
     * <p>用 upsert 而非 insert：应用每次启动都会汇总注册，
     * 重复启动不应报错，说明文案变更也应随发布生效。
     *
     * @param permissions 待注册的权限点
     */
    void register(Collection<Permission> permissions);
}
