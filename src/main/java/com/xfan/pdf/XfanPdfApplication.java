package com.xfan.pdf;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * xfan-pdf 启动类。
 *
 * <p>Spring Boot 3.2.5 + JDK 17，与 xfan-rag / xfan-agent 保持同一技术栈，
 * 方便在同一台机器上并行跑起来做演示。</p>
 *
 * <p>服务端口 8082（xfan-rag 8080、xfan-agent 8090），context-path 为 /api，
 * 对外暴露 /api/pdf/** 系列接口。</p>
 */
@SpringBootApplication
public class XfanPdfApplication {

    public static void main(String[] args) {
        SpringApplication.run(XfanPdfApplication.class, args);
    }
}
