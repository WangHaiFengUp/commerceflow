package com.example.commerceflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerceflow.catalog.ProductRepository;
import com.example.commerceflow.common.ConflictException;
import com.example.commerceflow.inventory.InventoryRepository;
import com.example.commerceflow.inventory.InventoryService;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class InventoryConcurrencyIntegrationTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired InventoryService inventoryService;
    @Autowired InventoryRepository inventoryRepository;
    @Autowired ProductRepository productRepository;
    @Autowired MockMvc mvc;

    @Test
    void publicCatalogIsPaged() throws Exception {
        mvc.perform(get("/api/products?page=0&size=2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.page.totalElements").value(3));
    }

    @Test
    void concurrentReservationsNeverExceedAvailableStock() throws Exception {
        Long productId = productRepository.findAll().stream()
                .filter(product -> product.getSku().equals("CF-KEYBOARD-001"))
                .findFirst().orElseThrow().getId();

        List<Callable<Boolean>> attempts = java.util.stream.IntStream.range(0, 20)
                .mapToObj(ignored -> (Callable<Boolean>) () -> {
                    try {
                        inventoryService.reserve(productId, 1);
                        return true;
                    } catch (ConflictException expected) {
                        return false;
                    }
                }).toList();

        try (var executor = Executors.newFixedThreadPool(20)) {
            var results = executor.invokeAll(attempts);
            int successes = 0;
            for (var result : results) {
                if (result.get()) successes++;
            }
            assertThat(successes).isEqualTo(10);
        }
        assertThat(inventoryRepository.findById(productId).orElseThrow().getReservedQuantity()).isEqualTo(10);
    }
}
