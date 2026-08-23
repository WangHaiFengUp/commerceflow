# Ubuntu VM 部署与运维

目标：Nginx 对外提供 80/443，Spring Boot 由 systemd 管理，PostgreSQL、Redis 与 RabbitMQ 用 Docker Compose 运行并仅绑定 `127.0.0.1`。

## 1. 准备 VM

```bash
sudo apt update
sudo apt install -y openjdk-21-jre-headless nginx docker.io docker-compose-v2
sudo useradd --system --home /opt/commerceflow --shell /usr/sbin/nologin commerceflow
sudo mkdir -p /opt/commerceflow /etc/commerceflow /var/backups/commerceflow
sudo chown -R commerceflow:commerceflow /opt/commerceflow /var/backups/commerceflow
```

只开放 SSH、80、443。15434、15673、15674、16380、18080 只监听回环地址；RabbitMQ 管理页也不直接暴露公网。

## 2. 构建与复制

开发机：

```powershell
.\mvnw.cmd clean package
scp target/commerceflow-0.0.1-SNAPSHOT.jar user@vm:/tmp/commerceflow.jar
scp compose.yml user@vm:/tmp/compose.yml
```

VM：

```bash
sudo install -o commerceflow -g commerceflow -m 0644 /tmp/commerceflow.jar /opt/commerceflow/commerceflow.jar
sudo install -o commerceflow -g commerceflow -m 0644 /tmp/compose.yml /opt/commerceflow/compose.yml
```

把 `deploy/commerceflow.env.example` 复制为 `/etc/commerceflow/commerceflow.env`，用 `openssl rand -base64 48` 分别生成 JWT 和模拟回调密钥。不要提交真实环境文件。

## 3. PostgreSQL、Redis 与 RabbitMQ

```bash
cd /opt/commerceflow
sudo docker compose up -d postgres redis rabbitmq
sudo docker compose ps
sudo docker compose logs --tail=100 postgres redis rabbitmq
```

把生产密码写入 `/opt/commerceflow/.env` 并设权限 600。不要执行 `docker compose down -v`，它会删除数据卷。

## 4. systemd 与 Nginx

```bash
sudo cp deploy/commerceflow.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now commerceflow
sudo cp deploy/nginx-commerceflow.conf /etc/nginx/sites-available/commerceflow
sudo ln -s /etc/nginx/sites-available/commerceflow /etc/nginx/sites-enabled/commerceflow
sudo nginx -t && sudo systemctl reload nginx
curl -fsS http://127.0.0.1:18080/actuator/health
```

正式域名启用后，用 Certbot 或组织证书流程配置 HTTPS；示例域名不可用于生产。

## 5. 日志、升级、回滚

```bash
journalctl -u commerceflow -n 200 --no-pager
journalctl -u commerceflow -f
sudo docker compose -f /opt/commerceflow/compose.yml logs --tail=200 postgres redis rabbitmq
```

```bash
sudo cp /opt/commerceflow/commerceflow.jar /opt/commerceflow/commerceflow.jar.bak
sudo install -o commerceflow -g commerceflow -m 0644 /tmp/commerceflow.jar /opt/commerceflow/commerceflow.jar
sudo systemctl restart commerceflow
curl -fsS http://127.0.0.1:18080/actuator/health
```

失败时恢复 `.bak`。Flyway 迁移可能不可逆，上线前先在备份恢复副本验证。

## 6. 备份与恢复演练

```bash
sudo install -m 0750 deploy/backup.sh /usr/local/sbin/commerceflow-backup
sudo /usr/local/sbin/commerceflow-backup
pg_restore --list /var/backups/commerceflow/commerceflow-*.dump | head
```

恢复必须先在独立数据库演练：

```bash
sudo docker compose exec postgres createdb -U commerceflow commerceflow_restore_test
cat /var/backups/commerceflow/FILE.dump | sudo docker compose exec -T postgres \
  pg_restore -U commerceflow -d commerceflow_restore_test --clean --if-exists
```

Redis 不是事实源，灾难恢复时可重建缓存；不能用 Redis 备份替代 PostgreSQL 备份。RabbitMQ 卷用于短期保留待消费消息，但业务恢复依据仍是 PostgreSQL 的 Outbox 和通知表；不要执行 `docker compose down -v`。恢复后检查主队列和死信队列是否有积压。

## 7. 排障顺序

1. `systemctl status commerceflow`：进程与环境文件。
2. `journalctl`：密钥长度、端口、Flyway、数据库连接。
3. `docker compose ps/logs`：PostgreSQL、Redis、RabbitMQ 健康。
4. `ss -lntp`：端口是否只绑定本机。
5. `curl 127.0.0.1:18080/actuator/health`：绕过 Nginx。
6. `nginx -t` 和 error log：仅应用健康而外部失败时检查。

Redis 不可用时订单仍能创建但会多查数据库；数据库不可用时应用必须失败，不能“降级写缓存”，因为 PostgreSQL 是唯一事实源。

支付成功但通知未出现时，依次检查 `outbox_events.published_at`、RabbitMQ 主队列积压、消费者日志和死信队列。Outbox 未发布通常是 Broker/网络问题；已发布但通知缺失通常是消费或数据校验问题。
