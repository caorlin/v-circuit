package com.forcartech.common.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * @author zyj
 * @description 线程池配置
 **/
@Slf4j
@Configuration
@EnableAsync
public class ThreadPoolConfig {

    /**
     * 核心线程数（CPU 密集型任务推荐 N+1，IO 密集型推荐 2N）
     */
    private static final int CORE_POOL_SIZE = Runtime.getRuntime().availableProcessors() + 1;

    /**
     * 最大线程数
     */
    private static final int MAX_POOL_SIZE = CORE_POOL_SIZE * 2;

    /**
     * 队列容量
     */
    private static final int QUEUE_CAPACITY = 256;

    /**
     * 线程空闲存活时间（秒）
     */
    private static final int KEEP_ALIVE_SECONDS = 60;

    @Bean("taskExecutor")
    public ThreadPoolTaskExecutor taskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        // 核心线程数
        executor.setCorePoolSize(CORE_POOL_SIZE);
        // 最大线程数
        executor.setMaxPoolSize(MAX_POOL_SIZE);
        // 队列容量
        executor.setQueueCapacity(QUEUE_CAPACITY);
        // 线程空闲存活时间
        executor.setKeepAliveSeconds(KEEP_ALIVE_SECONDS);
        // 线程名称前缀
        executor.setThreadNamePrefix("task-executor-");
        // 等待所有任务结束后再关闭应用
        executor.setWaitForTasksToCompleteOnShutdown(true);
        // 关闭前最多等待 60 秒
        executor.setAwaitTerminationSeconds(60);
        // 拒绝策略：由调用者线程处理（不丢弃任务）
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        // 初始化
        executor.initialize();
        log.info("线程池初始化完成, corePoolSize={}, maxPoolSize={}, queueCapacity={}",
                CORE_POOL_SIZE, MAX_POOL_SIZE, QUEUE_CAPACITY);
        return executor;
    }
}
