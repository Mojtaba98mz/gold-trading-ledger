package io.github.mojtaba98mz.ledger.trade;

import java.util.Optional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;

/**
 * {@code @Repository} matters here: it turns a unique-key violation on flush into Spring's
 * {@code DataIntegrityViolationException}, which is how a lost idempotency race is recognised.
 */
@Repository
public class LedgerTransactionRepository {

    @PersistenceContext
    private EntityManager em;

    /**
     * Inserts the transaction and its postings immediately. Flushing before any balance moves means a concurrent
     * request with the same idempotency key blocks on the unique index here, and fails once the winner commits.
     */
    public void insertNow(LedgerTransaction transaction) {
        em.persist(transaction);
        em.flush();
    }

    public Optional<LedgerTransaction> findByIdempotencyKey(String key) {
        return em.createQuery("select t from LedgerTransaction t where t.idempotencyKey = :key", LedgerTransaction.class)
                .setParameter("key", key)
                .getResultList().stream()
                .findFirst();
    }
}
