package net.xuwu.enchantmentlibrary.config;

import net.minecraftforge.common.ForgeConfigSpec;
import net.xuwu.enchantmentlibrary.menu.LibraryFee;
import net.xuwu.enchantmentlibrary.network.LibraryNetwork;

public final class LibraryFeesConfig {
    public static final ForgeConfigSpec SPEC;
    public static final String FILE_NAME = "enchantment_library-server.toml";
    private static final FeeSettings STORE;
    private static final FeeSettings WITHDRAW;
    private static final FeeSettings ENCHANT;

    static {
        var builder = new ForgeConfigSpec.Builder();
        STORE = defineFee(builder, "store");
        WITHDRAW = defineFee(builder, "withdraw");
        ENCHANT = defineFee(builder, "enchant");
        SPEC = builder.build();
    }

    private LibraryFeesConfig() {}

    public static LibraryFee feeFor(int action) {
        FeeSettings settings = switch (action) {
            case LibraryNetwork.STORE -> STORE;
            case LibraryNetwork.WITHDRAW -> WITHDRAW;
            case LibraryNetwork.ENCHANT -> ENCHANT;
            default -> throw new IllegalArgumentException("Unknown library action: " + action);
        };
        return new LibraryFee(settings.item().get(), settings.itemCount().get(), settings.experienceLevels().get());
    }

    private static FeeSettings defineFee(ForgeConfigSpec.Builder builder, String section) {
        builder.comment("Extra fee per successful operation, including a whole batch.").push(section);
        var item = builder.comment("Item registry ID, for example minecraft:lapis_lazuli or a modded item ID.")
                .define("item", "minecraft:lapis_lazuli");
        var count = builder.comment("Items to consume from the player's main inventory and hotbar. Set to 0 to disable.")
                .defineInRange("itemCount", 0, 0, Integer.MAX_VALUE);
        var levels = builder.comment("Experience levels to consume. Set to 0 to disable.")
                .defineInRange("experienceLevels", 0, 0, Integer.MAX_VALUE);
        builder.pop();
        return new FeeSettings(item, count, levels);
    }

    private record FeeSettings(ForgeConfigSpec.ConfigValue<String> item, ForgeConfigSpec.IntValue itemCount,
            ForgeConfigSpec.IntValue experienceLevels) {}
}
