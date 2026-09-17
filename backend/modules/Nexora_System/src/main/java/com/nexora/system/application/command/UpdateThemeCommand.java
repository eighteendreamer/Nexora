package com.nexora.system.application.command;

import java.util.Map;

/**
 * 更新主题命令。
 *
 * <p>租户标识由服务方法显式传入，不由命令携带：放进命令里迟早会被透传成跨租户写入
 * （契约 §1.2「租户一律取自服务端上下文」）。
 *
 * @param name      新名称，{@code null} 或空白表示沿用原名称
 * @param variables 主题变量（仅白名单键，越界由领域层拒绝）
 */
public record UpdateThemeCommand(String name, Map<String, String> variables) {
}
