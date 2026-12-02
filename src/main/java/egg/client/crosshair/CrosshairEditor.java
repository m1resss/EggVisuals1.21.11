package egg.client.crosshair;

import egg.client.ui.theme.Theme;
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
    private static final int WHITE = 0xFFEDEDF4;
    private static final int MUTED = 0xFFABAABD;
    private static final int SURFACE = 0xFF242333;
    private static final int ROWS = 7;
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
    private TextFieldWidget name;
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
        name = new TextFieldWidget(textRenderer, left + Math.round(148 * scale),
                top + Math.round(34 * scale), Math.round(GRID_SIZE * scale), Math.round(18 * scale),
                Text.literal("Имя прицела"));
        name.setMaxLength(24);
        name.setText(profile().name());
        name.setChangedListener(value -> {
            String clean = value.strip();
            if (!clean.isEmpty()) store.profiles.set(selected, new CrosshairProfiles.Profile(clean, profile().pixels()));
        });
        addDrawableChild(name);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, 0xA507080E);
        int mx = (int) Math.floor((mouseX - left) / scale);
        int my = (int) Math.floor((mouseY - top) / scale);
        controls.clear();
        var matrices = context.getMatrices();
        matrices.pushMatrix();
        matrices.translate(left, top);
        matrices.scale(scale, scale);
        context.fill(0, 0, WIDTH, HEIGHT, 0xFF12121B);
        context.fill(0, 0, WIDTH, 1, Theme.getAccent());
        context.fill(0, 29, WIDTH, 30, SURFACE);
        context.fill(135, 30, 136, 239, SURFACE);
        context.fill(335, 30, 336, 239, SURFACE);
        context.fill(0, 239, WIDTH, 240, SURFACE);
        label(context, "Редактор прицела", 12, 11, WHITE);
        button(context, "Закрыть", 419, 6, 62, 18, false, mx, my, this::close);
        button(context, "+ Новый", 10, 34, 114, 18, false, mx, my,
                () -> add(new CrosshairProfiles.Profile("Прицел " + (store.profiles.size() + 1), new int[CrosshairProfiles.SIZE * CrosshairProfiles.SIZE])));
        for (int row = 0; row < ROWS && row + scroll < store.profiles.size(); row++) {
            int index = row + scroll;
            int y = 57 + row * 22;
            var entry = store.profiles.get(index);
            var area = new Control(10, y, 114, 20, () -> select(index));
            context.fill(10, y, 124, y + 20, index == selected ? 0xFF343151 : area.contains(mx, my) ? SURFACE : 0xFF191925);
            if (index == store.active) context.fill(10, y, 12, y + 20, Theme.getAccent());
            label(context, textRenderer.trimToWidth(entry.name(), 100), 17, y + 6, WHITE);
            controls.add(area);
        }
        button(context, "Копия", 10, 215, 54, 18, false, mx, my, () -> {
            String duplicate = textRenderer.trimToWidth(profile().name(), 72);
            add(profile().copy(duplicate.length() > 19 ? duplicate.substring(0, 19) + " (2)" : duplicate + " (2)"));
        });
        button(context, deleteArmed ? "Точно?" : "Удалить", 68, 215, 56, 18, deleteArmed, mx, my, this::delete);
        drawGrid(context, mx, my);

        context.fill(348, 36, 481, 82, 0xFF1D2130);
        context.fill(348, 60, 481, 82, 0xFF333746);
        CrosshairProfiles.draw(context, profile(), 414, 59, 1);
        label(context, "В игре · 1:1", 354, 72, MUTED);
        label(context, "Инструменты", 348, 89, WHITE);
        button(context, "Кисть", 348, 102, 62, 17, !eraser, mx, my, () -> eraser = false);
        button(context, "Ластик", 419, 102, 62, 17, eraser, mx, my, () -> eraser = true);
        button(context, "Зеркало X", 348, 124, 62, 17, mirrorX, mx, my, () -> mirrorX = !mirrorX);
        button(context, "Зеркало Y", 419, 124, 62, 17, mirrorY, mx, my, () -> mirrorY = !mirrorY);
        for (int i = 0; i < COLORS.length; i++) {
            final int pick = COLORS[i];
            int x = 349 + i * 13;
            context.fill(x, 147, x + 12, 160, color == pick && !eraser ? WHITE : SURFACE);
            context.fill(x + 2, 149, x + 10, 158, pick);
            controls.add(new Control(x, 147, 12, 13, () -> { color = pick; eraser = false; }));
        }
        label(context, "Шаблоны", 348, 166, WHITE);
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
        if (!status.isEmpty()) label(context, textRenderer.trimToWidth(status, 225), 146, 11, MUTED);
        matrices.popMatrix();
        super.render(context, mouseX, mouseY, delta);
    }

    private void drawGrid(DrawContext context, int mx, int my) {
        for (int y = 0; y < CrosshairProfiles.SIZE; y++) {
            for (int x = 0; x < CrosshairProfiles.SIZE; x++) {
                int px = GRID_X + x * CELL;
                int py = GRID_Y + y * CELL;
                int value = profile().pixels()[y * CrosshairProfiles.SIZE + x];
                int base = (x + y) % 2 == 0 ? 0xFF1C1C29 : 0xFF222232;
                if (x == CrosshairProfiles.SIZE / 2 || y == CrosshairProfiles.SIZE / 2) base = 0xFF37334F;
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

    private void label(DrawContext context, String text, int x, int y, int value) {
        context.drawText(textRenderer, text, x, y, value, false);
    }

    private void button(DrawContext context, String text, int x, int y, int w, int h,
                        boolean accent, int mx, int my, Runnable action) {
        var control = new Control(x, y, w, h, action);
        int shade = accent ? Theme.getAccent() : control.contains(mx, my) ? 0xFF3B3850 : SURFACE;
        context.fill(x, y, x + w, y + h, shade | 0xFF000000);
        label(context, text, x + (w - textRenderer.getWidth(text)) / 2, y + (h - 8) / 2, WHITE);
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
