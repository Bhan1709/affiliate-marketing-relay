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

import com.relay.catalog.CatalogAdminService.EventTypeCreateRequest;
import com.relay.catalog.CatalogAdminService.EventTypeUpdateRequest;
import com.relay.catalog.CatalogAdminService.EventTypeView;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/event-types")
public class EventTypeController {

    private final CatalogAdminService catalog;

    public EventTypeController(CatalogAdminService catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    public List<EventTypeView> list(@RequestParam String program) {
        return catalog.listEventTypes(program);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<EventTypeView> create(
            @Valid @RequestBody EventTypeCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(catalog.createEventType(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public EventTypeView update(@PathVariable long id,
                                @Valid @RequestBody EventTypeUpdateRequest request) {
        return catalog.updateEventType(id, request);
    }
}
