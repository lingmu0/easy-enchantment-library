package net.xuwu.enchantmentlibrary.menu;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/** Evaluates target-item compatibility and enchantment conflict rules for the library list. */
public final class EnchantmentFilter {
    public enum ConflictBehavior {
        NONE, GREY_OUT, HIDE
    }

    private EnchantmentFilter() {}

    /**
     * Returns every enchantment ID from {@code selected} or {@code existing} that conflicts with {@code candidate}.
     * Plain books and empty target slots never report conflicts.
     */
    public static <K> List<K> conflictsFor(K candidate, boolean equipmentTarget, Collection<K> selected,
            Collection<K> existing, BiPredicate<K, K> compatible) {
        if (!equipmentTarget) return List.of();
        Set<K> conflicting = new LinkedHashSet<>();
        for (K other : selected) {
            if (!candidate.equals(other) && !compatible.test(candidate, other)) conflicting.add(other);
        }
        for (K other : existing) {
            if (!candidate.equals(other) && !compatible.test(candidate, other)) conflicting.add(other);
        }
        return conflicting.isEmpty() ? List.of() : List.copyOf(conflicting);
    }

    /**
     * Returns whether {@code candidate} should appear in the enchantment list.
     * Already-selected entries remain visible unless unsupported by the target item when target filtering is active.
     */
    public static <K> boolean isVisible(K candidate, boolean equipmentTarget, boolean filterByTargetItem,
            ConflictBehavior conflictBehavior, boolean isSelected, Predicate<K> supported, Collection<K> selected,
            Collection<K> existing, BiPredicate<K, K> compatible) {
        if (equipmentTarget && filterByTargetItem && !supported.test(candidate)) return false;
        if (equipmentTarget && conflictBehavior == ConflictBehavior.HIDE && !isSelected) {
            return conflictsFor(candidate, true, selected, existing, compatible).isEmpty();
        }
        return true;
    }

    /**
     * Returns whether an unselected row should be greyed out and disabled because it conflicts with selected or existing enchantments.
     */
    public static <K> boolean isGreyedOut(K candidate, boolean equipmentTarget, ConflictBehavior conflictBehavior,
            boolean isSelected, Collection<K> selected, Collection<K> existing, BiPredicate<K, K> compatible) {
        if (!equipmentTarget || conflictBehavior == ConflictBehavior.NONE || isSelected) return false;
        return !conflictsFor(candidate, true, selected, existing, compatible).isEmpty();
    }

    /**
     * Removes selections that cannot be applied to the current target equipment while target filtering is enabled.
     */
    public static <K> boolean retainSupportedSelections(Set<K> selected, boolean equipmentTarget,
            boolean filterByTargetItem, Predicate<K> supported) {
        if (!equipmentTarget || !filterByTargetItem) return false;
        return selected.removeIf(id -> !supported.test(id));
    }
}
