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

### 并发库存

`InventoryRepository.findLockedByProductId` 使用 `PESSIMISTIC_WRITE`。同一商品修改被串行化，数据库约束禁止预占超过总量。项目按商品 ID 排序加锁，降低多商品订单互相死锁的概率。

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

## 4. 数据库

- `app_users`：演示账号与角色。
- `products`：商品快照来源。
- `inventory`：总量与预占量；可售量是两者之差。
- `orders` / `order_items`：订单聚合。明细保存商品名和成交价快照，不能查询时再读现价。
- `payment_events`：支付回调收件箱，事件号唯一。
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

Testcontainers 比 H2 慢，但这里值得：PostgreSQL 行锁、约束和 Flyway 兼容性正是项目要证明的内容。

## 7. 必须掌握 / 只需会查

必须掌握：订单状态守卫、事务回滚、悲观锁防超卖、数据库唯一键与 Redis 的角色、价格快照、401/403/水平越权。

只需会查：Security DSL 方法名、依赖版本、systemd/Nginx 语法、JPA 注解的全部可选属性。

## 8. 常见面试问题

1. 为什么不用分布式锁？单数据库单体用行锁最直接，锁和事务同源；分布式锁还要处理租约和提交失败。
2. Redis 挂了会重复下单吗？不会。请求回落数据库，唯一键仍是最终保证。
3. 支付回调为什么会重复？网关重试和网络超时都可能重复；事件号唯一且在订单锁内复查。
4. 为什么不用 MQ？同步事务已可靠完成闭环。通知、积分等允许最终一致且需独立重试时才值得加。
5. 悲观锁代价？热点商品吞吐受限；压测出现瓶颈后再考虑条件更新、分桶或削峰。
6. `@Transactional` 自调用问题？代理可能不生效；定时组件调用独立 Service 避免它。
7. 退款为什么不自动回库存？退款不等于退货验收入库；否则会制造假库存。

## 9. 可操作练习

1. 给商品分页增加 SKU/名称搜索并写 HTTP 测试。
2. 故意让审计保存失败，观察订单和库存回滚，再删除故障代码。
3. 临时去掉悲观锁，运行并发测试看到失败后恢复。
4. 增加用户主动取消未支付订单，复用超时释放逻辑。
5. 增加收货地址快照和 V2 迁移，不修改 V1。
6. 只有出现明确异步需求后，增加“订单完成发积分”的 outbox，并证明重试不重复。

