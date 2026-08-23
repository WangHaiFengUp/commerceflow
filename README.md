# CommerceFlow｜商城订单履约平台

面向 Java 求职与作品集的模块化单体示例。它不追求“技术全家桶”，而是跑通一个真实闭环：

`商品查询 → 创建订单 → 库存预占 → 模拟支付 → Outbox/RabbitMQ 通知 → 发货 → 完成 → 退款`

未支付订单会被定时取消并释放库存；创建订单和支付回调都支持幂等。只使用虚构账号、商品和本地模拟支付，不接真实支付。

## 为什么值得演示

- 事务：订单、明细、库存预占和审计在同一事务完成。
- 并发库存：PostgreSQL 悲观行锁 + CHECK 约束；测试覆盖 20 个请求争抢 10 件库存。
- 幂等：数据库唯一键是最终防线，Redis 只缓存成功结果；支付事件按完整载荷绑定，并用 PostgreSQL 事务级 advisory lock 串行化同事件号的并发回调。
- 状态流转：显式拒绝非法的支付、发货、完成和退款。
- 消息可靠性：支付事务只写 PostgreSQL Outbox；定时发布到 RabbitMQ，消费者依靠事件唯一键幂等，失败消息进入死信队列。
- 高频能力：MVC、Validation、统一异常、JWT/RBAC、JPA、Flyway、PostgreSQL、Redis、定时任务、OpenAPI、Testcontainers。

仍保持模块化单体，不拆微服务。RabbitMQ 只解耦支付后的通知；订单、库存和支付事实仍由 PostgreSQL 同步事务决定。

## 技术栈与选择

- Java 21、Maven、Spring Boot 4.1.0
- Spring Data JPA：订单是明显的聚合与状态对象，JPA 能以较少样板表达实体关系、事务和锁；复杂报表 SQL 占主导时再考虑 MyBatis。
- PostgreSQL 17：约束、行锁和事务适合库存与订单。
- Redis 7：仅作订单幂等结果缓存，不保存最终事实。
- RabbitMQ 4.3：承载订单后置通知；Transactional Outbox 解决数据库与 Broker 双写问题。
- springdoc-openapi 3.0.3、Testcontainers 2.0.3

## 模块

```text
com.example.commerceflow
├─ catalog      商品查询
├─ inventory    库存预占、确认、释放
├─ order        订单聚合、履约、超时任务
├─ payment      本地模拟支付回调
├─ messaging    Outbox、RabbitMQ 拓扑与发布任务
├─ notification 幂等消费与本人通知查询
├─ security     JWT 登录与角色权限
├─ audit        关键动作审计
└─ common       统一错误响应
```

## 本地启动

要求：JDK 21、Docker Desktop。现有 Docker 容器无需停止。

```powershell
Copy-Item .env.example .env
docker compose up -d postgres redis rabbitmq
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```

- Swagger UI：<http://localhost:18080/swagger-ui.html>
- OpenAPI JSON：<http://localhost:18080/v3/api-docs>
- 健康检查：<http://localhost:18080/actuator/health>
- RabbitMQ 管理页：<http://localhost:15674>（本地 `.env` 中的账号密码）

本地演示账号：

| 角色 | 账号 | 密码 |
|---|---|---|
| CUSTOMER | `demo@example.com` | `demo123` |
| ADMIN | `admin@example.com` | `admin123` |

建议在 Swagger UI 演示：先调用 `/api/auth/login`，再点 Authorize 填入 JWT。创建订单带 `Idempotency-Key: portfolio-demo-0001`；模拟回调带 `X-Simulated-Payment-Secret: local-simulated-payment-only`。

## 核心 API

| 方法与路径 | 权限 | 用途 |
|---|---|---|
| `POST /api/auth/login` | 公开 | 获取 JWT |
| `GET /api/products` | 公开 | 商品分页 |
| `POST /api/orders` | CUSTOMER | 创建订单并预占库存 |
| `GET /api/orders` | CUSTOMER | 查询本人订单分页 |
| `POST /api/payments/simulated/callback` | 本地回调密钥 | 模拟支付 |
| `GET /api/notifications` | 登录用户 | 查询本人异步通知分页 |
| `POST /api/admin/orders/{id}/ship` | ADMIN | 发货 |
| `POST /api/orders/{id}/complete` | CUSTOMER | 确认完成 |
| `POST /api/orders/{id}/refund` | CUSTOMER | 申请退款 |
| `POST /api/admin/orders/{id}/refund/complete` | ADMIN | 完成退款 |
| `GET /api/admin/audits` | ADMIN | 审计分页 |

## 验证

```powershell
.\mvnw.cmd test
.\mvnw.cmd clean package
```

测试使用临时 PostgreSQL、Redis、RabbitMQ 容器，不接触现有项目容器。覆盖登录与角色拒绝、Flyway/JPA 校验、并发库存、重复创建、支付事件载荷冲突与并发重放、完整履约、Redis 故障回退、Outbox 确认、不可路由/离线保留、重复消费、超时取消和库存释放。

## 岗位能力 → 证据入口

| 岗位能力 | 代码 / 测试 / 演示入口 |
|---|---|
| Spring Boot / MVC / 校验 / OpenAPI | [OrderController](src/main/java/com/example/commerceflow/order/OrderController.java)、[统一异常](src/main/java/com/example/commerceflow/common/GlobalExceptionHandler.java)；Swagger UI 完整下单演示 |
| 事务与订单状态流转 | [OrderService](src/main/java/com/example/commerceflow/order/OrderService.java)、[PaymentService](src/main/java/com/example/commerceflow/payment/PaymentService.java)；`OrderFlowIntegrationTest` |
| 并发与防超卖 | [InventoryService](src/main/java/com/example/commerceflow/inventory/InventoryService.java)；`InventoryConcurrencyIntegrationTest`、`ConcurrentCounterLabTest` |
| Redis 真实用途 | 创建订单幂等结果缓存与数据库回退；`OrderFlowIntegrationTest` |
| RabbitMQ / Outbox | [OutboxPublisherJob](src/main/java/com/example/commerceflow/messaging/OutboxPublisherJob.java)、[幂等消费者](src/main/java/com/example/commerceflow/notification/OrderPaidNotificationConsumer.java)；`MessagingFlowIntegrationTest` |
| SQL / 索引 / 分页 | [OrderRepository](src/main/java/com/example/commerceflow/order/OrderRepository.java)、Flyway V1；[真实 EXPLAIN ANALYZE 证据](docs/knowledge/ORDER-QUERY-PLAN.md) |
| JWT / RBAC / 越权防护 | [SecurityConfig](src/main/java/com/example/commerceflow/security/SecurityConfig.java)、服务层归属检查；`AuthApiIntegrationTest` |
| Linux 部署与排障 | [Ubuntu VM 部署、日志、备份、回滚](docs/DEPLOYMENT.md) |
| Java 集合 / 算法 / JMM / 线程池 | [可独立运行的知识实验与复习题](docs/knowledge/README.md) |

## 继续学习

- [中文学习教程](docs/LEARNING-GUIDE.md)
- [Java 知识实验速查](docs/knowledge/README.md)
- [Ubuntu VM 部署与运维](docs/DEPLOYMENT.md)
- [第一版规格](docs/arc/specs/2026-08-22-commerceflow-v1-spec.md)

## 开源参考边界

只参考通用模块化思路，没有复制代码：

- `spring-projects/spring-modulith`（Apache-2.0）：按业务包组织模块、验证边界。
- `sivaprasadreddy/spring-modular-monolith`（Apache-2.0）：Catalog / Order / Inventory 职责划分。
- `spring-petclinic/spring-petclinic-modulith`（Apache-2.0）：模块测试和架构文档思路。

第一版没有引入 Spring Modulith 运行时；普通包边界已经够用。支付通知使用一张最小 Outbox 表解决数据库与 MQ 双写问题，多人长期维护且模块依赖开始失控时再加入结构验证。
