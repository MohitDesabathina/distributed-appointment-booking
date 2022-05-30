package slots;

import java.time.Clock;
import java.util.*;
import java.util.concurrent.locks.LockSupport;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.*;
import tools.jackson.databind.json.JsonMapper;

class Store {
    private static final String TABLE = "Bookings";
    private static final int ATTEMPTS = 12;
    private final DynamoDbClient db;
    private final Clock clock;
    private final JsonMapper json = JsonMapper.builder().build();

    Store(DynamoDbClient db, Clock clock) {
        this.db = db;
        this.clock = clock;
        try {
            db.createTable(b -> b.tableName(TABLE).billingMode(BillingMode.PAY_PER_REQUEST)
                .attributeDefinitions(AttributeDefinition.builder().attributeName("pk")
                    .attributeType(ScalarAttributeType.S).build())
                .keySchema(KeySchemaElement.builder().attributeName("pk").keyType(KeyType.HASH).build()));
        } catch (ResourceInUseException exists) {
            db.describeTable(b -> b.tableName(TABLE));
        }
    }

    private static Map<String,AttributeValue> pk(String key) {
        return Map.of("pk", AttributeValue.fromS(key));
    }

    private <T> T load(String key, Class<T> type, T absent) {
        var record = db.getItem(b -> b.tableName(TABLE).consistentRead(true).key(pk(key))).item();
        return record.isEmpty() ? absent : json.readValue(record.get("payload").s(), type);
    }

    private Map<String, AttributeValue> item(String key, long revision, Object value) {
        return Map.of("pk", AttributeValue.fromS(key), "rev", AttributeValue.fromN(Long.toString(revision)),
                "payload", AttributeValue.fromS(json.writeValueAsString(value)));
    }

    private Put write(String key, long expected, State next) {
        var put = Put.builder().tableName(TABLE).item(item(key, next.version(), next));
        if (expected == 0) put.conditionExpression("attribute_not_exists(pk)");
        else put.conditionExpression("rev = :old")
                .expressionAttributeValues(Map.of(":old", AttributeValue.fromN(Long.toString(expected))));
        return put.build();
    }

    // Expiration is a standalone state transition with no client request ID.
    boolean save(String key, long expected, State next) {
        var write = write(key, expected, next);
        try {
            db.putItem(b -> b.tableName(TABLE).item(write.item()).conditionExpression(write.conditionExpression())
                    .expressionAttributeValues(write.expressionAttributeValues()));
            return true;
        } catch (ConditionalCheckFailedException race) {
            return false;
        }
    }

    private boolean commit(String key, State previous, State next, String receiptKey, Receipt receipt) {
        var stateWrite = write(key, previous.version(), next);
        var receiptWrite = Put.builder().tableName(TABLE).conditionExpression("attribute_not_exists(pk)")
                .item(item(receiptKey, next.version(), receipt)).build();
        try {
            db.transactWriteItems(b -> b.transactItems(
                    TransactWriteItem.builder().put(stateWrite).build(),
                    TransactWriteItem.builder().put(receiptWrite).build()));
            return true;
        } catch (TransactionCanceledException ex) {
            // Retry only stale versions, duplicate request IDs, or overlapping transactions.
            var codes = ex.cancellationReasons().stream().map(CancellationReason::code)
                    .filter(code -> !"None".equals(code)).toList();
            if (codes.isEmpty() || !Set.of("ConditionalCheckFailed", "TransactionConflict").containsAll(codes))
                throw ex;
            return false;
        }
    }

    private static ResponseStatusException busy() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
    }

    private static void backoff(int attempt) {
        if (attempt > 0) LockSupport.parkNanos(100_000L << Math.min(attempt, 6));
        if (Thread.currentThread().isInterrupted()) throw busy();
    }

    private long now() { return clock.instant().getEpochSecond(); }

    State read(String key) {
        long start = Slot.start(key);
        for (int i = 0; i < ATTEMPTS; i++) {
            backoff(i);
            State previous = load(key, State.class, State.empty());
            State next = previous.current(now(), start);
            if (previous == next || save(key, previous.version(), next)) return next;
        }
        throw busy();
    }

    View view(String key) {
        return View.of(key, read(key), now() >= Slot.start(key));
    }

    // A calendar is an advisory window. Each mutation checks its own slot's revision.
    List<View> day(Day day) {
        var keys = day.keys();
        if (keys.isEmpty()) return List.of();
        var batch = KeysAndAttributes.builder().keys(keys.stream().map(Store::pk).toList())
                .consistentRead(true).build();
        var states = new HashMap<String, State>();
        Map<String, KeysAndAttributes> pending = Map.of(TABLE, batch);
        for (int i = 0; i < ATTEMPTS && !pending.isEmpty(); i++) {
            backoff(i);
            var result = db.batchGetItem(BatchGetItemRequest.builder().requestItems(pending).build());
            for (var row : result.responses().getOrDefault(TABLE, List.of())) {
                states.put(row.get("pk").s(), json.readValue(row.get("payload").s(), State.class));
            }
            pending = result.unprocessedKeys();
        }
        if (!pending.isEmpty()) throw busy();
        long at = now();
        var views = new ArrayList<View>(keys.size());
        for (String key : keys) {
            State previous = states.getOrDefault(key, State.empty());
            long start = Slot.start(key);
            State current = previous.current(at, start);
            if (current != previous && !save(key, previous.version(), current)) {
                views.add(view(key));
            } else {
                views.add(View.of(key, current, at >= start));
            }
        }
        return views;
    }

    Receipt act(Command c) {
        String key = c.validatedKey();
        String receiptKey = "receipt/" + key + "/" + c.id();
        long start = Slot.start(key);
        for (int i = 0; i < ATTEMPTS; i++) {
            backoff(i);
            State state = read(key);
            Receipt prior = state.receipts().get(c.id());
            if (prior == null) prior = load(receiptKey, Receipt.class, null);
            if (prior != null) {
                if (!prior.actor().equals(c.actor()) || !prior.action().equals(c.action())) throw State.conflict();
                return prior;
            }
            long at = now();
            if (state.current(at, start) != state) continue;
            State next = state.change(c, at, start);
            var receipt = new Receipt(c.actor(), c.action(), "accepted", next.version());
            if (commit(key, state, next, receiptKey, receipt)) return receipt;
        }
        throw busy();
    }
}
