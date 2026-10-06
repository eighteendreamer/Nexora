/**
 * 在线终端的连接与生命周期 hook（**本项目第一个 WebSocket**）。
 *
 * ## ⚠️⚠️ 协议：binary = 终端数据，text = 控制消息
 *
 * | 方向 | 帧类型 | 内容 |
 * |---|---|---|
 * | 上行（用户按键） | **binary** | `new TextEncoder().encode(data)` |
 * | 上行（resize / ping） | **text** | `JSON.stringify({type, ...})` |
 * | 下行（PTY 输出） | **binary** | `ArrayBuffer` → `term.write(new Uint8Array(...))` |
 * | 下行（ready / exit / error / pong） | **text** | JSON |
 *
 * ⚠️ **上行必须用 `TextEncoder().encode()` 发 binary 帧**，
 * 不能 `ws.send(str)` —— 那会发 **text** 帧，
 * 而服务端会**把它当 JSON 解析并报错**（用户的按键全部丢失）。
 *
 * ## ⚠️⚠️ 终端数据走 binary 的**根本原因**
 *
 * PTY 输出是**字节流**，一个 UTF-8 字符可能**跨两个 WS 帧**。
 * 若用 JSON 字符串承载，**半个字符无法编码**（JSON 字符串必须是合法 UTF-16）——
 * 这会导致**中文输出偶发乱码**，且只在特定分包下复现。
 * 二进制帧承载原始字节，从根上避开这个问题。
 *
 * ## ⚠️ 三个刻意的取舍
 *
 * 1. **不自动重连**：自动重连会在「服务器真的挂了」时变成**无限重试循环**，
 *    而每次重试都是一次 SSH 认证 —— **可能触发服务器的 `fail2ban`**。
 * 2. **断线不清屏**：用户需要看到**断开前的输出**（「为什么断了」的报错就在最后几行）。
 *    清屏会让用户**丢掉唯一的线索**。
 * 3. **不用 `@xterm/addon-attach`**：它把控制消息当终端输出写、**不支持 resize**、
 *    且是纯字节管道（没有地方放消息类型）。
 *
 * ## ⚠️⚠️ 关于 `resize` 的事件源（**设计稿写错了，已更正**）
 *
 * `07-ui-pages.md` §2.3.2 第 ⑥ 步写的是
 * 「`fitAddon.onResize` → `ws.send(...)`」——
 * **`FitAddon` 根本没有 `onResize` 这个方法**。
 * 实测 `@xterm/addon-fit@0.11.0` 的 typings：`FitAddon` 只有
 * `activate` / `dispose` / `fit` / `proposeDimensions` 四个成员。
 *
 * `onResize` 在 **`Terminal`** 上（`@xterm/xterm` 的 `IEvent<{cols, rows}>`）。
 * 因此正确链路是：
 *
 * ```
 * window resize → fitAddon.fit() → 触发 terminal.onResize → ws.send({type:"resize"})
 * ```
 *
 * **`fit()` 是「算尺寸」的那个动作，`onResize` 是「尺寸变了」的通知** ——
 * 两者在同一个库里但不在同一个对象上。
 */
import { FitAddon } from "@xterm/addon-fit";
import { Terminal } from "@xterm/xterm";
import { useCallback, useEffect, useRef, useState } from "react";

import { serverApi } from "../api";
import { SERVER_WS_BASE } from "../lib/server-paths";

import "@xterm/xterm/css/xterm.css";

/** 终端连接状态。 */
export type TerminalStatus = "idle" | "connecting" | "ready" | "closed" | "error";

/** 服务端下发的控制消息。 */
interface ControlMessage {
  type: string;
  cols?: number;
  rows?: number;
  shell?: string;
  serverName?: string;
  exitCode?: number;
  signal?: string;
  code?: string;
  message?: string;
}

/** 空闲上限（与服务端同源：`ShellOptions.DEFAULT_IDLE_LIMIT` = 30 分钟）。 */
const IDLE_LIMIT_MS = 30 * 60 * 1000;

/** 剩余多久开始提示「即将因空闲断开」。 */
const IDLE_WARN_BEFORE_MS = 5 * 60 * 1000;

/** 空闲检查的间隔。 */
const IDLE_CHECK_INTERVAL_MS = 30 * 1000;

/**
 * 在线终端 hook。
 *
 * @param serverId 服务器标识
 * @returns 终端状态与操作
 */
export function useTerminal(serverId: number) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const terminalRef = useRef<Terminal | null>(null);
  const fitAddonRef = useRef<FitAddon | null>(null);
  const socketRef = useRef<WebSocket | null>(null);
  const lastActivityRef = useRef<number>(Date.now());
  /** ⚠️ `resize` 必须在 `ready` 之后才发（见文件头）。 */
  const readyRef = useRef(false);
  /** 记录 `onData` / `onResize` 的订阅，供断开时释放（**防止重复订阅**）。 */
  const disposablesRef = useRef<Array<{ dispose: () => void }>>([]);

  const [status, setStatus] = useState<TerminalStatus>("idle");
  const [serverName, setServerName] = useState<string | null>(null);
  const [exitCode, setExitCode] = useState<number | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [idleWarning, setIdleWarning] = useState(false);

  /**
   * 释放终端与套接字。
   *
   * ⚠️ **只关 WS，不关 shell**：服务端的 `afterConnectionClosed`
   * 会**先关 shell 再关 WS**（`04-api-contract.md` §4.4）。
   * 反过来做（前端主动 kill shell）会让远端留下孤儿进程。
   *
   * @param keepTerminal 是否保留终端实例（断开后要保留内容，故默认 `true`）
   */
  const disposeAll = useCallback((keepTerminal = true) => {
    disposablesRef.current.forEach((item) => item.dispose());
    disposablesRef.current = [];
    const socket = socketRef.current;
    if (socket) {
      // 置空回调，避免 close 事件把状态改回 closed（主动断开时不希望再触发一次）
      socket.onclose = null;
      socket.onmessage = null;
      socket.onerror = null;
      socket.onopen = null;
      if (socket.readyState === WebSocket.OPEN || socket.readyState === WebSocket.CONNECTING) {
        socket.close();
      }
      socketRef.current = null;
    }
    readyRef.current = false;
    if (!keepTerminal) {
      terminalRef.current?.dispose();
      terminalRef.current = null;
      fitAddonRef.current = null;
    }
  }, []);

  /** 组件卸载时彻底释放。 */
  useEffect(() => () => disposeAll(false), [disposeAll]);

  /**
   * 建立连接。
   *
   * 流程（`07-ui-pages.md` §2.3.2）：
   * ① 换一次性票据 → ② 建 WS → ③ 收 `ready` → ④ 双向转发。
   */
  const connect = useCallback(async () => {
    if (!containerRef.current) {
      return;
    }
    setStatus("connecting");
    setExitCode(null);
    setErrorMessage(null);
    setIdleWarning(false);

    // ── ① 换一次性票据（普通 HTTP，带 nexora-token）──────────────
    let ticket: string;
    try {
      const issued = await serverApi.issueTerminalTicket(serverId);
      ticket = issued.ticket;
    } catch (error) {
      setStatus("error");
      setErrorMessage(error instanceof Error ? error.message : "无法获取终端票据");
      return;
    }

    // ── ② 初始化终端（**保留旧实例**：重连时不清屏）─────────────
    if (!terminalRef.current) {
      const terminal = new Terminal({
        cursorBlink: true,
        fontSize: 13,
        fontFamily: "ui-monospace, SFMono-Regular, Menlo, monospace",
        theme: { background: "#0b1120", foreground: "#e2e8f0" },
        scrollback: 5000,
      });
      const fitAddon = new FitAddon();
      terminal.loadAddon(fitAddon);
      terminal.open(containerRef.current);
      terminalRef.current = terminal;
      fitAddonRef.current = fitAddon;
    }
    const terminal = terminalRef.current;
    const fitAddon = fitAddonRef.current;
    fitAddon?.fit();

    // ── ③ 建 WS ─────────────────────────────────────────────────
    const socket = new WebSocket(terminalUrl(serverId, ticket));
    // ⚠️ 必须显式设 arraybuffer：默认是 Blob，而 `term.write` 不接受 Blob
    socket.binaryType = "arraybuffer";
    socketRef.current = socket;

    socket.onopen = () => {
      lastActivityRef.current = Date.now();
    };

    socket.onmessage = (event: MessageEvent<string | ArrayBuffer>) => {
      lastActivityRef.current = Date.now();
      setIdleWarning(false);

      // 二进制帧 = 终端输出（原样写进终端，**不解析**）
      if (typeof event.data !== "string") {
        terminal.write(new Uint8Array(event.data));
        return;
      }

      // text 帧 = 控制消息
      let control: ControlMessage;
      try {
        control = JSON.parse(event.data) as ControlMessage;
      } catch {
        return;
      }
      switch (control.type) {
        case "ready":
          readyRef.current = true;
          setStatus("ready");
          setServerName(control.serverName ?? null);
          // ⚠️ ready 之后**再发一次** resize：服务端会缓存 ready 前的 resize，
          //    但那一次可能是旧尺寸（07-ui-pages.md §2.3.2）
          sendResize(socket, terminal);
          break;
        case "exit":
          setExitCode(control.exitCode ?? null);
          setStatus("closed");
          break;
        case "error":
          setStatus("error");
          setErrorMessage(control.message ?? "终端连接失败");
          break;
        default:
          break;
      }
    };

    socket.onerror = () => {
      setStatus("error");
      setErrorMessage("终端连接出错");
    };

    socket.onclose = () => {
      readyRef.current = false;
      // ⚠️ **不清屏** —— 用户需要看到断开前的输出（文件头取舍 2）
      setStatus((current) => (current === "error" ? current : "closed"));
    };

    // ── ④ 双向转发 ──────────────────────────────────────────────
    // 用户按键 → **binary 帧**
    disposablesRef.current.push(
      terminal.onData((data) => {
        lastActivityRef.current = Date.now();
        if (socket.readyState === WebSocket.OPEN) {
          socket.send(new TextEncoder().encode(data));
        }
      }),
    );
    // 终端尺寸变化 → **text 帧**
    disposablesRef.current.push(
      terminal.onResize(() => {
        if (readyRef.current) {
          sendResize(socket, terminal);
        }
      }),
    );
  }, [serverId]);

  /** 主动断开（保留终端内容）。 */
  const disconnect = useCallback(() => {
    disposeAll(true);
    setStatus("closed");
  }, [disposeAll]);

  /** 窗口尺寸变化 → `fit()` → 触发 `terminal.onResize` → 发 resize。 */
  useEffect(() => {
    const onWindowResize = () => {
      fitAddonRef.current?.fit();
    };
    window.addEventListener("resize", onWindowResize);
    return () => window.removeEventListener("resize", onWindowResize);
  }, []);

  /** 空闲检查（30 分钟上限，剩 5 分钟时提示）。 */
  useEffect(() => {
    const timer = window.setInterval(() => {
      if (status !== "ready") {
        return;
      }
      const idle = Date.now() - lastActivityRef.current;
      setIdleWarning(idle >= IDLE_LIMIT_MS - IDLE_WARN_BEFORE_MS);
    }, IDLE_CHECK_INTERVAL_MS);
    return () => window.clearInterval(timer);
  }, [status]);

  return {
    /** 挂在终端容器的 ref。 */
    containerRef,
    status,
    serverName,
    exitCode,
    errorMessage,
    idleWarning,
    connect,
    disconnect,
  };
}

/**
 * 拼接终端 WebSocket 的 URL。
 *
 * ⚠️ 用 `window.location.host`（**同源**）而不是后端地址：
 * 开发期由 Vite proxy 转发 `/ws`，生产期同源。
 * 硬编码后端地址会同时带来跨域与「开发能连、生产连不上」两个问题。
 *
 * @param serverId 服务器标识
 * @param ticket   一次性票据
 * @returns WebSocket URL
 */
export function terminalUrl(serverId: number, ticket: string): string {
  const scheme = window.location.protocol === "https:" ? "wss:" : "ws:";
  return `${scheme}//${window.location.host}${SERVER_WS_BASE}/servers/${serverId}/terminal?ticket=${encodeURIComponent(ticket)}`;
}

/**
 * 发送 `resize` 控制消息（**text 帧**）。
 *
 * @param socket   套接字
 * @param terminal 终端（尺寸的来源）
 */
function sendResize(socket: WebSocket, terminal: Terminal): void {
  if (socket.readyState !== WebSocket.OPEN) {
    return;
  }
  socket.send(JSON.stringify({ type: "resize", cols: terminal.cols, rows: terminal.rows }));
}
