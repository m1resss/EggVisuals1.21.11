package egg.client.crosshair;

import egg.client.module.misc.ClientSettings;
import egg.client.render.Render2D;
import egg.client.render.font.ClientFont;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Font;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.ui.theme.FrostedSurface;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import egg.client.util.FpsBenchmark;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class CrosshairEditor extends Screen {
    private static final int WIDTH = 492;
    private static final int HEIGHT = 266;
    private static final int CELL = 7;
    private static final int GRID_X = 148;
    private static final int GRID_Y = 58;
    private static final int GRID_SIZE = CrosshairProfiles.SIZE * CELL;
    private static final int WHITE = Theme.TEXT_TITLE;
    private static final int MUTED = Theme.TEXT_SUB;
    private static final int ROWS = 7;
    private static final float FONT_SIZE = 10f;
    private static final Font BODY_FONT = ClientFont.resolveMsdfFont(ClientFont.SF_REGULAR);
    private static final Font MEDIUM_FONT = ClientFont.resolveMsdfFont(ClientFont.SF_SEMIBOLD);
    private static final int NAME_X = GRID_X + 6;
    private static final int NAME_WIDTH = GRID_SIZE - 12;
    private static final int[] COLORS = {
            0xFFFFFFFF, 0xFF15141B, 0xFFFF6B84, 0xFFFFBB87, 0xFFFFE681,
            0xFF8BE69A, 0xFF7DE6EC, 0xFF8EA7FF, 0xFFC09BFF, 0xFFF297CD
    };

    private record Control(int x, int y, int width, int height, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + width && my >= y && my < y + height;
        }
    }

    private final Screen parent;
    private final Runnable enableModule;
    private final CrosshairProfiles store = CrosshairProfiles.get();
    private final List<Control> controls = new ArrayList<>();
    private final ArrayDeque<int[]> undo = new ArrayDeque<>();
    private final ArrayDeque<int[]> redo = new ArrayDeque<>();
    private NameField name;
    private int selected = Math.max(0, store.active);
    private int scroll;
    private int color = COLORS[0];
    private boolean eraser;
    private boolean mirrorX;
    private boolean mirrorY;
    private boolean deleteArmed;
    private boolean drawing;
    private int lastX;
    private int lastY;
    private String status = "";
    private float scale;
    private int left;
    private int top;

    public CrosshairEditor(Screen parent, Runnable enableModule) {
        super(Text.literal("Редактор прицела"));
        this.parent = parent;
        this.enableModule = enableModule;
        showSelectedProfile();
    }

    @Override
    protected void init() {
        scale = Math.min(1f, Math.min((width - 12f) / WIDTH, (height - 12f) / HEIGHT));
        left = Math.round((width - WIDTH * scale) / 2);
        top = Math.round((height - HEIGHT * scale) / 2);
        name = new NameField(left + Math.round(NAME_X * scale), top + Math.round(34 * scale),
                Math.round(NAME_WIDTH * scale), Math.round(18 * scale));
        name.setMaxLength(24);
        name.setText(profile().name());
        name.setChangedListener(value -> {
            String clean = value.strip();
            if (!clean.isEmpty()) store.profiles.set(selected, new CrosshairProfiles.Profile(clean, profile().pixels()));
        });
        addSelectableChild(name);
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        boolean frosted = ClientSettings.isBlurEnabled() && !FpsBenchmark.overrideNoBlur;
        if (frosted) {
            DrawBatcher.flushPending();
            Draw2DProcessor.INSTANCE.getBlurPipeline().capture(8.0f + ClientSettings.getBlurStrength() * 5.0f, 2);
        }
        Render2D.drawGradientRect(context, 0, 0, width, height, 0,
                0x4505070B, 0x4505070B, 0x6505070B, 0x6505070B);
        int mx = (int) Math.floor((mouseX - left) / scale);
        int my = (int) Math.floor((mouseY - top) / scale);
        controls.clear();
        var matrices = context.getMatrices();
        matrices.pushMatrix();
        matrices.translate(left, top);
        matrices.scale(scale, scale);
        if (ClientSettings.isShadowEnabled() && !FpsBenchmark.overrideNoShadow) {
            Render2D.drawShadow(context, 0, 0, WIDTH, HEIGHT, Theme.WINDOW_RADIUS, 20, 0x80000000);
        }
        FrostedSurface.draw(context, 0, 0, WIDTH, HEIGHT, Theme.WINDOW_RADIUS, Theme.getWindowBg(), 1, 1, frosted);
        Render2D.drawRoundedOutline(context, 0, 0, WIDTH, HEIGHT, Theme.WINDOW_RADIUS, 1, Theme.CARD_BORDER_HOVER);
        Render2D.drawRoundedRect(context, 7, 31, 120, 206, 9, 0x56000000);
        Render2D.drawRoundedRect(context, 340, 31, 144, 206, 9, 0x44000000);
        Render2D.drawRoundedRect(context, 147, 33, GRID_SIZE + 2, 20, 6, 0x72000000);
        if (name.isFocused()) Render2D.drawRoundedOutline(context, 147, 33, GRID_SIZE + 2, 20, 6, 1, Theme.CARD_BORDER_HOVER);
        context.fill(12, 27, WIDTH - 12, 28, Theme.SIDEBAR_DIVIDER);
        context.fill(12, 239, WIDTH - 12, 240, Theme.SIDEBAR_DIVIDER);
        drawText(context, MEDIUM_FONT, "Редактор прицела", 13, 14, 11f, WHITE);
        drawName(context);
        button(context, "Закрыть", 419, 6, 62, 18, false, mx, my, this::close);
        button(context, "+ Новый", 10, 34, 114, 18, false, mx, my,
                () -> add(new CrosshairProfiles.Profile("Прицел " + (store.profiles.size() + 1), new int[CrosshairProfiles.SIZE * CrosshairProfiles.SIZE])));
        for (int row = 0; row < ROWS && row + scroll < store.profiles.size(); row++) {
            int index = row + scroll;
            int y = 57 + row * 22;
            var entry = store.profiles.get(index);
            var area = new Control(10, y, 114, 20, () -> select(index));
            Render2D.drawRoundedRect(context, 10, y, 114, 20, 6,
                    index == selected ? Theme.getAccentMuted() : area.contains(mx, my) ? Theme.getCardBgHover() : Theme.getCardBg());
            if (index == store.active) Render2D.drawRoundedRect(context, 13, y + 6, 2, 8, 1, Theme.getAccent());
            CrosshairProfiles.draw(context, entry, 28, y + 10, 1, 13);
            label(context, trim(entry.name(), 77), 42, y + 10, WHITE);
            controls.add(area);
        }
        button(context, "Копия", 10, 215, 54, 18, false, mx, my, () -> {
            String duplicate = profile().name();
            add(profile().copy(duplicate.length() > 19 ? duplicate.substring(0, 19) + " (2)" : duplicate + " (2)"));
        });
        button(context, deleteArmed ? "Точно?" : "Удалить", 68, 215, 56, 18, deleteArmed, mx, my, this::delete);
        Render2D.drawRoundedRect(context, GRID_X - 3, GRID_Y - 3, GRID_SIZE + 6, GRID_SIZE + 6, 7, Theme.getCardBg());
        drawGrid(context, mx, my);

        Render2D.drawRoundedGradientRect(context, 348, 36, 133, 46, 7, 0xFF30333E, 0xFF14151D);
        Render2D.drawRoundedOutline(context, 348, 36, 133, 46, 7, 1, Theme.CARD_BORDER);
        label(context, "В игре · 1:1", 355, 44, MUTED);
        CrosshairProfiles.draw(context, profile(), 414, 63, 1);
        drawText(context, MEDIUM_FONT, "Инструменты", 348, 91, FONT_SIZE, WHITE);
        button(context, "Кисть", 348, 102, 62, 17, !eraser, mx, my, () -> eraser = false);
        button(context, "Ластик", 419, 102, 62, 17, eraser, mx, my, () -> eraser = true);
        button(context, "Зеркало X", 348, 124, 62, 17, mirrorX, mx, my, () -> mirrorX = !mirrorX);
        button(context, "Зеркало Y", 419, 124, 62, 17, mirrorY, mx, my, () -> mirrorY = !mirrorY);
        for (int i = 0; i < COLORS.length; i++) {
            final int pick = COLORS[i];
            int x = 349 + i * 13;
            Render2D.drawRoundedRect(context, x, 147, 12, 13, 3,
                    color == pick && !eraser ? WHITE : Theme.getCardBg());
            Render2D.drawRoundedRect(context, x + 2, 149, 8, 9, 2, pick);
            controls.add(new Control(x, 147, 12, 13, () -> { color = pick; eraser = false; }));
        }
        drawText(context, MEDIUM_FONT, "Шаблоны", 348, 169, FONT_SIZE, WHITE);
        for (int i = 0; i < CrosshairProfiles.TEMPLATES.size(); i++) {
            var template = CrosshairProfiles.TEMPLATES.get(i);
            int x = 348 + (i % 2) * 71;
            int y = 178 + (i / 2) * 19;
            button(context, template.name(), x, y, 62, 16, false, mx, my, () -> replace(template.pixels()));
        }

        button(context, "Отмена", 10, 244, 52, 16, false, mx, my, () -> history(undo, redo));
        button(context, "Повтор", 66, 244, 50, 16, false, mx, my, () -> history(redo, undo));
        button(context, "Очистить", 120, 244, 56, 16, false, mx, my,
                () -> replace(new int[CrosshairProfiles.SIZE * CrosshairProfiles.SIZE]));
        button(context, "JSON ↑", 181, 244, 49, 16, false, mx, my, this::exportProfile);
        button(context, "JSON ↓", 234, 244, 49, 16, false, mx, my, this::importProfile);
        button(context, "Обычный", 288, 244, 62, 16, false, mx, my, () -> apply(-1));
        button(context, "Сохранить и применить", 356, 244, 125, 16, true, mx, my, () -> apply(selected));
        if (!status.isEmpty()) label(context, trim(status, 266), 146, 14, MUTED);
        matrices.popMatrix();
        super.render(context, mouseX, mouseY, delta);
    }

    private void drawGrid(DrawContext context, int mx, int my) {
        for (int y = 0; y < CrosshairProfiles.SIZE; y++) {
            for (int x = 0; x < CrosshairProfiles.SIZE; x++) {
                int px = GRID_X + x * CELL;
                int py = GRID_Y + y * CELL;
                int value = profile().pixels()[y * CrosshairProfiles.SIZE + x];
                int base = (x + y) % 2 == 0 ? 0xFF191A21 : 0xFF202129;
                if (x == CrosshairProfiles.SIZE / 2 || y == CrosshairProfiles.SIZE / 2) base = ColorUtil.interpolate(base, Theme.getAccent(), 0.22f);
                context.fill(px, py, px + CELL, py + CELL, base);
                if (value >>> 24 != 0) context.fill(px, py, px + CELL - 1, py + CELL - 1, value);
                if (mx >= px && mx < px + CELL && my >= py && my < py + CELL) {
                    int accent = Theme.getAccent();
                    context.fill(px, py, px + CELL, py + 1, accent);
                    context.fill(px, py + CELL - 1, px + CELL, py + CELL, accent);
                    context.fill(px, py + 1, px + 1, py + CELL - 1, accent);
                    context.fill(px + CELL - 1, py + 1, px + CELL, py + CELL - 1, accent);
                }
            }
        }
    }

    private void label(DrawContext context, String text, int x, int centerY, int value) {
        drawText(context, BODY_FONT, text, x, centerY, FONT_SIZE, value);
    }

    private static void drawText(DrawContext context, Font font, String text, float x, float centerY,
                                 float size, int color) {
        font.a(Render2D.getMatrix(context), text, x, font.a(size, centerY), size, color);
    }

    private static String trim(String value, float width) {
        if (BODY_FONT.a(value, FONT_SIZE) <= width) return value;
        int end = value.length();
        while (end > 0) {
            end = value.offsetByCodePoints(end, -1);
            String candidate = value.substring(0, end) + "…";
            if (BODY_FONT.a(candidate, FONT_SIZE) <= width) return candidate;
        }
        return "";
    }

    private void drawName(DrawContext context) {
        String value = name.getText();
        int cursor = name.getCursor();
        float cursorOffset = BODY_FONT.a(value.substring(0, cursor), FONT_SIZE);
        float shift = name.visibleOffset();
        Render2D.enableScissor(context, NAME_X, 34, NAME_X + NAME_WIDTH, 52);
        try {
            if (name.isFocused() && cursor != name.selectionEnd) {
                float anchor = BODY_FONT.a(value.substring(0, name.selectionEnd), FONT_SIZE);
                Render2D.drawRoundedRect(context, NAME_X + Math.min(anchor, cursorOffset) - shift, 37,
                        Math.abs(anchor - cursorOffset), 12, 2, Theme.getAccentMuted());
            }
            drawText(context, BODY_FONT, value.isEmpty() ? "Имя прицела" : value,
                    NAME_X - shift, 43, FONT_SIZE, value.isEmpty() ? MUTED : WHITE);
            if (name.isFocused() && (System.currentTimeMillis() / 500) % 2 == 0) {
                Render2D.drawRoundedRect(context, NAME_X + cursorOffset - shift, 37, 1, 12, 0, WHITE);
            }
        } finally {
            Render2D.disableScissor(context);
        }
    }

    private final class NameField extends TextFieldWidget {
        private int selectionEnd;

        private NameField(int x, int y, int width, int height) {
            super(CrosshairEditor.this.textRenderer, x, y, width, height, Text.literal("Имя прицела"));
            setDrawsBackground(false);
        }

        @Override
        public void setSelectionEnd(int index) {
            super.setSelectionEnd(index);
            selectionEnd = Math.clamp(index, 0, getText().length());
        }

        private float visibleOffset() {
            String value = getText();
            float total = BODY_FONT.a(value, FONT_SIZE);
            float cursorWidth = BODY_FONT.a(value.substring(0, getCursor()), FONT_SIZE);
            return Math.min(Math.max(0, total - NAME_WIDTH + 1), Math.max(0, cursorWidth - NAME_WIDTH + 1));
        }

        private int indexAt(double mouseX) {
            String value = getText();
            double position = (mouseX - getX()) / scale + visibleOffset();
            float previous = 0;
            for (int i = 0; i < value.length();) {
                int next = value.offsetByCodePoints(i, 1);
                float edge = BODY_FONT.a(value.substring(0, next), FONT_SIZE);
                if (position < (previous + edge) * 0.5f) return i;
                previous = edge;
                i = next;
            }
            return value.length();
        }

        @Override
        public void onClick(Click click, boolean doubled) {
            setCursor(indexAt(click.x()), false);
            if (doubled) {
                setCursorToEnd(false);
                setSelectionEnd(0);
            }
        }

        @Override
        protected void onDrag(Click click, double dx, double dy) {
            setCursor(indexAt(click.x()), true);
        }
    }

    private void button(DrawContext context, String text, int x, int y, int w, int h,
                        boolean accent, int mx, int my, Runnable action) {
        var control = new Control(x, y, w, h, action);
        boolean hovered = control.contains(mx, my);
        int shade = accent ? ColorUtil.interpolate(Theme.getCardBgHover(), Theme.getAccent(), hovered ? 0.48f : 0.34f)
                : hovered ? Theme.getCardBgHover() : Theme.getCardBg();
        Render2D.drawRoundedRect(context, x, y, w, h, 5, shade);
        Render2D.drawRoundedOutline(context, x, y, w, h, 5, 1, hovered || accent ? Theme.CARD_BORDER_HOVER : Theme.CARD_BORDER);
        Font font = accent ? MEDIUM_FONT : BODY_FONT;
        float textWidth = font.a(text, FONT_SIZE);
        drawText(context, font, text, x + (w - textWidth) / 2, y + h / 2f, FONT_SIZE, WHITE);
        controls.add(control);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (super.mouseClicked(click, doubled)) return true;
        double mx = (click.x() - left) / scale;
        double my = (click.y() - top) / scale;
        if (click.button() == 0) {
            for (Control control : controls) {
                if (control.contains(mx, my)) {
                    setFocused(null);
                    control.action().run();
                    return true;
                }
            }
        }
        if ((click.button() == 0 || click.button() == 1) && mx >= GRID_X && my >= GRID_Y
                && mx < GRID_X + GRID_SIZE && my < GRID_Y + GRID_SIZE) {
            setFocused(null);
            remember();
            drawing = true;
            lastX = (int) (mx - GRID_X) / CELL;
            lastY = (int) (my - GRID_Y) / CELL;
            paint(lastX, lastY, click.button() == 1 || eraser ? 0 : color);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(Click click, double dx, double dy) {
        if (!drawing) return super.mouseDragged(click, dx, dy);
        int x = (int) Math.floor(((click.x() - left) / scale - GRID_X) / CELL);
        int y = (int) Math.floor(((click.y() - top) / scale - GRID_Y) / CELL);
        if (x < 0 || y < 0 || x >= CrosshairProfiles.SIZE || y >= CrosshairProfiles.SIZE) return true;
        int steps = Math.max(Math.abs(x - lastX), Math.abs(y - lastY));
        int value = click.button() == 1 || eraser ? 0 : color;
        for (int step = 1; step <= steps; step++) {
            float t = (float) step / steps;
            paint(Math.round(lastX + (x - lastX) * t), Math.round(lastY + (y - lastY) * t), value);
        }
        lastX = x;
        lastY = y;
        return true;
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (!drawing) return super.mouseReleased(click);
        drawing = false;
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        double mx = (x - left) / scale;
        double my = (y - top) / scale;
        if (mx < 10 || mx >= 124 || my < 57 || my >= 211) return false;
        if (vertical != 0) {
            scroll = Math.clamp(scroll + (vertical > 0 ? -1 : 1), 0, Math.max(0, store.profiles.size() - ROWS));
        }
        return true;
    }

    private CrosshairProfiles.Profile profile() {
        return store.profiles.get(selected);
    }

    private void paint(int x, int y, int value) {
        int size = CrosshairProfiles.SIZE;
        int[] pixels = profile().pixels();
        pixels[y * size + x] = value;
        if (mirrorX) pixels[y * size + size - 1 - x] = value;
        if (mirrorY) pixels[(size - 1 - y) * size + x] = value;
        if (mirrorX && mirrorY) pixels[(size - 1 - y) * size + size - 1 - x] = value;
    }

    private void select(int index) {
        selected = index;
        undo.clear();
        redo.clear();
        deleteArmed = false;
        name.setText(profile().name());
        showSelectedProfile();
    }

    private void showSelectedProfile() {
        scroll = Math.clamp(selected - ROWS + 1, 0, Math.max(0, store.profiles.size() - ROWS));
    }

    private void add(CrosshairProfiles.Profile entry) {
        if (store.profiles.size() >= CrosshairProfiles.LIMIT) {
            status = "Лимит профилей достигнут";
            return;
        }
        store.profiles.add(entry);
        select(store.profiles.size() - 1);
    }

    private void delete() {
        if (store.profiles.size() <= 1) {
            status = "Нужен хотя бы один профиль";
            return;
        }
        if (!deleteArmed) {
            deleteArmed = true;
            return;
        }
        store.remove(selected);
        select(Math.min(selected, store.profiles.size() - 1));
    }

    private void remember() {
        if (undo.size() >= 40) undo.removeFirst();
        undo.addLast(profile().pixels().clone());
        redo.clear();
    }

    private void replace(int[] pixels) {
        if (Arrays.equals(profile().pixels(), pixels)) return;
        remember();
        System.arraycopy(pixels, 0, profile().pixels(), 0, pixels.length);
    }

    private void history(ArrayDeque<int[]> from, ArrayDeque<int[]> to) {
        if (from.isEmpty()) return;
        to.addLast(profile().pixels().clone());
        int[] pixels = from.removeLast();
        System.arraycopy(pixels, 0, profile().pixels(), 0, pixels.length);
    }

    private void apply(int index) {
        store.active = index;
        if (store.save()) {
            enableModule.run();
            status = index >= 0 ? "Прицел сохранён и включён" : "Включён обычный прицел";
        } else {
            status = "Не удалось записать профиль";
        }
    }

    private void exportProfile() {
        client.keyboard.setClipboard(CrosshairProfiles.exportProfile(profile()));
        status = "JSON в буфере обмена";
    }

    private void importProfile() {
        var imported = CrosshairProfiles.importProfile(client.keyboard.getClipboard());
        if (imported == null) {
            status = "В буфере нет профиля";
        } else {
            add(imported);
        }
    }

    @Override
    public void close() {
        if (!store.save()) {
            status = "Не удалось записать профили";
            return;
        }
        client.setScreen(parent);
    }
}
