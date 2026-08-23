package com.example.commerceflow.knowledge;

import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.IntStream;

/** value++ 是读、改、写三步；AtomicInteger 和锁用不同机制保护这个临界区。 */
final class CounterLab {
    private CounterLab() {}

    static int forcedLostUpdate() throws Exception {
        var counter = new UnsafeCounter();
        var bothRead = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var tasks = IntStream.range(0, 2)
                    .mapToObj(ignored -> (Callable<Void>) () -> {
                        int snapshot = counter.value;
                        bothRead.await();
                        counter.value = snapshot + 1;
                        return null;
                    }).toList();
            for (var result : executor.invokeAll(tasks)) result.get();
        }
        return counter.value;
    }

    static int atomicIncrement(int taskCount) throws Exception {
        var counter = new AtomicInteger();
        runConcurrently(taskCount, counter::incrementAndGet);
        return counter.get();
    }

    static int lockedIncrement(int taskCount) throws Exception {
        var lock = new ReentrantLock();
        var counter = new int[1];
        runConcurrently(taskCount, () -> {
            lock.lock();
            try {
                counter[0]++;
            } finally {
                lock.unlock();
            }
        });
        return counter[0];
    }

    private static void runConcurrently(int taskCount, Runnable action) throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var tasks = IntStream.range(0, taskCount)
                    .mapToObj(ignored -> (Callable<Void>) () -> {
                        action.run();
                        return null;
                    }).toList();
            for (var result : executor.invokeAll(tasks)) result.get();
        }
    }

    private static final class UnsafeCounter {
        private int value;
    }
}
