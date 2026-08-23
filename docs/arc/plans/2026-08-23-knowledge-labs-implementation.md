# Java Knowledge Labs Implementation Plan

Plan schema: 2

Status: DONE

Planned at: 9af9c40
Planned assurance: Standard
Effective assurance: Guarded
Rationale: 新增可执行基础实验、真实 PostgreSQL 查询计划证据和 GitHub CI，必须保持现有业务测试全绿。

**Goal:** 用最少的独立 JUnit 实验证明 Java 集合、算法、并发与线程池基础，并把 SQL 性能和工程交付入口整理成可快速复习的证据链。

<seams>
  <seam id="knowledge-labs"><interface>四个独立 JUnit 测试类</interface><behavior>每个实验可单独运行，并用断言证明一个高频知识点</behavior><test>src/test/java/com/example/commerceflow/knowledge/</test></seam>
  <seam id="order-query-plan"><interface>用户订单倒序分页 SQL</interface><behavior>真实 PostgreSQL 20,000 条订单下使用既有 idx_orders_user_created 索引</behavior><test>src/test/java/com/example/commerceflow/knowledge/OrderQueryPlanIntegrationTest.java</test></seam>
  <seam id="ci"><interface>GitHub Actions pull_request / main push</interface><behavior>使用 Java 21 执行 Maven clean verify</behavior><test>.github/workflows/ci.yml</test></seam>
</seams>

<task id="1" depends="" type="auto" kind="behavior" status="completed">
  <name>增加四个 Java 基础知识实验</name>
  <files><create>src/test/java/com/example/commerceflow/knowledge/LruCacheLabTest.java</create><create>src/test/java/com/example/commerceflow/knowledge/TopKLabTest.java</create><create>src/test/java/com/example/commerceflow/knowledge/ConcurrentCounterLabTest.java</create><create>src/test/java/com/example/commerceflow/knowledge/ExecutorBoundaryLabTest.java</create></files>
  <read_first>pom.xml src/test/java/com/example/commerceflow/InventoryConcurrencyIntegrationTest.java</read_first>
  <action>只在 test source set 中实现 LinkedHashMap LRU、PriorityQueue Top-K、强制复现丢失更新并与 AtomicInteger/ReentrantLock 对比、容量为 1 的有界线程池拒绝策略。每个类包含简短中文说明和明确断言，不改生产业务。</action>
  <seams><seam ref="knowledge-labs" /></seams>
  <behavior>四个实验能被 Maven 按类名独立执行；断言分别证明淘汰顺序、Top-K 结果、并发正确性差异和线程池背压边界。</behavior>
  <examples>LRU 容量 2 淘汰最久未访问键；Top-3 返回 9/8/7；两个强制并发写导致 unsafe=1 而 atomic/lock=2；第三个任务被 AbortPolicy 拒绝。</examples>
  <verify>.\mvnw.cmd -q -Dtest=LruCacheLabTest,TopKLabTest,ConcurrentCounterLabTest,ExecutorBoundaryLabTest test</verify>
  <done>四个独立实验全部通过且不向 main source set 增加算法代码</done>
  <commit>测试：增加 Java 基础知识实验</commit>
</task>

<task id="2" depends="1" type="auto" kind="integration" status="completed">
  <name>验证用户订单分页的 PostgreSQL 查询计划</name>
  <files><create>src/test/java/com/example/commerceflow/knowledge/OrderQueryPlanIntegrationTest.java</create><create>docs/knowledge/ORDER-QUERY-PLAN.md</create></files>
  <read_first>src/main/java/com/example/commerceflow/order/OrderRepository.java src/main/resources/db/migration/V1__init.sql</read_first>
  <action>用 Testcontainers PostgreSQL 17 和现有 Flyway 迁移生成 100 个客户、每人 200 单，ANALYZE 后对 repository 对应的用户过滤 + created_at DESC + LIMIT 20 查询执行 EXPLAIN ANALYZE。断言命中既有 idx_orders_user_created；同时保留单用户占满 20,000 单时优化器合理选择全表扫描的基线。只有计划证明缺口时才新增索引。</action>
  <seams><seam ref="order-query-plan" /></seams>
  <behavior>真实 PostgreSQL 查询计划包含 idx_orders_user_created，返回 20 行且无需新增迁移。</behavior>
  <examples>20,000 orders；Limit → Nested Loop → Index Scan using idx_orders_user_created；Execution Time 约 0.171 ms。</examples>
  <verify>.\mvnw.cmd -q -Dtest=OrderQueryPlanIntegrationTest test；文档保存实际 EXPLAIN ANALYZE 输出</verify>
  <done>查询、索引和数据规模均有可重复验证的真实证据</done>
  <commit>测试：补充订单分页查询计划证据</commit>
</task>

<task id="3" depends="1,2" type="auto" kind="integration" status="completed">
  <name>增加最小 CI 与岗位能力导航</name>
  <files><create>.github/workflows/ci.yml</create><modify>README.md</modify><create>docs/knowledge/README.md</create></files>
  <read_first>pom.xml README.md docs/LEARNING-GUIDE.md</read_first>
  <action>GitHub Actions 仅使用 checkout、setup-java Temurin 21 Maven cache 和 Maven Wrapper clean verify，权限设为 contents: read。README 增加岗位能力到源码/测试/演示入口表；知识文档只说明运行命令、核心原理和复习问题。</action>
  <seams><seam ref="ci" /></seams>
  <behavior>push main 与 pull_request 自动运行正式 Maven 测试；读者能从能力表直接定位证据。</behavior>
  <examples>单实验命令 -Dtest=TopKLabTest；完整命令 clean verify。</examples>
  <verify>GitHub Actions YAML 可解析；.\mvnw.cmd -q clean package；README 链接存在</verify>
  <done>CI、能力导航、知识复习入口完整，未引入外部质量平台</done>
  <commit>工程：增加知识实验 CI 与岗位能力导航</commit>
</task>

## Decision log

- 2026-08-23：知识代码只放 test source set，避免为展示算法污染订单生产实现。
- 2026-08-23：V1 已有 `idx_orders_user_created(user_id, created_at DESC)`，先用真实计划验证，不预设 V3 迁移。
- 2026-08-23：单用户占满 20,000 单时全表扫描约 6.658 ms；改用 100×200 的代表性分布后命中既有索引约 0.171 ms，因此不新增重复索引。
- 2026-08-23：CI 只跑 Maven，不接入新质量平台或第三方服务。

## Completion evidence

- 四个知识实验按类名独立运行通过。
- PostgreSQL 17.10、20,000 行真实 `EXPLAIN ANALYZE` 命中 `idx_orders_user_created`，执行约 0.171 ms；无新增迁移。
- `mvn clean package`：18 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS。
