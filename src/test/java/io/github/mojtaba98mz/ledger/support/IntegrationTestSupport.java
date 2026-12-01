package io.github.mojtaba98mz.ledger.support;

import java.math.BigDecimal;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.lifecycle.Startables;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "ledger.outbox.poll-interval-ms=200")
public abstract class IntegrationTestSupport {

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
    protected static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.8.0");

    static {
        Startables.deepStart(POSTGRES, KAFKA).join();
    }

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired
    protected JdbcClient jdbc;

    @BeforeEach
    void resetLedger() {
        jdbc.sql("TRUNCATE postings, ledger_transactions, outbox_events").update();
        jdbc.sql("DELETE FROM accounts WHERE type = 'CUSTOMER'").update();
        jdbc.sql("UPDATE accounts SET balance = 0").update();
    }

    protected Map<String, BigDecimal> balances(String customerId) {
        return jdbc.sql("SELECT asset, balance FROM accounts WHERE owner_id = :owner")
                .param("owner", customerId)
                .query((rs, rowNum) -> Map.entry(rs.getString("asset"), rs.getBigDecimal("balance")))
                .list()
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /** Every asset's postings sum to zero across the whole ledger. */
    protected int unbalancedAssets() {
        return jdbc.sql("""
                        SELECT count(*) FROM (
                            SELECT asset FROM postings GROUP BY asset HAVING sum(amount) <> 0
                        ) unbalanced
                        """)
                .query(Integer.class)
                .single();
    }

    /** Every account's balance equals the sum of its postings. */
    protected int accountsOutOfSyncWithPostings() {
        return jdbc.sql("""
                        SELECT count(*)
                          FROM accounts a
                          LEFT JOIN (SELECT account_id, sum(amount) AS total FROM postings GROUP BY account_id) p
                            ON p.account_id = a.id
                         WHERE a.balance <> coalesce(p.total, 0)
                        """)
                .query(Integer.class)
                .single();
    }

    protected int count(String sql) {
        return jdbc.sql(sql).query(Integer.class).single();
    }
}
