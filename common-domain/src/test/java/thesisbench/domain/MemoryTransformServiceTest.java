package thesisbench.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import thesisbench.contracts.MemoryTransformRecord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemoryTransformServiceTest {

    private final MemoryTransformService service = new MemoryTransformService();

    @Test
    void shouldProduceDeterministicResultForSameInput() {
        List<MemoryTransformRecord> records = sampleRecords();

        MemoryTransformResult first = service.transform(records, 3);
        MemoryTransformResult second = service.transform(records, 3);

        assertEquals(first, second);
    }

    @Test
    void shouldFilterInactiveAndNonPositiveAmountRecords() {
        MemoryTransformResult result = service.transform(sampleRecords(), 10);

        assertEquals(10, result.inputRecords());
        assertEquals(8, result.filteredRecords());
        assertEquals(2, result.droppedRecords());
    }

    @Test
    void shouldGroupAndAggregateCorrectly() {
        MemoryTransformResult result = service.transform(sampleRecords(), 10);

        assertEquals(4, result.distinctGroups());
        assertEquals(0, result.totalAmount().compareTo(new BigDecimal("1420.50")));
        assertEquals(40L, result.totalQuantity());
    }

    @Test
    void shouldSortTopGroupsDeterministically() {
        MemoryTransformResult result = service.transform(sampleRecords(), 2);

        assertEquals(2, result.topGroups().size());
        assertEquals("TOYS", result.topGroups().get(0).category());
        assertEquals("EU", result.topGroups().get(0).region());
        assertEquals("BOOKS", result.topGroups().get(1).category());
        assertEquals("US", result.topGroups().get(1).region());
    }

    @Test
    void shouldComputeLatestEventTimePerGroup() {
        MemoryTransformResult result = service.transform(sampleRecords(), 10);

        MemoryGroupSummary booksEu = result.topGroups().stream()
                .filter(group -> group.category().equals("BOOKS") && group.region().equals("EU"))
                .findFirst()
                .orElseThrow();

        assertNotNull(booksEu);
        assertEquals(Instant.parse("2026-03-04T10:15:30Z"), booksEu.latestEventTime());
        assertTrue(booksEu.latestEventTime().isAfter(Instant.parse("2026-03-03T10:15:30Z")));
    }

    private List<MemoryTransformRecord> sampleRecords() {
        return List.of(
                record(1L, "BOOKS", "EU", "120.50", 2, true, "2026-03-01T10:15:30Z"),
                record(2L, "BOOKS", "EU", "50.00", 1, true, "2026-03-02T10:15:30Z"),
                record(3L, "GAMES", "US", "300.00", 5, true, "2026-03-03T10:15:30Z"),
                record(4L, "GAMES", "US", "-1.00", 2, true, "2026-03-04T10:15:30Z"),
                record(5L, "BOOKS", "US", "200.00", 4, false, "2026-03-05T10:15:30Z"),
                record(6L, "BOOKS", "EU", "70.00", 3, true, "2026-03-04T10:15:30Z"),
                record(7L, "BOOKS", "US", "300.00", 6, true, "2026-03-05T10:15:30Z"),
                record(8L, "BOOKS", "US", "140.00", 2, true, "2026-03-06T10:15:30Z"),
                record(9L, "TOYS", "EU", "300.00", 1, true, "2026-03-07T10:15:30Z"),
                record(10L, "TOYS", "EU", "140.00", 20, true, "2026-03-06T10:15:30Z")
        );
    }

    private MemoryTransformRecord record(
            long id,
            String category,
            String region,
            String amount,
            int quantity,
            boolean active,
            String eventTime
    ) {
        return new MemoryTransformRecord(
                id,
                category,
                region,
                new BigDecimal(amount),
                quantity,
                active,
                Instant.parse(eventTime),
                List.of("promo", "online"),
                Map.of("channel", "mobile", "priority", "high")
        );
    }
}
