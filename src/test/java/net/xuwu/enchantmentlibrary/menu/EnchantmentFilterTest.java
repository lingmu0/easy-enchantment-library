package net.xuwu.enchantmentlibrary.menu;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.xuwu.enchantmentlibrary.menu.EnchantmentFilter.ConflictBehavior;

public final class EnchantmentFilterTest {
    private static int checks;

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        Set<String> helmetSupported = Set.of("protection", "fire_protection", "respiration", "unbreaking");
        Predicate<String> supportsHelmet = helmetSupported::contains;
        BiPredicate<String, String> compatible = (a, b) -> {
            if (a.equals(b)) return true;
            Set<String> protections = Set.of("protection", "fire_protection");
            Set<String> damages = Set.of("sharpness", "smite");
            if (protections.contains(a) && protections.contains(b)) return false;
            if (damages.contains(a) && damages.contains(b)) return false;
            return true;
        };

        // Empty slot or plain book target disables filtering and conflict blocking.
        check(EnchantmentFilter.isVisible("sharpness", false, true, ConflictBehavior.HIDE, false,
                supportsHelmet, Set.of("smite"), Set.of("protection"), compatible),
                "Empty or book target keeps all enchantments visible");
        check(!EnchantmentFilter.isGreyedOut("sharpness", false, ConflictBehavior.GREY_OUT, false,
                Set.of("smite"), Set.of(), compatible),
                "Empty or book target never greys out enchantments");
        check(EnchantmentFilter.conflictsFor("sharpness", false, Set.of("smite"), Set.of(), compatible).isEmpty(),
                "Empty or book target reports no conflicts");

        // Equipment target filtering by supported item.
        check(!EnchantmentFilter.isVisible("sharpness", true, true, ConflictBehavior.GREY_OUT, false,
                supportsHelmet, Set.of(), Set.of(), compatible),
                "Unsupported enchantment hidden when filter_by_target_item is true");
        check(EnchantmentFilter.isVisible("protection", true, true, ConflictBehavior.GREY_OUT, false,
                supportsHelmet, Set.of(), Set.of(), compatible),
                "Supported enchantment remains visible when filter_by_target_item is true");
        check(EnchantmentFilter.isVisible("sharpness", true, false, ConflictBehavior.NONE, false,
                supportsHelmet, Set.of(), Set.of(), compatible),
                "Unsupported enchantment stays visible when filter_by_target_item is false");

        // Pruning incompatible selections when switching equipment.
        Set<String> selected = new LinkedHashSet<>(List.of("sharpness", "protection", "unbreaking"));
        check(EnchantmentFilter.retainSupportedSelections(selected, true, true, supportsHelmet),
                "Unsupported selection removed when target filtering is enabled");
        check(selected.equals(Set.of("protection", "unbreaking")),
                "Supported selections survive switching to helmet");
        Set<String> preserved = new LinkedHashSet<>(List.of("sharpness", "protection"));
        check(!EnchantmentFilter.retainSupportedSelections(preserved, true, false, supportsHelmet),
                "Selections preserved when filter_by_target_item is false");
        check(preserved.equals(Set.of("sharpness", "protection")),
                "No selection removed when target filtering is disabled");
        check(!EnchantmentFilter.retainSupportedSelections(preserved, false, true, supportsHelmet),
                "Selections preserved for empty slot or plain book");

        // Conflict detection against selected enchantments.
        check(EnchantmentFilter.conflictsFor("fire_protection", true, Set.of("protection"), Set.of(), compatible)
                .equals(List.of("protection")),
                "Conflict against selected enchantment is reported");
        check(EnchantmentFilter.isVisible("fire_protection", true, true, ConflictBehavior.GREY_OUT, false,
                supportsHelmet, Set.of("protection"), Set.of(), compatible),
                "GREY_OUT keeps conflicting enchantment visible");
        check(EnchantmentFilter.isGreyedOut("fire_protection", true, ConflictBehavior.GREY_OUT, false,
                Set.of("protection"), Set.of(), compatible),
                "GREY_OUT greys out unselected conflicting enchantment");
        check(!EnchantmentFilter.isGreyedOut("respiration", true, ConflictBehavior.GREY_OUT, false,
                Set.of("protection"), Set.of(), compatible),
                "Compatible enchantment is not greyed out");

        // HIDE conflict behavior.
        check(!EnchantmentFilter.isVisible("fire_protection", true, true, ConflictBehavior.HIDE, false,
                supportsHelmet, Set.of("protection"), Set.of(), compatible),
                "HIDE hides unselected conflicting enchantment");
        check(EnchantmentFilter.isVisible("respiration", true, true, ConflictBehavior.HIDE, false,
                supportsHelmet, Set.of("protection"), Set.of(), compatible),
                "HIDE keeps compatible enchantment visible");

        // NONE conflict behavior.
        check(EnchantmentFilter.isVisible("fire_protection", true, true, ConflictBehavior.NONE, false,
                supportsHelmet, Set.of("protection"), Set.of(), compatible),
                "NONE keeps conflicting enchantment visible");
        check(!EnchantmentFilter.isGreyedOut("fire_protection", true, ConflictBehavior.NONE, false,
                Set.of("protection"), Set.of(), compatible),
                "NONE does not grey out conflicting enchantment");

        // Already-selected conflicting enchantments stay visible and interactive so they can be unchecked.
        Set<String> bothSelected = new LinkedHashSet<>(List.of("protection", "fire_protection"));
        check(EnchantmentFilter.isVisible("fire_protection", true, true, ConflictBehavior.HIDE, true,
                supportsHelmet, bothSelected, Set.of(), compatible),
                "Already-selected conflicting entry is never hidden");
        check(!EnchantmentFilter.isGreyedOut("fire_protection", true, ConflictBehavior.GREY_OUT, true,
                bothSelected, Set.of(), compatible),
                "Already-selected conflicting entry is never locked by grey-out");
        check(EnchantmentFilter.conflictsFor("fire_protection", true, bothSelected, Set.of(), compatible)
                .equals(List.of("protection")),
                "Already-selected entry still reports its conflicting peer");

        // Conflict detection against existing enchantments on the target equipment (upgrades allowed).
        check(EnchantmentFilter.conflictsFor("protection", true, Set.of(), Set.of("protection"), compatible).isEmpty(),
                "Same enchantment already on item does not conflict with itself");
        check(!EnchantmentFilter.isGreyedOut("protection", true, ConflictBehavior.GREY_OUT, false,
                Set.of(), Set.of("protection"), compatible),
                "Existing enchantment on item remains selectable for upgrades");
        check(EnchantmentFilter.conflictsFor("fire_protection", true, Set.of(), Set.of("protection"), compatible)
                .equals(List.of("protection")),
                "Conflict against existing enchantment on item is reported");
        check(EnchantmentFilter.isGreyedOut("fire_protection", true, ConflictBehavior.GREY_OUT, false,
                Set.of(), Set.of("protection"), compatible),
                "Unselected enchantment conflicting with existing item enchantment is greyed out");
        check(!EnchantmentFilter.isVisible("fire_protection", true, true, ConflictBehavior.HIDE, false,
                supportsHelmet, Set.of(), Set.of("protection"), compatible),
                "HIDE hides enchantment conflicting with existing item enchantment");

        // Deduplicates conflicts that exist in both selected and existing sets.
        check(EnchantmentFilter.conflictsFor("fire_protection", true, Set.of("protection"), Set.of("protection"), compatible)
                .equals(List.of("protection")),
                "Duplicate conflicts from selected and existing sets are deduplicated");

        System.out.println("Passed " + checks + " filter checks: target item filtering, conflict grey-out/hiding, selection pruning, and upgrade preservation.");
    }
}
