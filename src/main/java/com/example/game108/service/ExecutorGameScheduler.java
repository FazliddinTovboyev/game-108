package com.example.game108.service;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
public class ExecutorGameScheduler implements GameScheduler {

    private final ScheduledExecutorService exec = Executors.newScheduledThreadPool(2, r -> {
        Thread t = new Thread(r, "game-timer");
        t.setDaemon(true);
        return t;
    });

    @Override
    public void schedule(Runnable task, long delayMs) {
        exec.schedule(() -> {
            try { task.run(); }
            catch (Exception e) { log.warn("Taymer vazifasida xato: {}", e.toString(), e); }
        }, Math.max(0, delayMs), TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    public void stop() { exec.shutdownNow(); }
}
