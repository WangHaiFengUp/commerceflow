package com.example.commerceflow.knowledge;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ConcurrentCounterLabTest {
    @Test
    void 读改写不是原子操作会丢失更新() throws Exception {
        assertThat(CounterLab.forcedLostUpdate()).isEqualTo(1);
    }

    @Test
    void 原子类和锁都能保护临界区() throws Exception {
        assertThat(CounterLab.atomicIncrement(1_000)).isEqualTo(1_000);
        assertThat(CounterLab.lockedIncrement(1_000)).isEqualTo(1_000);
    }
}
