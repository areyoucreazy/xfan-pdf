package com.xfan.pdf.common;

import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

/**
 * 判断一个远程调用异常是不是「连接级失败」。
 *
 * <p>连接级 = 服务根本连不上（连接被拒、主机不可达、读超时）。
 * 这类故障有个共同点：<b>重试多少次都是一样的结果</b>。
 * 所以一旦撞上一次，就该熔断 —— 剩下的页不再尝试，
 * 而不是每页都白等一个超时周期。</p>
 *
 * <p>反例：HTTP 500、返回体格式不对 —— 那是「连上了但服务有话说」，
 * 重试有可能成功，不该熔断。</p>
 */
public final class RemoteFailureClassifier {

    private RemoteFailureClassifier() {
    }

    /**
     * 沿着异常链往下找，判断是不是连接级失败。
     */
    public static boolean isConnectionLevel(Throwable throwable) {
        Throwable current = throwable;
        // 异常链不会太长，限制层数防死循环
        for (int depth = 0; current != null && depth < 10; depth++) {
            // 业务层的超时兜底：等价于「服务没响应」，重试没意义，可以熔断
            if (current instanceof BoundedCall.DeadlineExceededException) {
                return true;
            }
            if (current instanceof ConnectException
                    || current instanceof UnknownHostException
                    || current instanceof NoRouteToHostException
                    || current instanceof SocketTimeoutException) {
                return true;
            }
            // Connection reset / Broken pipe：对端在传输中途断开
            if (current instanceof SocketException) {
                return true;
            }
            if (current instanceof java.net.http.HttpTimeoutException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    /**
     * 取一个适合给人看的简短原因。
     */
    public static String describe(Throwable throwable) {
        Throwable current = throwable;
        for (int depth = 0; current != null && depth < 10; depth++) {
            if (current instanceof ConnectException) {
                return "连接被拒绝（服务没启动？）";
            }
            if (current instanceof UnknownHostException) {
                return "域名解析失败（地址写错或没网？）";
            }
            if (current instanceof NoRouteToHostException) {
                return "网络不可达";
            }
            if (current instanceof SocketTimeoutException) {
                return "响应超时（服务卡住或网络不通）";
            }
            current = current.getCause();
        }
        // 服务端在发响应之前就把连接断了 —— 典型场景是服务端自己崩了
        // （比如处理请求时抛异常，而错误处理本身又出错，一个字节都没发出来）。
        // 「Unexpected end of file」对用户来说完全没意义，得说人话。
        String message = throwable == null ? null : throwable.getMessage();
        if (message != null && (message.contains("Unexpected end of file")
                || message.contains("Premature end of Content-Length"))) {
            return "服务端在返回结果前中断了连接（服务端可能崩了，看它的日志）";
        }
        if (message != null && message.contains("Broken pipe")) {
            return "服务端提前关闭了连接（可能是服务端处理超时）";
        }
        if (throwable instanceof IOException) {
            return "网络错误: " + message;
        }
        return message == null ? throwable.getClass().getSimpleName() : message;
    }
}
