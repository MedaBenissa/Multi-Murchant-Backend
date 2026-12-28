package com.platform.merchants;

import java.util.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
class Merchants {
    private final JdbcTemplate db;
    Merchants(JdbcTemplate db) { this.db=db; }

    record Shop(String slug, String name, String currency) {
        Shop {
            if (slug==null || !slug.matches("[a-z0-9-]{2,64}") || name==null || name.isBlank()
                    || name.length()>120 || currency==null || !currency.matches("[A-Z]{3}"))
                throw new IllegalArgumentException("Invalid shop");
        }
    }

    @GetMapping("/api/v1/merchants")
    List<Map<String,Object>> list() {
        return db.queryForList("select * from merchants order by id limit 100");
    }

    @GetMapping({"/internal/v1/merchants/{id}","/api/v1/merchants/{id}"})
    Map<String,Object> find(@PathVariable long id) {
        return db.queryForList("select * from merchants where id=?",id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @GetMapping("/internal/v1/stores/{slug}")
    Map<String,Object> bySlug(@PathVariable String slug) {
        return db.queryForList("select id,slug,name,currency from merchants where slug=? and active",slug)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @PostMapping("/api/v1/merchants")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String,Object> create(@RequestBody Shop shop) {
        return db.queryForList("""
                insert into merchants(slug,name,currency) values (?,?,?)
                on conflict do nothing returning *
                """,shop.slug(),shop.name(),shop.currency()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
    }
}
