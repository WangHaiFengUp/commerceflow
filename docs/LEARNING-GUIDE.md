# CommerceFlow 中文学习教程

## 1. 先记住业务，不要先背注解

创建订单时，系统先锁用户行处理同一用户的幂等键，再读取商品并按商品 ID 排序锁库存。库存够则增加 `reserved_quantity`，随后保存订单、明细和审计。任一步失败，事务整体回滚。

支付成功时，系统锁订单、用 `gateway_event_id` 防重复，把预占库存转为已售库存（`total_quantity` 与 `reserved_quantity` 同时减少），再把订单改为 `PAID`。未支付订单过期时反向处理：改为 `CANCELLED`，只减少预占量。

```text
PENDING_PAYMENT ─支付成功→ PAID ─发货→ SHIPPED ─确认→ COMPLETED
       │                  │          │                 │
       └─超时→ CANCELLED  └──────────┴──申请退款──────→ REFUND_REQUESTED → REFUNDED
```

## 2. 三个关键设计

### 事务边界

`OrderService.create` 是创建订单的事务边界。库存预占、订单保存和审计共享事务。不要在 Controller 上开事务，也不要把每次 `save` 当作独立业务步骤。

### 幂等不是“加一个 Redis 锁”

最终保证来自数据库 `UNIQUE (user_id, idempotency_key)` 和 `payment_events.gateway_event_id UNIQUE`。Redis 只是快速返回成功订单；停掉 Redis，数据库仍正确。面试时要能解释“缓存可丢，事实不可丢”。

支付事件号还必须绑定原始 `orderId + amount + result`：完全相同才是安全重放，任一字段不同都返回 409。唯一键负责最终拒绝重复落库；`pg_advisory_xact_lock` 让同一事件号的并发请求在查询前排队，并随事务自动释放，因此多实例部署也能得到一致结果。

### 并发库存

`InventoryRepository.findLockedByProductId` 使用 `PESSIMISTIC_WRITE`。同一商品修改被串行化，数据库约束禁止预占超过总量。项目按商品 ID 排序加锁，降低多商品订单互相死锁的概率。

### 为什么这里值得加入 MQ

支付主链路不能依赖 RabbitMQ 是否在线，所以支付事务只同时写订单和 `outbox_events`；定时发布器再把事件发到 RabbitMQ。通知允许稍后出现，正好适合异步解耦。

```text
支付事务：orders=PAID + outbox_events（同一个 PostgreSQL 事务）
                              │
                         定时扫描未发布事件
                              ↓
RabbitMQ direct exchange → 通知队列 → 幂等消费者 → notifications
                              └─反复失败→ 死信队列
```

这解决了“数据库提交成功、MQ 发送失败”的双写问题。系统采用至少一次投递：消息可能重复，但不能丢；消费者靠 `notifications.event_id UNIQUE` 和 `ON CONFLICT DO NOTHING` 保证重复消息只生成一条通知。

## 3. 一次请求的调用链

```text
OrderController
  -> Spring Security 校验 JWT
  -> Validation 校验请求
  -> OrderService.create (@Transactional)
      -> AppUserRepository 锁用户 / 查幂等订单
      -> ProductRepository 查商品
      -> InventoryService.reserve 锁库存
      -> OrderRepository.save
      -> AuditService.record
      -> Redis 缓存订单 ID（失败可忽略）
  -> OrderView
```

支付成功后的异步调用链：

```text
PaymentService (@Transactional)
  -> 保存支付事件 / 更新订单和库存 / 写审计
  -> 同事务保存 OutboxEvent
OutboxPublisherJob -> RabbitMQ
OrderPaidNotificationConsumer -> notifications（event_id 幂等）
NotificationController -> 当前用户分页查询
```

## 4. 数据库

- `app_users`：演示账号与角色。
- `products`：商品快照来源。
- `inventory`：总量与预占量；可售量是两者之差。
- `orders` / `order_items`：订单聚合。明细保存商品名和成交价快照，不能查询时再读现价。
- `payment_events`：支付回调收件箱，事件号唯一。
- `outbox_events`：待发送的订单领域事件；`published_at` 为空表示尚未成功交给消息系统。
- `notifications`：站内通知；事件号唯一，作为消费幂等屏障。
- `audit_logs`：谁在何时对哪个资源做了什么。
- `flyway_schema_history`：Flyway 自动维护的迁移历史。

生产只新增迁移，例如 `V2__add_shipping_address.sql`；不要修改已发布的 V1。

## 5. 鉴权与权限

登录接口校验 BCrypt 密码并签发 HS256 JWT。JWT 含 `sub`、`userId` 和 `role`。Security 负责粗粒度路由权限；Service 仍检查订单归属，避免水平越权。

必须知道：密码哈希、JWT 过期、401/403 区别、服务层对象归属。密钥长度、Nimbus API 和 Security DSL 可查文档，不必硬背。

## 6. 测试证据

- `AuthApiIntegrationTest`：Flyway + PostgreSQL，验证登录、参数错误、401/403。
- `InventoryConcurrencyIntegrationTest`：20 线程竞争 10 件库存，只允许 10 次成功。
- `OrderFlowIntegrationTest`：真实 HTTP、JWT、PostgreSQL 与 Redis，跑完整履约和重复请求。
- `OrderTimeoutIntegrationTest`：把订单时间改到过去，验证只取消一次并释放库存。
- `MessagingFlowIntegrationTest`：真实 RabbitMQ，验证发布、重复消费不重入、鉴权查询、Broker 离线时 Outbox 不误标已发布。

Testcontainers 比 H2 慢，但这里值得：PostgreSQL 行锁、约束和 Flyway 兼容性正是项目要证明的内容。

## 7. 必须掌握 / 只需会查

必须掌握：订单状态守卫、事务回滚、悲观锁防超卖、数据库唯一键与 Redis 的角色、Outbox、至少一次投递与消费幂等、价格快照、401/403/水平越权。

只需会查：RabbitMQ Bean/重试配置名、Security DSL 方法名、依赖版本、systemd/Nginx 语法、JPA 注解的全部可选属性。

## 8. 常见面试问题

1. 为什么不用分布式锁？单数据库单体用行锁最直接，锁和事务同源；分布式锁还要处理租约和提交失败。
2. Redis 挂了会重复下单吗？不会。请求回落数据库，唯一键仍是最终保证。
3. 支付回调为什么会重复？网关重试和网络超时都可能重复；事件号唯一，相同载荷安全重放，不同载荷拒绝。事务级 advisory lock 解决“记录尚不存在时无法加行锁”的并发窗口，唯一键继续兜底。
4. 为什么不在支付事务里直接发 MQ？数据库和 RabbitMQ 不是同一个事务，直接双写存在一边成功、一边失败的窗口；Outbox 把业务变更和待发事件放进同一数据库事务。
5. 悲观锁代价？热点商品吞吐受限；压测出现瓶颈后再考虑条件更新、分桶或削峰。
6. `@Transactional` 自调用问题？代理可能不生效；定时组件调用独立 Service 避免它。
7. 退款为什么不自动回库存？退款不等于退货验收入库；否则会制造假库存。
8. 为什么消费者仍要幂等？发布确认丢失、消费者处理成功但确认失败都可能导致重投；至少一次投递天然允许重复。

## 9. 可操作练习

1. 给商品分页增加 SKU/名称搜索并写 HTTP 测试。
2. 故意让审计保存失败，观察订单和库存回滚，再删除故障代码。
3. 临时去掉悲观锁，运行并发测试看到失败后恢复。
4. 增加用户主动取消未支付订单，复用超时释放逻辑。
5. 增加收货地址快照和 V2 迁移，不修改 V1。
6. 停掉 RabbitMQ 后完成支付，确认支付仍成功且 Outbox 未标已发布；恢复 RabbitMQ 后确认通知补发。
