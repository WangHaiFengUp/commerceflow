package com.example.commerceflow.knowledge;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class OrderQueryPlanIntegrationTest {
    private static final int CUSTOMER_COUNT = 100;
    private static final int ORDERS_PER_CUSTOMER = 200;
    private static final int TOTAL_ORDERS = CUSTOMER_COUNT * ORDERS_PER_CUSTOMER;

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired JdbcTemplate jdbc;

    @Test
    void 用户订单倒序分页命中现有复合索引() {
        jdbc.update("""
                insert into app_users (email, password_hash, role)
                select 'plan-user-' || n || '@example.com', 'not-used', 'CUSTOMER'
                from generate_series(1, ?) n
                """, CUSTOMER_COUNT - 1);
        jdbc.update("""
                insert into orders (
                    id, order_no, user_id, status, total_amount, idempotency_key,
                    expires_at, created_at, updated_at, version
                )
                select gen_random_uuid(), 'PLAN-' || u.id || '-' || n, u.id,
                       'PENDING_PAYMENT', 1.00, 'plan-key-' || n,
                       now() + interval '15 minutes',
                       now() - n * interval '1 second', now(), 0
                from app_users u
                cross join generate_series(1, ?) n
                where u.role = 'CUSTOMER'
                """, ORDERS_PER_CUSTOMER);
        assertThat(jdbc.queryForObject(
                        "select count(*) from orders where order_no like 'PLAN-%'", Integer.class))
                .isEqualTo(TOTAL_ORDERS);
        jdbc.execute("analyze app_users");
        jdbc.execute("analyze orders");

        List<String> lines = jdbc.queryForList("""
                explain (analyze, buffers, format text)
                select o.id, o.created_at
                from orders o
                join app_users u on u.id = o.user_id
                where upper(u.email) = upper(?)
                order by o.created_at desc
                limit 20
                """, String.class, "demo@example.com");
        String plan = String.join(System.lineSeparator(), lines);
        System.out.println("ORDER_QUERY_PLAN_BEGIN\n" + plan + "\nORDER_QUERY_PLAN_END");

        assertThat(plan)
                .contains("idx_orders_user_created")
                .contains("rows=20 loops=1)");
    }
}
