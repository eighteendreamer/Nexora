package com.nexora.core.tenant;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 租户上下文。
 *
 * <p>对应实施文档 §11「租户上下文由安全上下文统一获取」与 §56「所有业务数据必须带 tenant_id」。
 *
 * <p>本类只提供上下文持有能力，租户的识别、切换与校验由 Nexora_Tenant（M01）模块负责。
 * 通过 {@link #set(String)} 由认证链路写入，业务代码只读。
 */
public final class TenantContext {

    private static final ThreadLocal<String> HOLDER = new ThreadLocal<>();

    private TenantContext() {
    }

    /**
     * 绑定当前线程的租户标识。
     *
     * @param tenantId 租户标识
     */
    public static void set(String tenantId) {
        HOLDER.set(tenantId);
    }

    /**
     * 获取当前租户标识。
     *
     * @return 租户标识，未绑定时返回 {@code null}
     */
    public static String get() {
        return HOLDER.get();
    }

    /**
     * 获取当前租户标识，不存在时抛出异常。
     *
     * <p>用于「必须有租户上下文」的场景，避免静默写入无租户归属的数据。
     *
     * @return 租户标识
     * @throws NexoraException 缺少租户上下文
     */
    public static String require() {
        String tenantId = HOLDER.get();
        if (tenantId == null || tenantId.isBlank()) {
            throw new NexoraException(ErrorCode.TENANT_REQUIRED);
        }
        return tenantId;
    }

    /**
     * 获取当前租户主键。
     *
     * <p>平台内租户主键为自增 bigint，但上下文以字符串承载（便于未来支持
     * 非数字租户标识）。转换逻辑集中在此，避免各模块各写一份解析与容错。
     *
     * @return 租户主键
     * @throws NexoraException 缺少租户上下文或标识不是合法数字
     */
    public static long requireId() {
        String tenantId = require();
        try {
            return Long.parseLong(tenantId);
        } catch (NumberFormatException ex) {
            throw new NexoraException(
                    ErrorCode.TENANT_REQUIRED, "租户标识不是合法的主键：" + tenantId);
        }
    }

    /**
     * 校验并返回业务租户标识，不改变当前线程上下文。
     *
     * <p>平台保留租户 0 仍可用于平台接口与空列表读取，不能作为租户专属资产的归属。
     *
     * @param tenantId 待校验的业务租户
     * @return 正数业务租户标识
     */
    public static long requireBusinessId(long tenantId) {
        if (tenantId <= 0) {
            throw new NexoraException(ErrorCode.TENANT_REQUIRED, "请先使用业务租户账号操作租户专属数据");
        }
        return tenantId;
    }

    /** 清理当前线程绑定，避免线程复用导致串租户。 */
    public static void clear() {
        HOLDER.remove();
    }
}
