package egg.client.module.player;

import egg.client.mixin.HandledScreenAccessor;
import egg.client.module.Category;
import egg.client.module.Module;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.MerchantScreen;
import net.minecraft.village.TradeOffer;

public final class VillagerRestock extends Module {
    private static final int DAY = 24_000;
    private static final int WORK_START = 2_000;
    private static final int WORK_END = 9_000;

    public VillagerRestock() {
        super("Villager Restock", "Показывает время до рабочего периода жителя, когда сделки закончились", Category.MISC);
    }

    public void drawTimer(DrawContext context, MerchantScreen screen) {
        if (!isEnabled()) return;
        var client = MinecraftClient.getInstance();
        if (client.world == null) return;
        var handler = screen.getScreenHandler();
        if (!handler.canRefreshTrades() || handler.getRecipes().stream().noneMatch(TradeOffer::isDisabled)) return;

        int until = ticksUntilWork(client.world.getTimeOfDay());
        int seconds = (until + 19) / 20;
        String label = until == 0 ? "Идёт рабочее время"
                : "До работы ~" + (seconds / 60) + ":" + (seconds % 60 < 10 ? "0" : "") + (seconds % 60);
        var bounds = (HandledScreenAccessor) screen;
        int textWidth = client.textRenderer.getWidth(label);
        int x = bounds.getX() + (bounds.getBackgroundWidth() - textWidth) / 2;
        int panelBottom = bounds.getY() + bounds.getBackgroundHeight();
        int y = panelBottom + 17 <= context.getScaledWindowHeight() ? panelBottom + 6 : bounds.getY() - 13;
        if (y < 3) return;
        context.fill(x - 5, y - 3, x + textWidth + 5, y + 10, 0xE51B1C25);
        context.drawTextWithShadow(client.textRenderer, label, x, y, until == 0 ? 0xFFBDE5C8 : 0xFFF2D59F);
    }

    private static int ticksUntilWork(long timeOfDay) {
        int tick = Math.floorMod(timeOfDay, DAY);
        return tick >= WORK_START && tick < WORK_END ? 0 : Math.floorMod(WORK_START - tick, DAY);
    }
}
