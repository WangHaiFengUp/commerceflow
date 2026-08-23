package com.example.commerceflow.knowledge;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ExecutorBoundaryLabTest {
    @Test
    void 有界线程池在工作线程和队列都满时拒绝新任务() throws Exception {
        var result = ExecutorBoundary.submitThreeTasks();

        assertThat(result.firstStarted()).isTrue();
        assertThat(result.secondQueued()).isTrue();
        assertThat(result.thirdRejected()).isTrue();
    }
}
