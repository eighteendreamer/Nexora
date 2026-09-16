package com.nexora.iam.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 数据范围解析结果。
 *
 * <p>对应 {@code 05-permission-matrix.md} §5 的三级数据范围。这是
 * {@code DataScopeResolver} 的输出，属于领域层词汇：对外通过
 * {@code IamQueryFacade} 转换成 {@code DataScopeSnapshot} 暴露。
 *
 * <p>业务模块拿到本对象后<strong>自行拼查询条件</strong>——
 * 让 IAM 生成 SQL 会迫使它了解所有业务表结构，把模块边界彻底打破
 * （{@code 01-module-design.md} §8.3）。
 *
 * @param type            范围类型
 * @param organizationIds 企业标识列表，{@code ALL} / {@code SELF} 时为空
 * @param departmentIds   部门标识列表（{@code DEPARTMENT_AND_SUB} 时已展开子树）
 * @param selfUserId      本人用户标识，仅 {@code SELF} 有值
 */
public record DataScope(
        DataScopeType type,
        List<Long> organizationIds,
        List<Long> departmentIds,
        Long selfUserId) {

    /** {@code data_scope_value} 的格式：JSON 数组字符串，如 {@code [10, 11]}。 */
    private static final Pattern VALUE_PATTERN =
            Pattern.compile("^\\[\\s*\\d+(\\s*,\\s*\\d+)*\\s*\\]$");

    public DataScope {
        Objects.requireNonNull(type, "数据范围类型不能为空");
        organizationIds = organizationIds == null ? List.of() : List.copyOf(organizationIds);
        departmentIds = departmentIds == null ? List.of() : List.copyOf(departmentIds);
    }

    /**
     * 构造「全部数据」范围。
     *
     * @return 全量数据范围
     */
    public static DataScope all() {
        return new DataScope(DataScopeType.ALL, List.of(), List.of(), null);
    }

    /**
     * 构造「仅本人」范围。
     *
     * @param userId 用户标识
     * @return 本人数据范围
     */
    public static DataScope self(long userId) {
        return new DataScope(DataScopeType.SELF, List.of(), List.of(), userId);
    }

    /**
     * 解析 {@code data_scope_value}。
     *
     * <p>只接受 JSON 数字数组。类型要求值而值为空、或值存在但格式非法，
     * 都抛 {@code IAM_DATA_SCOPE_INVALID}——历史脏数据必须在读取时显式暴露，
     * 而不是静默当作「无范围」（那会退化成越权）。
     *
     * @param raw 原始值，可为 {@code null}
     * @return 标识列表
     * @throws NexoraException 值缺失或格式非法
     */
    public static List<Long> parseIds(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(
                    IamErrorCode.IAM_DATA_SCOPE_INVALID, "数据范围参数缺失，无法解析");
        }
        String normalized = raw.trim();
        if (!VALUE_PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    IamErrorCode.IAM_DATA_SCOPE_INVALID,
                    "数据范围参数需为 JSON 数字数组，如 [10, 11]，实际输入：" + normalized);
        }
        List<Long> ids = new ArrayList<>();
        for (String segment : normalized.substring(1, normalized.length() - 1).split(",")) {
            ids.add(Long.parseLong(segment.trim()));
        }
        return List.copyOf(ids);
    }

    /**
     * 校验范围类型与参数是否匹配。
     *
     * @param type 范围类型
     * @param raw  原始参数，可为 {@code null}
     * @throws NexoraException 类型要求值但值为空，或值格式非法
     */
    public static void validateValue(DataScopeType type, String raw) {
        if (type.requiresValue()) {
            parseIds(raw);
        } else if (raw != null && !raw.isBlank()) {
            throw new NexoraException(
                    IamErrorCode.IAM_DATA_SCOPE_INVALID,
                    "数据范围类型 " + type + " 不接受参数，实际输入：" + raw);
        }
    }
}
