package shop;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public class InventoryService {
    public static final Duration RESERVATION_TTL = Duration.ofMinutes(15);

    public record Reservation(String sku, int quantity, Instant expiresAt) {
        public Reservation {}

        boolean isExpired(Instant a) {
            return false;
        }
    }

    public interface Clock {
        Instant now();
    }

    public InventoryService(Clock a) {}

    public InventoryService() {
        this(Instant::now);
    }

    public synchronized void receive(String a, int b) {}

    public synchronized int available(String a) {
        return 0;
    }

    public synchronized Optional<Reservation> reserve(String a, int b) {
        return null;
    }

    public synchronized boolean commit(Reservation a) {
        return false;
    }

    public synchronized int purgeExpired() {
        return 0;
    }

    public synchronized List<String> lowStock(int a) {
        return null;
    }

    public double fillRatio(String a, int b) {
        return 0;
    }

    public static void main(String[] a) {}
}
