package com.example.commerceflow.knowledge;

import java.util.LinkedHashMap;
import java.util.Map;

/** LinkedHashMap 的 accessOrder=true 会把最近访问的元素移到链表尾部。 */
final class LruCache<K, V> extends LinkedHashMap<K, V> {
    private final int capacity;

    LruCache(int capacity) {
        super(capacity, 0.75f, true);
        if (capacity < 1) throw new IllegalArgumentException("capacity must be positive");
        this.capacity = capacity;
    }

    @Override
    protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
        return size() > capacity;
    }
}
