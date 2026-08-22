package com.example.commerceflow.catalog;

import java.math.BigDecimal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/products")
public class ProductController {
    private final ProductRepository products;

    public ProductController(ProductRepository products) {
        this.products = products;
    }

    @GetMapping
    public Page<ProductView> list(@PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return products.findByActiveTrue(pageable).map(ProductView::from);
    }

    public record ProductView(Long id, String sku, String name, BigDecimal price) {
        static ProductView from(Product product) {
            return new ProductView(product.getId(), product.getSku(), product.getName(), product.getPrice());
        }
    }
}
