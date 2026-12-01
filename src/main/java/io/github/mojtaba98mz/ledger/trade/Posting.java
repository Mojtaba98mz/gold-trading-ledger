package io.github.mojtaba98mz.ledger.trade;

import java.math.BigDecimal;
import java.util.UUID;

import io.github.mojtaba98mz.ledger.account.Asset;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One leg of a ledger transaction: a signed amount of one asset on one account. */
@Entity
@Table(name = "postings")
public class Posting {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transaction_id", nullable = false)
    private LedgerTransaction transaction;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Asset asset;

    @Column(nullable = false, precision = 24, scale = 8)
    private BigDecimal amount;

    protected Posting() {
    }

    Posting(LedgerTransaction transaction, UUID accountId, Asset asset, BigDecimal amount) {
        if (amount.signum() == 0) {
            throw new IllegalArgumentException("A posting must move a non-zero amount");
        }
        this.id = UUID.randomUUID();
        this.transaction = transaction;
        this.accountId = accountId;
        this.asset = asset;
        this.amount = amount;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public Asset getAsset() {
        return asset;
    }

    public BigDecimal getAmount() {
        return amount;
    }
}
