package com.relay.catalog;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.relay.catalog.CatalogAdminService.PartnerCreateRequest;
import com.relay.catalog.CatalogAdminService.PartnerUpdateRequest;
import com.relay.catalog.CatalogAdminService.PartnerView;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/partners")
public class PartnerController {

    private final CatalogAdminService catalog;

    public PartnerController(CatalogAdminService catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    public List<PartnerView> list(@RequestParam String program) {
        return catalog.listPartners(program);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PartnerView> create(@Valid @RequestBody PartnerCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(catalog.createPartner(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public PartnerView update(@PathVariable long id,
                              @Valid @RequestBody PartnerUpdateRequest request) {
        return catalog.updatePartner(id, request);
    }
}
