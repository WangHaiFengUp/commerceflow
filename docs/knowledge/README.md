# Java 知识实验速查

这些实验只放在测试目录，作用是把高频基础知识变成可运行证据，不把面试算法硬塞进订单业务。

| 实验 | 一条命令 | 必须理解 |
|---|---|---|
| LinkedHashMap LRU | `.\mvnw.cmd -q -Dtest=LruCacheLabTest test` | 访问顺序、淘汰最久未使用项；`get/put` 平均 O(1) |
| PriorityQueue Top-K | `.\mvnw.cmd -q -Dtest=TopKLabTest test` | 大数据只保留 K 个候选；时间 O(n log k)、空间 O(k) |
| 丢失更新 / Atomic / 锁 | `.\mvnw.cmd -q -Dtest=ConcurrentCounterLabTest test` | `value++` 是读改写，不是原子操作；原子类与锁的适用边界 |
| 有界线程池 | `.\mvnw.cmd -q -Dtest=ExecutorBoundaryLabTest test` | 工作线程、队列、拒绝策略共同形成背压边界 |
| PostgreSQL 查询计划 | `.\mvnw.cmd -q -Dtest=OrderQueryPlanIntegrationTest test` | 索引是否使用取决于选择性和成本，必须看真实执行计划 |

Linux/macOS 把 `.\mvnw.cmd` 换成 `./mvnw`。完整验证运行 `.\mvnw.cmd clean verify`。

## 快速复习顺序

1. 先读测试方法名和断言，预测结果。
2. 再读同目录下最小实现，口述时间复杂度、线程安全边界或容量边界。
3. 改一个输入让测试失败，再解释为什么失败。
4. 最后把结论关联到业务：库存并发用数据库锁，Top-K/LRU 只是独立基础实验。

## 必须掌握 / 会查即可

必须掌握：HashMap 平均复杂度、LRU 的访问顺序、堆实现 Top-K、竞态条件、原子操作与锁、有界队列和拒绝策略、`EXPLAIN ANALYZE` 中实际行数与索引扫描。

会查即可：JDK 各集合的全部方法、线程池所有参数默认值、PostgreSQL 每个 cost 字段、AssertJ 的完整 API。

## 面试自测

1. 为什么 Top-K 不先对全部数据排序？数据量和 K 的大小会怎样影响选择？
2. `volatile` 能否让 `count++` 原子化？它解决的是可见性、顺序性还是复合操作原子性？
3. 无界队列为什么可能掩盖过载？拒绝策略应该由谁决定？
4. 有索引却走全表扫描是否一定是问题？如何用数据分布和实际耗时判断？

订单查询计划的完整证据见 [ORDER-QUERY-PLAN.md](ORDER-QUERY-PLAN.md)。
