import { act, renderHook, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

/**
 * 在线终端的协议测试（`09-test-plan.md` §5.1 用例 257–262）。
 *
 * ## ⚠️⚠️ 本测试**只断言 jsdom 中可靠可得的部分**
 *
 * jsdom **没有 WebSocket**，也没有真实的终端渲染。
 * 因此这里把两者都打桩，只断言**帧的类型与内容**：
 *
 * | 断言 | 为什么它在 jsdom 里可靠 |
 * |---|---|
 * | 上行终端数据是 **binary** 帧 | 断言的是 `send()` 收到的参数类型 |
 * | 上行 resize 是 **text** 帧 | 同上 |
 * | `resize` **只在 `ready` 之后**发 | 断言的是调用顺序 |
 * | 断线**不清屏** | 断言「没有调用 `clear()`」 |
 * | **不自动重连** | 断言 close 后没有新建 WebSocket |
 *
 * **它不证明**「真实浏览器里能连上」—— 那是 E2E 的事
 * （与 M09 的 `ProjectLeadPicker` 同一教训：
 * 继续凑事件序列，被测的就成了 Radix / xterm 而不是我们的代码）。
 *
 * ## ⚠️ 打桩的是 xterm 与 WebSocket，**不是**本模块的代码
 *
 * 被测的是 `use-terminal.ts` 的协议决策 —— 那正是这一层最容易写错、
 * 且错了**不报错**的地方（发错帧类型会让服务端把按键当 JSON 解析）。
 */
const mocks = vi.hoisted(() => {
  /** 最近一次创建的假终端。 */
  const terminal = {
    cols: 120,
    rows: 30,
    dataHandlers: [] as Array<(data: string) => void>,
    resizeHandlers: [] as Array<() => void>,
    written: [] as Uint8Array[],
    disposed: false,
    loadAddon: vi.fn(),
    open: vi.fn(),
    dispose: vi.fn(),
    write: vi.fn((data: Uint8Array) => {
      terminal.written.push(data);
    }),
    onData: vi.fn((handler: (data: string) => void) => {
      terminal.dataHandlers.push(handler);
      return { dispose: vi.fn() };
    }),
    onResize: vi.fn((handler: () => void) => {
      terminal.resizeHandlers.push(handler);
      return { dispose: vi.fn() };
    }),
  };

  /** 假 WebSocket 实例。 */
  class FakeWebSocket {
    static readonly CONNECTING = 0;
    static readonly OPEN = 1;
    static readonly CLOSING = 2;
    static readonly CLOSED = 3;
    static instances: FakeWebSocket[] = [];

    readonly url: string;
    readyState = FakeWebSocket.CONNECTING;
    binaryType = "blob";
    sent: Array<string | Uint8Array> = [];
    onopen: (() => void) | null = null;
    onmessage: ((event: { data: string | ArrayBuffer }) => void) | null = null;
    onclose: (() => void) | null = null;
    onerror: (() => void) | null = null;

    constructor(url: string) {
      this.url = url;
      FakeWebSocket.instances.push(this);
    }

    send(data: string | Uint8Array): void {
      this.sent.push(data);
    }

    close(): void {
      this.readyState = FakeWebSocket.CLOSED;
      this.onclose?.();
    }

    /** 测试用：模拟握手成功。 */
    open(): void {
      this.readyState = FakeWebSocket.OPEN;
      this.onopen?.();
    }

    /** 测试用：模拟服务端发控制消息。 */
    emitControl(payload: unknown): void {
      this.onmessage?.({ data: JSON.stringify(payload) });
    }

    /** 测试用：模拟服务端发终端输出（binary）。 */
    emitBinary(bytes: Uint8Array): void {
      this.onmessage?.({ data: bytes.buffer.slice(0) as ArrayBuffer });
    }
  }

  return { terminal, FakeWebSocket };
});

vi.mock("@xterm/xterm", () => ({
  Terminal: class {
    constructor() {
      return mocks.terminal;
    }
  },
}));

vi.mock("@xterm/addon-fit", () => ({
  FitAddon: class {
    fit = vi.fn();
    proposeDimensions = vi.fn();
  },
}));

vi.mock("@xterm/xterm/css/xterm.css", () => ({}));

const issueTerminalTicket = vi.hoisted(() => vi.fn());
vi.mock("../api", () => ({ serverApi: { issueTerminalTicket } }));

const { useTerminal } = await import("./use-terminal");

/** 一个挂载容器的包装（hook 需要 `containerRef.current` 非空）。 */
function useTerminalWithContainer() {
  const result = useTerminal(42);
  // 模拟「ref 已挂到 DOM 上」
  (result.containerRef as { current: HTMLDivElement | null }).current =
    document.createElement("div");
  return result;
}

describe("在线终端协议", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.FakeWebSocket.instances = [];
    mocks.terminal.dataHandlers = [];
    mocks.terminal.resizeHandlers = [];
    mocks.terminal.written = [];
    mocks.terminal.cols = 120;
    mocks.terminal.rows = 30;
    issueTerminalTicket.mockResolvedValue({
      ticket: "ticket-1",
      expiresAt: "2026-10-03T04:00:00Z",
    });
    vi.stubGlobal("WebSocket", mocks.FakeWebSocket);
  });

  it("① 先用票据换连接：URL 带 ticket，且**同源**（不是硬编码后端地址）", async () => {
    const { result } = renderHook(useTerminalWithContainer);
    await act(async () => {
      await result.current.connect();
    });

    expect(issueTerminalTicket).toHaveBeenCalledWith(42);
    const socket = mocks.FakeWebSocket.instances[0];
    expect(socket?.url).toContain("/ws/servers/42/terminal");
    expect(socket?.url).toContain("ticket=ticket-1");
    expect(socket?.url.startsWith("ws://")).toBe(true);
    // ⚠️ binaryType 必须是 arraybuffer —— 默认是 Blob，而 term.write 不接受 Blob
    expect(socket?.binaryType).toBe("arraybuffer");
  });

  it("② 上行终端数据是 **binary** 帧（不是 text）", async () => {
    const { result } = renderHook(useTerminalWithContainer);
    await act(async () => {
      await result.current.connect();
    });
    const socket = mocks.FakeWebSocket.instances[0];
    act(() => socket?.open());
    act(() => socket?.emitControl({ type: "ready", serverName: "prod-web-01" }));

    act(() => {
      mocks.terminal.dataHandlers.forEach((handler) => handler("ls\n"));
    });

    const payload = socket?.sent.find((item) => typeof item !== "string");
    // ⚠️ 发 text 帧会让服务端把用户的按键当 JSON 解析并报错
    //
    // ⚠️⚠️ 这里**不能**用 `expect(payload).toBeInstanceOf(Uint8Array)`：
    //    vitest 在 jsdom 环境里为**模块图**与**测试文件**使用不同的 realm，
    //    而 `instanceof` 是**跨 realm 失效**的（`Uint8Array` 是两个不同的构造函数）。
    //    实测：断言 `instanceof` 时它恒为 `false`，而字节内容其实是对的 ——
    //    那是一条**会一直红但实现没错**的断言，比漏测更浪费时间。
    //    判据：**跨 realm 的边界上只用结构判断，不用 `instanceof`。**
    expect(typeof payload).not.toBe("string");
    expect(new TextDecoder().decode(payload as Uint8Array)).toBe("ls\n");
  });

  it("③ 下行终端输出原样写进终端（不解析）", async () => {
    const { result } = renderHook(useTerminalWithContainer);
    await act(async () => {
      await result.current.connect();
    });
    const socket = mocks.FakeWebSocket.instances[0];
    act(() => socket?.open());
    act(() => socket?.emitControl({ type: "ready" }));

    const bytes = new TextEncoder().encode("hello");
    act(() => socket?.emitBinary(bytes));

    expect(mocks.terminal.written).toHaveLength(1);
    expect(new TextDecoder().decode(mocks.terminal.written[0])).toBe("hello");
  });

  it("④ `resize` 是 **text** 帧，且只在 `ready` **之后**发", async () => {
    const { result } = renderHook(useTerminalWithContainer);
    await act(async () => {
      await result.current.connect();
    });
    const socket = mocks.FakeWebSocket.instances[0];
    act(() => socket?.open());

    // ready 之前触发 resize → **不发**（服务端会缓存，但前端不该发）
    act(() => {
      mocks.terminal.resizeHandlers.forEach((handler) => handler());
    });
    expect(socket?.sent).toHaveLength(0);

    act(() => socket?.emitControl({ type: "ready" }));
    // ready 之后**主动发一次**（避免「缓存的那次是旧尺寸」）
    const resizeFrames = socket?.sent.filter((item) => typeof item === "string") ?? [];
    expect(resizeFrames.length).toBeGreaterThanOrEqual(1);
    expect(JSON.parse(resizeFrames[0] as string)).toEqual({
      type: "resize",
      cols: 120,
      rows: 30,
    });
  });

  it("⑤ 断线**不清屏**（保留断开前的输出）", async () => {
    const { result } = renderHook(useTerminalWithContainer);
    await act(async () => {
      await result.current.connect();
    });
    const socket = mocks.FakeWebSocket.instances[0];
    act(() => socket?.open());
    act(() => socket?.emitControl({ type: "ready" }));

    act(() => socket?.close());

    await waitFor(() => expect(result.current.status).toBe("closed"));
    // ⚠️ 清屏会让用户**丢掉唯一的线索**（「为什么断了」的报错就在最后几行）
    expect(mocks.terminal.written).toHaveLength(0);
    expect(mocks.terminal.dispose).not.toHaveBeenCalled();
  });

  it("⑥ **不自动重连**（close 后不会新建 WebSocket）", async () => {
    const { result } = renderHook(useTerminalWithContainer);
    await act(async () => {
      await result.current.connect();
    });
    const socket = mocks.FakeWebSocket.instances[0];
    act(() => socket?.open());
    act(() => socket?.emitControl({ type: "ready" }));
    act(() => socket?.close());

    await waitFor(() => expect(result.current.status).toBe("closed"));
    // ⚠️ 自动重连会在「服务器真的挂了」时变成无限重试，
    //    而每次重试都是一次 SSH 认证 —— **可能触发服务器的 fail2ban**
    expect(mocks.FakeWebSocket.instances).toHaveLength(1);
  });

  it("⑦ 服务端 `exit` 帧带出退出码", async () => {
    const { result } = renderHook(useTerminalWithContainer);
    await act(async () => {
      await result.current.connect();
    });
    const socket = mocks.FakeWebSocket.instances[0];
    act(() => socket?.open());
    act(() => socket?.emitControl({ type: "ready" }));
    act(() => socket?.emitControl({ type: "exit", exitCode: 0 }));

    await waitFor(() => expect(result.current.exitCode).toBe(0));
  });

  it("⑧ 票据签发失败 → 状态是 error，且**不建 WebSocket**", async () => {
    issueTerminalTicket.mockRejectedValueOnce(new Error("票据服务不可用"));
    const { result } = renderHook(useTerminalWithContainer);
    await act(async () => {
      await result.current.connect();
    });

    expect(result.current.status).toBe("error");
    expect(result.current.errorMessage).toBe("票据服务不可用");
    expect(mocks.FakeWebSocket.instances).toHaveLength(0);
  });
});
