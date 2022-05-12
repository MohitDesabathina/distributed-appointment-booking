package slots;

import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

record Slot(String provider, String local, String zone, String offset) {
    static final long SECONDS = 1800;

    static ZoneId check(String provider, String zone) {
        if (!"Avery".equals(provider) && !"Kai".equals(provider)) throw invalid();
        if (zone == null || zone.length() > 64) throw invalid();
        try {
            return ZoneId.of(zone);
        } catch (DateTimeException e) {
            throw invalid();
        }
    }

    String key() {
        var z = check(provider, zone);
        if (local == null || local.length() > 29 || offset == null || offset.length() > 9)
            throw invalid();
        try {
            var t = LocalDateTime.parse(local);
            var o = ZoneOffset.of(offset);
            var instant = t.toInstant(o);
            if (t.getYear() < 1 || t.getYear() > 9999 || !z.getRules().getValidOffsets(t).contains(o)
                    || instant.getNano() != 0 || instant.getEpochSecond() % SECONDS != 0) throw invalid();
            return provider + "@" + instant;
        } catch (DateTimeException e) {
            throw invalid();
        }
    }

    static long start(String key) {
        return Instant.parse(key.substring(key.indexOf('@') + 1)).getEpochSecond();
    }

    static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
}

record Day(String provider, String date, String zone) {
    List<String> keys() {
        var z = Slot.check(provider, zone);
        if (date == null || date.length() != 10) throw Slot.invalid();
        try {
            LocalDate d = LocalDate.parse(date);
            if (d.getYear() < 1) throw Slot.invalid();
            long from = d.atStartOfDay(z).toEpochSecond();
            long end = d.plusDays(1).atStartOfDay(z).toEpochSecond();
            // Step on the UTC timeline to skip gaps and include both occurrences of folded times.
            long first = Math.ceilDiv(from, Slot.SECONDS) * Slot.SECONDS;
            var keys = new ArrayList<String>();
            for (long t = first; t < end; t += Slot.SECONDS)
                keys.add(provider + "@" + Instant.ofEpochSecond(t));
            return keys;
        } catch (DateTimeException e) {
            throw Slot.invalid();
        }
    }
}

record Command(Slot slot, String actor, String action, String id, Long expectedVersion) {
    Command(Slot slot, String actor, String action, String id) {
        this(slot, actor, action, id, null);
    }

    String validatedKey() {
        if (slot == null || actor == null || !actor.matches("[A-Za-z]{1,24}")
                || id == null || !id.matches("[a-zA-Z0-9-]{1,48}")
                || action == null || !Set.of("hold","join","confirm","cancel").contains(action)
                || expectedVersion != null && expectedVersion < 0) throw Slot.invalid();
        return slot.key();
    }
}

record Receipt(String actor, String action, String result, long version) {}

// Existing inline receipts remain readable. New ones are written separately in the same transaction.
record State(long version, String owner, long until, List<String> queue, Map<String,Receipt> receipts) {
    private static final int MAX_WAITLIST = 128;
    private static final long HOLD_SECONDS = 120;

    State {
        queue = List.copyOf(queue);
        receipts = Map.copyOf(receipts);
    }

    static State empty() {
        return new State(0, null, 0, List.of(), Map.of());
    }

    State release(long now) {
        var pending = new ArrayList<>(queue);
        var next = pending.isEmpty() ? null : pending.removeFirst();
        return new State(version + 1, next, next == null ? 0 : now + HOLD_SECONDS, pending, receipts);
    }

    State current(long now, long start) {
        if (now >= start) {
            if (until == 0 && queue.isEmpty()) return this;
            // Never promote someone into a visit that has already begun.
            return new State(version + 1, until == 0 ? owner : null, 0, List.of(), receipts);
        }
        return until != 0 && until <= now ? release(now).cap(start) : this;
    }

    private State cap(long start) {
        return until > start ? new State(version, owner, start, queue, receipts) : this;
    }

    static ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT);
    }

    State change(Command c, long now, long start) {
        if (now >= start || c.expectedVersion() != null && c.expectedVersion() != version)
            throw conflict();
        String a = c.actor();
        boolean mine = a.equals(owner);
        var pending = new ArrayList<>(queue);
        State next = switch (c.action()) {
            case "hold" -> {
                if (owner != null) throw conflict();
                yield new State(version + 1, a, now + HOLD_SECONDS, pending, receipts);
            }
            case "join" -> {
                if (owner == null || mine || pending.contains(a)) throw conflict();
                if (pending.size() >= MAX_WAITLIST)
                    throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
                pending.add(a);
                yield new State(version + 1, owner, until, pending, receipts);
            }
            case "confirm" -> {
                if (!mine || until == 0) throw conflict();
                yield new State(version + 1, a, 0, pending, receipts);
            }
            case "cancel" -> {
                if (mine) yield release(now);
                if (!pending.remove(a)) throw conflict();
                yield new State(version + 1, owner, until, pending, receipts);
            }
            default -> throw Slot.invalid();
        };
        return next.cap(start);
    }
}
