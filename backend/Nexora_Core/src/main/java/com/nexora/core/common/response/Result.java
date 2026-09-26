package com.nexora.core.common.response;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraError;
import com.nexora.core.trace.TraceContext;
import java.util.List;

/**
 * 统一响应体，对应实施文档 §45。
 *
 * <pre>
 * {
 *   "code": "SUCCESS",
 *   "message": "success",
 *   "data": {},
 *   "traceId": "...",
 *   "degradations": [ { "dependency": "...", "impact": "...", "hint": "..." } ]
 * }
 * </pre>
 *
 * <p>{@code degradations} 仅在确有降级时出现，见下。
 * <strong>{@code data} 仅在确有数据时出现</strong>，见 {@link DataInclude}。
 *
 * <h2>{@code degradations} 为什么在响应级而不是分页级</h2>
 *
 * <p>降级描述的是<strong>整个响应</strong>「因某个依赖不可用而少了一部分数据」，
 * 与「数据分不分页」无关。判断依据有三条：
 *
 * <table border="1">
 *   <caption>放在响应级的理由</caption>
 *   <tr><th>依据</th><th>说明</th></tr>
 *   <tr><td>降级不是分页属性</td>
 *       <td>它既不属于 {@code records}，也不属于 {@code page/pageSize/total}——
 *           把它塞进 {@link PageResult} 等于宣称「只有分页接口会降级」</td></tr>
 *   <tr><td><strong>非分页接口同样会降级</strong></td>
 *       <td>项目详情（{@code GET /projects/{id}}）、我的项目、统计接口都不分页，
 *           但它们同样要解析企业名 / 员工名——只给 {@code PageResult} 加承载位，
 *           这些接口就只能继续静默降级，缺口只补了一半</td></tr>
 *   <tr><td>降级是「响应状态」而不是「业务数据」</td>
 *       <td>{@code data} 是业务载荷（调用方拿它做事），{@code degradations} 是本次响应的
 *           运行状态（调用方拿它决定要不要提示用户）。两者生命周期不同：
 *           缓存或转发 {@code data} 时不该把降级标记一起带走</td></tr>
 * </table>
 *
 * <p><strong>与契约示例的差异（有意）</strong>：{@code Nexora_Project/04-api-contract.md} §1.6
 * 的示例把 {@code degradations} 画在 {@code data} 里，但那个示例<strong>只画了分页列表这一种情况</strong>；
 * 该节同时写明「要补需要先给 {@code PageResult} 或响应体加承载位」。
 * 本类选择响应体，理由见上表。
 *
 * <p><strong>无降级时不出现该字段</strong>：{@code @JsonInclude(NON_EMPTY)} 保证
 * 「没有降级」与「降级了但列表为空」在报文里是同一种形状（字段缺席），
 * 前端只需判断字段是否存在。字段恒为空数组会让前端不得不区分
 * {@code []} 与 {@code undefined} 两种「没有降级」，那是没有意义的复杂度。
 *
 * @param <T>          业务数据类型
 * @param code         业务码，{@code SUCCESS} 表示成功
 * @param message      提示文案
 * @param data         业务数据，可为 {@code null}
 * @param traceId      链路标识，供排查
 * @param degradations 本次响应的降级记录；无降级时为空列表（不序列化）
 */
public record Result<T>(
        String code,
        String message,
        @JsonInclude(JsonInclude.Include.NON_NULL) T data,
        String traceId,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<Degradation> degradations) {

    /**
     * 说明 {@code data} 的序列化规则——<strong>为什么 {@code null} 时不出现该字段</strong>。
     *
     * <p>这不是文档型嵌套类，是刻意用一个具名位置承载这段推理：
     * 它是本类<strong>最容易被改错</strong>的一处约束，改错不会让任何测试失败
     * （只会让前端在失败响应上拿到 {@code data: undefined} 而不是预期的快照），
     * 因此把「为什么」写在离字段最近的地方。
     *
     * <h3>规则</h3>
     * <p>{@code data == null} 时字段<strong>缺席</strong>；非 null 时原样出现。
     *
     * <h3>为什么必须这样</h3>
     * <p>JSON 里 {@code "data": null} 与「字段缺席」在 JavaScript 下都求值为
     * {@code undefined}——{@code JSON.parse} 的结果里前者是 {@code {data: null}}、
     * 后者是 {@code {}}，但取属性都得到 {@code undefined}。
     * <strong>调用方区分不出来，就不该制造这种区分。</strong>
     *
     * <p>反过来，只序列化非 null 还有一条更硬的理由：
     * 正常成功响应若恒定带 {@code "data": null}，则「没有数据」这件事
     * 在多了一层「字段存在但为 null」的表述后，前端就要多一套判空分支；
     * 而现状（正常流量恒带 {@code data}）与「无数据时缺席」是一致的。
     *
     * <h3>与 O-16 的关系</h3>
     * <p>O-16 之后失败响应也能带 {@code data}（乐观锁冲突带回最新版本号）。
     * 「带数据」这件事因此必须由<strong>调用方显式选择</strong>
     * （见 {@link #failure(NexoraError, String, Object)}），
     * 而不是让两参数重载自动转发——那样所有失败响应都会多出 {@code "data": null}。
     *
     * <h3>改了会怎样</h3>
     * <p>去掉 {@code NON_NULL} 后，{@code ResultTest} 与
     * {@code GlobalExceptionHandlerTest} 中「不应出现 data 字段」的断言会失败——
     * 那两个断言就是为守住这条约束而写的。
     */
    public static final class DataInclude {
        private DataInclude() {
        }
    }

    /**
     * 归一化降级记录。
     *
     * <p>构造器里兜底 {@code null}：调用方（尤其是各模块的 Controller）
     * 传 {@code null} 与传空列表都表示「没有降级」，不该让两者产生不同报文。
     */
    public Result {
        degradations = degradations == null ? List.of() : List.copyOf(degradations);
    }

    /**
     * 构造成功响应（无降级）。
     *
     * @param data 业务数据，可为 {@code null}
     * @param <T>  业务数据类型
     * @return 成功响应
     */
    public static <T> Result<T> success(T data) {
        return success(data, List.of());
    }

    /**
     * 构造带降级提示的成功响应。
     *
     * <p>降级<strong>不是失败</strong>：{@code code} 仍是 {@code SUCCESS}，
     * 请求确实完成了，只是部分依赖数据缺失。因此它走 {@code success} 而不是
     * {@code failure}——把它做成错误会让「组织模块挂了」升级为「项目列表打不开」。
     *
     * @param data         业务数据，可为 {@code null}
     * @param degradations 本次响应的降级记录，可为 {@code null} 或空（等同无降级）
     * @param <T>          业务数据类型
     * @return 成功响应
     */
    public static <T> Result<T> success(T data, List<Degradation> degradations) {
        return new Result<>(
                ErrorCode.SUCCESS.code(),
                ErrorCode.SUCCESS.message(),
                data,
                TraceContext.currentTraceId(),
                degradations);
    }

    /**
     * 构造无数据的成功响应。
     *
     * @return 成功响应，{@code data} 为 {@code null}
     */
    public static Result<Void> success() {
        return Result.success(null, List.of());
    }

    /**
     * 构造失败响应。
     *
     * <p>失败响应<strong>不带降级记录</strong>：降级是「成功但缺一部分数据」，
     * 而失败已经用错误码表达了「这次没做成」。两者同时出现会让调用方无法判断
     * 「到底是没做成，还是做成了但缺数据」。
     *
     * <p>本重载<strong>不转发</strong>到 {@link #failure(NexoraError, String, Object)}，
     * 而是直接 {@code data = null}：理由见三参数重载的说明
     * （{@code null} 与「字段缺席」在报文上不可区分，因此不制造这种区分）。
     *
     * @param errorCode 错误码，平台级或模块级均可
     * @param message   覆盖默认文案，为空白时回退到错误码默认文案
     * @param <T>       业务数据类型
     * @return 失败响应
     */
    public static <T> Result<T> failure(NexoraError errorCode, String message) {
        String resolved = (message == null || message.isBlank()) ? errorCode.message() : message;
        return new Result<>(
                errorCode.code(), resolved, null, TraceContext.currentTraceId(), List.of());
    }

    /**
     * 构造失败响应，使用错误码默认文案。
     *
     * @param errorCode 错误码，平台级或模块级均可
     * @param <T>       业务数据类型
     * @return 失败响应
     */
    public static <T> Result<T> failure(NexoraError errorCode) {
        return failure(errorCode, null, null);
    }

    /**
     * 构造<strong>携带业务数据</strong>的失败响应。
     *
     * <h2>为什么需要这个重载</h2>
     *
     * <p>有些失败要「<strong>拒绝这次操作，但告诉调用方当前状态</strong>」，典型有三类：
     *
     * <table border="1">
     *   <caption>需要带回数据的失败场景</caption>
     *   <tr><th>场景</th><th>为什么要带数据</th></tr>
     *   <tr><td>乐观锁冲突（{@code TASK_VERSION_CONFLICT}）</td>
     *       <td>调用方手上的是过期版本号。只有拿到<strong>服务端最新版本</strong>才能就地重试；
     *           拿不到就只能整页重载</td></tr>
     *   <tr><td>状态机拒绝（{@code TASK_STATUS_TRANSITION_INVALID}）</td>
     *       <td>要展示「当前状态是什么、允许迁到哪些」才能让用户改操作</td></tr>
     *   <tr><td>前置条件不满足（如子需求未完成）</td>
     *       <td>要给出具体是哪几条阻碍，并附跳转所需的标识</td></tr>
     * </table>
     *
     * <p>此前这些信息只能塞进 {@code message} 字符串。字符串可以被人类读懂，
     * <strong>但无法被程序结构化处理</strong>——前端解析中文文案来拿版本号是脆弱的，
     * 文案一改就失效，且失败时不会报错。
     *
     * <h2>调用方必须判空（重要）</h2>
     *
     * <p><strong>失败响应的 {@code data} 默认就是 {@code null}</strong>，只有显式使用本重载才非空。
     * 调用方<strong>不能</strong>把「{@code data} 非空」当作「响应成功」的判据——
     * 判成功一律用 {@link #isSuccess()} 或 {@code code}，是否读 {@code data} 取决于错误码。
     *
     * <h2>为什么必须显式重载，而不是让三参数版自动转发</h2>
     *
     * <p>曾考虑让现有的两参数版 {@code failure(code, message)} 直接转发到本方法。
     * 那样是<strong>错的</strong>：JSON 里 {@code "data": null} 与字段缺席在多数前端写法下
     * 都是 {@code undefined}，调用方无法区分「后端没给数据」与「后端给了但恰好是 null」。
     * 既然区分不出来，就<strong>不要制造这种区分</strong>——
     * 「带 data」必须由调用方显式选择，两种意图在代码里一眼可见。
     *
     * @param errorCode 错误码，平台级或模块级均可
     * @param message   覆盖默认文案，为空白时回退到错误码默认文案
     * @param data      供调用方恢复/展示当前状态的数据，可为 {@code null}
     * @param <T>       业务数据类型
     * @return 失败响应
     */
    public static <T> Result<T> failure(NexoraError errorCode, String message, T data) {
        String resolved = (message == null || message.isBlank()) ? errorCode.message() : message;
        return new Result<>(
                errorCode.code(), resolved, data, TraceContext.currentTraceId(), List.of());
    }

    /**
     * 是否为成功响应。
     *
     * <p>这是由 {@link #code()} 推导出的便捷判断，<strong>不属于</strong>对外响应契约。
     * 实施文档 §45 定义的响应体只有 code / message / data / traceId 四个字段，
     * 因此这里显式排除序列化，避免响应体多出冗余字段。
     *
     * <p>注：Boot 4 使用 Jackson 3，但其仍依赖 jackson-annotations 2.x，
     * 注解包名为 {@code com.fasterxml.jackson.annotation}。
     *
     * @return 是否为成功响应
     */
    @JsonIgnore
    public boolean isSuccess() {
        return ErrorCode.SUCCESS.code().equals(code);
    }
}
