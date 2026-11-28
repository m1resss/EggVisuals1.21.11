package egg.client.module.player;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.Slot;

import java.util.regex.Pattern;

public final class ImportantItems extends Module {
    private static final Pattern SPHERE = Pattern.compile("(?iu)\\b(?:сфер[а-яё]*|spheres?|orbs?)\\b",
            Pattern.UNICODE_CHARACTER_CLASS);
    private final BooleanSetting totems = new BooleanSetting("Тотемы", true, "Подсветка тотемов бессмертия");
    private final BooleanSetting apples = new BooleanSetting("Яблоки", true, "Подсветка золотых и зачарованных яблок");
    private final BooleanSetting potions = new BooleanSetting("Зелья", true, "Подсветка зелий силы и мгновенного исцеления");
    private final BooleanSetting spheres = new BooleanSetting("Сферы", true, "Распознаёт серверные сферы по названию и описанию головы");

    public ImportantItems() {
        super("Important Items", "Подсвечивает важные предметы в открытом инвентаре", Category.MISC);
        addSettings(totems, apples, potions, spheres);
    }

    public void drawSlot(DrawContext context, Slot slot) {
        if (!isEnabled() || !slot.hasStack()) return;
        int color = accent(slot.getStack());
        if (color == 0) return;
        int x = slot.x;
        int y = slot.y;
        context.fill(x, y, x + 16, y + 16, (color & 0xFFFFFF) | 0x38000000);
        context.fill(x, y, x + 5, y + 1, color);
        context.fill(x, y + 1, x + 1, y + 5, color);
    }

    private int accent(ItemStack stack) {
        if (totems.get() && stack.isOf(Items.TOTEM_OF_UNDYING)) return 0xFFE4CB76;
        if (apples.get()) {
            if (stack.isOf(Items.ENCHANTED_GOLDEN_APPLE)) return 0xFFE5A3FF;
            if (stack.isOf(Items.GOLDEN_APPLE)) return 0xFFFFC668;
        }
        if (potions.get() && (stack.isOf(Items.POTION) || stack.isOf(Items.SPLASH_POTION) || stack.isOf(Items.LINGERING_POTION))) {
            var contents = stack.get(DataComponentTypes.POTION_CONTENTS);
            if (contents != null) {
                for (var effect : contents.getEffects()) {
                    if (effect.getEffectType().equals(StatusEffects.STRENGTH)) return 0xFFFF8778;
                    if (effect.getEffectType().equals(StatusEffects.INSTANT_HEALTH)) return 0xFFFF8DBA;
                }
            }
        }
        if (spheres.get() && isSphere(stack)) return 0xFF8CDFFF;
        return 0;
    }

    private static boolean isSphere(ItemStack stack) {
        if (!stack.isOf(Items.PLAYER_HEAD)) return false;
        var name = stack.get(DataComponentTypes.CUSTOM_NAME);
        if (name != null && SPHERE.matcher(name.getString()).find()) return true;
        var lore = stack.get(DataComponentTypes.LORE);
        return lore != null && lore.lines().stream().anyMatch(line -> SPHERE.matcher(line.getString()).find());
    }
}
