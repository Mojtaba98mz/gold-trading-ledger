package io.github.mojtaba98mz.ledger.account;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;

@Repository
public class AccountRepository {

    public static final String HOUSE = "HOUSE";

    @PersistenceContext
    private EntityManager em;

    /** Opens the customer's EUR and XAU accounts if they do not exist yet. Safe to call concurrently. */
    public void ensureCustomerAccounts(String customerId) {
        for (Asset asset : Asset.values()) {
            em.createNativeQuery("""
                            INSERT INTO accounts (id, owner_id, asset, type, balance)
                            VALUES (:id, :owner, :asset, 'CUSTOMER', 0)
                            ON CONFLICT (owner_id, asset) DO NOTHING
                            """)
                    .setParameter("id", UUID.randomUUID())
                    .setParameter("owner", customerId)
                    .setParameter("asset", asset.name())
                    .executeUpdate();
        }
    }

    public Optional<UUID> findId(String ownerId, Asset asset) {
        return em.createQuery("select a.id from Account a where a.ownerId = :owner and a.asset = :asset", UUID.class)
                .setParameter("owner", ownerId)
                .setParameter("asset", asset)
                .getResultList().stream()
                .findFirst();
    }

    public List<Account> findByOwner(String ownerId) {
        return em.createQuery("select a from Account a where a.ownerId = :owner order by a.asset", Account.class)
                .setParameter("owner", ownerId)
                .getResultList();
    }

    /**
     * Adds {@code delta} to the balance in one statement, refusing to take a customer below zero.
     *
     * <p>This is a read-modify-write done by the database: no lost updates, no version column, no retry loop.
     * The row stays locked until commit, so concurrent trades on the same account queue up instead of
     * failing - which matters for the house accounts, which take part in every single trade.
     *
     * @return {@code false} if the guard rejected the change (insufficient balance)
     */
    public boolean applyDelta(UUID accountId, BigDecimal delta) {
        return em.createNativeQuery("""
                        UPDATE accounts
                           SET balance = balance + :delta
                         WHERE id = :id
                           AND (type = 'HOUSE' OR balance + :delta >= 0)
                        """)
                .setParameter("delta", delta)
                .setParameter("id", accountId)
                .executeUpdate() == 1;
    }
}
