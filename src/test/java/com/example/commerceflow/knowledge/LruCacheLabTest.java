package com.example.commerceflow.knowledge;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LruCacheLabTest {
    @Test
    void 最近访问的键不会被淘汰() {
        var cache = new LruCache<Integer, String>(2);
        cache.put(1, "订单一");
        cache.put(2, "订单二");
        cache.get(1);
        cache.put(3, "订单三");

        assertThat(cache).containsKeys(1, 3).doesNotContainKey(2);
    }
}
