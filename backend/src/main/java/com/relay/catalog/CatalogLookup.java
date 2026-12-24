package com.relay.catalog;

import java.util.Optional;

public interface CatalogLookup {
    Optional<Long> findProgramIdBySlug(String slug);

    Optional<Long> findEventTypeId(long programId, String eventTypeName);
}
