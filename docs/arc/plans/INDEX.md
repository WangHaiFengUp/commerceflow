# Plan Index

CommerceFlow 的可执行实现计划索引。

| Plan | Title | Priority | Effort | Depends on | Status | Last touched | Notes |
|---|---|---|---|---|---|---|---|
| 2026-08-22-commerceflow-v1-implementation.md | 完成 CommerceFlow V1 | P1 | L | — | DONE | 2026-08-22 | 7 tests、构建与 smoke 通过 |
| 2026-08-23-payment-idempotency-hardening-implementation.md | 加固支付回调幂等 | P1 | S | 2026-08-22-commerceflow-v1-implementation.md | DONE | 2026-08-23 | 10 tests、三轴评审、构建与 smoke 通过；工作区未提交 |
| 2026-08-23-rabbitmq-outbox-implementation.md | 引入 RabbitMQ 可靠订单事件 | P1 | M | 2026-08-23-payment-idempotency-hardening-implementation.md | DONE | 2026-08-23 | 11 tests、三轴复审、构建与真实支付通知 smoke 通过；工作区未提交 |
| 2026-08-23-knowledge-labs-implementation.md | 增加 Java 知识实验与 SQL 性能证据 | P1 | M | 2026-08-23-rabbitmq-outbox-implementation.md | DONE | 2026-08-23 | 18 tests、真实 EXPLAIN ANALYZE、最小 CI |
