package com.example.commerceflow.knowledge;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class TopKLabTest {
    @Test
    void 小顶堆只保留最大的三个值() {
        assertThat(TopK.largest(List.of(5, 1, 9, 3, 8, 7), 3))
                .containsExactly(9, 8, 7);
    }

    @Test
    void k为零时返回空结果() {
        assertThat(TopK.largest(List.of(1, 2), 0)).isEmpty();
    }
}
