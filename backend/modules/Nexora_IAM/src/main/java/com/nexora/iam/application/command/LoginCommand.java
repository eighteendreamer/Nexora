package com.nexora.iam.application.command;

/**
 * 登录命令。
 *
 * <p>{@code password} 只在本次调用内使用，不落库、不写日志、不进事件
 * （实施文档 §57）。
 *
 * @param username 登录名
 * @param password 明文密码
 */
public record LoginCommand(String username, String password) {
}
