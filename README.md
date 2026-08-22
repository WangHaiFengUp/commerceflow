# CommerceFlow｜商城订单履约平台

面向 Java 求职与作品集的模块化单体示例。它不追求“技术全家桶”，而是跑通一个真实闭环：

`商品查询 → 创建订单 → 库存预占 → 模拟支付 → 发货 → 完成 → 退款`

未支付订单会被定时取消并释放库存；创建订单和支付回调都支持幂等。只使用虚构账号、商品和本地模拟支付，不接真实支付。

## 为什么值得演示

- 事务：订单、明细、库存预占和审计在同一事务完成。
- 并发库存：PostgreSQL 悲观行锁 + CHECK 约束；测试覆盖 20 个请求争抢 10 件库存。
- 幂等：数据库唯一键是最终防线，Redis 只缓存成功结果；Redis 故障时仍正确。
- 状态流转：显式拒绝非法的支付、发货、完成和退款。
- 高频能力：MVC、Validation、统一异常、JWT/RBAC、JPA、Flyway、PostgreSQL、Redis、定时任务、OpenAPI、Testcontainers。

第一版没有消息队列、微服务和 WebSocket：单体事务已经可靠完成闭环，加入它们只会制造无法证明的复杂度。

## 技术栈与选择

- Java 21、Maven、Spring Boot 4.1.0
- Spring Data JPA：订单是明显的聚合与状态对象，JPA 能以较少样板表达实体关系、事务和锁；复杂报表 SQL 占主导时再考虑 MyBatis。
- PostgreSQL 17：约束、行锁和事务适合库存与订单。
- Redis 7：仅作订单幂等结果缓存，不保存最终事实。
- springdoc-openapi 3.0.3、Testcontainers 2.0.3

## 模块

```text
com.example.commerceflow
├─ catalog      商品查询
├─ inventory    库存预占、确认、释放
├─ order        订单聚合、履约、超时任务
├─ payment      本地模拟支付回调
├─ security     JWT 登录与角色权限
├─ audit        关键动作审计
└─ common       统一错误响应
```

## 本地启动

要求：JDK 21、Docker Desktop。现有 Docker 容器无需停止。

```powershell
Copy-Item .env.example .env
docker compose up -d postgres redis
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```

- Swagger UI：<http://localhost:18080/swagger-ui.html>
- OpenAPI JSON：<http://localhost:18080/v3/api-docs>
- 健康检查：<http://localhost:18080/actuator/health>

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

测试使用临时 PostgreSQL/Redis 容器，不接触现有项目容器。覆盖登录与角色拒绝、Flyway/JPA 校验、并发库存、重复创建、重复支付、完整履约、Redis 故障回退、超时取消和库存释放。

## 继续学习

- [中文学习教程](docs/LEARNING-GUIDE.md)
- [Ubuntu VM 部署与运维](docs/DEPLOYMENT.md)
- [第一版规格](docs/arc/specs/2026-08-22-commerceflow-v1-spec.md)

## 开源参考边界

只参考通用模块化思路，没有复制代码：

- `spring-projects/spring-modulith`（Apache-2.0）：按业务包组织模块、验证边界。
- `sivaprasadreddy/spring-modular-monolith`（Apache-2.0）：Catalog / Order / Inventory 职责划分。
- `spring-petclinic/spring-petclinic-modulith`（Apache-2.0）：模块测试和架构文档思路。

第一版没有引入 Spring Modulith 运行时或事件发布表；普通包边界已经够用。多人长期维护且模块依赖开始失控时再加入结构验证。

