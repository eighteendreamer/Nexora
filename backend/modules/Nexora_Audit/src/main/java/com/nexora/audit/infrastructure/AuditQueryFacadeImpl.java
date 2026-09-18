package com.nexora.audit.infrastructure;

import com.nexora.audit.api.AuditLogSnapshot;
import com.nexora.audit.api.AuditQueryFacade;
import com.nexora.audit.api.AuditQueryWindow;
import com.nexora.audit.domain.model.AuditLogQuery;
import com.nexora.audit.domain.repository.AuditLogRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 审计查询对外接口实现。
 *
 * <p>放在 {@code infrastructure} 而不是 {@code application}：它是对外契约的适配器，
 * 与 HTTP 控制器同属「输入适配」层，只是调用方从 HTTP 换成了另一个模块。
 * 这样 {@code application} 保持「只服务本模块的用例」，不必为跨模块调用者操心。
 *
 * <p><strong>本实现不做权限判定</strong>：调用方是同一进程内的其它模块，
 * 它们在调用前已经做过自己的权限校验（例如「你有没有权限看这个项目的审计」）。
 * 这里只保证「不会跨租户读」——租户来自 {@link AuditQueryWindow}，调用方必须显式给出。
 */
@Component
public class AuditQueryFacadeImpl implements AuditQueryFacade {

    /** 单次查询返回的最大条数：跨模块调用通常是「查某个对象的轨迹」，不需要全量。 */
    private static final int MAX_ROWS = 500;

    private final AuditLogRepository auditLogRepository;

    public AuditQueryFacadeImpl(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AuditLogSnapshot> query(AuditQueryWindow window) {
        return auditLogRepository
                .query(
                        AuditLogQuery.tenantScoped(
                                window.tenantId(), window.from(), window.to(), null, 1, MAX_ROWS))
                .items()
                .stream()
                .map(AuditLogSnapshot::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long count(AuditQueryWindow window) {
        return auditLogRepository.count(
                AuditLogQuery.tenantScoped(
                        window.tenantId(), window.from(), window.to(), null, 1, 1));
    }

    @Override
    @Transactional(readOnly = true)
    public long countHighRisk(long tenantId, Instant from, Instant to) {
        return auditLogRepository.countHighRisk(tenantId, from, to);
    }
}
