import { Link } from "react-router-dom";

/**
 * 需求编码（等宽字体）。
 *
 * `07-ui-pages.md` §1.2 的硬要求：「编码用等宽字体——`REQ000042` 这类编码
 * 在表格里要对齐」。等宽还有一个更实际的用处：`REQ000042` 与 `REQOO0042`
 * 在比例字体下几乎一样，而它们是完全不同的需求。
 *
 * `linked` 为真时渲染成跳转详情页的链接；表格里编码与标题都跳同一个地址
 * （§4.1 的点击行为），因此标题列用 `linked={false}`，避免同一行两个可点区域
 * 让用户猜「点哪个」。**不在行内做整行可点**：行内还有项目名与成员数两个链接，
 * 整行可点会让「点项目名」变成「点进了需求详情」。
 */
export interface RequirementCodeProps {
  id: number;
  code: string;
  /** 是否渲染为跳转详情页的链接（默认 `true`）。 */
  linked?: boolean;
}

export function RequirementCode({ id, code, linked = true }: RequirementCodeProps) {
  if (!linked) {
    return (
      <span className="font-mono text-xs" title={`需求编码：${code}（创建后不可修改）`}>
        {code}
      </span>
    );
  }

  return (
    <Link
      to={`/requirements/${id}`}
      className="font-mono text-xs hover:underline"
      title={`需求编码：${code}（创建后不可修改）`}
    >
      {code}
    </Link>
  );
}
