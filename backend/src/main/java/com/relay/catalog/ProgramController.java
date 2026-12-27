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
import org.springframework.web.bind.annotation.RestController;

import com.relay.catalog.CatalogAdminService.ProgramCreateRequest;
import com.relay.catalog.CatalogAdminService.ProgramUpdateRequest;
import com.relay.catalog.CatalogAdminService.ProgramView;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/programs")
public class ProgramController {

    private final CatalogAdminService catalog;

    public ProgramController(CatalogAdminService catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    public List<ProgramView> list() {
        return catalog.listPrograms();
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ProgramView> create(@Valid @RequestBody ProgramCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(catalog.createProgram(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ProgramView update(@PathVariable long id,
                              @Valid @RequestBody ProgramUpdateRequest request) {
        return catalog.updateProgram(id, request);
    }
}
