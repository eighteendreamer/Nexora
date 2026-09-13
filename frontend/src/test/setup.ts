// 注入 jest-dom 断言（toBeInTheDocument / toHaveTextContent 等）。
// 该入口同时把断言类型增强到 vitest 的 expect 上，供测试文件在类型层使用。
import "@testing-library/jest-dom/vitest";

import { cleanup } from "@testing-library/react";
import { afterEach } from "vitest";

// 因为 vitest 未开启 globals（测试文件显式 import），React Testing Library 不会自动
// 注册 cleanup。若不显式清理，上一个用例渲染的 DOM 会残留到下一个用例，造成假阳性/假阴性。
afterEach(() => {
  cleanup();
});
