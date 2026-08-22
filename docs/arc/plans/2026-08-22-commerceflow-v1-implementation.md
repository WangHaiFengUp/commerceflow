# CommerceFlow V1 Implementation Plan

Plan schema: 2

Status: DONE — 2026-08-22，7 tests passed，完整构建与本地 smoke 验证通过。

Planned assurance: Standard  
Effective assurance: Guarded  
Rationale: 订单金额、库存并发、鉴权与数据库迁移属于高风险边界，必须使用真实 PostgreSQL/Redis 集成证据。

**Feature spec:** `docs/arc/specs/2026-08-22-commerceflow-v1-spec.md`  
**Goal:** 跑通可演示的订单履约闭环。  
**Stack:** Java 21 + Spring Boot 4.1.0 + Maven + PostgreSQL + Redis

<seams>
  <seam id="auth-api"><interface>POST /api/auth/login and protected APIs</interface><behavior>合法账号获得 JWT，角色边界生效</behavior><test>src/test/java/com/example/commerceflow/AuthApiIntegrationTest.java</test></seam>
  <seam id="catalog-inventory"><interface>Catalog API and InventoryService</interface><behavior>商品分页可查，并发库存不超卖</behavior><test>src/test/java/com/example/commerceflow/InventoryConcurrencyIntegrationTest.java</test></seam>
  <seam id="order-create"><interface>POST /api/orders</interface><behavior>创建订单预占库存，数据库最终幂等且 Redis 加速</behavior><test>src/test/java/com/example/commerceflow/OrderFlowIntegrationTest.java</test></seam>
  <seam id="order-fulfillment"><interface>Payment callback, ship and complete APIs</interface><behavior>支付、发货、完成按状态守卫推进</behavior><test>src/test/java/com/example/commerceflow/OrderFlowIntegrationTest.java</test></seam>
  <seam id="order-timeout"><interface>OrderTimeoutJob</interface><behavior>超时待支付订单取消并释放库存</behavior><test>src/test/java/com/example/commerceflow/OrderTimeoutIntegrationTest.java</test></seam>
  <seam id="refund-audit"><interface>Refund APIs and audit query</interface><behavior>退款按状态推进且关键动作可审计</behavior><test>src/test/java/com/example/commerceflow/OrderFlowIntegrationTest.java</test></seam>
</seams>

<task id="1" depends="" type="auto" kind="artifact">
  <name>建立运行基线与迁移</name>
  <files><modify>pom.xml</modify><delete>src/main/resources/application.properties</delete><create>src/main/resources/application.yml</create><create>src/main/resources/db/migration/V1__init.sql</create></files>
  <read_first>pom.xml src/main/java/com/example/commerceflow/CommerceFlowApplication.java</read_first>
  <action>配置 OpenAPI、Testcontainers、PostgreSQL、Redis、Flyway、健康检查和虚构初始数据。</action>
  <verify>./mvnw -q -DskipTests package。</verify>
  <done>Maven 可解析，配置不含真实凭据，迁移文件已纳入构建产物。</done>
  <commit>构建：建立 CommerceFlow 运行基线</commit>
</task>

<task id="2" depends="1" type="auto" kind="behavior">
  <name>实现 JWT 鉴权和统一错误</name>
  <files><create>src/main/java/com/example/commerceflow/security/</create><create>src/main/java/com/example/commerceflow/common/</create><test>src/test/java/com/example/commerceflow/AuthApiIntegrationTest.java</test></files>
  <read_first>src/main/resources/db/migration/V1__init.sql src/main/resources/application.yml</read_first>
  <action>使用 BCrypt 用户表与 HMAC JWT；公开登录、商品查询、OpenAPI 和模拟支付回调；管理操作只允许 ADMIN。</action>
  <seams><seam ref="auth-api" /></seams>
  <behavior>合法登录返回 JWT；错误凭据返回 401；CUSTOMER 调用 ADMIN API 返回 403；异常使用统一 JSON。</behavior>
  <examples>demo@example.com/demo123 成功；错误密码 401；CUSTOMER 发货 403。</examples>
  <verify>./mvnw -Dtest=AuthApiIntegrationTest test。</verify>
  <done>真实 PostgreSQL 完成 Flyway V1 和 JPA validate；登录成功/失败和角色拒绝路径有证据。</done>
  <commit>功能：实现 JWT 鉴权与统一异常</commit>
</task>

<task id="3" depends="1" type="auto" kind="behavior">
  <name>实现商品与并发库存</name>
  <files><create>src/main/java/com/example/commerceflow/catalog/</create><create>src/main/java/com/example/commerceflow/inventory/</create><test>src/test/java/com/example/commerceflow/InventoryConcurrencyIntegrationTest.java</test></files>
  <read_first>src/main/resources/db/migration/V1__init.sql</read_first>
  <action>商品分页；库存以 PESSIMISTIC_WRITE 锁预占和释放，数据库 CHECK 约束兜底。</action>
  <seams><seam ref="catalog-inventory" /></seams>
  <behavior>公开商品接口稳定分页；有库存时预占，库存不足拒绝，并发争抢不会超卖。</behavior>
  <examples>商品总数 3、分页大小 2 返回 2 条；20 个请求争抢 10 件库存时恰好 10 个成功。</examples>
  <verify>./mvnw -Dtest=InventoryConcurrencyIntegrationTest test。</verify>
  <done>商品分页和库存成功、失败、并发路径由真实 PostgreSQL 证明。</done>
  <commit>功能：实现商品与库存预占</commit>
</task>

<task id="4" depends="2,3" type="auto" kind="behavior">
  <name>实现订单创建与双层幂等</name>
  <files><create>src/main/java/com/example/commerceflow/order/</create><create>src/main/java/com/example/commerceflow/audit/</create><test>src/test/java/com/example/commerceflow/OrderFlowIntegrationTest.java</test></files>
  <read_first>src/main/java/com/example/commerceflow/inventory/ src/main/java/com/example/commerceflow/security/</read_first>
  <action>数据库唯一键保证最终幂等，Redis 缓存成功结果；Redis 不可用时回退数据库；用户只能读取自己的订单。</action>
  <seams><seam ref="order-create" /></seams>
  <behavior>重复创建不重复扣库存；Redis 失效仍幂等；越权订单读取隐藏。</behavior>
  <examples>同一 Idempotency-Key 两次返回同一订单；另一用户读取返回 404。</examples>
  <verify>./mvnw -Dtest=OrderFlowIntegrationTest test。</verify>
  <done>订单创建、隔离、数据库幂等和 Redis 回退有集成证据。</done>
  <commit>功能：实现订单创建与幂等</commit>
</task>

<task id="5" depends="4" type="auto" kind="behavior">
  <name>实现模拟支付与履约状态流</name>
  <files><create>src/main/java/com/example/commerceflow/payment/</create><modify>src/main/java/com/example/commerceflow/order/</modify><modify>src/test/java/com/example/commerceflow/OrderFlowIntegrationTest.java</modify></files>
  <read_first>src/main/java/com/example/commerceflow/order/ src/main/java/com/example/commerceflow/audit/</read_first>
  <action>支付事件号数据库唯一；显式状态守卫实现支付、发货、完成，关键动作写审计。</action>
  <seams><seam ref="order-fulfillment" /></seams>
  <behavior>重复回调只处理一次；CUSTOMER 不能发货；非法流转返回冲突。</behavior>
  <examples>同一事件两次仅一条 payment_events；未支付订单发货返回 409。</examples>
  <verify>./mvnw -Dtest=OrderFlowIntegrationTest test。</verify>
  <done>支付、发货、完成及拒绝路径有真实数据库证据。</done>
  <commit>功能：实现模拟支付与履约流转</commit>
</task>

<task id="6" depends="4" type="auto" kind="behavior">
  <name>实现超时取消与库存释放</name>
  <files><modify>src/main/java/com/example/commerceflow/order/</modify><test>src/test/java/com/example/commerceflow/OrderTimeoutIntegrationTest.java</test></files>
  <read_first>src/main/java/com/example/commerceflow/order/ src/main/java/com/example/commerceflow/inventory/</read_first>
  <action>定时任务分页处理超时待支付订单，事务内取消并释放库存，重复执行无副作用。</action>
  <seams><seam ref="order-timeout" /></seams>
  <behavior>超时待支付订单取消并释放库存；已支付订单不受影响。</behavior>
  <examples>过期待支付订单运行后 CANCELLED 且库存恢复；第二次运行不再变化；已支付且过期的订单保持 PAID。</examples>
  <verify>./mvnw -Dtest=OrderTimeoutIntegrationTest test。</verify>
  <done>超时释放与重复运行由集成测试证明。</done>
  <commit>功能：实现订单超时取消</commit>
</task>

<task id="7" depends="5" type="auto" kind="behavior">
  <name>实现最小退款与审计查询</name>
  <files><modify>src/main/java/com/example/commerceflow/order/</modify><modify>src/main/java/com/example/commerceflow/audit/</modify><test>src/test/java/com/example/commerceflow/OrderFlowIntegrationTest.java</test></files>
  <read_first>src/main/java/com/example/commerceflow/order/ src/main/java/com/example/commerceflow/audit/</read_first>
  <action>客户申请退款，管理员完成退款；非法状态拒绝；管理员分页查询审计日志。</action>
  <seams><seam ref="refund-audit" /></seams>
  <behavior>允许状态可退款，未支付订单拒绝；关键状态变化有审计。</behavior>
  <examples>COMPLETED→REFUND_REQUESTED→REFUNDED；PENDING_PAYMENT 请求退款返回 409；完整闭环产生 ORDER_CREATED、PAYMENT_SUCCEEDED、ORDER_SHIPPED、ORDER_COMPLETED、REFUND_REQUESTED、ORDER_REFUNDED 六条动作。</examples>
  <verify>./mvnw -Dtest=OrderFlowIntegrationTest test。</verify>
  <done>退款和审计成功/拒绝路径可观察。</done>
  <commit>功能：实现退款入口与审计查询</commit>
</task>

<task id="8" depends="5,6,7" type="auto" kind="documentation">
  <name>补齐中文教程和 Ubuntu VM 运维方案</name>
  <files><modify>README.md</modify><create>docs/LEARNING-GUIDE.md</create><create>docs/DEPLOYMENT.md</create><create>deploy/</create></files>
  <read_first>src/main/java/com/example/commerceflow/ src/main/resources/application.yml</read_first>
  <action>业务链路优先解释启动、调用链、数据库、鉴权、测试、面试题和练习；提供 JDK21 + systemd + Nginx + Docker PostgreSQL/Redis 的部署、日志、备份和排障。</action>
  <verify>./mvnw test && ./mvnw package；启动后 GET /v3/api-docs 返回 200；README 链接存在；部署文件无真实凭据。</verify>
  <done>读者可按文档启动、演示、学习和部署。</done>
  <commit>文档：补齐学习与部署指南</commit>
</task>
