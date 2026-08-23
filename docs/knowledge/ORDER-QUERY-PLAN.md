# 用户订单分页：PostgreSQL 执行计划证据

## 验证对象

生产仓库方法按当前登录邮箱查询本人订单，并按 `created_at DESC` 分页。对应 SQL 形状：

```sql
select o.id, o.created_at
from orders o
join app_users u on u.id = o.user_id
where upper(u.email) = upper(?)
order by o.created_at desc
limit 20;
```

V1 已有 `idx_orders_user_created(user_id, created_at DESC)`。实验使用 Testcontainers PostgreSQL 17.10、当前两份 Flyway 迁移和 `EXPLAIN (ANALYZE, BUFFERS)`。

## 基线：单用户拥有全部 20,000 单

极端倾斜数据下，目标用户命中全部订单。PostgreSQL 选择 `Seq Scan on orders` 和 `top-N heapsort`，执行约 6.658 ms：

```text
Limit ... (actual ... rows=20 loops=1)
  -> Sort ... Sort Method: top-N heapsort
       -> Hash Join ... (actual ... rows=20000 loops=1)
            -> Seq Scan on orders o ... rows=20000
Execution Time: 6.658 ms
```

这不是“索引失效”：读取全表时顺序扫描通常比沿索引访问 20,000 行更便宜。不能为了让计划出现 `Index Scan` 而盲目新增索引。

## 代表性分布：100 个客户 × 每人 200 单

总订单仍为 20,000，查询目标只占 1%。实际计划：

```text
Limit  (cost=295.51..295.56 rows=20 width=24) (actual time=0.127..0.130 rows=20 loops=1)
  Buffers: shared hit=8
  ->  Sort  (cost=295.51..296.00 rows=198 width=24) (actual time=0.126..0.127 rows=20 loops=1)
        Sort Key: o.created_at DESC
        Sort Method: top-N heapsort  Memory: 26kB
        ->  Nested Loop  (cost=0.29..290.24 rows=198 width=24) (actual time=0.040..0.098 rows=200 loops=1)
              ->  Seq Scan on app_users u  (actual time=0.012..0.034 rows=1 loops=1)
                    Filter: (upper((email)::text) = 'DEMO@EXAMPLE.COM'::text)
                    Rows Removed by Filter: 100
              ->  Index Scan using idx_orders_user_created on orders o
                    (actual time=0.025..0.042 rows=200 loops=1)
                    Index Cond: (user_id = u.id)
Planning Time: 1.252 ms
Execution Time: 0.171 ms
```

## 结论

- 订单侧已命中现有复合索引；本切片不增加 Flyway 迁移。
- 101 行用户表的顺序扫描成本很低，当前没有证据支持增加 `upper(email)` 函数索引。
- 计划保留一次小型 top-N 排序，但只处理目标用户的 200 行，实际耗时约 0.171 ms；先保持简单。
- 数据增长或压测证明这里成为瓶颈时，可让 JWT 主体直接携带稳定用户 ID，并按 `user_id` 查询，以更直接利用索引顺序；届时再用同一实验比较。

可重复命令：`.\mvnw.cmd -q -Dtest=OrderQueryPlanIntegrationTest test`。
