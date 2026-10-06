package com.nexora.server.adapter.output.transport.ssh;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * 有界输出流（<strong>「输出限制」的落点</strong>）。
 *
 * <h2>⚠️ 它<u>必须</u>在流层截断，而不是「读完之后再截」</h2>
 * <p>若先全部读进内存再截断，那么一条 {@code cat /dev/urandom}
 * 会在<strong>截断之前就打满内存</strong> —— 截断逻辑执行不到。
 *
 * <p><strong>判据：资源上限必须在「资源增长的那一层」生效。</strong>
 * 在上一层检查是<strong>事后检查</strong>，而事后已经晚了。
 *
 * <h2>⚠️ 超限后仍然继续「接收但丢弃」</h2>
 * <p>本流在超过上限后<strong>不抛异常</strong>，而是继续接受字节并丢弃 ——
 * 因为抛异常会让 SSH 通道中断，而<strong>用户拿不到已产生的部分输出</strong>
 * （而那部分往往正是他要的：比如一条命令跑了很久，前 256KB 是有效信息）。
 *
 * <p>因此：<strong>记下总量，只保留前 N 字节，并置 {@code truncated} 标记</strong>。
 */
public class BoundedOutputStream extends OutputStream {

    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

    /** 上限。 */
    private final int maxBytes;

    /** 实际收到的总字节数（**含被丢弃的**）。 */
    private long totalBytes;

    /**
     * 构造。
     *
     * @param maxBytes 上限（字节）
     */
    public BoundedOutputStream(int maxBytes) {
        this.maxBytes = maxBytes;
    }

    @Override
    public void write(int b) {
        totalBytes++;
        if (buffer.size() < maxBytes) {
            buffer.write(b);
        }
    }

    @Override
    public void write(byte[] data, int offset, int length) {
        totalBytes += length;
        int remaining = maxBytes - buffer.size();
        if (remaining > 0) {
            buffer.write(data, offset, Math.min(remaining, length));
        }
    }

    /**
     * 忽略 {@code close}（否则 SSH 库关闭流后我们读不到内容）。
     *
     * @throws IOException 不会抛出
     */
    @Override
    public void close() throws IOException {
        // ⚠️ 刻意不关闭内部 buffer —— SSH 库会在通道结束时调 close，
        //    而那时我们还要读内容。ByteArrayOutputStream 无需释放。
    }

    /**
     * 取已保留的内容（UTF-8）。
     *
     * @return 内容
     */
    public String content() {
        return buffer.toString(StandardCharsets.UTF_8);
    }

    /**
     * 是否被截断。
     *
     * @return {@code true} 表示实际输出超过上限
     */
    public boolean truncated() {
        return totalBytes > maxBytes;
    }

    /**
     * 实际收到的总字节数（**含被丢弃的**）。
     *
     * @return 总字节数
     */
    public long totalBytes() {
        return totalBytes;
    }
}
