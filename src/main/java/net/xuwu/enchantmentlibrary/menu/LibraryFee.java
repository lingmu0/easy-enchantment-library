package net.xuwu.enchantmentlibrary.menu;

import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** One flat fee for a whole library transaction. */
public record LibraryFee(String itemId, int itemCount, int experienceLevels) {
    private static final int MAIN_INVENTORY_SLOTS = 36;

    public Item resolveItem() {
        if (itemCount == 0) return Items.AIR;
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        return id == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR);
    }

    public Optional<FeePayment> plan(ServerPlayer player, Item item) {
        if (player.getAbilities().instabuild) {
            return FeePayment.plan(0, 0, 0, 0, slot -> 0);
        }
        return FeePayment.plan(experienceLevels, itemCount, player.experienceLevel, MAIN_INVENTORY_SLOTS, slot -> {
            ItemStack stack = player.getInventory().getItem(slot);
            return stack.is(item) ? stack.getCount() : 0;
        });
    }

    public void charge(ServerPlayer player, FeePayment payment) {
        var inventory = player.getInventory();
        for (var debit : payment.items()) {
            inventory.removeItem(debit.slot(), debit.amount());
        }
        if (!payment.items().isEmpty()) inventory.setChanged();
        if (payment.experienceLevels() > 0) {
            // Set the paid balance directly so a cancellable XP gain event cannot undo a committed fee.
            player.setExperienceLevels(player.experienceLevel - payment.experienceLevels());
        }
    }

    public Component description(Item item) {
        if (itemCount > 0 && item == Items.AIR) {
            return Component.translatable("message.enchantment_library.fee_invalid", itemId);
        }
        MutableComponent description = Component.empty();
        if (itemCount > 0) {
            description.append(Component.translatable("gui.enchantment_library.fee_item", itemCount, new ItemStack(item).getHoverName()));
        }
        if (experienceLevels > 0) {
            if (itemCount > 0) description.append(" + ");
            description.append(Component.translatable("gui.enchantment_library.fee_levels", experienceLevels));
        }
        if (itemCount == 0 && experienceLevels == 0) {
            return Component.translatable("gui.enchantment_library.fee_none");
        }
        return Component.translatable("gui.enchantment_library.fee_total", description);
    }
}
