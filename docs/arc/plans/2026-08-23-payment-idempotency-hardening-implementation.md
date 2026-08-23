# Payment Callback Idempotency Hardening

Plan schema: 2

Status: DONE — 2026-08-23，10 tests、完整构建与本地 smoke 通过。

Planned at: b978e19
Planned assurance: Standard
Effective assurance: Guarded
Rationale: 变更支付回调公开契约并处理并发数据一致性，必须使用真实 PostgreSQL 集成证据。

**Goal:** 同一支付事件号只允许完全相同的回调安全重放；载荷冲突稳定返回 409，并发竞争只落一条事件。

<seams>
  <seam id="payment-callback-idempotency"><interface>PaymentService.handle / POST /api/payments/simulated/callback</interface><behavior>事件号按完整业务载荷绑定，跨实例并发由数据库事务级锁串行化</behavior><test>src/test/java/com/example/commerceflow/PaymentIdempotencyIntegrationTest.java</test></seam>
</seams>

<task id="1" depends="" type="auto" kind="behavior" status="done">
  <name>绑定支付事件载荷并串行化并发回调</name>
  <files><modify>src/main/java/com/example/commerceflow/payment/PaymentEvent.java</modify><modify>src/main/java/com/example/commerceflow/payment/PaymentEventRepository.java</modify><modify>src/main/java/com/example/commerceflow/payment/PaymentService.java</modify><modify>src/main/java/com/example/commerceflow/payment/SimulatedPaymentController.java</modify><create>src/test/java/com/example/commerceflow/PaymentIdempotencyIntegrationTest.java</create><modify>README.md</modify><modify>docs/LEARNING-GUIDE.md</modify></files>
  <read_first>src/main/java/com/example/commerceflow/payment/ src/main/java/com/example/commerceflow/order/OrderService.java src/main/resources/db/migration/V1__init.sql</read_first>
  <action>在当前事务内按 gatewayEventId 获取 PostgreSQL advisory lock；已有事件仅在 orderId、amount、result 全部一致时返回原结果，否则抛出 409；在 API 边界限制事件号长度。补充面试解释，不引入消息队列或新依赖。</action>
  <seams><seam ref="payment-callback-idempotency" /></seams>
  <behavior>相同载荷重放无副作用；事件号绑定冲突返回 409；两个并发冲突回调只写入一个事件。</behavior>
  <examples>同一 event/order/amount/result 调用两次返回同一订单；同一 event 改为另一订单返回 PAYMENT_EVENT_CONFLICT；并发提交同一 event 到两个订单时一个成功、一个冲突，payment_events 仅一行。</examples>
  <verify>.\mvnw.cmd -q -Dtest=PaymentIdempotencyIntegrationTest test；.\mvnw.cmd -q clean package。</verify>
  <done>真实 PostgreSQL 证明顺序与并发幂等语义，文档解释数据库锁与唯一键的分工。</done>
  <commit>功能：加固支付回调幂等</commit>
</task>

## Implementation state

**Execution base:** b978e19206a9a89feadbda7bb1fd7f4dfcd9d837
**Declared scope:** `src/main/java/com/example/commerceflow/payment/PaymentEvent.java`, `PaymentEventRepository.java`, `PaymentService.java`, `SimulatedPaymentController.java`, `src/test/java/com/example/commerceflow/PaymentIdempotencyIntegrationTest.java`, `README.md`, `docs/LEARNING-GUIDE.md`
**Pre-existing dirty paths:** none
**Excluded metadata:** `docs/arc/plans/2026-08-23-payment-idempotency-hardening-implementation.md`, `docs/arc/plans/INDEX.md`
**Commit posture:** included in the next repository commit
**Last coherent commit:** b978e19206a9a89feadbda7bb1fd7f4dfcd9d837
**Closeout:** passed — 2026-08-23；target fingerprint `6d729f3eaaf61b46d5010477355ea76275c329922c9954ce9ee89c4965be65d4`；`mvnw.cmd -q clean package` exit 0，10 tests / 0 failures / 0 errors / 0 skipped；本地 health、OpenAPI、JWT smoke 通过。

## Decision log

- 2026-08-23：选择 PostgreSQL transaction-level advisory lock；唯一键仍作最终约束，锁只负责让同事件号的并发请求在读写前排队。
- 2026-08-23：执行中发现 gatewayEventId 仅校验非空，超过数据库 VARCHAR(100) 会退化为 500；同一信任边界补充长度校验并纳入范围。
- 2026-08-23：首轮标准/数据评审指出完整载荷、真实锁等待和失败回滚证据不足；补充金额与结果冲突、`pg_locks` 等待观察和事务回滚断言。
- 2026-08-23：数据复审发现失败注入发生在库存修改前，且锁等待断言失败时测试清理顺序可能自锁；改为构造“已 PAID 但仍有预占”的隔离测试状态以验证库存修改后的整体回滚，并保证 finally 先释放数据库锁再关闭线程池。
