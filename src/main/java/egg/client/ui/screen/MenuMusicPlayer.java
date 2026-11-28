package egg.client.ui.screen;

import egg.client.media.MenuPlayback;
import egg.client.media.MenuPlayback.Action;
import egg.client.media.MenuPlayback.Snapshot;
import egg.client.media.MusicCoverLookup;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Font;
import egg.client.render.msdf.Fonts;
import egg.client.util.ColorUtil;
import egg.client.util.LyricLine;
import egg.client.util.LyricsFetcher;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

final class MenuMusicPlayer {
    private static final float WIDTH = 194f;
    private static final float HEIGHT = 168f;
    private static final float TIMELINE_X = 33f;
    private static final float TIMELINE_WIDTH = WIDTH - TIMELINE_X * 2f;
    private static final float TIMELINE_Y = 130f;
    private static final float CONTROL_Y = 150f;
    private static final float CONTROL_GAP = 36f;
    private static final Identifier COVER = Identifier.of("egg", "dynamic/menu_music_cover");
    private static final Identifier MUSIC_ICON = Identifier.of("egg", "textures/icons/lyrics.png");
    private static final Identifier TRANSPORT_ICONS = Identifier.of("egg", "textures/icons/menu_media_transport.png");
    private static final Draw2DProcessor DRAW = Draw2DProcessor.INSTANCE;

    private final MenuPlayback media = MenuPlayback.getInstance();
    private final MenuKaraoke karaoke = new MenuKaraoke();

    private Snapshot track;
    private Box box;
    private float transition;
    private float opacity;
    private boolean available;
    private String artworkKey = "";
    private byte[] artwork;
    private CompletableFuture<byte[]> coverRequest;
    private boolean coverRequested;
    private NativeImageBackedTexture cover;
    private int coverWidth;
    private int coverHeight;
    private long coverReady;

    private String lyricsKey = "";
    private List<LyricLine> lyrics = List.of();
    private CompletableFuture<List<LyricLine>> lyricsRequest;
    private boolean seeking;
    private float seekFraction;
    private long seekPendingUntil;

    float update(float dt, boolean canShow) {
        Snapshot now = canShow ? media.poll() : null;
        available = now != null && now.available()
                && (now.playing() || now.sameTrack(track) && transition > 0f
                        && (now.durationMs() <= 0L || now.positionMs() < now.durationMs()));
        if (available) {
            if (!now.sameTrack(track)) {
                seeking = false;
                seekPendingUntil = 0L;
            }
            track = now;
        } else {
            seeking = false;
            seekPendingUntil = 0L;
        }
        transition = MathHelper.clamp(transition + dt * (available ? 1.95f : -2.6f), 0f, 1f);
        if (transition == 0f && !available) {
            track = null;
            box = null;
            opacity = 0f;
        }
        return transition * transition * (3f - 2f * transition);
    }

    void render(MinecraftClient client, float columnStart, float screenHeight, float eggCenterX, float motion,
                float alpha, int mouseX, int mouseY, boolean interactive, boolean showLyrics) {
        if (track == null) {
            resetCover(client);
            return;
        }
        if (motion < 0.13f) return;

        float left = 16f;
        float right = columnStart - 14f;
        float top = Math.min(41f, screenHeight * 0.17f);
        float bottom = screenHeight - 24f;
        float scale = Math.min(1.14f, Math.min((right - left) / WIDTH, (bottom - top) / HEIGHT));
        if (scale <= 0f) {
            box = null;
            return;
        }

        float centerX = MathHelper.clamp(eggCenterX, left + WIDTH * scale / 2f, right - WIDTH * scale / 2f);
        float y = (top + bottom - HEIGHT * scale) / 2f + (1f - motion) * 9f;
        box = new Box(centerX - WIDTH * scale / 2f, y, scale);
        opacity = MathHelper.clamp((motion - 0.13f) / 0.87f, 0f, 1f);
        float contentAlpha = opacity * alpha;
        float mx = interactive && available ? box.localX(mouseX) : -1000f;
        float my = interactive && available ? box.localY(mouseY) : -1000f;
        long position = track.elapsedMs();
        long duration = track.durationMs();
        if ((seeking || System.nanoTime() < seekPendingUntil) && duration > 0L) {
            position = (long) (duration * seekFraction);
        }

        updateCover(client);
        if (showLyrics) updateLyrics();
        DRAW.drawRoundedBlur(box.x, box.y, WIDTH * scale, HEIGHT * scale, 17f * scale, contentAlpha);
        rect(0, 0, WIDTH, HEIGHT, 17f, 0xBF101420, contentAlpha);
        DRAW.drawOutline(null, box.x, box.y, WIDTH * scale, HEIGHT * scale, 17f * scale, 0.8f * scale,
                ColorUtil.withAlphaFloat(0x5288B2F0, contentAlpha));
        drawCover(showLyrics ? 14f : (WIDTH - 74f) / 2f, 14f, 74f, contentAlpha);
        if (showLyrics) renderLyrics(position, duration, contentAlpha);

        text(Fonts.b, track.title(), WIDTH / 2f, 102f, 11f, WIDTH - 24f, true, 0xFFF4F5FB, contentAlpha);
        if (!track.artist().isBlank()) {
            text(Fonts.sfRegular, track.artist(), WIDTH / 2f, 115f, 8.2f, WIDTH - 24f, true, 0xFF9FA8BA, contentAlpha);
        }

        boolean timelineHover = track.canSeek() && overTimeline(mx, my);
        renderTimeline(position, duration, timelineHover || seeking, contentAlpha);
        drawControl(-1, mx, my, contentAlpha);
        drawControl(0, mx, my, contentAlpha);
        drawControl(1, mx, my, contentAlpha);
    }

    private void renderTimeline(long position, long duration, boolean hovered, float alpha) {
        String elapsed = formatTime(position);
        String length = duration > 0L ? formatTime(duration) : "–:––";
        text(Fonts.sfRegular, elapsed, 17.5f, TIMELINE_Y, 7f, 29f, true, 0xFFA5AEBF, alpha);
        text(Fonts.sfRegular, length, WIDTH - 17.5f, TIMELINE_Y, 7f, 29f, true, 0xFFA5AEBF, alpha);
        float amount = duration > 0L ? MathHelper.clamp(position / (float) duration, 0f, 1f) : 0f;
        float lineHeight = hovered ? 3.6f : 2.4f;
        rect(TIMELINE_X, TIMELINE_Y - lineHeight / 2f, TIMELINE_WIDTH, lineHeight, lineHeight / 2f, 0xFF363B49, alpha);
        if (amount > 0.001f) {
            rect(TIMELINE_X, TIMELINE_Y - lineHeight / 2f, TIMELINE_WIDTH * amount, lineHeight, lineHeight / 2f, 0xFFDCE3F4, alpha);
        }
        if (hovered) {
            rect(TIMELINE_X + TIMELINE_WIDTH * amount - 2.5f, TIMELINE_Y - 2.5f, 5f, 5f, 2.5f, 0xFFF4F6FE, alpha);
        }
    }

    private void drawControl(int index, float mx, float my, float alpha) {
        float cx = WIDTH / 2f + CONTROL_GAP * index;
        boolean main = index == 0;
        boolean hovered = overControl(index, mx, my);
        if (main || hovered) {
            float size = main ? 25f : 22f;
            rect(cx - size / 2f, CONTROL_Y - size / 2f, size, size, size / 2f,
                    hovered ? 0xFF3A4152 : 0xFF2A303D, alpha);
        }
        int color = main || hovered ? 0xFFF7F8FF : 0xFFC0C9DC;
        if (main && track.playing()) {
            rect(cx - 3.8f, CONTROL_Y - 5.2f, 2.8f, 10.4f, 1.2f, color, alpha);
            rect(cx + 1f, CONTROL_Y - 5.2f, 2.8f, 10.4f, 1.2f, color, alpha);
        } else {
            float size = main ? 14f : 12f;
            float u0 = (index + 1) / 3f;
            float u1 = (index + 2) / 3f;
            DRAW.getTexturePipeline().drawTexture(TRANSPORT_ICONS, box.x(cx - size / 2f), box.y(CONTROL_Y - size / 2f),
                    size * box.scale, size * box.scale, u0, 0f, u1, 1f, ColorUtil.withAlphaFloat(color, alpha), 0f, 0.5f);
        }
    }

    private void updateLyrics() {
        String key = LyricsFetcher.makeKey(track.artist(), track.title());
        if (!key.equals(lyricsKey)) {
            lyricsKey = key;
            karaoke.reset();
            LyricsFetcher fetcher = LyricsFetcher.getInstance();
            List<LyricLine> cached = fetcher.getCachedLyrics(track.artist(), track.title());
            lyrics = cached == null ? List.of() : cached;
            lyricsRequest = cached == null ? fetcher.fetchLyricsAsync(track.artist(), track.title()) : null;
        }
        if (lyricsRequest != null && lyricsRequest.isDone()) {
            lyrics = lyricsRequest.isCompletedExceptionally() ? List.of() : lyricsRequest.getNow(List.of());
            lyricsRequest = null;
        }
    }

    private void renderLyrics(long position, long duration, float alpha) {
        float x = 99f;
        float width = WIDTH - x - 14f;
        if (lyrics.isEmpty()) {
            String status = lyricsRequest == null ? "Текст недоступен" : "Поиск текста…";
            text(Fonts.sfRegular, status, x, 51f, 7.5f, width, false, 0xFF8C95A8, alpha);
            return;
        }

        karaoke.render(lyrics, position, duration, seeking || System.nanoTime() < seekPendingUntil,
                box.x(x), box.y, box.scale, alpha);
    }

    private void updateCover(MinecraftClient client) {
        String key = LyricsFetcher.makeKey(track.artist(), track.title());
        if (!key.equals(artworkKey)) {
            resetCover(client);
            artworkKey = key;
        }
        byte[] bytes = track.artwork();
        if (bytes != null && bytes.length > 0 && bytes != artwork) {
            artwork = bytes;
            if (uploadCover(client, bytes)) return;
        }
        if (cover != null) return;
        if (!coverRequested) {
            coverRequested = true;
            coverRequest = MusicCoverLookup.find(track.artist(), track.title(), track.durationMs());
        }
        if (coverRequest != null && coverRequest.isDone()) {
            byte[] found = coverRequest.isCompletedExceptionally() ? null : coverRequest.getNow(null);
            coverRequest = null;
            if (found != null) uploadCover(client, found);
        }
    }

    private boolean uploadCover(MinecraftClient client, byte[] bytes) {
        NativeImage image = null;
        NativeImageBackedTexture texture = null;
        try {
            BufferedImage decoded = decodeCover(bytes);
            if (decoded == null) return false;
            int width = decoded.getWidth();
            int height = decoded.getHeight();
            image = new NativeImage(width, height, false);
            int[] pixels = decoded.getRGB(0, 0, width, height, null, 0, width);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    image.setColorArgb(x, y, pixels[y * width + x]);
                }
            }
            texture = new NativeImageBackedTexture(() -> "egg:menu_music_cover", image);
            image = null;
            texture.upload();
            boolean first = cover == null;
            client.getTextureManager().registerTexture(COVER, texture);
            cover = texture;
            texture = null;
            coverWidth = width;
            coverHeight = height;
            if (first) coverReady = System.nanoTime();
            return true;
        } catch (IOException | RuntimeException ignored) {
            return false;
        } finally {
            if (image != null) image.close();
            if (texture != null) texture.close();
        }
    }

    private static BufferedImage decodeCover(byte[] bytes) throws IOException {
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) return null;
            var reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int longestEdge = Math.max(reader.getWidth(0), reader.getHeight(0));
                if (longestEdge > 8192) return null;
                int step = Math.max(1, Math.ceilDiv(longestEdge, 512));
                var parameters = reader.getDefaultReadParam();
                parameters.setSourceSubsampling(step, step, 0, 0);
                return reader.read(0, parameters);
            } finally {
                reader.dispose();
            }
        }
    }

    private void drawCover(float x, float y, float size, float alpha) {
        float fade = cover == null ? 0f : Math.clamp((System.nanoTime() - coverReady) / 280_000_000f, 0f, 1f);
        fade = fade * fade * (3f - 2f * fade);
        if (fade < 1f) {
            rect(x, y, size, size, 9f, 0xFF252A36, alpha);
            DRAW.a(null, MUSIC_ICON, box.x(x + (size - 25f) / 2f), box.y(y + (size - 25f) / 2f),
                    25f * box.scale, 25f * box.scale, 0f, ColorUtil.withAlphaFloat(0xAEBBC9E1, alpha * (1f - fade)));
        }
        if (fade <= 0f) return;
        float u = Math.min(1f, coverHeight / (float) coverWidth) * 0.5f;
        float v = Math.min(1f, coverWidth / (float) coverHeight) * 0.5f;
        DRAW.getTexturePipeline().drawTexture(COVER, box.x(x), box.y(y), size * box.scale, size * box.scale,
                0.5f - u, 0.5f - v, 0.5f + u, 0.5f + v, ColorUtil.withAlphaFloat(0xFFFFFFFF, alpha * fade), 9f * box.scale, 0.5f);
    }

    void close(MinecraftClient client) {
        resetCover(client);
        seeking = false;
        seekPendingUntil = 0L;
        box = null;
    }

    private void resetCover(MinecraftClient client) {
        if (cover != null) {
            client.getTextureManager().destroyTexture(COVER);
            cover = null;
        }
        artworkKey = "";
        artwork = null;
        coverRequest = null;
        coverRequested = false;
    }

    boolean click(double mouseX, double mouseY) {
        if (box == null || !available || opacity < 0.75f) return false;
        float x = box.localX(mouseX);
        float y = box.localY(mouseY);
        if (track.canSeek() && overTimeline(x, y)) {
            seeking = true;
            seekFraction = fractionAt(x);
            return true;
        }
        for (int i = -1; i <= 1; i++) {
            if (overControl(i, x, y)) {
                Action action = i < 0 ? Action.PREVIOUS : i > 0 ? Action.NEXT : Action.TOGGLE;
                media.control(track, action, 0L);
                return true;
            }
        }
        return false;
    }

    boolean drag(double mouseX) {
        if (!seeking || box == null) return false;
        seekFraction = fractionAt(box.localX(mouseX));
        return true;
    }

    boolean release(double mouseX) {
        if (!drag(mouseX)) return false;
        seeking = false;
        seekPendingUntil = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(600);
        media.control(track, Action.SEEK, (long) (track.durationMs() * seekFraction));
        return true;
    }

    private static boolean overTimeline(float mx, float my) {
        return mx >= TIMELINE_X - 3f && mx <= TIMELINE_X + TIMELINE_WIDTH + 3f && Math.abs(my - TIMELINE_Y) <= 6f;
    }

    private static boolean overControl(int index, float mx, float my) {
        return Math.abs(mx - WIDTH / 2f - CONTROL_GAP * index) <= 13f && Math.abs(my - CONTROL_Y) <= 12f;
    }

    private static float fractionAt(float x) {
        return MathHelper.clamp((x - TIMELINE_X) / TIMELINE_WIDTH, 0f, 1f);
    }

    private void rect(float x, float y, float w, float h, float radius, int color, float alpha) {
        DRAW.drawRect(null, box.x(x), box.y(y), w * box.scale, h * box.scale, radius * box.scale,
                ColorUtil.withAlphaFloat(color, alpha));
    }

    private void text(Font font, String text, float x, float centerY, float size, float width,
                      boolean centered, int color, float alpha) {
        String line = trim(font, singleLine(text), size, width);
        float drawSize = size * box.scale;
        float offset = centered ? font.a(line, drawSize) / 2f : 0f;
        font.a(null, line, box.x(x) - offset, font.a(drawSize, box.y(centerY)), drawSize, ColorUtil.withAlphaFloat(color, alpha));
    }

    private static String singleLine(String text) {
        return text.replace('\n', ' ').replace('\r', ' ').strip();
    }

    private static String trim(Font font, String text, float size, float width) {
        if (font.a(text, size) <= width) return text;
        String ellipsis = "…";
        float suffixWidth = font.a(ellipsis, size);
        if (suffixWidth > width) return "";
        int end = fittingPrefix(font, text, size, width - suffixWidth);
        return text.substring(0, end).stripTrailing() + ellipsis;
    }

    private static int fittingPrefix(Font font, String text, float size, float width) {
        int lo = 0;
        int hi = text.codePointCount(0, text.length());
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            int end = text.offsetByCodePoints(0, mid);
            if (font.a(text.substring(0, end), size) <= width) lo = mid;
            else hi = mid - 1;
        }
        return text.offsetByCodePoints(0, lo);
    }

    private static String formatTime(long millis) {
        long seconds = millis / 1000L;
        long remainder = seconds % 60;
        return seconds / 60 + ":" + (remainder < 10 ? "0" : "") + remainder;
    }

    private record Box(float x, float y, float scale) {
        float x(float local) { return x + local * scale; }
        float y(float local) { return y + local * scale; }
        float localX(double screen) { return (float) ((screen - x) / scale); }
        float localY(double screen) { return (float) ((screen - y) / scale); }
    }
}
