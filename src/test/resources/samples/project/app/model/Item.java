package app.model;

import java.util.Objects;

/** A thing for sale. Prices are in cents to avoid rounding errors. */
public final class Item {

    public static final String CURRENCY = "EUR";

    private final String name;
    private final int priceCents;

    public Item(String name, int priceCents) {
        this.name = Objects.requireNonNull(name);
        this.priceCents = priceCents;
    }

    public String name() {
        return name;
    }

    public int priceCents() {
        return priceCents;
    }

    /** Formats cents as "4.50 EUR". */
    public static String format(int cents) {
        int whole = cents / 100;
        int fraction = cents % 100;
        return whole + "." + (fraction < 10 ? "0" : "") + fraction + " " + CURRENCY;
    }
}
