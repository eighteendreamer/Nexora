package com.nexora.cicd.application;

import com.nexora.cicd.domain.repository.CiSecretRepository;
import com.nexora.cicd.domain.repository.CiVariableRepository;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 变量与秘密的**元数据**查询（{@code 04} §2.5 端点 18 / 21 —— 列表）。
 *
 * <p>⚠️ 两个列表的形状**刻意不同**：变量含值（明文）；秘密只有键名 + 轮换号 + 更新时间
 * （write-only——见 {@link SecretView} 的类注释）。
 */
@Component("ciSecretQueryService")
public class SecretQueryService {

    /** 每页条数上限（照 M13/M17）。 */
    public static final int MAX_PAGE_SIZE = 100;

    private final CiVariableRepository variableRepository;

    private final CiSecretRepository secretRepository;

    /**
     * 构造。
     *
     * @param variableRepository 变量仓储
     * @param secretRepository   秘密仓储
     */
    public SecretQueryService(
            CiVariableRepository variableRepository, CiSecretRepository secretRepository) {
        this.variableRepository = variableRepository;
        this.secretRepository = secretRepository;
    }

    /**
     * 变量列表（{@code 04} 端点 18）。
     *
     * @param tenantId   租户
     * @param pipelineId 作用域筛选（可空 = 不过滤）
     * @param page       页码（从 1 起）
     * @param pageSize   每页条数
     * @return 分页结果
     */
    public VariablePage listVariables(long tenantId, Long pipelineId, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, pageSize), MAX_PAGE_SIZE);
        List<VariableView> records =
                variableRepository.findPage(tenantId, pipelineId, (safePage - 1) * safeSize, safeSize)
                        .stream()
                        .map(VariableView::from)
                        .toList();
        return new VariablePage(
                records, safePage, safeSize, variableRepository.count(tenantId, pipelineId));
    }

    /**
     * 秘密列表（{@code 04} 端点 21 —— **无值**）。
     *
     * @param tenantId   租户
     * @param pipelineId 作用域筛选（可空 = 不过滤）
     * @param page       页码（从 1 起）
     * @param pageSize   每页条数
     * @return 分页结果
     */
    public SecretPage listSecrets(long tenantId, Long pipelineId, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, pageSize), MAX_PAGE_SIZE);
        List<SecretView> records =
                secretRepository.findPage(tenantId, pipelineId, (safePage - 1) * safeSize, safeSize)
                        .stream()
                        .map(SecretView::from)
                        .toList();
        return new SecretPage(
                records, safePage, safeSize, secretRepository.count(tenantId, pipelineId));
    }

    /**
     * 变量分页结果。
     *
     * @param records  记录
     * @param page     页码
     * @param pageSize 每页条数
     * @param total    总数
     */
    public record VariablePage(List<VariableView> records, int page, int pageSize, long total) {
    }

    /**
     * 秘密分页结果。
     *
     * @param records  记录
     * @param page     页码
     * @param pageSize 每页条数
     * @param total    总数
     */
    public record SecretPage(List<SecretView> records, int page, int pageSize, long total) {
    }
}
