package com.example.commerceflow.knowledge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/** 小顶堆只保存 k 个候选值：时间 O(n log k)，额外空间 O(k)。 */
final class TopK {
    private TopK() {}

    static List<Integer> largest(List<Integer> values, int k) {
        if (k < 0) throw new IllegalArgumentException("k must not be negative");
        if (k == 0) return List.of();

        var heap = new PriorityQueue<Integer>(k);
        for (int value : values) {
            if (heap.size() < k) {
                heap.add(value);
            } else if (value > heap.element()) {
                heap.remove();
                heap.add(value);
            }
        }

        var result = new ArrayList<>(heap);
        result.sort(Comparator.reverseOrder());
        return List.copyOf(result);
    }
}
