package com.nexora.organization.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import com.nexora.organization.adapter.input.web.dto.EmployeeResponse;
import com.nexora.organization.application.EmployeeQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 当前登录用户的员工档案自查接口。
 *
 * <p>仅查询当前会话账号在当前租户下绑定的员工档案（用于任务池快捷筛选、工时登记等
 * 需要解析当前操作人员工标识的场景），不暴露其他员工或企业结构数据。
 */
@Tag(name = "员工", description = "当前用户员工档案")
@RestController
@RequestMapping("/api/v1/organizations/employees")
public class CurrentEmployeeController {

    private final EmployeeQueryService queryService;
    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造控制器。
     *
     * @param queryService     员工读用例
     * @param operatorResolver 当前操作人解析器
     */
    public CurrentEmployeeController(
            EmployeeQueryService queryService, CurrentOperatorResolver operatorResolver) {
        this.queryService = queryService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 查询当前登录用户在当前租户下的员工档案；未绑定员工时返回 {@code null}。
     *
     * @return 员工档案或 {@code null}
     */
    @Operation(summary = "查询当前用户的员工档案")
    @GetMapping("/me")
    public Result<EmployeeResponse> me() {
        String operator = operatorResolver.resolve();
        if (operator == null || CurrentOperatorResolver.ANONYMOUS.equals(operator)) {
            return Result.success(null);
        }
        return Result.success(queryService
                .findEmployeeByUserId(TenantContext.requireId(), operator)
                .map(EmployeeResponse::from)
                .orElse(null));
    }
}
