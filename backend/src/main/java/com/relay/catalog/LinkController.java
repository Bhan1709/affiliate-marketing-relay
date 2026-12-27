package com.relay.catalog;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.relay.catalog.CatalogAdminService.LinkCreateRequest;
import com.relay.catalog.CatalogAdminService.LinkView;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/links")
public class LinkController {

    private final CatalogAdminService catalog;

    public LinkController(CatalogAdminService catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    public List<LinkView> list(@RequestParam String program) {
        return catalog.listLinks(program);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<LinkView> create(@Valid @RequestBody LinkCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(catalog.createLink(request));
    }
}
