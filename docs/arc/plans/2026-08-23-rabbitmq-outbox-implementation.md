# RabbitMQ Transactional Outbox

Plan schema: 2

Status: DONE

Planned at: b978e19
Planned assurance: Standard
Effective assurance: Guarded
Rationale: 新增 Flyway 数据结构、RabbitMQ 外部消息边界和至少一次投递语义，需要真实 PostgreSQL/RabbitMQ 集成证据。

**Goal:** 支付成功与订单事件同事务落库，后台可靠投递到 RabbitMQ，幂等消费者生成用户通知，并用中文教程讲清原理而不是背配置。

<seams>
  <seam id="paid-outbox"><interface>PaymentService.handle → outbox_events</interface><behavior>支付成功与 ORDER_PAID 事件同事务提交，支付失败或回滚不留事件</behavior><test>src/test/java/com/example/commerceflow/MessagingFlowIntegrationTest.java</test></seam>
  <seam id="rabbit-notification"><interface>OutboxPublisherJob → RabbitMQ → OrderPaidNotificationConsumer → notifications</interface><behavior>至少一次投递下，同一 eventId 只生成一条通知</behavior><test>src/test/java/com/example/commerceflow/MessagingFlowIntegrationTest.java</test></seam>
  <seam id="notification-api"><interface>GET /api/notifications</interface><behavior>登录用户只能分页查询自己的通知</behavior><test>src/test/java/com/example/commerceflow/MessagingFlowIntegrationTest.java</test></seam>
</seams>

<task id="1" depends="" type="auto" kind="integration" status="done">
  <name>实现支付 Outbox 与 RabbitMQ 幂等通知闭环</name>
  <files><modify>pom.xml</modify><create>src/main/resources/db/migration/V2__add_outbox_and_notifications.sql</create><modify>src/main/resources/application.yml</modify><modify>src/main/java/com/example/commerceflow/payment/PaymentService.java</modify><create>src/main/java/com/example/commerceflow/messaging/</create><create>src/main/java/com/example/commerceflow/notification/</create><create>src/test/java/com/example/commerceflow/MessagingFlowIntegrationTest.java</create><create>src/test/resources/application-test.properties</create><modify>compose.yml</modify><modify>.env.example</modify><modify>deploy/commerceflow.env.example</modify><modify>README.md</modify><modify>docs/LEARNING-GUIDE.md</modify><modify>docs/DEPLOYMENT.md</modify><modify>D:/projects/local-port-registry/data/ports-registry.v2.json</modify></files>
  <read_first>pom.xml src/main/java/com/example/commerceflow/payment/PaymentService.java src/main/java/com/example/commerceflow/order/CustomerOrder.java src/main/java/com/example/commerceflow/security/SecurityConfig.java src/main/resources/db/migration/V1__init.sql compose.yml docs/LEARNING-GUIDE.md docs/DEPLOYMENT.md</read_first>
  <action>使用 Spring AMQP 与 RabbitMQ direct exchange。支付成功事务写 outbox；定时发布器在 correlated confirm ACK 且消息可路由后标记已发布；消费者用 PostgreSQL ON CONFLICT DO NOTHING 幂等写通知；提供本人通知分页。RabbitMQ 仅承担订单后置通知，不参与订单主事务，不引入微服务。</action>
  <seams><seam ref="paid-outbox" /><seam ref="rabbit-notification" /><seam ref="notification-api" /></seams>
  <behavior>支付成功产生一条 outbox；回滚不产生；发布后消费者落一条通知；重复消息不重复通知；本人可查询，未认证拒绝。</behavior>
  <examples>SUCCESS 回调后 outbox=1；错误金额回滚后 outbox=0；同一消息投递三次 notifications 仍为 1；demo 用户 GET /api/notifications 返回 ORDER_PAID。</examples>
  <verify>.\mvnw.cmd -q -Dtest=MessagingFlowIntegrationTest test；.\mvnw.cmd -q clean package；RabbitMQ 本机容器健康；应用 health/OpenAPI/通知 API smoke 通过。</verify>
  <done>数据库、broker、消费者和 API 闭环可观察，README/教程/部署文档解释组件为何存在、失败时会怎样、必须掌握与只需会查的边界。</done>
  <commit>功能：引入 RabbitMQ 订单事件与幂等通知</commit>
</task>

## Implementation state

**Execution base:** b978e19206a9a89feadbda7bb1fd7f4dfcd9d837
**Declared scope:** task 1 files plus the known payment-idempotency worktree carried from the immediately preceding user-requested phase
**Pre-existing dirty paths:**

- `README.md` — `731bfd690bf6e9454af77984d30cb11f04f4e7c8613322d3a5ba019710caf1b7`
- `docs/LEARNING-GUIDE.md` — `e5afccd8994733d7c36f9d5057836501e01720e0a70103cc5af1e4330655e4b7`
- `src/main/java/com/example/commerceflow/payment/PaymentEvent.java` — `1f2e86f2df98d384bc0abdb6737a7d59e62603ffa8fc824ce117551b611567eb`
- `src/main/java/com/example/commerceflow/payment/PaymentEventRepository.java` — `29e92c796720f6fad43ad28d6ba1f17bba69eec61851ee89e4b77dc307331b5a`
- `src/main/java/com/example/commerceflow/payment/PaymentService.java` — `80ad76297290212bf2f9c579a416b4b3ad1154892d1c377a1b78357c7c26a2d4`
- `src/main/java/com/example/commerceflow/payment/SimulatedPaymentController.java` — `9c7cb89513c5bd97d9d699ed9e032a94a1fc94177d6e20071080966c6c4452bb`
- `src/test/java/com/example/commerceflow/PaymentIdempotencyIntegrationTest.java` — `739bc736c7f9f49f8aadd97152895b5746aea7550a8a0c8b0c50ac21b6d24f8b`
- prior plan/index metadata — known Arc state from the preceding phase

**Excluded metadata:** this plan and `docs/arc/plans/INDEX.md`
**Commit posture:** included in the next repository commit
**Last coherent commit:** b978e19206a9a89feadbda7bb1fd7f4dfcd9d837
**Closeout:** `2026-08-23` 完成。`MessagingFlowIntegrationTest` 覆盖正常确认、不可路由保留、Broker 离线保留、恢复重发和消费幂等；最终 `mvnw.cmd -q clean package` 为 6 suites / 11 tests / 0 failures / 0 errors / 0 skipped。JAR SHA-256 `39C99919D2E7BAC74D819856956EDC38F2099E3985BF16D987BCDA338D82265E`。本机 PostgreSQL、Redis、RabbitMQ healthy；应用 health=UP，OpenAPI 含通知端点，真实 HTTP 支付后获得 ORDER_PAID 通知。规格、代码、数据三轴复审 PASS。

## Decision log

- 2026-08-23：用户明确要求继续并引入 MQ；选择 RabbitMQ 而非同时加入 Kafka。单一队列足以展示路由、至少一次投递和消费幂等。
- 2026-08-23：使用 Transactional Outbox，避免数据库事务与 RabbitMQ 双写不一致；允许重复投递，由消费者 event_id 唯一键吸收。
- 2026-08-23：上一阶段工作区未提交但来源明确，用户要求连续完善；本计划保留并在同一最终目标中复核，不覆盖或丢弃。
- 2026-08-23：publisher 使用 correlated confirm + mandatory return；只有 ACK 且可路由才写 `published_at`，否则事务回滚等待重试。
