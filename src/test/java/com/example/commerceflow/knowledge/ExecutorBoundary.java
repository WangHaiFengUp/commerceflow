package com.example.commerceflow.knowledge;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** 有界队列把过载变成明确拒绝，避免任务无限堆积最终拖垮 JVM。 */
final class ExecutorBoundary {
    private ExecutorBoundary() {}

    static SubmissionResult submitThreeTasks() throws InterruptedException {
        var firstStarted = new CountDownLatch(1);
        var releaseFirst = new CountDownLatch(1);
        var executor = new ThreadPoolExecutor(
                1,
                1,
                0,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(1),
                new ThreadPoolExecutor.AbortPolicy());
        try {
            executor.execute(() -> {
                firstStarted.countDown();
                try {
                    releaseFirst.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            boolean started = firstStarted.await(5, TimeUnit.SECONDS);
            executor.execute(() -> {});
            boolean queued = executor.getQueue().size() == 1;
            boolean rejected = false;
            try {
                executor.execute(() -> {});
            } catch (RejectedExecutionException expected) {
                rejected = true;
            }
            return new SubmissionResult(started, queued, rejected);
        } finally {
            releaseFirst.countDown();
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    record SubmissionResult(boolean firstStarted, boolean secondQueued, boolean thirdRejected) {}
}
