package com.platform.catalog;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
class Catalog {
    private final JdbcTemplate db;
    Catalog(JdbcTemplate db) { this.db=db; }

    record Product(String name, BigDecimal price, int stock) {
        Product {
            if (name==null || name.isBlank() || name.length()>120 || price==null || price.signum()<=0
                    || price.scale()>2 || price.compareTo(new BigDecimal("1000000000"))>=0 || stock<0)
                throw new IllegalArgumentException();
        }
    }

    @GetMapping({"/api/v1/merchants/{merchant}/products","/internal/v1/merchants/{merchant}/products"})
    List<Map<String,Object>> list(@PathVariable long merchant) {
        return db.queryForList("select * from products where merchant_id=? order by id limit 100",merchant);
    }

    @PostMapping("/api/v1/merchants/{merchant}/products")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> add(@PathVariable long merchant,@RequestBody Product product) {
        return db.queryForMap("""
                insert into products(merchant_id,name,price,stock) values (?,?,?,?) returning *
                """,merchant,product.name(),product.price(),product.stock());
    }
}
