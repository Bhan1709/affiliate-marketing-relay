package com.relay.catalog;

import java.util.Optional;

public interface CatalogLookup {
    Optional<Long> findProgramIdBySlug(String slug);

    Optional<Long> findEventTypeId(long programId, String eventTypeName);

    /** True when this hostname is the registered shop site for some program. */
    boolean isRegisteredSiteDomain(String domain);
}
