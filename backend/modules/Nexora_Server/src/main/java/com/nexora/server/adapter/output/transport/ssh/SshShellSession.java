package com.nexora.server.adapter.output.transport.ssh;

import com.nexora.server.adapter.output.transport.ShellSession;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.apache.sshd.client.channel.ChannelShell;
import org.apache.sshd.client.session.ClientSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link ShellSession} 的 SSH 实现（在线终端）。
 *
 * <h2>⚠️ 必须用<u>独立线程</u>泵数据</h2>
 * <p>MINA 的 shell 通道不会自动读 —— 若不读，远端写满窗口后<strong>会阻塞</strong>，
 * 表现为「终端卡住」。
 * <p>因此本类开两个守护线程：一个读 stdout、一个读 stderr。
 *
 * <h2>⚠️ 关闭顺序：先关 shell 通道，再关 SSH 会话</h2>
 * <p>反过来会让远端留下<strong>孤儿进程</strong>
 * （shell 进程的 stdin 断了但没收到 SIGHUP）。
 *
 * <h2>⚠️ 终端数据是字节流，本类不做任何字符串转换</h2>
 * <p>见 {@link ShellSession} 的说明：一个 UTF-8 字符可能跨两次回调。
 */
public class SshShellSession implements ShellSession {

    private static final Logger LOG = LoggerFactory.getLogger(SshShellSession.class);

    /** 读缓冲大小。 */
    private static final int BUFFER_SIZE = 4096;

    private final ClientSession session;
    private final ChannelShell channel;
    private final AtomicBoolean open = new AtomicBoolean(true);

    private Consumer<byte[]> outputConsumer;
    private Consumer<Integer> exitConsumer;

    /**
     * 构造。
     *
     * @param session SSH 会话（**本类负责关闭它**）
     * @param channel shell 通道
     */
    private SshShellSession(ClientSession session, ChannelShell channel) {
        this.session = session;
        this.channel = channel;
    }

    /**
     * 打开一个 shell 会话。
     *
     * @param session SSH 会话（已认证）
     * @param options shell 选项
     * @return 会话
     * @throws IOException 打开失败
     */
    public static SshShellSession open(
            ClientSession session, com.nexora.server.adapter.output.transport.ServerTransport.ShellOptions options)
            throws IOException {
        ChannelShell channel = session.createShellChannel();
        // ⚠️ PTY **由基类在 open() 时自动分配** —— 没有 setPty(true) 这个方法
        //    （ChannelShell 继承 PtyCapableChannelSession，它自己处理）
        channel.setPtyType(options.term());
        channel.setPtyColumns(options.cols());
        channel.setPtyLines(options.rows());
        // ⚠️ **刻意不调** setupSensitiveDefaultPtyConfiguration()：
        //    MINA 的文档原文说它会执行 `stty` 并解析结果（System#exec），
        //    「可能挂起、抛异常或返回损坏数据」。
        //    我们只需要 xterm 语义的固定尺寸，不需要探测本地终端。
        channel.open().verify(options.idleLimit());

        SshShellSession shell = new SshShellSession(session, channel);
        shell.startPumps();
        return shell;
    }

    /**
     * 启动读线程（stdout / stderr）。
     */
    private void startPumps() {
        pump(channel.getInvertedOut(), false);
        pump(channel.getInvertedErr(), true);
    }

    /**
     * 启一个读线程。
     *
     * @param in   输入流
     * @param isErr 是否是 stderr
     */
    private void pump(InputStream in, boolean isErr) {
        Thread thread = new Thread(() -> {
            byte[] buffer = new byte[BUFFER_SIZE];
            try {
                int read;
                while (open.get() && (read = in.read(buffer)) != -1) {
                    Consumer<byte[]> consumer = outputConsumer;
                    if (consumer != null && read > 0) {
                        byte[] chunk = new byte[read];
                        System.arraycopy(buffer, 0, chunk, 0, read);
                        consumer.accept(chunk);
                    }
                }
            } catch (IOException ex) {
                // ⚠️ 读失败通常意味着会话已关 —— 不当错误上报
                LOG.debug("shell {} 读取结束：{}", isErr ? "stderr" : "stdout", ex.getMessage());
            }
        }, "ssh-shell-pump-" + (isErr ? "err" : "out"));
        // 守护线程：应用关闭时不阻塞退出
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public void onOutput(Consumer<byte[]> consumer) {
        this.outputConsumer = consumer;
    }

    @Override
    public void onExit(Consumer<Integer> consumer) {
        this.exitConsumer = consumer;
        // ⚠️ 退出检测也用一个守护线程（通道关闭是被动的，没有回调可用）
        Thread watcher = new Thread(() -> {
            // ⚠️ waitFor(Collection, long) **不抛受检异常** —— 无需 try/catch
            channel.waitFor(
                    java.util.EnumSet.of(org.apache.sshd.client.channel.ClientChannelEvent.CLOSED),
                    0L);
            close();
            Integer exitStatus = channel.getExitStatus();
            Consumer<Integer> consumerRef = this.exitConsumer;
            if (consumerRef != null) {
                consumerRef.accept(exitStatus == null ? -1 : exitStatus);
            }
        }, "ssh-shell-watcher");
        watcher.setDaemon(true);
        watcher.start();
    }

    @Override
    public void write(byte[] data) {
        if (!open.get()) {
            return;
        }
        try {
            OutputStream out = channel.getInvertedIn();
            out.write(data);
            out.flush();
        } catch (IOException ex) {
            // ⚠️ 写失败说明会话已断 —— 关闭它，让 watcher 通知前端
            close();
        }
    }

    @Override
    public void resize(int cols, int rows) {
        if (!open.get()) {
            return;
        }
        try {
            // ⚠️ 浏览器窗口变化必须调用它 —— 否则远端 PTY 仍是旧列宽，
            //    而 vim / top 的显示会错乱
            channel.sendWindowChange(cols, rows);
        } catch (IOException ex) {
            LOG.debug("resize 失败（会话可能已断）：{}", ex.getMessage());
        }
    }

    @Override
    public void close() {
        if (!open.compareAndSet(true, false)) {
            return;
        }
        // ⚠️ 先关 shell 通道（让远端进程收到 SIGHUP），再关 SSH 会话
        //    反过来会让远端留下孤儿进程
        channel.close(true);
        try {
            session.close();
        } catch (IOException ignored) {
            // 关闭失败无需上报
        }
    }

    @Override
    public boolean isOpen() {
        return open.get() && channel.isOpen();
    }
}
