package io.github.mojtaba98mz.ledger.outbox;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Publishes outbox rows to Kafka, at least once.
 *
 * <p>{@code FOR UPDATE SKIP LOCKED} lets every instance run the relay: each one claims a disjoint batch instead of
 * all of them sending the same rows. A row is marked published only after the broker acknowledged it; a crash in
 * between means it is sent again, so consumers deduplicate on the {@code event-id} header.
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final JdbcClient jdbc;
    private final TransactionTemplate transactions;
    private final KafkaTemplate<String, String> kafka;
    private final String topic;
    private final int batchSize;

    public OutboxRelay(JdbcClient jdbc, TransactionTemplate transactions, KafkaTemplate<String, String> kafka,
                       @Value("${ledger.outbox.topic}") String topic,
                       @Value("${ledger.outbox.batch-size:100}") int batchSize) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.kafka = kafka;
        this.topic = topic;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${ledger.outbox.poll-interval-ms:500}")
    public void publishPending() {
        try {
            Integer published = transactions.execute(status -> publishBatch());
            if (published != null && published > 0) {
                log.debug("Published {} outbox events", published);
            }
        } catch (RuntimeException e) {
            // The batch rolled back and stays unpublished; the next run retries it.
            log.warn("Outbox relay failed, will retry: {}", e.toString());
        }
    }

    private int publishBatch() {
        List<PendingEvent> batch = jdbc.sql("""
                        SELECT id, aggregate_id, event_type, payload
                          FROM outbox_events
                         WHERE published_at IS NULL
                         ORDER BY created_at
                         LIMIT :limit
                           FOR UPDATE SKIP LOCKED
                        """)
                .param("limit", batchSize)
                .query((rs, rowNum) -> new PendingEvent(
                        rs.getObject("id", UUID.class),
                        rs.getString("aggregate_id"),
                        rs.getString("event_type"),
                        rs.getString("payload")))
                .list();

        for (PendingEvent event : batch) {
            send(event);
            jdbc.sql("UPDATE outbox_events SET published_at = now() WHERE id = :id")
                    .param("id", event.id())
                    .update();
        }
        return batch.size();
    }

    private void send(PendingEvent event) {
        // Keyed by customer: all events of one customer land on one partition, in order.
        ProducerRecord<String, String> record = new ProducerRecord<>(topic, event.aggregateId(), event.payload());
        record.headers().add("event-id", event.id().toString().getBytes(StandardCharsets.UTF_8));
        record.headers().add("event-type", event.eventType().getBytes(StandardCharsets.UTF_8));
        try {
            kafka.send(record).get(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while publishing " + event.id(), e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Could not publish " + event.id(), e);
        }
    }

    private record PendingEvent(UUID id, String aggregateId, String eventType, String payload) {
    }
}
