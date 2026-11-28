package egg.client.ui.section;

import egg.client.config.ConfigManager;
import egg.client.config.ConfigManager.ConfigMeta;
import egg.client.module.Category;
import egg.client.render.GuiOverlays;
import egg.client.render.IconRenderer;
import egg.client.render.Render2D;
import egg.client.render.font.ClientFont;
import egg.client.ui.theme.FrostedSurface;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import egg.client.util.GuiSoundManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;

public class ConfigsPanel {
    private static final Identifier ICON_DOWNLOAD = Identifier.of("egg", "textures/icons/gui_download.png");
    private static final Identifier ICON_REFRESH = Identifier.of("egg", "textures/icons/gui_refresh.png");
    private static final Identifier ICON_FOLDER = Identifier.of("egg", "textures/icons/gui_folder.png");
    private static final Identifier ICON_EDIT = Identifier.of("egg", "textures/icons/gui_edit.png");
    private static final Identifier ICON_TRASH = Identifier.of("egg", "textures/icons/gui_trash.png");

    private static final float BOTTOM_H = 22.0f;
    private static final float BOTTOM_GAP = 8.0f;
    private static final float ROW_H = 31.0f;
    private static final float ROW_GAP = 4.5f;
    private static final SimpleDateFormat DATE_FMT = new SimpleDateFormat("dd.MM HH:mm");

    private static List<ConfigMeta> cachedConfigs = Collections.emptyList();
    private static boolean dirty = true;

    private static String renamingConfig = null;
    private static StringBuilder renameBuffer = new StringBuilder();
    private static final StringBuilder nameInputBuffer = new StringBuilder();
    private static boolean nameInputFocused = false;
    private static long lastCaretBlink = 0L;

    private static String lastClickedRow = null;
    private static long lastClickTime = 0L;

    private static String statusText = "";
    private static boolean statusError = false;
    private static long statusUntilMs = 0L;

    private static float scrollOffset;
    private static float targetScroll;
    private static float maxScroll;

    private record Bounds(float x, float y, float w, float h) {
        float centerX() { return x + w * 0.5f; }
        float centerY() { return y + h * 0.5f; }

        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }

        void clip(DrawContext context) {
            Render2D.enableScissor(context, x, y, x + w, y + h);
        }
    }

    private record Layout(
            Bounds card,
            Bounds refreshBtn,
            Bounds folderBtn,
            Bounds list,
            Bounds inputBox,
            Bounds createBtn,
            Bounds updateActiveBtn
    ) {}

    private record RowBounds(Bounds row, Bounds loadBtn, Bounds updateBtn, Bounds editBtn, Bounds deleteBtn) {}

    private ConfigsPanel() {}

    public static void markDirty() {
        dirty = true;
    }

    public static boolean isTyping() {
        return nameInputFocused || renamingConfig != null;
    }

    private static List<ConfigMeta> getConfigsCached() {
        if (dirty) {
            cachedConfigs = ConfigManager.getConfigMetas();
            dirty = false;
        }
        return cachedConfigs;
    }

    public static void render(DrawContext context, float x, float y, float w, float h,
                              float mouseX, float mouseY, float alpha, boolean blurred) {
        Bounds area = new Bounds(x, y, w, h);
        if (!area.contains(mouseX, mouseY)) {
            mouseX = Float.NaN;
            mouseY = Float.NaN;
        }

        List<ConfigMeta> configs = getConfigsCached();
        if (renamingConfig != null && configs.stream().noneMatch(c -> c.name().equals(renamingConfig))) {
            renamingConfig = null;
        }

        Layout layout = computeLayout(area);
        renderMainCard(context, layout, configs, mouseX, mouseY, alpha, blurred);
        renderBottomBar(context, layout, mouseX, mouseY, alpha);
    }

    private static void renderMainCard(DrawContext context, Layout layout, List<ConfigMeta> configs,
                                       float mouseX, float mouseY, float alpha, boolean blurred) {
        Bounds card = layout.card;
        FrostedSurface.draw(context, card.x, card.y, card.w, card.h, 8.0f,
                Theme.getCardBg(), alpha, 0.61f, blurred);

        IconRenderer.drawCategoryIcon(context, Category.CONFIGS, card.x + 10.0f, card.y + 8.5f, 9.5f,
                ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));
        String title = "Локальные конфиги";
        ClientFont.drawScaled(context, title, card.x + 23.0f, card.y + 9.0f, 0.94f, ClientFont.SF_MEDIUM,
                ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));

        float afterTitleX = card.x + 23.0f + ClientFont.getWidth(title, ClientFont.SF_MEDIUM) * 0.94f + 8.0f;
        long now = System.currentTimeMillis();
        if (!statusText.isEmpty() && now < statusUntilMs && afterTitleX + 60.0f < layout.refreshBtn.x) {
            float fade = Math.min(1.0f, (statusUntilMs - now) / 350.0f);
            int stCol = statusError ? 0xFFFF8890 : 0xFF7BE3A8;
            String trimmedStatus = trimText(statusText, ClientFont.SF_REGULAR, 0.76f,
                    layout.refreshBtn.x - afterTitleX - 10.0f);
            ClientFont.drawScaled(context, trimmedStatus, afterTitleX, card.y + 10.2f, 0.76f, ClientFont.SF_REGULAR,
                    ColorUtil.withAlphaFloat(stCol, alpha * fade));
        }

        String countLabel = formatConfigsCount(configs.size());
        float cw = ClientFont.getWidth(countLabel, ClientFont.SF_REGULAR) * 0.78f;
        ClientFont.drawScaled(context, countLabel, layout.refreshBtn.x - 8.0f - cw, card.y + 10.0f, 0.78f,
                ClientFont.SF_REGULAR, ColorUtil.withAlphaFloat(Theme.TEXT_MUTED, alpha));

        renderHeaderIconBtn(context, layout.refreshBtn, ICON_REFRESH, "Обновить список", mouseX, mouseY, alpha);
        renderHeaderIconBtn(context, layout.folderBtn, ICON_FOLDER, "Открыть папку конфигов", mouseX, mouseY, alpha);

        Bounds list = layout.list;
        float contentH = Math.max(0.0f, configs.size() * (ROW_H + ROW_GAP) - ROW_GAP);
        maxScroll = Math.max(0.0f, contentH - list.h);
        targetScroll = Math.clamp(targetScroll, 0.0f, maxScroll);
        scrollOffset += (targetScroll - scrollOffset) * 0.25f;
        scrollOffset = Math.clamp(scrollOffset, 0.0f, maxScroll);

        if (configs.isEmpty()) {
            ClientFont.drawCenteredScaled(context, "Локальных конфигов пока нет", list.centerX(), list.centerY() - 5.0f,
                    0.88f, ClientFont.SF_MEDIUM, ColorUtil.withAlphaFloat(Theme.TEXT_MUTED, alpha));
            ClientFont.drawCenteredScaled(context, "Введите имя снизу и нажмите «Создать»", list.centerX(), list.centerY() + 8.0f,
                    0.76f, ClientFont.SF_REGULAR, ColorUtil.withAlphaFloat(Theme.TEXT_DIM, alpha));
            return;
        }

        String activeName = ConfigManager.getCurrentConfig();
        float rowMouseX = list.contains(mouseX, mouseY) ? mouseX : Float.NaN;
        float rowMouseY = list.contains(mouseX, mouseY) ? mouseY : Float.NaN;
        float rowDrawW = maxScroll > 0.5f ? list.w - 6.0f : list.w;

        list.clip(context);
        try {
            for (int i = 0; i < configs.size(); i++) {
                float ry = list.y + i * (ROW_H + ROW_GAP) - scrollOffset;
                if (ry + ROW_H < list.y || ry > list.y + list.h) continue;
                ConfigMeta meta = configs.get(i);
                RowBounds rb = rowBounds(list.x, ry, rowDrawW);
                boolean active = meta.name().equals(activeName);
                renderConfigRow(context, rb, meta, active, rowMouseX, rowMouseY, alpha);
            }
        } finally {
            Render2D.disableScissor(context);
        }

        if (maxScroll > 0.5f) {
            float barX = list.x + list.w - 3.0f;
            float trackH = list.h;
            float thumbH = Math.max(18.0f, trackH * (list.h / contentH));
            float thumbY = list.y + (scrollOffset / maxScroll) * (trackH - thumbH);
            Render2D.drawRoundedRect(context, barX, list.y, 2.0f, trackH, 1.0f,
                    ColorUtil.rgba(255, 255, 255, Math.round(14 * alpha)));
            Render2D.drawRoundedRect(context, barX, thumbY, 2.0f, thumbH, 1.0f,
                    ColorUtil.rgba(255, 255, 255, Math.round(52 * alpha)));
        }
    }

    private static void renderHeaderIconBtn(DrawContext context, Bounds btn, Identifier icon, String tooltip,
                                            float mouseX, float mouseY, float alpha) {
        boolean hov = btn.contains(mouseX, mouseY);
        int bg = hov
                ? ColorUtil.rgba(255, 255, 255, Math.round(28 * alpha))
                : ColorUtil.rgba(255, 255, 255, Math.round(12 * alpha));
        int border = hov
                ? ColorUtil.rgba(255, 255, 255, Math.round(46 * alpha))
                : ColorUtil.rgba(255, 255, 255, Math.round(20 * alpha));
        Render2D.drawRoundedRect(context, btn.x, btn.y, btn.w, btn.h, 4.5f, bg);
        Render2D.drawRoundedOutline(context, btn.x, btn.y, btn.w, btn.h, 4.5f, 0.7f, border);
        IconRenderer.drawTextureCentered(context, icon, btn.centerX(), btn.centerY(), 8.5f,
                ColorUtil.withAlphaFloat(hov ? Theme.TEXT_TITLE : Theme.TEXT_SUB, alpha));
        if (hov) {
            GuiOverlays.defer(context, () -> renderTooltip(context, tooltip, mouseX, mouseY, alpha));
        }
    }

    private static void renderConfigRow(DrawContext context, RowBounds rb, ConfigMeta meta, boolean active,
                                        float mouseX, float mouseY, float alpha) {
        Bounds row = rb.row;
        boolean hovered = row.contains(mouseX, mouseY);
        int bg = active
                ? ColorUtil.rgba(28, 32, 44, Math.round(190 * alpha))
                : hovered
                        ? ColorUtil.rgba(25, 28, 38, Math.round(168 * alpha))
                        : ColorUtil.rgba(19, 21, 29, Math.round(145 * alpha));
        int border = active
                ? ColorUtil.withAlphaFloat(ColorUtil.interpolate(0xFFFFFFFF, Theme.getAccent(), 0.55f), 0.42f * alpha)
                : hovered
                        ? ColorUtil.rgba(255, 255, 255, Math.round(32 * alpha))
                        : ColorUtil.rgba(255, 255, 255, Math.round(16 * alpha));

        Render2D.drawRoundedRect(context, row.x, row.y, row.w, row.h, 6.0f, bg);
        Render2D.drawRoundedOutline(context, row.x, row.y, row.w, row.h, 6.0f, 0.75f, border);

        int iconCol = active
                ? ColorUtil.withAlphaFloat(ColorUtil.interpolate(Theme.getAccent(), Theme.TEXT_TITLE, 0.25f), alpha)
                : ColorUtil.withAlphaFloat(Theme.TEXT_MUTED, alpha);
        IconRenderer.drawCategoryIcon(context, Category.CONFIGS, row.x + 8.5f, row.centerY() - 5.0f, 10.0f, iconCol);

        float textX = row.x + 23.0f;
        float maxTextW = Math.max(24.0f, rb.loadBtn.x - textX - 8.0f);

        if (meta.name().equals(renamingConfig)) {
            String editStr = renameBuffer.toString();
            String disp = trimText(editStr, ClientFont.SF_MEDIUM, 0.88f, maxTextW - 4.0f);
            ClientFont.drawScaled(context, disp, textX, row.y + 5.0f, 0.88f, ClientFont.SF_MEDIUM,
                    ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));
            if (((System.currentTimeMillis() - lastCaretBlink) / 500L) % 2L == 0L) {
                float cw = ClientFont.getWidth(disp, ClientFont.SF_MEDIUM) * 0.88f;
                Render2D.drawRect(context, textX + cw + 0.8f, row.y + 5.5f, 0.85f, 9.5f,
                        ColorUtil.withAlphaFloat(Theme.getAccent(), alpha));
            }
        } else {
            float badgeReserve = active ? 46.0f : 0.0f;
            String displayName = trimText(meta.name(), ClientFont.SF_MEDIUM, 0.88f, Math.max(20.0f, maxTextW - badgeReserve));
            ClientFont.drawScaled(context, displayName, textX, row.y + 5.0f, 0.88f, ClientFont.SF_MEDIUM,
                    ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));
            if (active) {
                float nameW = ClientFont.getWidth(displayName, ClientFont.SF_MEDIUM) * 0.88f;
                float bx = textX + nameW + 5.0f;
                float by = row.y + 5.2f;
                float bw = 38.0f;
                float bh = 10.5f;
                int pillBg = ColorUtil.withAlphaFloat(Theme.getAccent(), 0.22f * alpha);
                int pillBrd = ColorUtil.withAlphaFloat(Theme.getAccent(), 0.45f * alpha);
                Render2D.drawRoundedRect(context, bx, by, bw, bh, 3.5f, pillBg);
                Render2D.drawRoundedOutline(context, bx, by, bw, bh, 3.5f, 0.6f, pillBrd);
                ClientFont.drawCenteredScaled(context, "активен", bx + bw * 0.5f, by + bh * 0.5f, 0.66f,
                        ClientFont.SF_MEDIUM, ColorUtil.withAlphaFloat(ColorUtil.interpolate(Theme.getAccent(), 0xFFFFFFFF, 0.55f), alpha));
            }
        }

        String dateStr = meta.lastModifiedMillis() > 0L ? DATE_FMT.format(new Date(meta.lastModifiedMillis())) : "локальный";
        String subLabel = formatEnabledModules(meta.enabledModules()) + " · " + dateStr;
        ClientFont.drawScaled(context, trimText(subLabel, ClientFont.SF_REGULAR, 0.74f, maxTextW),
                textX, row.y + 16.5f, 0.74f, ClientFont.SF_REGULAR,
                ColorUtil.withAlphaFloat(Theme.TEXT_MUTED, alpha));

        renderPillAction(context, rb.loadBtn, ICON_DOWNLOAD, "Загрузить", "Загрузить конфиг", mouseX, mouseY, alpha, active);
        renderPillAction(context, rb.updateBtn, ICON_REFRESH, "Обновить", "Перезаписать текущими настройками", mouseX, mouseY, alpha, false);

        boolean editHov = rb.editBtn.contains(mouseX, mouseY);
        boolean editing = meta.name().equals(renamingConfig);
        if (editHov || editing) {
            Render2D.drawRoundedRect(context, rb.editBtn.x, rb.editBtn.y, rb.editBtn.w, rb.editBtn.h, 4.5f,
                    ColorUtil.rgba(255, 255, 255, Math.round((editing ? 32 : 22) * alpha)));
        }
        int editCol = ColorUtil.withAlphaFloat((editHov || editing) ? Theme.TEXT_TITLE : Theme.TEXT_MUTED, alpha);
        IconRenderer.drawTextureCentered(context, ICON_EDIT, rb.editBtn.centerX(), rb.editBtn.centerY(), 8.5f, editCol);
        if (editHov) {
            GuiOverlays.defer(context, () -> renderTooltip(context, "Переименовать", mouseX, mouseY, alpha));
        }

        boolean delHov = rb.deleteBtn.contains(mouseX, mouseY);
        if (delHov) {
            Render2D.drawRoundedRect(context, rb.deleteBtn.x, rb.deleteBtn.y, rb.deleteBtn.w, rb.deleteBtn.h, 4.5f,
                    ColorUtil.rgba(235, 85, 95, Math.round(48 * alpha)));
        }
        int delCol = ColorUtil.withAlphaFloat(delHov ? 0xFFFF8890 : Theme.TEXT_MUTED, alpha);
        IconRenderer.drawTextureCentered(context, ICON_TRASH, rb.deleteBtn.centerX(), rb.deleteBtn.centerY(), 8.5f, delCol);
        if (delHov) {
            GuiOverlays.defer(context, () -> renderTooltip(context, "Удалить конфиг", mouseX, mouseY, alpha));
        }
    }

    private static void renderPillAction(DrawContext context, Bounds btn, Identifier icon, String label, String tooltip,
                                         float mouseX, float mouseY, float alpha, boolean accentTint) {
        boolean hov = btn.contains(mouseX, mouseY);
        int bg = hov
                ? ColorUtil.rgba(255, 255, 255, Math.round(30 * alpha))
                : accentTint
                        ? ColorUtil.withAlphaFloat(Theme.getAccent(), 0.14f * alpha)
                        : ColorUtil.rgba(255, 255, 255, Math.round(14 * alpha));
        int border = hov
                ? ColorUtil.rgba(255, 255, 255, Math.round(48 * alpha))
                : accentTint
                        ? ColorUtil.withAlphaFloat(Theme.getAccent(), 0.34f * alpha)
                        : ColorUtil.rgba(255, 255, 255, Math.round(22 * alpha));
        Render2D.drawRoundedRect(context, btn.x, btn.y, btn.w, btn.h, 4.5f, bg);
        Render2D.drawRoundedOutline(context, btn.x, btn.y, btn.w, btn.h, 4.5f, 0.7f, border);
        int col = ColorUtil.withAlphaFloat(hov ? 0xFFFFFFFF : Theme.TEXT_SUB, alpha);
        IconRenderer.drawTextureCentered(context, icon, btn.x + 8.5f, btn.centerY(), 8.0f, col);
        ClientFont.drawScaled(context, label, btn.x + 15.0f, btn.y + 4.5f, 0.76f, ClientFont.SF_MEDIUM, col);
        if (hov) {
            GuiOverlays.defer(context, () -> renderTooltip(context, tooltip, mouseX, mouseY, alpha));
        }
    }

    private static void renderBottomBar(DrawContext context, Layout layout, float mouseX, float mouseY, float alpha) {
        Bounds input = layout.inputBox;
        boolean inputHov = input.contains(mouseX, mouseY);
        int inBg = nameInputFocused
                ? ColorUtil.rgba(24, 27, 36, Math.round(230 * alpha))
                : ColorUtil.rgba(16, 18, 25, Math.round(210 * alpha));
        int inBorder = nameInputFocused
                ? ColorUtil.withAlphaFloat(Theme.getAccent(), 0.72f * alpha)
                : inputHov
                        ? ColorUtil.rgba(255, 255, 255, Math.round(44 * alpha))
                        : ColorUtil.rgba(255, 255, 255, Math.round(22 * alpha));
        Render2D.drawRoundedRect(context, input.x, input.y, input.w, input.h, 6.0f, inBg);
        Render2D.drawRoundedOutline(context, input.x, input.y, input.w, input.h, 6.0f, 0.8f, inBorder);

        String raw = nameInputBuffer.toString();
        float maxInW = input.w - 14.0f;
        if (raw.isEmpty() && !nameInputFocused) {
            ClientFont.drawScaled(context, "Название конфига", input.x + 8.0f, input.y + 6.5f, 0.82f,
                    ClientFont.SF_REGULAR, ColorUtil.withAlphaFloat(Theme.TEXT_MUTED, alpha));
        } else {
            String vis = trimText(raw, ClientFont.SF_REGULAR, 0.84f, maxInW);
            ClientFont.drawScaled(context, vis, input.x + 8.0f, input.y + 6.5f, 0.84f, ClientFont.SF_REGULAR,
                    ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));
            if (nameInputFocused && ((System.currentTimeMillis() - lastCaretBlink) / 500L) % 2L == 0L) {
                float cw = ClientFont.getWidth(vis, ClientFont.SF_REGULAR) * 0.84f;
                Render2D.drawRect(context, input.x + 8.0f + cw + 1.0f, input.y + 5.5f, 0.9f, 11.0f,
                        ColorUtil.withAlphaFloat(Theme.getAccent(), alpha));
            }
        }

        Bounds create = layout.createBtn;
        boolean createHov = create.contains(mouseX, mouseY);
        int createBg = createHov
                ? ColorUtil.rgba(34, 38, 50, Math.round(225 * alpha))
                : ColorUtil.rgba(20, 22, 30, Math.round(210 * alpha));
        int createBorder = createHov
                ? ColorUtil.rgba(255, 255, 255, Math.round(52 * alpha))
                : ColorUtil.rgba(255, 255, 255, Math.round(24 * alpha));
        Render2D.drawRoundedRect(context, create.x, create.y, create.w, create.h, 6.0f, createBg);
        Render2D.drawRoundedOutline(context, create.x, create.y, create.w, create.h, 6.0f, 0.8f, createBorder);
        ClientFont.drawCenteredScaled(context, "+ Создать", create.centerX(), create.centerY(), 0.82f,
                ClientFont.SF_MEDIUM, ColorUtil.withAlphaFloat(createHov ? 0xFFFFFFFF : Theme.TEXT_SUB, alpha));

        Bounds upd = layout.updateActiveBtn;
        boolean updHov = upd.contains(mouseX, mouseY);
        int updBg = ColorUtil.withAlphaFloat(Theme.getAccent(), (updHov ? 0.28f : 0.18f) * alpha);
        int updBorder = ColorUtil.withAlphaFloat(Theme.getAccent(), (updHov ? 0.65f : 0.42f) * alpha);
        Render2D.drawRoundedRect(context, upd.x, upd.y, upd.w, upd.h, 6.0f, updBg);
        Render2D.drawRoundedOutline(context, upd.x, upd.y, upd.w, upd.h, 6.0f, 0.8f, updBorder);
        ClientFont.drawCenteredScaled(context, "Обновить кфг", upd.centerX(), upd.centerY(), 0.82f,
                ClientFont.SF_MEDIUM, ColorUtil.withAlphaFloat(updHov ? 0xFFFFFFFF : ColorUtil.interpolate(Theme.getAccent(), 0xFFFFFFFF, 0.65f), alpha));
    }

    public static boolean mouseClicked(float x, float y, float w, float h, double mouseX, double mouseY, int button) {
        Bounds area = new Bounds(x, y, w, h);
        if (button != 0 || !area.contains(mouseX, mouseY)) {
            nameInputFocused = false;
            commitRenameIfActive();
            return false;
        }

        Layout layout = computeLayout(area);

        if (layout.inputBox.contains(mouseX, mouseY)) {
            commitRenameIfActive();
            nameInputFocused = true;
            lastCaretBlink = System.currentTimeMillis();
            GuiSoundManager.playSelect();
            return true;
        }
        nameInputFocused = false;

        if (layout.createBtn.contains(mouseX, mouseY)) {
            commitRenameIfActive();
            createFromInput();
            GuiSoundManager.playSelect();
            return true;
        }

        if (layout.updateActiveBtn.contains(mouseX, mouseY)) {
            commitRenameIfActive();
            String active = ConfigManager.getCurrentConfig();
            if (ConfigManager.save(active)) {
                setStatus("Обновлён: " + active, false);
            } else {
                setStatus("Ошибка обновления", true);
            }
            markDirty();
            GuiSoundManager.playSelect();
            return true;
        }

        if (layout.refreshBtn.contains(mouseX, mouseY)) {
            commitRenameIfActive();
            markDirty();
            setStatus("Список обновлён", false);
            GuiSoundManager.playSelect();
            return true;
        }

        if (layout.folderBtn.contains(mouseX, mouseY)) {
            commitRenameIfActive();
            ConfigManager.openConfigDir();
            GuiSoundManager.playSelect();
            return true;
        }

        if (layout.list.contains(mouseX, mouseY)) {
            List<ConfigMeta> configs = getConfigsCached();
            float rowDrawW = maxScroll > 0.5f ? layout.list.w - 6.0f : layout.list.w;
            for (int i = 0; i < configs.size(); i++) {
                float ry = layout.list.y + i * (ROW_H + ROW_GAP) - scrollOffset;
                if (ry + ROW_H < layout.list.y || ry > layout.list.y + layout.list.h) continue;
                RowBounds rb = rowBounds(layout.list.x, ry, rowDrawW);
                if (!rb.row.contains(mouseX, mouseY)) continue;

                String name = configs.get(i).name();
                if (rb.deleteBtn.contains(mouseX, mouseY)) {
                    if (configs.size() <= 1) {
                        setStatus("Нельзя удалить последний", true);
                    } else {
                        if (name.equals(renamingConfig)) renamingConfig = null;
                        if (ConfigManager.delete(name)) {
                            setStatus("Удалён: " + name, false);
                            markDirty();
                        } else {
                            setStatus("Не удалось удалить", true);
                        }
                    }
                    GuiSoundManager.playSelect();
                    return true;
                }

                if (rb.editBtn.contains(mouseX, mouseY)) {
                    if (name.equals(renamingConfig)) {
                        commitRenameIfActive();
                    } else {
                        commitRenameIfActive();
                        renamingConfig = name;
                        renameBuffer = new StringBuilder(name);
                        lastCaretBlink = System.currentTimeMillis();
                    }
                    GuiSoundManager.playSelect();
                    return true;
                }

                if (rb.updateBtn.contains(mouseX, mouseY)) {
                    commitRenameIfActive();
                    if (ConfigManager.save(name)) {
                        setStatus("Обновлён: " + name, false);
                        markDirty();
                    } else {
                        setStatus("Ошибка сохранения", true);
                    }
                    GuiSoundManager.playSelect();
                    return true;
                }

                if (rb.loadBtn.contains(mouseX, mouseY)) {
                    commitRenameIfActive();
                    loadConfigByName(name);
                    GuiSoundManager.playSelect();
                    return true;
                }

                commitRenameIfActive();
                long now = System.currentTimeMillis();
                if (name.equals(lastClickedRow) && now - lastClickTime <= 380L) {
                    loadConfigByName(name);
                    lastClickedRow = null;
                } else {
                    lastClickedRow = name;
                    lastClickTime = now;
                }
                GuiSoundManager.playSelect();
                return true;
            }
        }

        commitRenameIfActive();
        return false;
    }

    public static boolean keyPressed(int key) {
        if (!nameInputFocused && renamingConfig == null) {
            return false;
        }
        lastCaretBlink = System.currentTimeMillis();
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            nameInputFocused = false;
            renamingConfig = null;
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            if (renamingConfig != null) {
                commitRenameIfActive();
            } else if (nameInputFocused) {
                createFromInput();
                nameInputFocused = false;
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_BACKSPACE) {
            StringBuilder target = renamingConfig != null ? renameBuffer : nameInputBuffer;
            if (!target.isEmpty()) {
                target.deleteCharAt(target.length() - 1);
            }
            return true;
        }
        if (isCtrlDown() && key == GLFW.GLFW_KEY_V) {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null && mc.keyboard != null) {
                String clip = mc.keyboard.getClipboard();
                if (clip != null && !clip.isEmpty()) {
                    clip = clip.replace("\r", "").replace("\n", "");
                    StringBuilder target = renamingConfig != null ? renameBuffer : nameInputBuffer;
                    for (int i = 0; i < clip.length() && target.length() < 24; i++) {
                        char c = clip.charAt(i);
                        if (c >= 32 && c != 127) {
                            target.append(c);
                        }
                    }
                }
            }
            return true;
        }
        return true;
    }

    public static boolean charTyped(String ch) {
        if ((!nameInputFocused && renamingConfig == null) || ch == null || ch.isEmpty()) {
            return false;
        }
        char c = ch.charAt(0);
        if (c < 32 || c == 127) {
            return true;
        }
        StringBuilder target = renamingConfig != null ? renameBuffer : nameInputBuffer;
        if (target.length() < 24) {
            target.append(ch);
            lastCaretBlink = System.currentTimeMillis();
        }
        return true;
    }

    private static void loadConfigByName(String name) {
        if (ConfigManager.load(name)) {
            setStatus("Загружен: " + name, false);
            markDirty();
        } else {
            setStatus("Не удалось загрузить", true);
        }
    }

    private static void createFromInput() {
        String raw = ConfigManager.sanitizeName(nameInputBuffer.toString());
        if (raw.isEmpty()) {
            int n = 1;
            while (ConfigManager.exists("config_" + n)) {
                n++;
            }
            raw = "config_" + n;
        }
        if (ConfigManager.exists(raw)) {
            setStatus("Уже существует: " + raw, true);
            return;
        }
        if (ConfigManager.createNew(raw)) {
            setStatus("Создан: " + raw, false);
            nameInputBuffer.setLength(0);
            markDirty();
        } else {
            setStatus("Ошибка создания", true);
        }
    }

    private static void commitRenameIfActive() {
        if (renamingConfig == null) return;
        String oldName = renamingConfig;
        String nextName = ConfigManager.sanitizeName(renameBuffer.toString());
        renamingConfig = null;
        if (nextName.isEmpty() || nextName.equals(oldName)) {
            return;
        }
        if (ConfigManager.exists(nextName)) {
            setStatus("Имя занято: " + nextName, true);
            return;
        }
        if (ConfigManager.rename(oldName, nextName)) {
            setStatus("Переименован: " + nextName, false);
            markDirty();
        } else {
            setStatus("Ошибка переименования", true);
        }
    }

    private static void setStatus(String msg, boolean error) {
        statusText = msg;
        statusError = error;
        statusUntilMs = System.currentTimeMillis() + 2400L;
    }

    private static Layout computeLayout(Bounds area) {
        float cardH = Math.max(120.0f, area.h - BOTTOM_H - BOTTOM_GAP);
        float totalGroupH = cardH + BOTTOM_GAP + BOTTOM_H;
        float topY = area.y + Math.max(0.0f, (area.h - totalGroupH) * 0.5f);

        Bounds card = new Bounds(area.x, topY, area.w, cardH);
        float btnSize = 16.0f;
        Bounds folderBtn = new Bounds(card.x + card.w - 9.0f - btnSize, card.y + 6.5f, btnSize, btnSize);
        Bounds refreshBtn = new Bounds(folderBtn.x - 4.0f - btnSize, card.y + 6.5f, btnSize, btnSize);
        Bounds list = new Bounds(card.x + 8.0f, card.y + 27.0f, card.w - 16.0f, card.h - 35.0f);

        float barY = topY + cardH + BOTTOM_GAP;
        float createW = 76.0f;
        float updateW = 92.0f;
        float barGap = 6.0f;
        float inW = Math.min(200.0f, Math.max(100.0f, area.w - createW - updateW - barGap * 2.0f));
        float totalBarW = inW + createW + updateW + barGap * 2.0f;
        float barX = area.centerX() - totalBarW * 0.5f;

        Bounds inputBox = new Bounds(barX, barY, inW, BOTTOM_H);
        Bounds createBtn = new Bounds(barX + inW + barGap, barY, createW, BOTTOM_H);
        Bounds updateActiveBtn = new Bounds(createBtn.x + createW + barGap, barY, updateW, BOTTOM_H);

        return new Layout(card, refreshBtn, folderBtn, list, inputBox, createBtn, updateActiveBtn);
    }

    private static RowBounds rowBounds(float listX, float ry, float width) {
        float btnH = 18.0f;
        float by = ry + (ROW_H - btnH) * 0.5f;
        float iconBtnW = 18.0f;
        float gap = 3.0f;
        float delX = listX + width - 6.0f - iconBtnW;
        float editX = delX - gap - iconBtnW;
        float updW = 58.0f;
        float updX = editX - gap - updW;
        float loadW = 58.0f;
        float loadX = updX - gap - loadW;
        return new RowBounds(
                new Bounds(listX, ry, width, ROW_H),
                new Bounds(loadX, by, loadW, btnH),
                new Bounds(updX, by, updW, btnH),
                new Bounds(editX, by, iconBtnW, btnH),
                new Bounds(delX, by, iconBtnW, btnH)
        );
    }

    private static void renderTooltip(DrawContext context, String text, float mouseX, float mouseY, float alpha) {
        MinecraftClient mc = MinecraftClient.getInstance();
        float w = ClientFont.getWidth(text, ClientFont.SF_REGULAR) * 0.85f + 12.0f;
        float h = 16.0f;
        float tx = mouseX + 8.0f;
        float ty = mouseY - h - 4.0f;
        if (mc != null && mc.getWindow() != null) {
            float sw = mc.getWindow().getScaledWidth();
            if (tx + w > sw - 4.0f) tx = mouseX - w - 8.0f;
            if (ty < 4.0f) ty = mouseY + 10.0f;
        }
        Render2D.drawRoundedRect(context, tx, ty, w, h, 4.5f, ColorUtil.withAlphaFloat(0xFF16181E, alpha));
        Render2D.drawRoundedOutline(context, tx, ty, w, h, 4.5f, 0.7f, ColorUtil.rgba(255, 255, 255, Math.round(28 * alpha)));
        ClientFont.drawCenteredScaled(context, text, tx + w * 0.5f, ty + h * 0.5f, 0.82f,
                ClientFont.SF_REGULAR, ColorUtil.withAlphaFloat(Theme.TEXT_TITLE, alpha));
    }

    private static boolean isCtrlDown() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.getWindow() == null) return false;
        long handle = mc.getWindow().getHandle();
        return GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_LEFT_CONTROL) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_RIGHT_CONTROL) == GLFW.GLFW_PRESS;
    }

    private static String formatConfigsCount(int count) {
        int m100 = count % 100;
        int m10 = count % 10;
        if (m100 >= 11 && m100 <= 14) return count + " конфигов";
        if (m10 == 1) return count + " конфиг";
        if (m10 >= 2 && m10 <= 4) return count + " конфига";
        return count + " конфигов";
    }

    private static String formatEnabledModules(int count) {
        int m100 = count % 100;
        int m10 = count % 10;
        if (m100 >= 11 && m100 <= 14) return count + " модулей вкл.";
        if (m10 == 1) return count + " модуль вкл.";
        if (m10 >= 2 && m10 <= 4) return count + " модуля вкл.";
        return count + " модулей вкл.";
    }

    private static String trimText(String text, net.minecraft.text.StyleSpriteSource.Font font, float scale, float maxWidth) {
        if (text == null || text.isEmpty()) return "";
        if (ClientFont.getWidth(text, font) * scale <= maxWidth) return text;
        int end = text.length();
        while (end > 0 && ClientFont.getWidth(text.substring(0, end) + "…", font) * scale > maxWidth) {
            end = text.offsetByCodePoints(end, -1);
        }
        return text.substring(0, Math.max(0, end)) + "…";
    }

    public static void mouseScrolled(double amount) {
        targetScroll = Math.clamp(targetScroll - (float) amount * 24.0f, 0.0f, maxScroll);
    }

    public static void mouseReleased() {
    }
}
