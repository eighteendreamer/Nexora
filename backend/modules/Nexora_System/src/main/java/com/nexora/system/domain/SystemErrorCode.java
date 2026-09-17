package com.nexora.system.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_System 模块错误码。
 *
 * <p>对应 {@code 04-api-contract.md} §1.3。定义在本模块而非堆进
 * {@code Nexora_Core.ErrorCode}，避免平台通用错误码枚举被各业务模块持续污染。
 */
public enum SystemErrorCode implements NexoraError {

    /** 菜单不存在。 */
    MENU_NOT_FOUND("SYS_MENU_NOT_FOUND", "菜单不存在", HttpStatus.NOT_FOUND),

    /** 菜单编码格式不合法。 */
    MENU_CODE_INVALID("SYS_MENU_CODE_INVALID", "菜单编码格式不合法", HttpStatus.BAD_REQUEST),

    /** 菜单编码已被占用。 */
    MENU_CODE_DUPLICATED("SYS_MENU_CODE_DUPLICATED", "菜单编码已存在", HttpStatus.CONFLICT),

    /** 菜单父子关系会成环。 */
    MENU_CYCLE("SYS_MENU_CYCLE", "菜单父子关系会形成环，已拒绝", HttpStatus.CONFLICT),

    /** 菜单仍有子节点或被角色引用，不可删除。 */
    MENU_IN_USE("SYS_MENU_IN_USE", "菜单仍有下级或被角色引用，不可删除", HttpStatus.CONFLICT),

    /** 模块未注册。 */
    MODULE_NOT_FOUND("SYS_MODULE_NOT_FOUND", "模块未注册", HttpStatus.NOT_FOUND),

    /** 核心模块不可停用。 */
    MODULE_CORE_IMMUTABLE("SYS_MODULE_CORE_IMMUTABLE", "核心模块不可停用", HttpStatus.CONFLICT),

    /** 配置项不存在。 */
    CONFIG_NOT_FOUND("SYS_CONFIG_NOT_FOUND", "配置项不存在", HttpStatus.NOT_FOUND),

    /** 配置值与声明类型不匹配。 */
    CONFIG_VALUE_INVALID("SYS_CONFIG_VALUE_INVALID", "配置值与声明类型不匹配", HttpStatus.BAD_REQUEST),

    /** 配置只允许通过配置文件注入，不允许在界面修改。 */
    CONFIG_NOT_EDITABLE("SYS_CONFIG_NOT_EDITABLE", "该配置只允许通过配置文件注入", HttpStatus.CONFLICT),

    /** 敏感配置不允许通过界面写入明文。 */
    CONFIG_SENSITIVE_NOT_ALLOWED(
            "SYS_CONFIG_SENSITIVE_NOT_ALLOWED",
            "敏感配置只接受密钥管理引用（vault://），不接受明文",
            HttpStatus.BAD_REQUEST),

    /** 功能开关不存在。 */
    FLAG_NOT_FOUND("SYS_FLAG_NOT_FOUND", "功能开关不存在", HttpStatus.NOT_FOUND),

    /** 字典类型不存在。 */
    DICTIONARY_NOT_FOUND("SYS_DICTIONARY_NOT_FOUND", "字典类型不存在", HttpStatus.NOT_FOUND),

    /** 字典编码已被占用。 */
    DICTIONARY_CODE_DUPLICATED(
            "SYS_DICTIONARY_CODE_DUPLICATED", "字典编码已存在", HttpStatus.CONFLICT),

    /** 内置字典类型不可删除。 */
    DICTIONARY_BUILT_IN_IMMUTABLE(
            "SYS_DICTIONARY_BUILT_IN_IMMUTABLE", "内置字典类型不可删除", HttpStatus.CONFLICT),

    /** 自定义字段定义不存在。 */
    CUSTOM_FIELD_NOT_FOUND("SYS_CUSTOM_FIELD_NOT_FOUND", "自定义字段不存在", HttpStatus.NOT_FOUND),

    /** 自定义字段编码已被占用。 */
    CUSTOM_FIELD_CODE_DUPLICATED(
            "SYS_CUSTOM_FIELD_CODE_DUPLICATED", "自定义字段编码已存在", HttpStatus.CONFLICT),

    /** 自定义字段取值与字段类型不匹配。 */
    CUSTOM_FIELD_VALUE_INVALID(
            "SYS_CUSTOM_FIELD_VALUE_INVALID", "取值与字段类型不匹配", HttpStatus.BAD_REQUEST),

    /** 主题不存在。 */
    THEME_NOT_FOUND("SYS_THEME_NOT_FOUND", "主题不存在", HttpStatus.NOT_FOUND),

    /** 主题变量不在白名单内。 */
    THEME_VARIABLE_NOT_ALLOWED(
            "SYS_THEME_VARIABLE_NOT_ALLOWED", "主题变量不在允许的范围内", HttpStatus.BAD_REQUEST),

    /** 国际化文案不存在。 */
    I18N_NOT_FOUND("SYS_I18N_NOT_FOUND", "国际化文案不存在", HttpStatus.NOT_FOUND),

    /** 配置键格式不合法。 */
    CONFIG_KEY_INVALID("SYS_CONFIG_KEY_INVALID", "配置键格式不合法", HttpStatus.BAD_REQUEST),

    /** 开关编码格式不合法。 */
    FLAG_CODE_INVALID("SYS_FLAG_CODE_INVALID", "开关编码格式不合法", HttpStatus.BAD_REQUEST);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    SystemErrorCode(String code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }

    @Override
    public HttpStatus httpStatus() {
        return httpStatus;
    }
}
