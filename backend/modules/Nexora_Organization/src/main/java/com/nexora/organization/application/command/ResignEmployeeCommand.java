package com.nexora.organization.application.command;

import java.time.LocalDate;

/**
 * 办理离职命令。
 *
 * <p>高危操作：离职是不可逆的终态，且会连锁停用账号、回收项目成员身份，
 * 因此 {@code confirmed} 必须为 true，且离职原因与日期均必填（设计决策 D26）。
 *
 * @param resignedAt 离职日期
 * @param reason     离职原因
 * @param confirmed  是否已二次确认
 */
public record ResignEmployeeCommand(LocalDate resignedAt, String reason, boolean confirmed) {
}
