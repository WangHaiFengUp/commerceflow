# CommerceFlow V1 规格

## 目标

构建一个可公开演示的 Java 订单履约模块化单体，跑通商品与库存、创建订单、库存预占、模拟支付回调、超时取消释放、发货、完成和最小退款入口。

## 边界

- 仅使用虚构商品、账号和支付事件，不接真实支付，不保存真实凭据。
- PostgreSQL 是订单、库存和幂等事实源；Redis 只缓存幂等结果，失效时回退数据库。
- 第一版不使用消息队列、WebSocket、微服务或前端工程。
- 包按 `catalog`、`inventory`、`order`、`payment`、`security`、`audit`、`common` 分区。

## 验收链路

1. 用户登录获取 JWT，查询商品分页。
2. 同一用户使用 `Idempotency-Key` 创建订单；库存以数据库行锁原子预占，重复请求返回同一订单。
3. 本地模拟支付回调以事件号幂等地把订单推进为已支付。
4. 管理员发货，用户确认完成；用户可提交最小退款申请，管理员完成退款。
5. 定时任务取消超时未支付订单并释放预占库存。
6. 关键动作形成审计记录，非法状态流转返回统一错误。

## 技术选择

- Java 21、Maven、Spring Boot 4.1.0。
- Spring MVC + Validation；Spring Security Resource Server + 自签 HMAC JWT。
- Spring Data JPA：减少样板代码，并让聚合状态流转、乐观/悲观锁和事务边界直接可见。
- PostgreSQL + Flyway；Redis 用于幂等响应短缓存。
- Testcontainers 验证 PostgreSQL/Redis 真实集成；springdoc-openapi 生成 API 文档。

