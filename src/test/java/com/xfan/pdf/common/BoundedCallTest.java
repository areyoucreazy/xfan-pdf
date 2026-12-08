package com.xfan.pdf.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 业务层超时兜底。
 *
 * <p>守的是一个真实的坑：{@code SimpleClientHttpRequestFactory} 的读超时管不到
 * 「对端连上了但不读请求体」导致的写阻塞 —— 那种情况下客户端会永远挂着，
 * 前端表现为「点识别一直转圈」。</p>
 */
class BoundedCallTest {

    @Test
    @DisplayName("调用超时会被放弃，不会一直挂着")
    void callIsAbandonedOnTimeout() {
        long start = System.currentTimeMillis();
        assertThrows(BoundedCall.DeadlineExceededException.class, () ->
                BoundedCall.call("测试端点", 1, () -> {
                    Thread.sleep(30_000);      // 模拟对端不回话
                    return "不该走到这";
                }));
        long elapsed = System.currentTimeMillis() - start;
        assertTrue(elapsed < 5_000, "应该在 1 秒左右放弃，实际耗时 " + elapsed + " ms");
    }

    @Test
    @DisplayName("正常调用原样返回结果")
    void callReturnsResult() throws Exception {
        assertEquals("ok", BoundedCall.call("测试端点", 5, () -> "ok"));
    }

    @Test
    @DisplayName("业务异常原样透出，不被包装掉")
    void businessExceptionPropagates() {
        IOException cause = new IOException("磁盘读不了");
        IOException thrown = assertThrows(IOException.class, () ->
                BoundedCall.call("测试端点", 5, () -> {
                    throw cause;
                }));
        assertEquals(cause, thrown, "原始异常应该原样透出");
    }

    @Test
    @DisplayName("对端连上但不读 body：写阻塞也能被超时打断")
    void writeBlockIsAbandonedOnTimeout() throws Exception {
        // 起一个只 accept、不读请求体也不回话的端点，复现真实故障
        try (ServerSocket server = new ServerSocket(0)) {
            Thread acceptor = new Thread(() -> {
                try (Socket socket = server.accept()) {
                    // 读一点就停住：既不读 body 也不回应
                    socket.getInputStream().read(new byte[16]);
                    Thread.sleep(60_000);
                } catch (Exception ignored) {
                }
            });
            acceptor.setDaemon(true);
            acceptor.start();

            String host = "127.0.0.1";
            int port = server.getLocalPort();
            long start = System.currentTimeMillis();

            assertThrows(BoundedCall.DeadlineExceededException.class, () ->
                    BoundedCall.call("黑洞端点", 2, () -> {
                        try (Socket socket = new Socket(host, port)) {
                            OutputStream out = socket.getOutputStream();
                            // 写一个大 body：对端不读，socket 缓冲填满后写阻塞
                            byte[] chunk = new byte[64 * 1024];
                            for (int i = 0; i < 200; i++) {
                                out.write(chunk);
                                out.flush();
                            }
                            InputStream in = socket.getInputStream();
                            return String.valueOf(in.read());
                        }
                    }));

            long elapsed = System.currentTimeMillis() - start;
            assertTrue(elapsed < 10_000, "写阻塞应该被超时打断，实际耗时 " + elapsed + " ms");
            TimeUnit.SECONDS.sleep(1);
        }
    }
}
