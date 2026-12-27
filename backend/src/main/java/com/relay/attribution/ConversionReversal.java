package com.relay.attribution;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Reverses a sale's commission without changing or deleting old ledger rows. */
@Service
public class ConversionReversal {

    private final AttributionRepository repository;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public ConversionReversal(AttributionRepository repository, TransactionTemplate transactions,
                              Clock clock) {
        this.repository = repository;
        this.transactions = transactions;
        this.clock = clock;
    }

    /**
     * Moves a PENDING or ATTRIBUTED conversion to REVERSED. An attributed sale
     * gets an opposite ledger row; a pending sale simply never gets attributed.
     *
     * @return true when this call changed the conversion, false when it was
     *         already reversed or already rejected
     */
    public boolean reverse(long conversionId) {
        Boolean changed = transactions.execute(status -> {
            AttributionRepository.LockedConversion conversion = repository
                    .lockConversionStatus(conversionId)
                    .orElseThrow(() -> new IllegalStateException(
                            "Conversion " + conversionId + " not found"));
            if ("REVERSED".equals(conversion.status())
                    || "REJECTED".equals(conversion.status())) {
                return false;
            }
            LocalDateTime nowUtc = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
            if ("ATTRIBUTED".equals(conversion.status())) {
                AttributionRepository.AttributionMoney money = repository
                        .findAttributionMoney(conversionId)
                        .orElseThrow(() -> new IllegalStateException(
                                "Attributed conversion " + conversionId
                                        + " has no attribution row"));
                repository.insertReversal(
                        conversion, money, money.commissionAmount().negate(), nowUtc);
            }
            repository.markReversed(conversionId);
            return true;
        });
        return Boolean.TRUE.equals(changed);
    }
}
