package app;

import app.model.Item;
import app.util.Strings;

import java.util.List;

/** Prints a small price list. */
public class Main {

    public static void main(String[] args) {
        List<Item> items = List.of(new Item("tea", 450), new Item("coffee", 390));
        int totalCents = 0;
        for (Item item : items) {
            totalCents += item.priceCents();
            // Pad names so the prices line up.
            System.out.println(Strings.padRight(item.name(), 10) + Item.format(item.priceCents()));
        }
        System.out.println("total " + Item.format(totalCents));
    }
}
