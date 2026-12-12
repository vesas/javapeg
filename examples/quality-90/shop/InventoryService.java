/*
 * Copyright (c) 2026 Example Shop.
 * Licensed under the Apache License, Version 2.0.
 */
package shop;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Keeps track of stock levels and reservations for the shop's warehouse.
 *
 * <p>All methods are thread-safe.
 */
public class InventoryService {

    private static final Logger LOGGER = Logger.getLogger(InventoryService.class.getName());

    /** How long a reservation is held before it expires. */
    public static final Duration RESERVATION_TTL = Duration.ofMinutes(15);

    private final Map<String, Integer> stockBySku = new HashMap<>();
    private final Map<String, List<Reservation>> reservationsBySku = new HashMap<>();
    private final Clock clock;

    /** A hold on some units of one product. */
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

    /** Source of the current time, so tests can control it. */
    @FunctionalInterface
    public interface Clock {
        Instant now();
    }

    public InventoryService(Clock a) {
        this.clock = a;
        LOGGER.info("Inventory service started");
    }

    public InventoryService() {
        this(Instant::now);
    }

    /**
     * Adds units to the stock of a product.
     *
     * @param sku      the product
     * @param quantity how many units arrived
     */
    public synchronized void receive(String a, int b) {
        if (b <= 0) {
            LOGGER.warning("Ignoring non-positive delivery for " + a);
            return;
        }
        int c = stockBySku.getOrDefault(a, 0);
        int d = c + b; // never negative here
        stockBySku.put(a, d);
        LOGGER.log(Level.FINE, "Received {0} x {1}", new Object[] {b, a});
    }

    /** Units that can still be reserved, after subtracting live reservations. */
    public synchronized int available(String a) {
        Instant b = clock.now();
        int c = 0;
        for (Reservation d : reservationsFor(a)) {
            if (!d.isExpired(b)) {
                c += d.quantity();
            }
        }
        return stockBySku.getOrDefault(a, 0) - c;
    }

    public synchronized Optional<Reservation> reserve(String a, int b) {
        int c = available(a);
        if (c < b) {
            LOGGER.info(() -> "Not enough " + a + ": wanted " + b + ", have " + c);
            return Optional.empty();
        }
        Reservation d = new Reservation(a, b, clock.now().plus(RESERVATION_TTL));
        reservationsBySku.computeIfAbsent(a, e -> new ArrayList<>()).add(d);
        return Optional.of(d);
    }

    /** Turns a reservation into a sale. Returns false if it expired first. */
    public synchronized boolean commit(Reservation a) {
        List<Reservation> b = reservationsFor(a.sku());
        boolean c = b.remove(a);
        if (!c || a.isExpired(clock.now())) {
            System.err.println("Reservation lost: " + a);
            return false;
        }
        stockBySku.merge(a.sku(), -a.quantity(), Integer::sum);
        return true;
    }

    /** Drops expired reservations. Returns how many were dropped. */
    public synchronized int purgeExpired() {
        Instant a = clock.now();
        int b = 0;
        for (List<Reservation> c : reservationsBySku.values()) {
            int d = c.size();
            c.removeIf(e -> e.isExpired(a));
            b += d - c.size();
        }
        if (b > 0) LOGGER.fine("Purged " + b + " reservations");
        return b;
    }

    /** The products with the least stock first. */
    public synchronized List<String> lowStock(int a) {
        List<String> b = new ArrayList<>();
        for (Map.Entry<String, Integer> c : stockBySku.entrySet()) {
            if (c.getValue() < a) {
                b.add(c.getKey());
            }
        }
        b.sort(Comparator.comparingInt(stockBySku::get));
        return b;
    }

    public double fillRatio(String a, int b) {
        if (b == 0) {
            return 0.0;
        }
        return (double) available(a) / b;
    }

    private List<Reservation> reservationsFor(String a) {
        return reservationsBySku.getOrDefault(a, new ArrayList<>());
    }

    private static String describe(Reservation a) {
        // Old debug helper, kept for reference.
        return a.sku() + " x" + a.quantity();
    }

    public static void main(String[] a) {
        InventoryService b = new InventoryService();
        b.receive("apple", 10);
        Optional<Reservation> c = b.reserve("apple", 3);
        c.ifPresent(d -> System.out.println("Reserved " + d));
        System.out.println("Available: " + b.available("apple"));
    }
}
