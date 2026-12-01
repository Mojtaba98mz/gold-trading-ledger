package io.github.mojtaba98mz.ledger.trade;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.github.mojtaba98mz.ledger.account.Asset;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

/**
 * A balanced set of postings: for every asset, the postings sum to exactly zero.
 * Money and gold are only ever moved between accounts, never created or destroyed.
 */
@Entity
@Table(name = "ledger_transactions")
public class LedgerTransaction {

    @Id
    private UUID id;

    @Column(name = "idempotency_key", nullable = false, unique = true)
    private String idempotencyKey;

    @Column(name = "request_hash", nullable = false)
    private String requestHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionType type;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @OneToMany(mappedBy = "transaction", cascade = CascadeType.PERSIST)
    private List<Posting> postings = new ArrayList<>();

    protected LedgerTransaction() {
    }

    LedgerTransaction(String idempotencyKey, String requestHash, TransactionType type, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.type = type;
        this.createdAt = createdAt;
    }

    LedgerTransaction post(UUID accountId, Asset asset, BigDecimal amount) {
        postings.add(new Posting(this, accountId, asset, amount));
        return this;
    }

    /** Rejects any transaction that would create or destroy value. */
    void assertBalanced() {
        Map<Asset, BigDecimal> totals = new EnumMap<>(Asset.class);
        for (Posting posting : postings) {
            totals.merge(posting.getAsset(), posting.getAmount(), BigDecimal::add);
        }
        totals.forEach((asset, total) -> {
            if (total.signum() != 0) {
                throw new IllegalStateException("Unbalanced " + type + " transaction: " + asset + " sums to " + total);
            }
        });
    }

    public UUID getId() {
        return id;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public TransactionType getType() {
        return type;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public List<Posting> getPostings() {
        return List.copyOf(postings);
    }
}
