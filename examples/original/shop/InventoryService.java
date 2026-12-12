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

        boolean isExpired(Instant now) {
            return now.isAfter(expiresAt);
        }
    }

    /** Source of the current time, so tests can control it. */
    @FunctionalInterface
    public interface Clock {
        Instant now();
    }

    public InventoryService(Clock clock) {
        this.clock = clock;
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
    public synchronized void receive(String sku, int quantity) {
        if (quantity <= 0) {
            LOGGER.warning("Ignoring non-positive delivery for " + sku);
            return;
        }
        int previousStock = stockBySku.getOrDefault(sku, 0);
        int updatedStock = previousStock + quantity; // never negative here
        stockBySku.put(sku, updatedStock);
        LOGGER.log(Level.FINE, "Received {0} x {1}", new Object[] {quantity, sku});
    }

    /** Units that can still be reserved, after subtracting live reservations. */
    public synchronized int available(String sku) {
        Instant now = clock.now();
        int reservedUnits = 0;
        for (Reservation reservation : reservationsFor(sku)) {
            if (!reservation.isExpired(now)) {
                reservedUnits += reservation.quantity();
            }
        }
        return stockBySku.getOrDefault(sku, 0) - reservedUnits;
    }

    public synchronized Optional<Reservation> reserve(String sku, int quantity) {
        int availableUnits = available(sku);
        if (availableUnits < quantity) {
            LOGGER.info(() -> "Not enough " + sku + ": wanted " + quantity + ", have " + availableUnits);
            return Optional.empty();
        }
        Reservation reservation = new Reservation(sku, quantity, clock.now().plus(RESERVATION_TTL));
        reservationsBySku.computeIfAbsent(sku, key -> new ArrayList<>()).add(reservation);
        return Optional.of(reservation);
    }

    /** Turns a reservation into a sale. Returns false if it expired first. */
    public synchronized boolean commit(Reservation reservation) {
        List<Reservation> pending = reservationsFor(reservation.sku());
        boolean removed = pending.remove(reservation);
        if (!removed || reservation.isExpired(clock.now())) {
            System.err.println("Reservation lost: " + reservation);
            return false;
        }
        stockBySku.merge(reservation.sku(), -reservation.quantity(), Integer::sum);
        return true;
    }

    /** Drops expired reservations. Returns how many were dropped. */
    public synchronized int purgeExpired() {
        Instant now = clock.now();
        int purgedCount = 0;
        for (List<Reservation> list : reservationsBySku.values()) {
            int sizeBefore = list.size();
            list.removeIf(r -> r.isExpired(now));
            purgedCount += sizeBefore - list.size();
        }
        if (purgedCount > 0) LOGGER.fine("Purged " + purgedCount + " reservations");
        return purgedCount;
    }

    /** The products with the least stock first. */
    public synchronized List<String> lowStock(int threshold) {
        List<String> skus = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : stockBySku.entrySet()) {
            if (entry.getValue() < threshold) {
                skus.add(entry.getKey());
            }
        }
        skus.sort(Comparator.comparingInt(stockBySku::get));
        return skus;
    }

    public double fillRatio(String sku, int capacity) {
        if (capacity == 0) {
            return 0.0;
        }
        return (double) available(sku) / capacity;
    }

    private List<Reservation> reservationsFor(String sku) {
        return reservationsBySku.getOrDefault(sku, new ArrayList<>());
    }

    private static String describe(Reservation reservation) {
        // Old debug helper, kept for reference.
        return reservation.sku() + " x" + reservation.quantity();
    }

    public static void main(String[] args) {
        InventoryService service = new InventoryService();
        service.receive("apple", 10);
        Optional<Reservation> hold = service.reserve("apple", 3);
        hold.ifPresent(r -> System.out.println("Reserved " + r));
        System.out.println("Available: " + service.available("apple"));
    }
}
