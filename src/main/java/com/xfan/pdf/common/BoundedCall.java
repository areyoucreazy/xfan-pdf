package com.xfan.pdf.common;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 带硬超时的远程调用包装。
 *
 * <p>存在的原因：{@code SimpleClientHttpRequestFactory} 只能设连接超时和读超时，
 * <b>管不到写</b>。而 OCR 请求体是整页图片的 base64（300 DPI 下动辄几 MB），
 * 如果对端「连上了但不读请求体」（服务半死、网关限流、中间层缓冲满了），
 * 客户端会一直阻塞在 socket 写入上 —— 读超时根本不会触发，调用方就永远等下去。
 *
 * <p>实测就是：对着一个只 accept 不读 body 的端点，超时设 5 秒，
 * 请求 120 秒都没返回。前端表现为「点识别一直转圈」。
 *
 * <p>所以超时必须在<b>业务层</b>兜，不能只指望 socket 超时。
 * 这里用一个独立线程跑真正的调用，主线程限时等待；到点就放弃并抛
 * {@link DeadlineExceededException} —— 它被判定为连接级失败，能触发熔断，
 * 剩下的页不再重试。</p>
 *
 * <p>被放弃的线程可能卡在 socket 写入上无法中断（socket 写不可中断），
 * 所以线程池用 cached 池 + daemon 线程：泄漏的线程不会阻止 JVM 退出，
 * 而熔断保证一次识别最多泄漏一个线程。</p>
 */
public final class BoundedCall {

    /** daemon 线程池：被放弃的调用线程不会拖住 JVM 退出。 */
    private static final ExecutorService POOL = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "bounded-call");
        thread.setDaemon(true);
        return thread;
    });

    private BoundedCall() {
    }

    /**
     * 在超时内执行一次远程调用。
     *
     * @param label         用途描述，用于超时信息
     * @param timeoutSeconds 超时秒数，小于 1 时按 1 秒算
     * @param body          真正的调用
     * @return 调用结果
     * @throws DeadlineExceededException 超时
     * @throws Exception body 抛出的原始异常（原样透出，保留分类信息）
     */
    public static <T> T call(String label, int timeoutSeconds, Callable<T> body) throws Exception {
        int seconds = Math.max(1, timeoutSeconds);
        Future<T> future = POOL.submit(body);
        try {
            return future.get(seconds, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new DeadlineExceededException(label + " 超过 " + seconds + " 秒未响应", e);
        } catch (ExecutionException e) {
            // 业务代码抛的异常原样透出，别把分类信息包丢了
            Throwable cause = e.getCause();
            if (cause instanceof Exception) {
                throw (Exception) cause;
            }
            throw e;
        }
    }

    /**
     * 超时。语义上等价于「服务不可达」—— 重试也是一样的结果，所以能熔断。
     */
    public static class DeadlineExceededException extends Exception {
        public DeadlineExceededException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
