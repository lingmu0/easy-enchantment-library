package net.xuwu.enchantmentlibrary.menu;

import java.util.List;

public final class FeePaymentTest {
    public static void main(String[] args) {
        int[] matchingItems = {2, 0, 4, 8};
        var both = FeePayment.plan(3, 5, 3, 3, slot -> matchingItems[slot]).orElseThrow();
        check(both.experienceLevels() == 3 && both.items().equals(List.of(
                new FeePayment.ItemDebit(0, 2), new FeePayment.ItemDebit(2, 3))), "mixed fee across stacks");
        check(FeePayment.plan(4, 5, 3, 3, slot -> matchingItems[slot]).isEmpty(), "short on experience");
        check(FeePayment.plan(3, 7, 3, 3, slot -> matchingItems[slot]).isEmpty(), "short on items outside eligible slots");

        var xpOnly = FeePayment.plan(2, 0, 3, 3, slot -> {
            throw new AssertionError("XP-only cost should not scan inventory");
        }).orElseThrow();
        check(xpOnly.experienceLevels() == 2 && xpOnly.items().isEmpty(), "experience only");
        var itemsOnly = FeePayment.plan(0, 6, 0, 3, slot -> matchingItems[slot]).orElseThrow();
        check(itemsOnly.experienceLevels() == 0 && itemsOnly.items().size() == 2, "items only");
        var free = FeePayment.plan(0, 0, 0, 0, slot -> 0).orElseThrow();
        check(free.experienceLevels() == 0 && free.items().isEmpty(), "free operation");
        System.out.println("Passed library fee checks: free, item-only, experience-only, mixed fees, and insufficient funds.");
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
