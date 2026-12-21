package net.xuwu.enchantmentlibrary.client;

import com.mojang.blaze3d.systems.RenderSystem;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.xuwu.enchantmentlibrary.config.LibraryFeesConfig;
import net.xuwu.enchantmentlibrary.menu.EnchantmentFilter;
import net.xuwu.enchantmentlibrary.menu.LibraryMenu;
import net.xuwu.enchantmentlibrary.network.LibraryNetwork;
import net.xuwu.enchantmentlibrary.storage.EnchantmentBatch;
import net.xuwu.enchantmentlibrary.storage.EnchantmentLedger;
import org.lwjgl.glfw.GLFW;

public final class LibraryScreen extends AbstractContainerScreen<LibraryMenu> {
    private static final ResourceLocation CONTAINER = new ResourceLocation("textures/gui/container/generic_54.png");
    private static final ResourceLocation SCROLLER = new ResourceLocation("textures/gui/container/creative_inventory/tabs.png");
    private static final int ROWS = 4, LIST_X = 122, LIST_Y = 43, LIST_W = 206, ROW_H = 24;
    private final Map<ResourceLocation, Integer> chosenLevels = new HashMap<>();
    private final Set<ResourceLocation> checked = new LinkedHashSet<>();
    private final List<AbstractWidget> rowWidgets = new ArrayList<>();
    private final Map<ResourceLocation, Checkbox> checkboxes = new HashMap<>();
    private final Map<ResourceLocation, LevelSlider> sliders = new HashMap<>();
    private final Map<ResourceLocation, ItemStack> icons = new HashMap<>();
    private EditBox search;
    private Button store, withdraw, enchant, clear;
    private final Map<Button, Component> actionTooltips = new HashMap<>();
    private final Map<ResourceLocation, List<ResourceLocation>> rowConflicts = new HashMap<>();
    private List<LibraryNetwork.Entry> visible = List.of();
    private Set<ResourceLocation> existingOnTarget = Set.of();
    private ItemStack lastTarget = ItemStack.EMPTY;
    private boolean lastFilterByTarget = true;
    private EnchantmentFilter.ConflictBehavior lastConflictBehavior = EnchantmentFilter.ConflictBehavior.GREY_OUT;
    private int scroll, lastRevision = -1;
    private boolean draggingScrollbar, pendingHideRefresh;
    private LevelSlider draggingLevelSlider;

    public LibraryScreen(LibraryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 336;
        imageHeight = 236;
    }

    @Override
    protected void init() {
        String previousSearch = search == null ? "" : search.getValue();
        super.init();
        actionTooltips.clear();
        rowWidgets.clear();
        checkboxes.clear();
        sliders.clear();
        search = new EditBox(font, leftPos + LIST_X, topPos + 23, LIST_W, 17, tr("search"));
        search.setMaxLength(128);
        search.setHint(tr("search"));
        search.setValue(previousSearch);
        search.setTooltip(Tooltip.create(tr(PinyinSearch.available() ? "pinyin_enabled" : "pinyin_optional")));
        addRenderableWidget(search);
        store = button("store", 42, 40, 72, () -> send(LibraryNetwork.STORE));
        enchant = button("enchant", 42, 81, 72, () -> send(LibraryNetwork.ENCHANT));
        withdraw = button("withdraw", 42, 120, 72, () -> send(LibraryNetwork.WITHDRAW));
        clear = addRenderableWidget(Button.builder(tr("clear_selection"), b -> {
            checked.clear();
            pendingHideRefresh = false;
            refresh();
        }).bounds(leftPos + 284, topPos + 5, 44, 16).build());
        updateActionTooltips();
        search.setResponder(value -> { scroll = 0; refresh(); });
        refresh();
    }

    private void updateActionTooltips() {
        updateActionTooltip(store, "store_help", LibraryNetwork.STORE);
        updateActionTooltip(withdraw, "withdraw_help", LibraryNetwork.WITHDRAW);
        updateActionTooltip(enchant, "enchant_help", LibraryNetwork.ENCHANT);
    }

    private void updateActionTooltip(Button button, String help, int action) {
        var fee = LibraryFeesConfig.feeFor(action);
        var item = fee.resolveItem();
        boolean creative = minecraft != null && minecraft.player != null && minecraft.player.getAbilities().instabuild;
        Component description = creative && (fee.itemCount() == 0 || item != Items.AIR)
                ? tr("fee_creative") : fee.description(item);
        Component tooltip = tr(help).append("\n").append(description);
        if (!tooltip.equals(actionTooltips.get(button))) {
            actionTooltips.put(button, tooltip);
            button.setTooltip(Tooltip.create(tooltip));
        }
    }

    private Button button(String key, int x, int y, int width, Runnable action) {
        return addRenderableWidget(Button.builder(tr(key), b -> action.run()).bounds(leftPos + x, topPos + y, width, 20).build());
    }
    private static MutableComponent tr(String key, Object... args) { return Component.translatable("gui.enchantment_library." + key, args); }
    private String enchantmentName(ResourceLocation id) {
        Enchantment holder = menu.enchantment(id);
        return holder == null ? id.toString() : Component.translatable(holder.getDescriptionId()).getString();
    }
    private String name(LibraryNetwork.Entry entry) { return enchantmentName(entry.id()); }
    private int minimum(LibraryNetwork.Entry entry) {
        Enchantment holder = menu.enchantment(entry.id());
        return holder == null ? 1 : Math.max(1, holder.getMinLevel());
    }
    private List<ResourceLocation> conflictsOf(ResourceLocation id) { return rowConflicts.getOrDefault(id, List.of()); }
    private boolean isGreyedOut(ResourceLocation id) {
        return menu.hasEquipmentTarget() && LibraryFeesConfig.conflictingEnchantments() != EnchantmentFilter.ConflictBehavior.NONE
                && !checked.contains(id) && !conflictsOf(id).isEmpty();
    }
    private boolean isTargetFilterActive() {
        return menu.hasEquipmentTarget() && (LibraryFeesConfig.filterByTargetItem()
                || LibraryFeesConfig.conflictingEnchantments() == EnchantmentFilter.ConflictBehavior.HIDE);
    }
    private String conflictNames(List<ResourceLocation> conflicts) {
        return conflicts.stream().map(this::enchantmentName).collect(Collectors.joining(", "));
    }

    private Map<ResourceLocation, Integer> selection() {
        Map<ResourceLocation, Integer> result = new LinkedHashMap<>();
        checked.forEach(id -> result.put(id, chosenLevels.getOrDefault(id, 1)));
        return result;
    }

    private void recomputeConflicts() {
        rowConflicts.clear();
        if (!menu.hasEquipmentTarget() || LibraryFeesConfig.conflictingEnchantments() == EnchantmentFilter.ConflictBehavior.NONE) return;
        for (LibraryNetwork.Entry entry : menu.entries()) {
            List<ResourceLocation> conflicts = EnchantmentFilter.conflictsFor(entry.id(), true, checked, existingOnTarget, menu::areCompatible);
            if (!conflicts.isEmpty()) rowConflicts.put(entry.id(), conflicts);
        }
    }

    private void syncExternalState() {
        ItemStack currentTarget = menu.getSlot(LibraryMenu.TARGET).getItem();
        boolean filterByTarget = LibraryFeesConfig.filterByTargetItem();
        EnchantmentFilter.ConflictBehavior conflictBehavior = LibraryFeesConfig.conflictingEnchantments();
        if (lastRevision != menu.viewRevision() || !ItemStack.matches(lastTarget, currentTarget)
                || lastFilterByTarget != filterByTarget || lastConflictBehavior != conflictBehavior) {
            refresh();
        } else flushPendingHideRefresh();
    }

    private void flushPendingHideRefresh() {
        if (pendingHideRefresh && draggingLevelSlider == null) {
            pendingHideRefresh = false;
            refresh();
        }
    }

    private void refresh() {
        ItemStack currentTarget = menu.getSlot(LibraryMenu.TARGET).getItem();
        boolean targetItemChanged = !ItemStack.isSameItem(lastTarget, currentTarget);
        lastTarget = currentTarget.copy();
        lastFilterByTarget = LibraryFeesConfig.filterByTargetItem();
        lastConflictBehavior = LibraryFeesConfig.conflictingEnchantments();
        pendingHideRefresh = false;
        if (targetItemChanged) scroll = 0;

        Set<ResourceLocation> available = new LinkedHashSet<>();
        for (LibraryNetwork.Entry entry : menu.entries()) {
            available.add(entry.id());
            int min = minimum(entry);
            chosenLevels.put(entry.id(), Mth.clamp(chosenLevels.getOrDefault(entry.id(), min), min, Math.max(min, entry.maxLevel())));
            if (entry.maxLevel() < min) checked.remove(entry.id());
        }
        // Search filtering keeps selections; entries are removed when stored balance disappears or target equipment cannot accept them.
        checked.retainAll(available);
        chosenLevels.keySet().retainAll(available);
        boolean equipmentTarget = menu.hasEquipmentTarget();
        existingOnTarget = menu.targetEnchantments();
        EnchantmentFilter.retainSupportedSelections(checked, equipmentTarget, lastFilterByTarget, menu::supportsTarget);
        recomputeConflicts();
        String query = search == null ? "" : search.getValue();
        visible = menu.entries().stream()
                .filter(entry -> PinyinSearch.matches(name(entry), entry.id().toString(), query))
                .filter(entry -> EnchantmentFilter.isVisible(entry.id(), equipmentTarget, lastFilterByTarget,
                        lastConflictBehavior, checked.contains(entry.id()), menu::supportsTarget,
                        checked, existingOnTarget, menu::areCompatible))
                .sorted(Comparator.comparing(this::name).thenComparing(e -> e.id().toString())).toList();
        scroll = Mth.clamp(scroll, 0, Math.max(0, visible.size() - ROWS));
        rebuildRows();
        lastRevision = menu.viewRevision();
    }

    private void onSelectionChanged() {
        recomputeConflicts();
        syncRowStates();
        if (menu.hasEquipmentTarget() && LibraryFeesConfig.conflictingEnchantments() == EnchantmentFilter.ConflictBehavior.HIDE) {
            pendingHideRefresh = true;
        }
    }

    private void syncRowStates() {
        for (int row = 0; row < ROWS && row + scroll < visible.size(); row++) {
            LibraryNetwork.Entry entry = visible.get(row + scroll);
            ResourceLocation id = entry.id();
            boolean greyedOut = isGreyedOut(id);
            List<ResourceLocation> conflicts = conflictsOf(id);
            Checkbox checkbox = checkboxes.get(id);
            if (checkbox != null) {
                checkbox.active = entry.maxLevel() >= minimum(entry) && !greyedOut;
                checkbox.setAlpha(checkbox.active ? 1.0F : 0.55F);
                checkbox.setTooltip(Tooltip.create(conflicts.isEmpty() ? tr("select_help") : tr("conflict_help", conflictNames(conflicts))));
            }
            LevelSlider slider = sliders.get(id);
            if (slider != null) slider.syncConflictState(greyedOut);
        }
    }

    private void setChecked(ResourceLocation id, boolean value) {
        Checkbox checkbox = checkboxes.get(id);
        if (value && !checked.contains(id) && (checked.size() >= EnchantmentBatch.MAX_SELECTIONS || isGreyedOut(id))) {
            if (checkbox != null && checkbox.selected()) checkbox.onPress();
            return;
        }
        if (checkbox != null && checkbox.selected() != value) { checkbox.onPress(); return; }
        boolean changed = value ? checked.add(id) : checked.remove(id);
        if (changed) onSelectionChanged();
    }

    private void rebuildRows() {
        if (rowWidgets.contains(getFocused())) { setFocused(null); setDragging(false); }
        draggingLevelSlider = null;
        rowWidgets.forEach(this::removeWidget);
        rowWidgets.clear();
        checkboxes.clear();
        sliders.clear();
        icons.clear();
        for (int row = 0; row < ROWS && row + scroll < visible.size(); row++) {
            LibraryNetwork.Entry entry = visible.get(row + scroll);
            int x = leftPos + LIST_X, y = topPos + LIST_Y + row * ROW_H;
            Checkbox checkbox = new RowCheckbox(entry.id(), x + 2, y + 4);
            checkbox.setTooltip(Tooltip.create(tr("select_help")));
            checkbox.setMessage(tr("select_name", name(entry)));
            checkboxes.put(entry.id(), checkbox);
            rowWidgets.add(addRenderableWidget(checkbox));
            LevelSlider slider = new LevelSlider(entry, x + 42, y + 13, 117, 10);
            sliders.put(entry.id(), slider);
            rowWidgets.add(addRenderableWidget(slider));
            updateIcon(entry.id());
        }
        syncRowStates();
    }

    private void updateIcon(ResourceLocation id) {
        ItemStack icon = new ItemStack(Items.ENCHANTED_BOOK);
        Enchantment holder = menu.enchantment(id);
        if (holder != null) EnchantedBookItem.addEnchantment(icon, new EnchantmentInstance(holder, chosenLevels.getOrDefault(id, 1)));
        icons.put(id, icon);
    }

    private void send(int action) {
        Map<ResourceLocation, Integer> levels = action == LibraryNetwork.STORE ? Map.of() : selection();
        if (action != LibraryNetwork.STORE && levels.isEmpty()) return;
        LibraryNetwork.sendToServer(new LibraryNetwork.Action(menu.containerId, action, levels));
    }

    @Override protected void containerTick() {
        super.containerTick();
        updateActionTooltips();
        syncExternalState();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        syncExternalState();
        Map<ResourceLocation, Integer> levels = selection();
        store.active = LibraryMenu.hasEnchantments(menu.getSlot(LibraryMenu.DEPOSIT).getItem());
        enchant.active = menu.canEnchant(levels);
        withdraw.active = menu.canWithdraw(levels);
        clear.active = !checked.isEmpty();
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        int hovered = rowAt(mouseX, mouseY);
        if (hovered >= 0) {
            LibraryNetwork.Entry entry = visible.get(hovered);
            int rowY = topPos + LIST_Y + (hovered - scroll) * ROW_H;
            if (mouseX >= leftPos + LIST_X + 21 && mouseX < leftPos + LIST_X + 39) {
                graphics.renderTooltip(font, icons.get(entry.id()), mouseX, mouseY);
            } else if (mouseY < rowY + 13 && mouseX >= leftPos + LIST_X + 41) {
                int level = chosenLevels.get(entry.id());
                BigInteger cost = level > EnchantmentLedger.MAX_BITS ? BigInteger.ZERO :
                        menu.getSlot(LibraryMenu.TARGET).getItem().is(Items.BOOK) ? EnchantmentLedger.cost(level) : menu.enchantCost(entry.id(), level);
                List<Component> tooltip = new ArrayList<>(List.of(Component.literal(name(entry)), Component.literal(entry.id().toString()),
                        tr("points", entry.points().toString()), tr("maximum", entry.maxLevel()), tr("cost", cost.max(BigInteger.ZERO).toString())));
                List<ResourceLocation> conflicts = conflictsOf(entry.id());
                if (!conflicts.isEmpty()) tooltip.add(tr("conflict_help", conflictNames(conflicts)).withStyle(ChatFormatting.RED));
                graphics.renderComponentTooltip(font, tooltip, mouseX, mouseY);
            }
        } else if (isHovering(180, 5, 98, 16, mouseX, mouseY) && !checked.isEmpty()) {
            List<Component> tooltip = new ArrayList<>();
            tooltip.add(tr("selected_count", checked.size()));
            for (LibraryNetwork.Entry entry : menu.entries()) {
                if (checked.contains(entry.id())) tooltip.add(Component.literal(name(entry) + " " + chosenLevels.get(entry.id())));
            }
            tooltip.add(tr("batch_help"));
            graphics.renderComponentTooltip(font, tooltip, mouseX, mouseY);
        }
        for (int i = 0; i < 3; i++) {
            var slot = menu.getSlot(i);
            if (!slot.hasItem() && isHovering(slot.x, slot.y, 16, 16, mouseX, mouseY)) {
                graphics.renderTooltip(font, tr(switch (i) { case 0 -> "deposit_slot"; case 1 -> "target_slot"; default -> "output_slot"; }), mouseX, mouseY);
            }
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        drawContainer(graphics, leftPos, topPos, imageWidth, imageHeight);
        for (var slot : menu.slots) drawSlot(graphics, leftPos + slot.x - 1, topPos + slot.y - 1);
        int x = leftPos + LIST_X, y = topPos + LIST_Y;
        graphics.fill(x - 1, y - 1, x + LIST_W + 1, y + ROWS * ROW_H + 1, 0xFF555555);
        graphics.fill(x, y, x + LIST_W, y + ROWS * ROW_H, 0xFF8B8B8B);
        for (int row = 0; row < ROWS && row + scroll < visible.size(); row++) {
            LibraryNetwork.Entry entry = visible.get(row + scroll);
            int rowY = y + row * ROW_H;
            boolean selected = checked.contains(entry.id()), hover = rowAt(mouseX, mouseY) == row + scroll;
            boolean greyedOut = isGreyedOut(entry.id());
            boolean selectedConflict = selected && !conflictsOf(entry.id()).isEmpty();
            int bg = selectedConflict ? 0xFFC49E9E : selected ? 0xFFABB890 : greyedOut ? 0xFF9A9A9A : hover ? 0xFFC0C0C0 : 0xFFB4B4B4;
            int labelColor = greyedOut ? 0xFF606060 : 0xFF303030;
            int metaColor = greyedOut ? 0xFF606060 : 0xFF404040;
            graphics.fill(x, rowY, x + LIST_W - 9, rowY + ROW_H - 1, bg);
            drawSlot(graphics, x + 21, rowY + 3);
            ItemStack icon = icons.get(entry.id());
            graphics.renderItem(icon, x + 22, rowY + 4);
            graphics.renderItemDecorations(font, icon, x + 22, rowY + 4);
            String amount = compact(entry.points());
            int amountWidth = font.width(amount);
            String label = font.plainSubstrByWidth(name(entry), LIST_W - 58 - amountWidth);
            graphics.drawString(font, label, x + 42, rowY + 2, labelColor, false);
            graphics.drawString(font, amount, x + LIST_W - 13 - amountWidth, rowY + 2, metaColor, false);
            String level = chosenLevels.get(entry.id()) + "/" + entry.maxLevel();
            if (font.width(level) > 34) level = chosenLevels.get(entry.id()).toString();
            graphics.drawString(font, font.plainSubstrByWidth(level, 34), x + 163, rowY + 14, metaColor, false);
        }
        if (visible.isEmpty()) {
            String query = search == null ? "" : search.getValue();
            String emptyKey = menu.entries().isEmpty() ? "empty" : (query.isBlank() && isTargetFilterActive() ? "no_compatible" : "no_results");
            graphics.drawCenteredString(font, tr(emptyKey), x + LIST_W / 2, y + 42, 0xFFE0E0E0);
        }
        int trackX = x + LIST_W - 8;
        graphics.fill(trackX, y, trackX + 8, y + ROWS * ROW_H, 0xFF373737);
        int thumbHeight = thumbHeight();
        int thumbY = y + (visible.size() <= ROWS ? 0 : (ROWS * ROW_H - thumbHeight) * scroll / (visible.size() - ROWS));
        graphics.blit(SCROLLER, trackX, thumbY, 8, thumbHeight, 232.0F, visible.size() <= ROWS ? 15.0F : 0.0F, 12, 15, 256, 256);
    }

    private int thumbHeight() { return Math.max(12, ROWS * ROW_H * ROWS / Math.max(ROWS, visible.size())); }
    private static String compact(BigInteger value) {
        String digits = value.toString();
        return digits.length() <= 7 ? digits : digits.substring(0, 1) + "." + digits.substring(1, 3) + "e" + (digits.length() - 1);
    }

    /** The original chest texture supplies the rounded corners, bevels and slots, including resource-pack replacements. */
    private static void drawContainer(GuiGraphics graphics, int x, int y, int width, int height) {
        RenderSystem.enableBlend();
        patch(graphics, x + 5, y + 5, width - 10, height - 10, 5, 5, 1, 1);
        patch(graphics, x, y, 5, 5, 0, 0, 5, 5);
        patch(graphics, x + width - 5, y, 5, 5, 171, 0, 5, 5);
        patch(graphics, x, y + height - 5, 5, 5, 0, 217, 5, 5);
        patch(graphics, x + width - 5, y + height - 5, 5, 5, 171, 217, 5, 5);
        patch(graphics, x + 5, y, width - 10, 5, 5, 0, 1, 5);
        patch(graphics, x + 5, y + height - 5, width - 10, 5, 5, 217, 1, 5);
        patch(graphics, x, y + 5, 5, height - 10, 0, 5, 5, 1);
        patch(graphics, x + width - 5, y + 5, 5, height - 10, 171, 5, 5, 1);
    }
    private static void patch(GuiGraphics graphics, int x, int y, int width, int height, int u, int v, int sourceWidth, int sourceHeight) {
        graphics.blit(CONTAINER, x, y, width, height, (float) u, (float) v, sourceWidth, sourceHeight, 256, 256);
    }
    private static void drawSlot(GuiGraphics graphics, int x, int y) { graphics.blit(CONTAINER, x, y, 7, 17, 18, 18); }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, font.plainSubstrByWidth(title.getString(), 164), 8, 7, 0xFF404040, false);
        graphics.drawString(font, tr("selected_count", checked.size()), 180, 8, 0xFF404040, false);
        graphics.drawString(font, tr("deposit"), 8, 27, 0xFF404040, false);
        graphics.drawString(font, tr("target"), 8, 68, 0xFF404040, false);
        graphics.drawString(font, tr("output"), 8, 107, 0xFF404040, false);
        graphics.drawString(font, playerInventoryTitle, 87, 143, 0xFF404040, false);
    }

    private int rowAt(double mouseX, double mouseY) {
        double x = mouseX - leftPos - LIST_X, y = mouseY - topPos - LIST_Y;
        if (x < 0 || x >= LIST_W - 9 || y < 0 || y >= ROWS * ROW_H) return -1;
        int row = (int) y / ROW_H + scroll;
        return row < visible.size() ? row : -1;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 1 && search.isMouseOver(mouseX, mouseY)) { search.setValue(""); return true; }
        int row = rowAt(mouseX, mouseY);
        if (button == 0 && row >= 0) {
            LibraryNetwork.Entry entry = visible.get(row);
            if (checkboxes.get(entry.id()).isMouseOver(mouseX, mouseY) || sliders.get(entry.id()).isMouseOver(mouseX, mouseY)) {
                boolean onSlider = sliders.get(entry.id()).isMouseOver(mouseX, mouseY);
                boolean handled = super.mouseClicked(mouseX, mouseY, button);
                LevelSlider slider = sliders.get(entry.id());
                if (handled && onSlider && slider != null && slider.active && slider.isMouseOver(mouseX, mouseY)) draggingLevelSlider = slider;
                flushPendingHideRefresh();
                return handled;
            }
            if (entry.maxLevel() >= minimum(entry) && !isGreyedOut(entry.id())) {
                setChecked(entry.id(), !checked.contains(entry.id()));
                flushPendingHideRefresh();
            }
            setFocused(null);
            return true;
        }
        if (button == 0 && mouseX >= leftPos + LIST_X + LIST_W - 8 && mouseX < leftPos + LIST_X + LIST_W
                && mouseY >= topPos + LIST_Y && mouseY < topPos + LIST_Y + ROWS * ROW_H) {
            setFocused(null);
            draggingScrollbar = true;
            dragScrollbar(mouseY);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void setScroll(int value) {
        int updated = Mth.clamp(value, 0, Math.max(0, visible.size() - ROWS));
        if (updated != scroll) { scroll = updated; rebuildRows(); }
    }
    private void dragScrollbar(double mouseY) {
        int travel = ROWS * ROW_H - thumbHeight();
        if (travel > 0) setScroll((int) Math.round((mouseY - topPos - LIST_Y - thumbHeight() / 2.0) / travel * Math.max(0, visible.size() - ROWS)));
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (draggingScrollbar && button == 0) { dragScrollbar(y); return true; }
        // AbstractContainerScreen handles inventory drags without forwarding them to focused widgets.
        if (draggingLevelSlider != null && button == 0) {
            draggingLevelSlider.mouseDragged(x, y, button, dx, dy);
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button == 0 && (draggingLevelSlider != null || draggingScrollbar)) {
            if (draggingLevelSlider != null) draggingLevelSlider.mouseReleased(x, y, button);
            draggingLevelSlider = null;
            draggingScrollbar = false;
            setDragging(false);
            flushPendingHideRefresh();
            return true;
        }
        return super.mouseReleased(x, y, button);
    }
    @Override public boolean mouseScrolled(double x, double y, double dy) {
        if (x >= leftPos + LIST_X && x < leftPos + LIST_X + LIST_W && y >= topPos + LIST_Y && y < topPos + LIST_Y + ROWS * ROW_H) {
            setScroll(scroll - (int) Math.signum(dy)); return true;
        }
        return super.mouseScrolled(x, y, dy);
    }
    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key != GLFW.GLFW_KEY_ESCAPE && search.isFocused()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { setFocused(null); return true; }
            if (key == GLFW.GLFW_KEY_TAB) return super.keyPressed(key, scanCode, modifiers);
            search.keyPressed(key, scanCode, modifiers);
            return true;
        }
        boolean handled = super.keyPressed(key, scanCode, modifiers);
        flushPendingHideRefresh();
        return handled;
    }

    private final class RowCheckbox extends Checkbox {
        private static final ResourceLocation TEXTURE = new ResourceLocation("textures/gui/checkbox.png");
        private final ResourceLocation id;
        RowCheckbox(ResourceLocation id, int x, int y) {
            super(x, y, 17, 17, Component.empty(), checked.contains(id), false);
            this.id = id;
        }
        @Override public void onPress() { super.onPress(); setChecked(id, selected()); }
        @Override public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            RenderSystem.enableBlend();
            float tint = active ? 1.0F : 0.65F;
            graphics.setColor(tint, tint, tint, alpha);
            graphics.blit(TEXTURE, getX(), getY(), 17, 17, isFocused() ? 20.0F : 0.0F, selected() ? 20.0F : 0.0F, 20, 20, 64, 64);
            graphics.setColor(1, 1, 1, 1);
        }
    }

    private final class LevelSlider extends AbstractSliderButton {
        private final ResourceLocation id;
        private final int min, max;

        LevelSlider(LibraryNetwork.Entry entry, int x, int y, int width, int height) {
            super(x, y, width, height, Component.empty(), 0.0);
            id = entry.id();
            min = minimum(entry);
            max = Math.max(min, entry.maxLevel());
            active = max > min;
            snapValue();
            updateMessage();
        }
        private void syncConflictState(boolean greyedOut) {
            active = !greyedOut && max > min;
            setAlpha(greyedOut ? 0.55F : 1.0F);
            updateMessage();
        }
        @Override public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            float tint = active ? 1.0F : 0.7F;
            graphics.setColor(tint, tint, tint, alpha);
            graphics.blitNineSliced(SLIDER_LOCATION, getX(), getY(), width, height, 20, 4, 200, 20, 0, getTextureY());
            // Vanilla 1.20.1 hard-codes a 20px handle; constrain it to this row's slider height.
            graphics.blitNineSliced(SLIDER_LOCATION, getX() + (int) (value * (width - 8)), getY(), 8, height, 20, 4, 200, 20, 0, getHandleTextureY());
            graphics.setColor(1, 1, 1, 1);
        }
        private void snapValue() { value = max == min ? 0 : (double) (chosenLevels.get(id) - min) / (max - min); }
        @Override protected void updateMessage() {
            List<ResourceLocation> conflicts = conflictsOf(id);
            setTooltip(Tooltip.create(isGreyedOut(id) && !conflicts.isEmpty()
                    ? tr("conflict_help", conflictNames(conflicts))
                    : tr("slider_help", chosenLevels.get(id), max)));
        }
        @Override protected MutableComponent createNarrationMessage() { return tr("slider_help", chosenLevels.get(id), max); }
        @Override protected void applyValue() {
            chosenLevels.put(id, min + (int) Math.round(value * (max - min)));
            snapValue();
            setChecked(id, true);
            updateIcon(id);
        }
        @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
            if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_HOME || key == GLFW.GLFW_KEY_END) {
                int step = hasShiftDown() ? 5 : 1;
                long desired = key == GLFW.GLFW_KEY_HOME ? min : key == GLFW.GLFW_KEY_END ? max :
                        (long) chosenLevels.get(id) + (key == GLFW.GLFW_KEY_LEFT ? -step : step);
                chosenLevels.put(id, (int) Math.max(min, Math.min(max, desired)));
                snapValue();
                setChecked(id, true);
                updateIcon(id);
                updateMessage();
                return true;
            }
            return super.keyPressed(key, scanCode, modifiers);
        }
    }
}
