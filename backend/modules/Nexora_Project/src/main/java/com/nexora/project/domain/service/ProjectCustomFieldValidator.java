package com.nexora.project.domain.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.system.api.CustomFieldDefinitionSnapshot;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 自定义字段取值校验（{@code 02-domain-model.md} §9.4）。
 *
 * <p><strong>为什么校验必须在 M06</strong>：M04 的 {@code CustomFieldFacade} 的 Javadoc
 * 明确声明「取值语义不由本模块校验」——它只存不解释，因为解释需要查用户 / 部门 / 项目，
 * 那会让 M04 反过来依赖 M01–M03。因此「{@code user} 类型的值是不是本租户的有效用户」
 * 这类判断<strong>只能由使用方（M06）做</strong>。
 *
 * <h2>本类不持有任何外部 Facade，只持有「端口」</h2>
 *
 * <p>三个引用校验器是<strong>函数式接口</strong>而不是 M02 / M03 的 Facade 引用：
 * <ul>
 *   <li>本类因此<strong>没有 Spring 依赖</strong>，可以纯单测（传 lambda 即可）；</li>
 *   <li>M02 / M03 是<strong>可选依赖</strong>（{@code 01-module-design.md} §4.6.3 要求
 *       对方不可用时降级），把「怎么降级」留在应用层的适配器里，
 *       领域层不必知道「依赖缺席」这件事；</li>
 *   <li>M06 <strong>不新增</strong>对 M02 的编译期依赖——文档 §4.6.1 允许，但本阶段
 *       除了这三个判定之外没有别处需要，过早引入只会让「M06 到底依赖谁」变模糊。</li>
 * </ul>
 *
 * <h2>失败方向一律指向「拒绝写入」</h2>
 *
 * <p>所有拿不准的分支都拒绝，而不是放行：脏数据一旦落库，等 M10 交付或字段定义被修正后
 * <strong>没有清理路径</strong>（决策 D3：本模块不提供物理删除）。
 * 尤其是 {@code server} 类型——它指向尚未交付的 M10，
 * 静默通过会让「一个指向服务器的字段」存进任意数字，
 * 半年后才发现时这些数据已经无法区分真假。
 *
 * <h2>为什么「必填」要跳过已停用的字段</h2>
 *
 * <p>若「停用 + 必填」的字段也要求给值，就会出现一个<strong>无法保存</strong>的项目：
 * 界面按「已停用」不渲染它，后端却按「必填」要它。停用是管理员表达「这个字段不用了」，
 * 语义上必须<strong>同时</strong>解除必填约束。
 */
public class ProjectCustomFieldValidator {

    /** 自定义字段挂载的业务对象类型（M04 侧的自由字符串约定）。 */
    public static final String ENTITY_TYPE = "project";

    /** 单个取值的最大长度，与 M04 的列定义一致（{@code 02-domain-model.md} §9.4）。 */
    public static final int MAX_VALUE_LENGTH = 4096;

    /** {@code multi_select} 的分隔符。 */
    private static final String MULTI_SELECT_SEPARATOR = ",";

    /** 仅用于解析 {@code options} / {@code validation} 两段 JSON 文本。读取操作线程安全，可静态复用。 */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * 凭据形态（命中即拒绝写入）。
     *
     * <p><strong>为什么不用裸关键词</strong>：{@code "重置了密码"} 这类正常描述不该被拒。
     * 这里全部锚定「键值形态」或「结构形态」，与 M05 的
     * {@code SensitiveValueRedactor} 同一取舍——过度匹配会把合法内容挡在门外，
     * 而用户看到的只是一个说不出所以然的「疑似凭据」。
     *
     * <p><strong>为什么规则与 M05 重复而不是复用</strong>：M05 的语义是
     * <strong>脱敏（放行但打码）</strong>，本类是<strong>拒绝写入</strong>——同一条规则
     * 在两处的「后果」不同，因此阈值可以不同（M05 可以更宽，反正只是打码）。
     * 而且 §4.6.2 明确「审计走端口，不需要编译期依赖 M05」，
     * 为了几个正则去依赖 M05 会让「M05 出问题时项目模块不可用」，方向是错的。
     */
    private static final List<Pattern> CREDENTIAL_SHAPES = List.of(
            // 键值形态：保留键名，只关心值是否存在
            Pattern.compile("(?i)\\b(password|passwd|pwd|token|access[_-]?token"
                    + "|refresh[_-]?token|api[_-]?key|secret|credential)\\s*([:=])\\s*(\\S+)"),
            // Authorization 头：值里的 token 是第二个 token，必须整段吃掉
            Pattern.compile("(?i)\\b(authorization)\\s*([:=])\\s*(?:\\S+\\s+)?\\S+"),
            // 裸 Bearer 令牌
            Pattern.compile("(?i)\\bbearer\\s+[A-Za-z0-9._~+/=-]{8,}"),
            // JWT：三段式
            Pattern.compile("\\beyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\b"),
            // 私钥块
            Pattern.compile("-----BEGIN [A-Z ]*PRIVATE KEY-----[\\s\\S]*?-----END [A-Z ]*PRIVATE KEY-----"),
            // 连接串内嵌凭据：scheme://user:pass@host
            Pattern.compile("(?i)\\b([a-z][a-z0-9+.-]*)://([^:/\\s@]+):([^@/\\s]+)@"),
            // 云厂商访问密钥
            Pattern.compile("\\b(AKIA|ASIA)[0-9A-Z]{16}\\b"));

    /**
     * 校验「用户」引用是否有效（M03 侧，由应用层适配 {@code IamQueryFacade}）。
     */
    @FunctionalInterface
    public interface UserReferenceChecker {

        /**
         * 用户是否存在于本租户。
         *
         * @param tenantId 租户标识
         * @param userId   用户标识
         * @return 存在返回 {@code true}
         */
        boolean exists(long tenantId, long userId);
    }

    /**
     * 校验「部门」引用是否有效（M02 侧，由应用层适配 {@code OrganizationQueryFacade}）。
     */
    @FunctionalInterface
    public interface DepartmentReferenceChecker {

        /**
         * 部门是否存在于本租户。
         *
         * @param tenantId     租户标识
         * @param departmentId 部门标识
         * @return 存在返回 {@code true}
         */
        boolean exists(long tenantId, long departmentId);
    }

    /**
     * 校验「项目」引用是否有效（M06 自校验，由应用层适配仓储）。
     *
     * <p>刻意<strong>不</strong>直接用 {@code ProjectRepository.findByIdVisible}：
     * 引用校验问的是「这个 id 指向的项目存不存在」，而可见性是
     * 「当前用户能不能看见它」——两者混用会让「引用了不可见但合法的项目」
     * 被误判为无效，而且会把项目存在性泄露给不可见的用户。
     */
    @FunctionalInterface
    public interface ProjectReferenceChecker {

        /**
         * 项目是否存在且未归档。
         *
         * @param tenantId  租户标识
         * @param projectId 项目标识
         * @return 存在且未归档返回 {@code true}
         */
        boolean existsAndNotArchived(long tenantId, long projectId);
    }

    /**
     * 校验一批自定义字段取值。
     *
     * <p>遇到第一个非法取值即抛出——不做「收集全部错误再返回」：调用方是写接口，
     * 一次拒绝只需让用户改一处；把错误攒起来返回会让响应结构复杂化，
     * 而用户仍然要逐个改。
     *
     * @param tenantId         租户标识
     * @param definitions      该租户 {@code entityType = project} 的字段定义（M04 权威给出）
     * @param values           字段标识 → 取值（{@code null} 视为空）
     * @param userChecker      用户引用校验器
     * @param departmentChecker 部门引用校验器
     * @param projectChecker   项目引用校验器
     * @throws NexoraException 任一校验项不通过
     */
    public void validate(
            long tenantId,
            List<CustomFieldDefinitionSnapshot> definitions,
            Map<Long, String> values,
            UserReferenceChecker userChecker,
            DepartmentReferenceChecker departmentChecker,
            ProjectReferenceChecker projectChecker) {
        Map<Long, CustomFieldDefinitionSnapshot> byId = indexById(definitions);
        Map<Long, String> actual = values == null ? Map.of() : values;

        requireKnownFields(actual, byId);
        requireNoDisabledWrites(actual, byId);

        for (CustomFieldDefinitionSnapshot definition : byId.values()) {
            String value = actual.get(definition.id());
            if (isBlank(value)) {
                requireNotRequired(definition);
                continue;
            }
            requireLength(definition, value);
            requireType(tenantId, definition, value, userChecker, departmentChecker, projectChecker);
        }
    }

    /**
     * 建立「字段标识 → 定义」索引，并丢弃不属于本对象类型的定义。
     *
     * <p>按 {@code entityType} 过滤是<strong>防御</strong>：调用方本应传入
     * {@code definitions(tenantId, "project")} 的结果，但若它误传了别的对象类型的定义，
     * 那些字段的取值就必须按「未知字段」被拒绝，而不是被放行。
     *
     * <p>标识为空的定义直接丢弃：没有标识就无法与取值对应，
     * 让它进索引只会产生一个永远匹配不到取值的「必填字段」，从而<strong>永远拒绝保存</strong>。
     *
     * @param definitions 字段定义列表
     * @return 字段标识 → 定义
     */
    private Map<Long, CustomFieldDefinitionSnapshot> indexById(
            List<CustomFieldDefinitionSnapshot> definitions) {
        Map<Long, CustomFieldDefinitionSnapshot> byId = new LinkedHashMap<>();
        if (definitions == null) {
            return byId;
        }
        for (CustomFieldDefinitionSnapshot definition : definitions) {
            if (definition == null || definition.id() == null) {
                continue;
            }
            if (!ENTITY_TYPE.equals(definition.entityType())) {
                continue;
            }
            byId.putIfAbsent(definition.id(), definition);
        }
        return byId;
    }

    /**
     * 拒绝「未知字段」的取值。
     *
     * <p>未知字段既包括「M04 里根本没这个 id」，也包括「有 id 但挂载类型不是 project」。
     * 必须拒绝：放行等于让项目表挂上一堆谁都不认识的键值对，
     * 而它们不会出现在任何界面上，只能靠翻库发现。
     *
     * @param values 取值映射
     * @param byId   字段定义索引
     */
    private void requireKnownFields(
            Map<Long, String> values, Map<Long, CustomFieldDefinitionSnapshot> byId) {
        for (Map.Entry<Long, String> entry : values.entrySet()) {
            if (!byId.containsKey(entry.getKey())) {
                throw new NexoraException(
                        ProjectErrorCode.PROJECT_CUSTOM_FIELD_UNKNOWN,
                        "自定义字段不存在或不属于 project 类型：" + entry.getKey());
            }
        }
    }

    /**
     * 拒绝向已停用的字段写入取值。
     *
     * <p>只在<strong>确实带了非空取值</strong>时拒绝：整体替换语义下，
     * 调用方不给已停用字段传值是完全正常的（界面根本不渲染它），
     * 若按「键存在即拒绝」判定，用户会被迫给一个看不见的字段填值。
     *
     * @param values 取值映射
     * @param byId   字段定义索引
     */
    private void requireNoDisabledWrites(
            Map<Long, String> values, Map<Long, CustomFieldDefinitionSnapshot> byId) {
        for (Map.Entry<Long, String> entry : values.entrySet()) {
            CustomFieldDefinitionSnapshot definition = byId.get(entry.getKey());
            if (definition != null && !definition.enabled() && !isBlank(entry.getValue())) {
                throw new NexoraException(
                        ProjectErrorCode.PROJECT_CUSTOM_FIELD_DISABLED,
                        "自定义字段已停用，不能写入取值：" + definition.code());
            }
        }
    }

    /**
     * 校验必填。
     *
     * <p>已停用的字段<strong>不参与</strong>必填判定，理由见类注释。
     *
     * @param definition 字段定义
     */
    private void requireNotRequired(CustomFieldDefinitionSnapshot definition) {
        if (definition.enabled() && definition.required()) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_CUSTOM_FIELD_REQUIRED_MISSING,
                    "必填自定义字段未提供取值：" + definition.code());
        }
    }

    /**
     * 校验单个取值的长度上限。
     *
     * <p>按<strong>字符数</strong>而不是字节数：列定义是 {@code varchar}，
     * 而「一个中文算几个字节」取决于库编码，用字节数会在不同环境下给出不同结论。
     *
     * @param definition 字段定义
     * @param value      取值
     */
    private void requireLength(CustomFieldDefinitionSnapshot definition, String value) {
        if (value.length() > MAX_VALUE_LENGTH) {
            throw typeMismatch(definition, "长度 " + value.length() + " 超过上限 " + MAX_VALUE_LENGTH);
        }
    }

    /**
     * 按字段类型校验取值。
     *
     * @param tenantId          租户标识
     * @param definition        字段定义
     * @param value             取值（已确认非空白）
     * @param userChecker       用户引用校验器
     * @param departmentChecker 部门引用校验器
     * @param projectChecker    项目引用校验器
     */
    private void requireType(
            long tenantId,
            CustomFieldDefinitionSnapshot definition,
            String value,
            UserReferenceChecker userChecker,
            DepartmentReferenceChecker departmentChecker,
            ProjectReferenceChecker projectChecker) {
        String trimmed = value.trim();
        String fieldType = definition.fieldType() == null ? "" : definition.fieldType().trim();
        switch (fieldType.toLowerCase(Locale.ROOT)) {
            case "string", "text" -> requireNoCredentialShape(definition, trimmed);
            case "number" -> requireInteger(definition, trimmed);
            case "decimal" -> requireDecimal(definition, trimmed);
            case "boolean" -> requireBoolean(definition, trimmed);
            case "date" -> requireDate(definition, trimmed);
            case "datetime" -> requireDateTime(definition, trimmed);
            case "select" -> requireSingleOption(definition, trimmed);
            case "multi_select" -> requireMultiOption(definition, trimmed);
            case "user" -> requireUserReference(tenantId, definition, trimmed, userChecker);
            case "department" -> requireDepartmentReference(
                    tenantId, definition, trimmed, departmentChecker);
            case "project" -> requireProjectReference(tenantId, definition, trimmed, projectChecker);
            case "server" -> throw new NexoraException(
                    ProjectErrorCode.PROJECT_CUSTOM_FIELD_UNSUPPORTED_TYPE,
                    "自定义字段 " + definition.code() + " 的类型 server 依赖尚未交付的模块（M10）");
            default -> throw new NexoraException(
                    ProjectErrorCode.PROJECT_CUSTOM_FIELD_UNSUPPORTED_TYPE,
                    "自定义字段 " + definition.code() + " 的类型不受支持：" + definition.fieldType());
        }
    }

    /**
     * 校验整数。
     *
     * @param definition 字段定义
     * @param value      取值
     */
    private void requireInteger(CustomFieldDefinitionSnapshot definition, String value) {
        try {
            Long.parseLong(value);
        } catch (NumberFormatException ex) {
            throw typeMismatch(definition, "不是合法整数：" + value);
        }
    }

    /**
     * 校验小数，并在定义了 {@code min} / {@code max} 时校验范围。
     *
     * <p>范围只在<strong>确实给了边界</strong>时判定：{@code validation} 为 {@code null}
     * 或缺少某一端都表示「这一端不设限」，而不是「不设限 = 0」。
     *
     * @param definition 字段定义
     * @param value      取值
     */
    private void requireDecimal(CustomFieldDefinitionSnapshot definition, String value) {
        BigDecimal decimal;
        try {
            decimal = new BigDecimal(value);
        } catch (NumberFormatException ex) {
            throw typeMismatch(definition, "不是合法小数：" + value);
        }
        JsonNode validation = parseJson(definition.validation());
        if (validation == null || !validation.isObject()) {
            return;
        }
        requireWithin(definition, decimal, validation, "min", true);
        requireWithin(definition, decimal, validation, "max", false);
    }

    /**
     * 校验数值边界。
     *
     * @param definition 字段定义
     * @param decimal    取值
     * @param validation 校验规则 JSON
     * @param field      边界字段名
     * @param lowerBound 是否为下界
     */
    private void requireWithin(
            CustomFieldDefinitionSnapshot definition,
            BigDecimal decimal,
            JsonNode validation,
            String field,
            boolean lowerBound) {
        JsonNode bound = validation.get(field);
        if (bound == null || !bound.isNumber()) {
            return;
        }
        BigDecimal limit = bound.decimalValue();
        boolean violated = lowerBound ? decimal.compareTo(limit) < 0 : decimal.compareTo(limit) > 0;
        if (violated) {
            throw typeMismatch(definition, "取值 " + decimal + " 超出 " + field + "=" + limit);
        }
    }

    /**
     * 校验布尔。
     *
     * @param definition 字段定义
     * @param value      取值
     */
    private void requireBoolean(CustomFieldDefinitionSnapshot definition, String value) {
        if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
            throw typeMismatch(definition, "不是合法布尔（只接受 true / false）：" + value);
        }
    }

    /**
     * 校验日期（{@code yyyy-MM-dd}）。
     *
     * @param definition 字段定义
     * @param value      取值
     */
    private void requireDate(CustomFieldDefinitionSnapshot definition, String value) {
        try {
            LocalDate.parse(value);
        } catch (DateTimeParseException ex) {
            throw typeMismatch(definition, "不是合法日期（期望 yyyy-MM-dd）：" + value);
        }
    }

    /**
     * 校验日期时间（ISO-8601）。
     *
     * <p>同时接受<strong>本地</strong>日期时间与<strong>带时区</strong>的瞬时时间：
     * M04 的定义侧只按 {@code LocalDateTime} 校验默认值
     * （{@code FieldType.assertParsable}），若这里只认 {@code Instant}，
     * 会出现「字段定义建得出来、取值却写不进去」的自相矛盾。
     * 前端传 {@code 2026-09-18T10:00:00} 与 {@code ...Z} 都是常见写法，两者都该接受。
     *
     * @param definition 字段定义
     * @param value      取值
     */
    private void requireDateTime(CustomFieldDefinitionSnapshot definition, String value) {
        try {
            LocalDateTime.parse(value);
            return;
        } catch (DateTimeParseException ignored) {
            // 继续尝试带时区的形态；两种都不成立才算非法
        }
        try {
            Instant.parse(value);
        } catch (DateTimeParseException ex) {
            throw typeMismatch(definition, "不是合法日期时间（期望 ISO-8601）：" + value);
        }
    }

    /**
     * 校验单选取值在选项集合内。
     *
     * @param definition 字段定义
     * @param value      取值
     */
    private void requireSingleOption(CustomFieldDefinitionSnapshot definition, String value) {
        Set<String> allowed = optionValues(definition);
        if (!allowed.contains(value)) {
            throw typeMismatch(definition, describeOptionMiss(definition, allowed, value));
        }
    }

    /**
     * 校验多选取值：逗号分隔，每一项都在选项集合内。
     *
     * <p>刻意<strong>不去重</strong>：重复项是调用方的数据问题，
     * 而「静默去重」会让调用方以为写进去了两个值。这里只判定每一项是否合法。
     *
     * @param definition 字段定义
     * @param value      取值
     */
    private void requireMultiOption(CustomFieldDefinitionSnapshot definition, String value) {
        Set<String> allowed = optionValues(definition);
        for (String item : value.split(MULTI_SELECT_SEPARATOR, -1)) {
            String candidate = item.trim();
            if (candidate.isEmpty() || !allowed.contains(candidate)) {
                throw typeMismatch(
                        definition, describeOptionMiss(definition, allowed, candidate));
            }
        }
    }

    /**
     * 描述「取值不在选项内」的原因。
     *
     * <p>区分「选项定义无法解析」与「取值确实不在选项内」两种原因：
     * 前者是<strong>字段配置</strong>的问题（用户改多少次取值都没用），
     * 后者是<strong>取值</strong>的问题。混成一句「取值不合法」会把用户引向错误的方向。
     *
     * <p>两者都拒绝（fail-closed）：选项定义坏了的时候，
     * 放行等于接受一个<strong>无法判断合法性</strong>的值。
     *
     * @param definition 字段定义
     * @param allowed    解析出的选项集合
     * @param value      取值
     * @return 错误描述
     */
    private String describeOptionMiss(
            CustomFieldDefinitionSnapshot definition, Set<String> allowed, String value) {
        if (allowed.isEmpty()) {
            return "字段 " + definition.code() + " 的选项定义无法解析，无法校验取值：" + value;
        }
        return "取值不在字段 " + definition.code() + " 的选项内：" + value + "，可选：" + allowed;
    }

    /**
     * 解析 {@code options} JSON，取出全部可选值。
     *
     * <p>接受两种形态，因为 M04 只约束「选项类字段必须有 options」而<strong>未约束其结构</strong>：
     * <ul>
     *   <li>{@code [{"label":"高","value":"HIGH"}]} —— 前端 {@code CustomFieldOption} 的形态；</li>
     *   <li>{@code ["HIGH","LOW"]} —— 纯值数组。</li>
     * </ul>
     * 只认第一种会让第二种定义下<strong>任何取值都写不进去</strong>，而 M04 侧毫无异常。
     *
     * @param definition 字段定义
     * @return 可选值集合；无法解析时为空集合（调用方按「配置有问题」拒绝）
     */
    private Set<String> optionValues(CustomFieldDefinitionSnapshot definition) {
        JsonNode options = parseJson(definition.options());
        Set<String> allowed = new LinkedHashSet<>();
        if (options == null || !options.isArray()) {
            return allowed;
        }
        for (JsonNode option : options) {
            if (option.isTextual()) {
                allowed.add(option.asText());
                continue;
            }
            JsonNode value = option.get("value");
            if (value != null && value.isTextual()) {
                allowed.add(value.asText());
            }
        }
        return allowed;
    }

    /**
     * 校验用户引用。
     *
     * @param tenantId    租户标识
     * @param definition  字段定义
     * @param value       取值
     * @param userChecker 用户引用校验器
     */
    private void requireUserReference(
            long tenantId,
            CustomFieldDefinitionSnapshot definition,
            String value,
            UserReferenceChecker userChecker) {
        long userId = requireReferenceId(definition, value, "用户");
        if (!userChecker.exists(tenantId, userId)) {
            throw referenceInvalid(definition, "用户 " + userId + " 不存在或不属于本租户");
        }
    }

    /**
     * 校验部门引用。
     *
     * @param tenantId          租户标识
     * @param definition        字段定义
     * @param value             取值
     * @param departmentChecker 部门引用校验器
     */
    private void requireDepartmentReference(
            long tenantId,
            CustomFieldDefinitionSnapshot definition,
            String value,
            DepartmentReferenceChecker departmentChecker) {
        long departmentId = requireReferenceId(definition, value, "部门");
        if (!departmentChecker.exists(tenantId, departmentId)) {
            throw referenceInvalid(definition, "部门 " + departmentId + " 不存在或不属于本租户");
        }
    }

    /**
     * 校验项目引用。
     *
     * @param tenantId       租户标识
     * @param definition     字段定义
     * @param value          取值
     * @param projectChecker 项目引用校验器
     */
    private void requireProjectReference(
            long tenantId,
            CustomFieldDefinitionSnapshot definition,
            String value,
            ProjectReferenceChecker projectChecker) {
        long projectId = requireReferenceId(definition, value, "项目");
        if (!projectChecker.existsAndNotArchived(tenantId, projectId)) {
            throw referenceInvalid(definition, "项目 " + projectId + " 不存在或已归档");
        }
    }

    /**
     * 把引用型取值解析成正数主键。
     *
     * <p>非数字或非正数按<strong>类型不符</strong>处理（不是「引用无效」）：
     * 引用无效意味着「格式对了但对象不存在」，两者混用会让用户
     * 拿不到「你填的不是一个 id」这个关键信息。
     *
     * @param definition 字段定义
     * @param value      取值
     * @param label      引用对象的中文名（用于错误信息）
     * @return 主键
     */
    private long requireReferenceId(
            CustomFieldDefinitionSnapshot definition, String value, String label) {
        long id;
        try {
            id = Long.parseLong(value);
        } catch (NumberFormatException ex) {
            throw typeMismatch(definition, label + "引用必须是数值主键：" + value);
        }
        if (id <= 0) {
            throw typeMismatch(definition, label + "引用必须是正数主键：" + value);
        }
        return id;
    }

    /**
     * 校验文本取值不含凭据形态。
     *
     * @param definition 字段定义
     * @param value      取值
     */
    private void requireNoCredentialShape(CustomFieldDefinitionSnapshot definition, String value) {
        for (Pattern pattern : CREDENTIAL_SHAPES) {
            if (pattern.matcher(value).find()) {
                // 不回显命中的内容：错误响应会进日志与前端，回显等于把凭据又搬了一次家
                throw new NexoraException(
                        ProjectErrorCode.PROJECT_CUSTOM_FIELD_SENSITIVE_VALUE,
                        "自定义字段 " + definition.code()
                                + " 的取值疑似凭据（项目数据不应存放凭据），已拒绝写入");
            }
        }
    }

    /**
     * 解析 JSON 文本。
     *
     * <p>解析失败返回 {@code null} 而不是抛异常：{@code options} / {@code validation}
     * 是 M04 存储的旁路配置，它坏了的时候调用方需要的是「按配置有问题拒绝本次写入」，
     * 而不是一个和取值无关的 JSON 解析异常。
     *
     * @param json JSON 文本，可为 {@code null}
     * @return 解析结果，失败时为 {@code null}
     */
    private JsonNode parseJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readTree(json);
        } catch (JsonProcessingException ex) {
            return null;
        }
    }

    /**
     * 构造「类型不符」异常。
     *
     * @param definition 字段定义
     * @param reason     原因
     * @return 异常
     */
    private NexoraException typeMismatch(
            CustomFieldDefinitionSnapshot definition, String reason) {
        return new NexoraException(
                ProjectErrorCode.PROJECT_CUSTOM_FIELD_TYPE_MISMATCH,
                "自定义字段 " + definition.code() + " 的取值不合法：" + reason);
    }

    /**
     * 构造「引用无效」异常。
     *
     * @param definition 字段定义
     * @param reason     原因
     * @return 异常
     */
    private NexoraException referenceInvalid(
            CustomFieldDefinitionSnapshot definition, String reason) {
        return new NexoraException(
                ProjectErrorCode.PROJECT_CUSTOM_FIELD_REFERENCE_INVALID,
                "自定义字段 " + definition.code() + " 的引用无效：" + reason);
    }

    /**
     * 判定文本为空或空白。
     *
     * @param value 取值
     * @return 空或空白返回 {@code true}
     */
    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
