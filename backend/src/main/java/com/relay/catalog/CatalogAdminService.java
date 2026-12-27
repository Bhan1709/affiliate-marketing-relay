package com.relay.catalog;

import java.math.BigDecimal;
import java.net.URI;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Currency;
import java.util.List;
import java.util.Locale;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.relay.catalog.CatalogAdminRepository.EventTypeRow;
import com.relay.catalog.CatalogAdminRepository.LinkRow;
import com.relay.catalog.CatalogAdminRepository.PartnerRow;
import com.relay.catalog.CatalogAdminRepository.ProgramRow;
import com.relay.shared.InvalidRequestException;
import com.relay.shared.NotFoundException;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Writes and reads the program setup screens use. */
@Service
public class CatalogAdminService {

    private static final String TOKEN_ALPHABET =
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int TOKEN_LENGTH = 12;

    private final CatalogLookup lookup;
    private final CatalogAdminRepository repository;
    private final ConsoleProperties console;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public CatalogAdminService(CatalogLookup lookup, CatalogAdminRepository repository,
                               ConsoleProperties console, Clock clock) {
        this.lookup = lookup;
        this.repository = repository;
        this.console = console;
        this.clock = clock;
    }

    // --- programs ---------------------------------------------------------

    public List<ProgramView> listPrograms() {
        return repository.findPrograms().stream().map(ProgramView::from).toList();
    }

    public ProgramView createProgram(ProgramCreateRequest request) {
        String slug = request.slug().trim().toLowerCase(Locale.ROOT);
        if (lookup.findProgramIdBySlug(slug).isPresent()) {
            throw new InvalidRequestException("A program with slug '" + slug + "' already exists");
        }
        String currency = requireCurrency(request.currencyCode());
        String trackingDomain = requireHostname(request.trackingDomain(), "trackingDomain");
        String siteDomain = requireHostname(request.siteDomain(), "siteDomain");
        long id;
        try {
            id = repository.insertProgram(
                    request.name().trim(), slug, trackingDomain, siteDomain,
                    request.referralWindowDays(), request.defaultCreditPolicy(), currency);
        } catch (DuplicateKeyException duplicate) {
            throw new InvalidRequestException("A program with slug '" + slug + "' already exists");
        }
        return getProgram(id);
    }

    public ProgramView updateProgram(long id, ProgramUpdateRequest request) {
        getProgram(id);
        repository.updateProgram(
                id,
                request.name().trim(),
                requireHostname(request.trackingDomain(), "trackingDomain"),
                requireHostname(request.siteDomain(), "siteDomain"),
                request.referralWindowDays(),
                request.defaultCreditPolicy());
        return getProgram(id);
    }

    private ProgramView getProgram(long id) {
        return repository.findProgram(id)
                .map(ProgramView::from)
                .orElseThrow(() -> new NotFoundException("Program " + id + " not found"));
    }

    // --- partners ---------------------------------------------------------

    public List<PartnerView> listPartners(String programSlug) {
        long programId = requireProgram(programSlug);
        return repository.findPartners(programId).stream().map(PartnerView::from).toList();
    }

    public PartnerView createPartner(PartnerCreateRequest request) {
        getProgram(request.programId());
        String name = request.name().trim();
        PartnerStatus status = request.status() == null ? PartnerStatus.ACTIVE : request.status();
        String slug = uniquePartnerSlug(request.programId(), name);
        long id;
        try {
            id = repository.insertPartner(request.programId(), name, slug, status);
        } catch (DuplicateKeyException duplicate) {
            throw new InvalidRequestException(
                    "A partner named '" + name + "' could not be created; try a different name");
        }
        return repository.findPartner(id).map(PartnerView::from)
                .orElseThrow(() -> new NotFoundException("Partner " + id + " not found"));
    }

    public PartnerView updatePartner(long id, PartnerUpdateRequest request) {
        if (repository.findPartner(id).isEmpty()) {
            throw new NotFoundException("Partner " + id + " not found");
        }
        repository.updatePartner(id, request.name().trim(), request.status());
        return repository.findPartner(id).map(PartnerView::from)
                .orElseThrow(() -> new NotFoundException("Partner " + id + " not found"));
    }

    private String uniquePartnerSlug(long programId, String name) {
        String base = slugify(name);
        if (base.length() > 50) {
            base = base.substring(0, 50);
        }
        String candidate = base;
        int suffix = 2;
        while (repository.partnerSlugExists(programId, candidate)) {
            candidate = base + "-" + suffix;
            suffix++;
        }
        return candidate;
    }

    // --- event types ------------------------------------------------------

    public List<EventTypeView> listEventTypes(String programSlug) {
        long programId = requireProgram(programSlug);
        return repository.findEventTypes(programId).stream().map(EventTypeView::from).toList();
    }

    public EventTypeView createEventType(EventTypeCreateRequest request) {
        ProgramRow program = repository.findProgram(request.programId())
                .orElseThrow(() -> new NotFoundException(
                        "Program " + request.programId() + " not found"));
        String name = request.name().trim();
        requireValidPayout(request.defaultPayout(), request.payoutType());
        if (repository.eventTypeNameExists(program.id(), name, null)) {
            throw new InvalidRequestException(
                    "An event type named '" + name + "' already exists for this program");
        }
        long id;
        try {
            id = repository.insertEventType(
                    program.id(), name, request.kind(), request.defaultPayout(),
                    request.payoutType(), program.currencyCode());
        } catch (DuplicateKeyException duplicate) {
            throw new InvalidRequestException(
                    "An event type named '" + name + "' already exists for this program");
        }
        return getEventType(id);
    }

    public EventTypeView updateEventType(long id, EventTypeUpdateRequest request) {
        EventTypeRow existing = repository.findEventType(id)
                .orElseThrow(() -> new NotFoundException("Event type " + id + " not found"));
        String name = request.name().trim();
        requireValidPayout(request.defaultPayout(), request.payoutType());
        if (repository.eventTypeNameExists(existing.programId(), name, id)) {
            throw new InvalidRequestException(
                    "An event type named '" + name + "' already exists for this program");
        }
        try {
            repository.updateEventType(
                    id, name, request.kind(), request.defaultPayout(), request.payoutType());
        } catch (DuplicateKeyException duplicate) {
            throw new InvalidRequestException(
                    "An event type named '" + name + "' already exists for this program");
        }
        return getEventType(id);
    }

    private EventTypeView getEventType(long id) {
        return repository.findEventType(id).map(EventTypeView::from)
                .orElseThrow(() -> new NotFoundException("Event type " + id + " not found"));
    }

    // --- links ------------------------------------------------------------

    public List<LinkView> listLinks(String programSlug) {
        long programId = requireProgram(programSlug);
        String program = programSlug.trim().toLowerCase(Locale.ROOT);
        return repository.findLinks(programId).stream()
                .map(row -> toLinkView(row, program))
                .toList();
    }

    public LinkView createLink(LinkCreateRequest request) {
        ProgramRow program = repository.findProgram(request.programId())
                .orElseThrow(() -> new NotFoundException(
                        "Program " + request.programId() + " not found"));
        PartnerRow partner = repository.findPartner(request.partnerId())
                .orElseThrow(() -> new InvalidRequestException(
                        "Unknown partner " + request.partnerId()));
        if (partner.programId() != program.id()) {
            throw new InvalidRequestException(
                    "Partner " + partner.id() + " does not belong to this program");
        }
        EventTypeRow eventType = repository.findEventType(request.eventTypeId())
                .orElseThrow(() -> new InvalidRequestException(
                        "Unknown event type " + request.eventTypeId()));
        if (eventType.programId() != program.id()) {
            throw new InvalidRequestException(
                    "Event type " + eventType.id() + " does not belong to this program");
        }
        String destination = requireDestination(request.destinationUrl());
        String campaign = blankToNull(request.campaign());
        int priority = request.priority() == null ? 0 : request.priority();

        LinkRow inserted = null;
        for (int attempt = 0; attempt < 5 && inserted == null; attempt++) {
            String token = newToken();
            if (repository.linkTokenExists(token)) {
                continue;
            }
            try {
                long id = repository.insertLink(
                        program.id(), partner.id(), eventType.id(), token,
                        destination, campaign, priority);
                inserted = new LinkRow(
                        id, program.id(), partner.id(), partner.name(),
                        eventType.id(), eventType.name(), token,
                        destination, campaign, priority, true, clock.instant());
            } catch (DuplicateKeyException duplicate) {
                // Token collision with a concurrent insert; try another token.
            }
        }
        if (inserted == null) {
            throw new IllegalStateException("Could not allocate a unique tracking link token");
        }
        return toLinkView(inserted, program.slug());
    }

    private LinkView toLinkView(LinkRow row, String programSlug) {
        String base = console.baseUrl();
        String url = base + "/c/" + row.token();
        return new LinkView(
                row.id(), row.programId(), row.partnerId(), row.partnerName(),
                row.eventTypeId(), row.eventTypeName(), row.token(),
                row.destinationUrl(), row.campaign(), row.priority(), row.active(),
                url, tagSnippet(base, programSlug, row.eventTypeName()), row.createdAt());
    }

    static String tagSnippet(String base, String programSlug, String eventTypeName) {
        String script = """
                <script>
                (function(w,d,s,u){if(w.relay&&w.relay.v)return;var q=function(){(w.relay.q=w.relay.q||[]).push(arguments)};q.v=1;w.relay=q;var e=d.createElement(s);e.async=1;e.setAttribute('data-program','%s');e.setAttribute('data-event-type','%s');e.src=u;d.head.appendChild(e)})(window,document,'script','%s/tag.js');
                </script>
                """.formatted(
                jsString(programSlug),
                jsString(eventTypeName),
                jsString(base));
        return script.trim();
    }

    private static String jsString(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("</", "<\\/")
                .replace("\r", " ")
                .replace("\n", " ");
    }

    // --- validation helpers ----------------------------------------------

    private long requireProgram(String slug) {
        return lookup.findProgramIdBySlug(slug.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new NotFoundException("Unknown program '" + slug + "'"));
    }

    private static void requireValidPayout(BigDecimal payout, PayoutType type) {
        if (payout == null || payout.signum() < 0) {
            throw new InvalidRequestException("Payout must be zero or more");
        }
        if (type == PayoutType.PERCENT && payout.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new InvalidRequestException("A percentage payout must be between 0 and 100");
        }
    }

    private static String requireCurrency(String code) {
        String normalized = code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
        try {
            Currency.getInstance(normalized);
        } catch (IllegalArgumentException unknown) {
            throw new InvalidRequestException("Unknown currency '" + code + "'");
        }
        if (normalized.length() != 3) {
            throw new InvalidRequestException("Unknown currency '" + code + "'");
        }
        return normalized;
    }

    private static String requireHostname(String value, String field) {
        String normalized = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        if (!normalized.matches("[a-z0-9]([a-z0-9.-]*[a-z0-9])?")
                || normalized.contains("..")) {
            throw new InvalidRequestException(
                    field + " must be a hostname without a scheme or path");
        }
        return normalized;
    }

    private static String requireDestination(String value) {
        String destination = value == null ? "" : value.trim();
        try {
            URI uri = URI.create(destination);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!(scheme.equals("http") || scheme.equals("https")) || uri.getHost() == null) {
                throw new InvalidRequestException(
                        "destinationUrl must be an absolute http or https URL");
            }
        } catch (IllegalArgumentException invalid) {
            throw new InvalidRequestException(
                    "destinationUrl must be an absolute http or https URL");
        }
        return destination;
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String slugify(String name) {
        String slug = name.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        return slug.isEmpty() ? "partner" : slug;
    }

    private String newToken() {
        StringBuilder token = new StringBuilder(TOKEN_LENGTH);
        for (int i = 0; i < TOKEN_LENGTH; i++) {
            token.append(TOKEN_ALPHABET.charAt(random.nextInt(TOKEN_ALPHABET.length())));
        }
        return token.toString();
    }

    // --- request and response shapes -------------------------------------

    public record ProgramCreateRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Pattern(regexp = "[a-z0-9][a-z0-9-]{1,59}",
                    message = "must be lowercase letters, digits and hyphens") String slug,
            @NotBlank @Size(max = 190) String trackingDomain,
            @NotBlank @Size(max = 190) String siteDomain,
            @NotNull @Min(1) @Max(365) Integer referralWindowDays,
            @NotNull CreditPolicy defaultCreditPolicy,
            @NotBlank @Pattern(regexp = "[A-Z]{3}",
                    message = "must be a three-letter upper-case currency code") String currencyCode) {
    }

    public record ProgramUpdateRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 190) String trackingDomain,
            @NotBlank @Size(max = 190) String siteDomain,
            @NotNull @Min(1) @Max(365) Integer referralWindowDays,
            @NotNull CreditPolicy defaultCreditPolicy) {
    }

    public record ProgramView(
            long id, String name, String slug, String trackingDomain, String siteDomain,
            int referralWindowDays, CreditPolicy defaultCreditPolicy, String currencyCode) {
        static ProgramView from(ProgramRow row) {
            return new ProgramView(
                    row.id(), row.name(), row.slug(), row.trackingDomain(), row.siteDomain(),
                    row.referralWindowDays(), row.policy(), row.currencyCode());
        }
    }

    public record PartnerCreateRequest(
            @NotNull Long programId,
            @NotBlank @Size(max = 120) String name,
            PartnerStatus status) {
    }

    public record PartnerUpdateRequest(
            @NotBlank @Size(max = 120) String name,
            @NotNull PartnerStatus status) {
    }

    public record PartnerView(long id, long programId, String name, String slug, PartnerStatus status) {
        static PartnerView from(PartnerRow row) {
            return new PartnerView(
                    row.id(), row.programId(), row.name(), row.slug(), row.status());
        }
    }

    public record EventTypeCreateRequest(
            @NotNull Long programId,
            @NotBlank @Size(max = 80) String name,
            @NotNull EventKind kind,
            @NotNull @DecimalMin("0.00") @Digits(integer = 14, fraction = 4) BigDecimal defaultPayout,
            @NotNull PayoutType payoutType) {
    }

    public record EventTypeUpdateRequest(
            @NotBlank @Size(max = 80) String name,
            @NotNull EventKind kind,
            @NotNull @DecimalMin("0.00") @Digits(integer = 14, fraction = 4) BigDecimal defaultPayout,
            @NotNull PayoutType payoutType) {
    }

    public record EventTypeView(
            long id, long programId, String name, EventKind kind, BigDecimal defaultPayout,
            PayoutType payoutType, String payoutCurrency) {
        static EventTypeView from(EventTypeRow row) {
            return new EventTypeView(
                    row.id(), row.programId(), row.name(), row.kind(),
                    row.defaultPayout(), row.payoutType(), row.payoutCurrency());
        }
    }

    public record LinkCreateRequest(
            @NotNull Long programId,
            @NotNull Long partnerId,
            @NotNull Long eventTypeId,
            @NotBlank @Size(max = 2048) String destinationUrl,
            @Size(max = 120) String campaign,
            @Min(0) @Max(100_000) Integer priority) {
    }

    public record LinkView(
            long id, long programId, long partnerId, String partnerName,
            long eventTypeId, String eventTypeName, String token, String destinationUrl,
            String campaign, int priority, boolean active, String url, String tagSnippet,
            Instant createdAt) {
    }
}
