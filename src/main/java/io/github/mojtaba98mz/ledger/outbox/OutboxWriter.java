package io.github.mojtaba98mz.ledger.outbox;

import java.time.Clock;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records an event in the same database transaction as the business change it describes.
 *
 * <p>Publishing to Kafka directly from the business transaction is a dual write: the database can commit while the
 * broker call fails (event lost) or the broker can accept while the database rolls back (event for something that
 * never happened). Writing to the outbox table instead makes the event exactly as durable as the change itself;
 * {@link OutboxRelay} delivers it afterwards.
 */
@Component
public class OutboxWriter {

    @PersistenceContext
    private EntityManager em;

    private final ObjectMapper objectMapper;
    private final Clock clock;

    public OutboxWriter(ObjectMapper objectMapper, Clock clock) {
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void append(String aggregateId, String eventType, Object payload) {
        try {
            em.persist(new OutboxEvent(aggregateId, eventType, objectMapper.writeValueAsString(payload),
                    clock.instant()));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize " + eventType, e);
        }
    }
}
