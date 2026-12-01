package io.github.mojtaba98mz.ledger.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.github.mojtaba98mz.ledger.support.IntegrationTestSupport;
import io.github.mojtaba98mz.ledger.trade.DepositCommand;
import io.github.mojtaba98mz.ledger.trade.TradeCommand;
import io.github.mojtaba98mz.ledger.trade.TradeSide;
import io.github.mojtaba98mz.ledger.trade.TradingFacade;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

class OutboxIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private TradingFacade trading;

    @Value("${ledger.outbox.topic}")
    private String topic;

    @Test
    void committedChangesArePublishedInOrderWithAnEventId() {
        String customer = "cust-" + UUID.randomUUID();
        trading.deposit(new DepositCommand("dep-" + customer, customer, new BigDecimal("500.00")));
        trading.trade(new TradeCommand("buy-" + customer, customer, TradeSide.BUY,
                new BigDecimal("1"), new BigDecimal("80.00")));

        List<ConsumerRecord<String, String>> received = consume(customer, 2);

        assertThat(received).extracting(r -> header(r, "event-type")).containsExactly("FundsDeposited", "GoldTraded");
        assertThat(received).allSatisfy(r -> assertThat(header(r, "event-id")).isNotBlank());
        assertThat(received.get(1).value()).contains("\"side\":\"BUY\"");

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(count("SELECT count(*) FROM outbox_events WHERE published_at IS NULL")).isZero());
    }

    private List<ConsumerRecord<String, String>> consume(String key, int expected) {
        Map<String, Object> config = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        List<ConsumerRecord<String, String>> received = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(config)) {
            consumer.subscribe(List.of(topic));
            await().atMost(Duration.ofSeconds(30)).until(() -> {
                consumer.poll(Duration.ofMillis(250)).forEach(r -> {
                    if (key.equals(r.key())) {
                        received.add(r);
                    }
                });
                return received.size() >= expected;
            });
        }
        return received;
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        return new String(record.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }
}
