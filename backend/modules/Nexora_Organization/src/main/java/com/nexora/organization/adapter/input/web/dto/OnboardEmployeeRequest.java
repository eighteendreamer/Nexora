package com.nexora.organization.adapter.input.web.dto;

import java.time.LocalDate;

/**
 * 办理入职请求。
 *
 * @param hiredAt 入职日期，可为空表示取当天
 */
public record OnboardEmployeeRequest(LocalDate hiredAt) {
}
