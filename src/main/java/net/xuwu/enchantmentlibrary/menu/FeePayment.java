package net.xuwu.enchantmentlibrary.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.IntUnaryOperator;

/** Calculates all debits before the server changes either the library or the player. */
public record FeePayment(int experienceLevels, List<ItemDebit> items) {
    public record ItemDebit(int slot, int amount) {}

    public static Optional<FeePayment> plan(int experienceLevels, int itemCount, int availableLevels,
            int slotCount, IntUnaryOperator matchingItemCount) {
        if (experienceLevels > availableLevels) return Optional.empty();

        List<ItemDebit> debits = new ArrayList<>();
        int remaining = itemCount;
        for (int slot = 0; slot < slotCount && remaining > 0; slot++) {
            int count = Math.min(remaining, matchingItemCount.applyAsInt(slot));
            if (count > 0) {
                debits.add(new ItemDebit(slot, count));
                remaining -= count;
            }
        }
        if (remaining > 0) return Optional.empty();
        return Optional.of(new FeePayment(experienceLevels, List.copyOf(debits)));
    }
}
