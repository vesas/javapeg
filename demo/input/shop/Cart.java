package shop;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

/** A shopping cart that keeps a running total. */
public class Cart {
    private static final Logger LOG = Logger.getLogger("cart");

    // Prices in cents, to avoid rounding errors.
    private final List<Integer> pricesInCents = new ArrayList<>();

    /** Adds an item. A negative price is a refund. */
    public void add(int priceInCents) {
        LOG.info("adding " + priceInCents);
        pricesInCents.add(priceInCents);
    }

    public int total() {
        int runningTotal = 0;
        for (int price : pricesInCents) {
            runningTotal += price;
        }
        return runningTotal;
    }

    @Override
    public String toString() {
        return pricesInCents.size() + " items, " + euros(total());
    }

    private static String euros(int cents) {
        return String.format("%d.%02d EUR", cents / 100, cents % 100);
    }

    private static boolean isRefund(int cents) { return cents < 0; }
}
