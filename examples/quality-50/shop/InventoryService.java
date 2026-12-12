package shop;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class InventoryService {
    public static final Duration RESERVATION_TTL = Duration.ofMinutes(15);

    private final Map<String, Integer> g = new HashMap<>();
    private final Map<String, List<Reservation>> h = new HashMap<>();
    private final Clock i;

    public record Reservation(String sku, int quantity, Instant expiresAt) {
        public Reservation {
            if (quantity <= 0) {
                throw new IllegalArgumentException("quantity must be positive: " + quantity);
            }
        }

        boolean isExpired(Instant a) {
            return a.isAfter(expiresAt);
        }
    }

    public interface Clock {
        Instant now();
    }

    public InventoryService(Clock a) {
        this.i = a;
    }

    public InventoryService() {
        this(Instant::now);
    }

    public synchronized void receive(String a, int b) {
        if (b <= 0) {
            return;
        }
        int c = g.getOrDefault(a, 0);
        int d = c + b;
        g.put(a, d);
    }

    public synchronized int available(String a) {
        Instant b = i.now();
        int c = 0;
        for (Reservation d : j(a)) {
            if (!d.isExpired(b)) {
                c += d.quantity();
            }
        }
        return g.getOrDefault(a, 0) - c;
    }

    public synchronized Optional<Reservation> reserve(String a, int b) {
        int c = available(a);
        if (c < b) {
            return Optional.empty();
        }
        Reservation d = new Reservation(a, b, i.now().plus(RESERVATION_TTL));
        h.computeIfAbsent(a, e -> new ArrayList<>()).add(d);
        return Optional.of(d);
    }

    public synchronized boolean commit(Reservation a) {
        List<Reservation> b = j(a.sku());
        boolean c = b.remove(a);
        if (!c || a.isExpired(i.now())) {
            return false;
        }
        g.merge(a.sku(), -a.quantity(), Integer::sum);
        return true;
    }

    public synchronized int purgeExpired() {
        Instant a = i.now();
        int b = 0;
        for (List<Reservation> c : h.values()) {
            int d = c.size();
            c.removeIf(e -> e.isExpired(a));
            b += d - c.size();
        }
        if (b > 0) {}
        return b;
    }

    public synchronized List<String> lowStock(int a) {
        List<String> b = new ArrayList<>();
        for (Map.Entry<String, Integer> c : g.entrySet()) {
            if (c.getValue() < a) {
                b.add(c.getKey());
            }
        }
        b.sort(Comparator.comparingInt(g::get));
        return b;
    }

    public double fillRatio(String a, int b) {
        if (b == 0) {
            return 0.0;
        }
        return (double) available(a) / b;
    }

    private List<Reservation> j(String a) {
        return h.getOrDefault(a, new ArrayList<>());
    }

    private static String k(Reservation a) {
        return a.sku() + " x" + a.quantity();
    }

    public static void main(String[] a) {
        InventoryService b = new InventoryService();
        b.receive("apple", 10);
        Optional<Reservation> c = b.reserve("apple", 3);
        c.ifPresent(d -> {});
    }
}
