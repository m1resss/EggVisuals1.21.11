package egg.client.module.misc;

import egg.client.mixin.HandledScreenAccessor;
import egg.client.mixin.ItemCooldownEntryAccessor;
import egg.client.mixin.ItemCooldownManagerAccessor;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BindSetting;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.render.Render2D;
import egg.client.render.font.ClientFont;
import egg.client.util.ColorUtil;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ServerAssistant extends Module {
    private static ServerAssistant instance;

    public static ServerAssistant getInstance() {
        return instance;
    }

    private final ModeSetting server = new ModeSetting("Сервер", "Funtime", "Выбор целевого сервера", "Funtime", "HolyWorld");
    private final BooleanSetting hold = new BooleanSetting("Зажатие", false, "Возврат в предыдущий слот при отжатии бинда");
    private final BooleanSetting hotbarBinds = new BooleanSetting("Бинды в хотбаре", true, "Показывает клавиши спец-предметов в слотах хотбара");

    private final BooleanSetting auctionAssist = new BooleanSetting("Аукционный ассистент", true, "Подсветка самого дешевого товара в аукционе");
    private final BooleanSetting slotPrices = new BooleanSetting("Цены на слотах", true, "Отображение цены прямо над слотами в аукционе");
    private final BooleanSetting unitPriceTooltip = new BooleanSetting("Цена за штуку", true, "Отображение цены за одну штуку в описании товара");
    private final BooleanSetting compareItems = new BooleanSetting("Сравнение предметов", false,
            "Alt показывает отличия. Alt + средняя кнопка закрепляет предмет, а над пустым слотом сбрасывает выбор");
    private final BooleanSetting storageTotal = new BooleanSetting("Сумма хранилища", true, "Отображение общей стоимости в заголовке хранилища");
    private final ItemComparison itemComparison = new ItemComparison();

    private int prevSlot = -1;
    private BindSetting activeHoldBind = null;

    private record ItemBindEntry(Item item, BindSetting bind) {
    }

    private final List<ItemBindEntry> funtimeBinds = new ArrayList<>();
    private final List<ItemBindEntry> holyWorldBinds = new ArrayList<>();

    private BindSetting createBind(String name, Item item, String desc) {
        BindSetting[] ref = new BindSetting[1];
        ref[0] = new BindSetting(name, 0, () -> triggerItem(name, item, ref[0]), () -> releaseItem(ref[0]), desc);
        if ("HolyWorld".equals(desc)) {
            holyWorldBinds.add(new ItemBindEntry(item, ref[0]));
        } else {
            funtimeBinds.add(new ItemBindEntry(item, ref[0]));
        }
        return ref[0];
    }

    private final BindSetting bindTrap = createBind("Трапка", Items.NETHERITE_SCRAP, "Funtime");
    private final BindSetting bindSnowball = createBind("Снежок заморозка", Items.SNOWBALL, "Funtime");
    private final BindSetting bindPlast = createBind("Пласт", Items.DRIED_KELP, "Funtime");
    private final BindSetting bindDisorient = createBind("Дезориентация", Items.ENDER_EYE, "Funtime");
    private final BindSetting bindDust = createBind("Явная пыль", Items.SUGAR, "Funtime");
    private final BindSetting bindWind = createBind("Заряд ветра", Items.WIND_CHARGE, "Funtime");
    private final BindSetting bindFire = createBind("Огненный заряд", Items.FIRE_CHARGE, "Funtime");
    private final BindSetting bindAura = createBind("Божья аура", Items.PHANTOM_MEMBRANE, "Funtime");

    private final BindSetting bindHolyStuff = createBind("Взрывная штучка", Items.FIRE_CHARGE, "HolyWorld");
    private final BindSetting bindHolyStick = createBind("Взрывная палочка", Items.BLAZE_ROD, "HolyWorld");
    private final BindSetting bindHolyTrap = createBind("Взрывная трапка", Items.PRISMARINE_SHARD, "HolyWorld");
    private final BindSetting bindHolyStun = createBind("Стан", Items.NETHER_STAR, "HolyWorld");
    private final BindSetting bindHolySnow = createBind("Ком снега", Items.SNOWBALL, "HolyWorld");

    public ServerAssistant() {
        super("Server Assistant", "Помощник для работы с донат-предметами и аукционом на серверах", Category.MISC);
        instance = this;

        auctionAssist.setVisible(() -> isFuntime());
        slotPrices.setVisible(() -> isFuntime());
        unitPriceTooltip.setVisible(() -> isFuntime());
        storageTotal.setVisible(() -> isFuntime());

        bindTrap.setVisible(() -> isFuntime());
        bindSnowball.setVisible(() -> isFuntime());
        bindPlast.setVisible(() -> isFuntime());
        bindDisorient.setVisible(() -> isFuntime());
        bindDust.setVisible(() -> isFuntime());
        bindWind.setVisible(() -> isFuntime());
        bindFire.setVisible(() -> isFuntime());
        bindAura.setVisible(() -> isFuntime());

        bindHolyStuff.setVisible(() -> server.is("HolyWorld"));
        bindHolyStick.setVisible(() -> server.is("HolyWorld"));
        bindHolyTrap.setVisible(() -> server.is("HolyWorld"));
        bindHolyStun.setVisible(() -> server.is("HolyWorld"));
        bindHolySnow.setVisible(() -> server.is("HolyWorld"));

        addSettings(
                server,
                hold,
                hotbarBinds,
                auctionAssist,
                slotPrices,
                unitPriceTooltip,
                compareItems,
                storageTotal,
                bindTrap,
                bindSnowball,
                bindPlast,
                bindDisorient,
                bindDust,
                bindWind,
                bindFire,
                bindAura,
                bindHolyStuff,
                bindHolyStick,
                bindHolyTrap,
                bindHolyStun,
                bindHolySnow
        );
    }

    public boolean isFuntime() {
        return server.is("Funtime") || server.is("FunTime");
    }

    @Override
    public void onDisable() {
        super.onDisable();
        prevSlot = -1;
        activeHoldBind = null;
        itemComparison.clear();
    }

    public void triggerItem(String name, Item item, BindSetting bind) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null || mc.world == null) return;

        if (mc.player.getItemCooldownManager().isCoolingDown(item.getDefaultStack())) {
            try {
                ItemCooldownManagerAccessor accessor = (ItemCooldownManagerAccessor) mc.player.getItemCooldownManager();
                Object entry = accessor.getEntries().get(Registries.ITEM.getId(item));
                float remaining = entry != null ? Math.max(((ItemCooldownEntryAccessor) entry).getEndTick() - accessor.getTick(), 0) / 20.0f : 0.0f;
                mc.inGameHud.getChatHud().addMessage(Text.literal("§c" + name + " §7- имеет задержку §c" + String.format(Locale.US, "%.1fс", remaining)));
            } catch (Exception e) {
                mc.inGameHud.getChatHud().addMessage(Text.literal("§c" + name + " §7- имеет задержку"));
            }
            return;
        }

        int hotbarSlot = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (stack != null && !stack.isEmpty() && stack.isOf(item)) {
                hotbarSlot = i;
                break;
            }
        }

        if (hotbarSlot == -1) {
            mc.inGameHud.getChatHud().addMessage(Text.literal("§c" + name + " §7- нет в хотбаре"));
            return;
        }

        if (hold.get()) {
            if (prevSlot == -1) {
                prevSlot = mc.player.getInventory().getSelectedSlot();
            }
            activeHoldBind = bind;
        }

        mc.player.getInventory().setSelectedSlot(hotbarSlot);
        if (mc.player.networkHandler != null) {
            mc.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(hotbarSlot));
        }
    }

    public void drawHotbarBind(DrawContext context, int x, int y, PlayerEntity player, ItemStack stack) {
        if (!isEnabled() || !hotbarBinds.get() || stack == null || stack.isEmpty()) return;
        if (player != null && stack == player.getOffHandStack()) return;

        List<ItemBindEntry> entries = isFuntime() ? funtimeBinds : holyWorldBinds;
        BindSetting matched = null;
        for (ItemBindEntry entry : entries) {
            if (entry.bind().getKey() > 0 && stack.isOf(entry.item())) {
                matched = entry.bind();
                break;
            }
        }
        if (matched == null) return;

        String label = formatHotbarKey(matched);
        if (label.isEmpty()) return;

        var font = MinecraftClient.getInstance().textRenderer;
        int textWidth = font.getWidth(label);
        float scale = Math.min(0.85f, 15.0f / Math.max(1.0f, textWidth));
        var matrices = context.getMatrices();
        context.createNewRootLayer();
        matrices.pushMatrix();
        matrices.translate(x + 0.5f, y + 0.5f);
        matrices.scale(scale, scale);
        context.drawText(font, label, 0, 0, 0xFFFFFFFF, true);
        matrices.popMatrix();
    }

    private static String formatHotbarKey(BindSetting bind) {
        int key = bind.getKey();
        if (key <= 0) return "";
        if (key >= 1000) {
            int btn = key - 1000;
            return switch (btn) {
                case 0 -> "LMB";
                case 1 -> "RMB";
                case 2 -> "Mid";
                default -> "Bu" + (btn + 1);
            };
        }
        return switch (key) {
            case GLFW.GLFW_KEY_LEFT_ALT, GLFW.GLFW_KEY_RIGHT_ALT -> "Alt";
            case GLFW.GLFW_KEY_CAPS_LOCK -> "Cap";
            case GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_RIGHT_SHIFT -> "Shf";
            case GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_RIGHT_CONTROL -> "Ctr";
            case GLFW.GLFW_KEY_SPACE -> "Spc";
            case GLFW.GLFW_KEY_TAB -> "Tab";
            case GLFW.GLFW_KEY_ENTER -> "Ent";
            case GLFW.GLFW_KEY_BACKSPACE -> "Bck";
            case GLFW.GLFW_KEY_UP -> "Up";
            case GLFW.GLFW_KEY_DOWN -> "Dn";
            case GLFW.GLFW_KEY_LEFT -> "Lt";
            case GLFW.GLFW_KEY_RIGHT -> "Rt";
            default -> bind.getKeyName();
        };
    }

    public void releaseItem(BindSetting bind) {
        if (!isEnabled() || !hold.get()) return;
        if (activeHoldBind == bind && prevSlot != -1) {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null && mc.player != null && prevSlot >= 0 && prevSlot < 9) {
                mc.player.getInventory().setSelectedSlot(prevSlot);
                if (mc.player.networkHandler != null) {
                    mc.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(prevSlot));
                }
            }
            prevSlot = -1;
            activeHoldBind = null;
        }
    }

    public static long getAuctionItemPrice(ItemStack itemStack) {
        if (itemStack == null || itemStack.isEmpty()) {
            return -1L;
        }
        if (itemStack.getItem() == Items.GRAY_DYE) {
            return -1L;
        }
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc == null || mc.player == null) return -1L;
            List<Text> tooltip = itemStack.getTooltip(Item.TooltipContext.DEFAULT, mc.player, TooltipType.BASIC);
            if (tooltip == null || tooltip.size() <= 1) {
                return -1L;
            }
            for (int i = 1; i < tooltip.size(); i++) {
                String line = tooltip.get(i).getString();
                if (line.contains("Товар не актуален")) {
                    return -1L;
                }
                String lower = line.toLowerCase(Locale.ROOT);
                if ((lower.contains("цена") || lower.contains("ценa")) && !lower.contains("штук") && !lower.contains("шт.")) {
                    int colonIdx = line.indexOf(':');
                    String after = colonIdx != -1 ? line.substring(colonIdx + 1) : line;
                    String digitsOnly = after.replaceAll("[^0-9]", "");
                    if (!digitsOnly.isEmpty()) {
                        try {
                            long total = Long.parseLong(digitsOnly);
                            int count = Math.max(1, itemStack.getCount());
                            return total / count;
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return -1L;
    }

    public static String formatCompactPrice(long price) {
        if (price <= 0) return "";
        if (price < 1000) return String.valueOf(price);
        if (price < 1_000_000) {
            double val = price / 1000.0;
            if (price % 1000 == 0 || val >= 10) {
                return String.format(Locale.US, "%.0fк", val);
            }
            String s = String.format(Locale.US, "%.1fк", val);
            return s.endsWith(".0к") ? s.replace(".0к", "к") : s;
        }
        if (price < 1_000_000_000L) {
            double val = price / 1_000_000.0;
            if (price % 1_000_000 == 0 || val >= 10) {
                return String.format(Locale.US, "%.0fкк", val);
            }
            String s = String.format(Locale.US, "%.1fкк", val);
            return s.endsWith(".0кк") ? s.replace(".0кк", "кк") : s;
        }
        double val = price / 1_000_000_000.0;
        String s = String.format(Locale.US, "%.1fккк", val);
        return s.endsWith(".0ккк") ? s.replace(".0ккк", "ккк") : s;
    }

    public void renderAuctionOverlay(DrawContext context, HandledScreen<?> screen, int mouseX, int mouseY) {
        if (!isEnabled()) return;
        if (!(screen instanceof GenericContainerScreen containerScreen)) return;

        List<Slot> slots = screen.getScreenHandler().slots;
        if (slots == null || slots.size() < 45) return;

        int chestSlots = slots.size() - 36;
        if (chestSlots <= 0) return;

        HandledScreenAccessor accessor = (HandledScreenAccessor) screen;
        int guiX = accessor.getX();
        int guiY = accessor.getY();

        Slot cheapest = null;
        long minPrice = Long.MAX_VALUE;

        for (int i = 0; i < chestSlots; i++) {
            Slot slot = slots.get(i);
            if (!slot.hasStack()) continue;
            long p = getAuctionItemPrice(slot.getStack());
            if (p > 0 && p < minPrice) {
                minPrice = p;
                cheapest = slot;
            }
        }

        if (auctionAssist.get() && cheapest != null) {
            float pulse = (float) ((Math.sin((System.currentTimeMillis() % 100000) / 100.0) + 1.0) * 0.5);
            int glowAlpha = (int) (120 + 135 * pulse);
            int borderCol = ColorUtil.rgba(74, 222, 128, glowAlpha);
            int bgTint = ColorUtil.rgba(74, 222, 128, (int) (25 + 30 * pulse));
            float slotX = guiX + cheapest.x;
            float slotY = guiY + cheapest.y;

            Render2D.drawRect(context, slotX, slotY, 16.0f, 16.0f, bgTint);
            Render2D.drawRect(context, slotX - 1.0f, slotY - 1.0f, 18.0f, 1.0f, borderCol);
            Render2D.drawRect(context, slotX - 1.0f, slotY + 16.0f, 18.0f, 1.0f, borderCol);
            Render2D.drawRect(context, slotX - 1.0f, slotY, 1.0f, 16.0f, borderCol);
            Render2D.drawRect(context, slotX + 16.0f, slotY, 1.0f, 16.0f, borderCol);
        }

        if (slotPrices.get()) {
            for (int i = 0; i < chestSlots; i++) {
                Slot slot = slots.get(i);
                if (!slot.hasStack()) continue;
                long p = getAuctionItemPrice(slot.getStack());
                if (p <= 0) continue;
                String text = formatCompactPrice(p);
                if (text.isEmpty()) continue;

                boolean isCheapest = (slot == cheapest);
                float fontW = ClientFont.getWidth(text, ClientFont.SF_BOLD);
                float scale = Math.min(0.62f, 13.5f / Math.max(1.0f, fontW));
                float scaledW = fontW * scale;
                float bw = Math.max(10.0f, Math.min(16.5f, scaledW + 3.0f));
                float bh = 8.0f;
                float slotX = guiX + slot.x;
                float slotY = guiY + slot.y;
                float bx = slotX + 8.0f - bw / 2.0f;
                float by = slotY + 0.5f;

                int ix = Math.round(bx);
                int iy = Math.round(by);
                int iw = Math.round(bw);
                int ih = Math.round(bh);

                int bgCol = isCheapest ? 0xF00A2518 : 0xEE0B0C12;
                int borderCol = isCheapest ? ColorUtil.rgba(74, 222, 128, 230) : ColorUtil.rgba(255, 255, 255, 45);
                int textColor = isCheapest ? 0xFF4ADE80 : 0xFFFFFFFF;

                Render2D.drawRect(context, ix + 1, iy, iw - 2, 1, borderCol);
                Render2D.drawRect(context, ix + 1, iy + ih - 1, iw - 2, 1, borderCol);
                Render2D.drawRect(context, ix, iy + 1, 1, ih - 2, borderCol);
                Render2D.drawRect(context, ix + iw - 1, iy + 1, 1, ih - 2, borderCol);
                Render2D.drawRect(context, ix + 1, iy + 1, iw - 2, ih - 2, bgCol);

                float cx = ix + iw / 2.0f;
                float cy = iy + ih / 2.0f;
                float tx = cx - scaledW / 2.0f;
                float ty = cy - (ClientFont.FONT_HEIGHT * scale) / 2.0f;
                ClientFont.drawScaled(context, text, tx, ty, scale, ClientFont.SF_BOLD, textColor);
            }
        }
    }

    public Text modifyTitle(Text title, HandledScreen<?> screen) {
        if (!isEnabled() || !storageTotal.get()) return title;
        if (title == null) return title;
        String raw = title.getString();
        if (!raw.contains("Хранилище")) return title;

        List<Slot> slots = screen.getScreenHandler().slots;
        if (slots == null) return title;

        long sum = 0L;
        for (Slot slot : slots) {
            if (slot.hasStack()) {
                long p = getAuctionItemPrice(slot.getStack());
                if (p > 0) {
                    sum += p * Math.max(1, slot.getStack().getCount());
                }
            }
        }

        if (sum <= 0) return title;
        String suffix = " - " + formatCompactPrice(sum);
        MutableText result = Text.empty();
        result.append(title);
        result.append(Text.literal(suffix).formatted(Formatting.GREEN));
        return result;
    }

    public boolean pinComparisonItem(HandledScreen<?> screen) {
        if (!isEnabled() || !compareItems.get() || !ItemComparison.isAltHeld()) return false;
        Slot slot = ((HandledScreenAccessor) screen).getFocusedSlot();
        if (slot == null) return false;
        itemComparison.pin(MinecraftClient.getInstance(), slot.getStack());
        return true;
    }

    public void modifyTooltip(ItemStack stack, List<Text> lines) {
        addUnitPrice(stack, lines);
        MinecraftClient client = MinecraftClient.getInstance();
        if (!isEnabled() || !compareItems.get() || !ItemComparison.isAltHeld()
                || !(client.currentScreen instanceof HandledScreen<?> screen)) return;
        Slot focused = ((HandledScreenAccessor) screen).getFocusedSlot();
        if (focused != null && focused.getStack() == stack) {
            itemComparison.append(client, stack, lines);
        }
    }

    private void addUnitPrice(ItemStack stack, List<Text> lines) {
        if (!isEnabled() || !unitPriceTooltip.get()) return;
        if (stack == null || stack.isEmpty() || stack.getCount() <= 1) return;
        long unit = getAuctionItemPrice(stack);
        if (unit <= 0) return;

        for (int i = 0; i < lines.size(); i++) {
            String str = lines.get(i).getString();
            if (str.contains("Цена:") || str.contains("Ценa:") || str.contains("$")) {
                MutableText unitLine = Text.literal("$ ").formatted(Formatting.GREEN)
                        .append(Text.literal("Цена за штуку: ").formatted(Formatting.GRAY))
                        .append(Text.literal(String.format(Locale.US, "%,d", unit)).formatted(Formatting.GREEN));
                lines.add(i + 1, unitLine);
                return;
            }
        }
    }
}
