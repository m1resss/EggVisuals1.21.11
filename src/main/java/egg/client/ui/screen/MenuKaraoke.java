package egg.client.ui.screen;

import egg.client.render.msdf.Font;
import egg.client.render.msdf.Fonts;
import egg.client.util.ColorUtil;
import egg.client.util.LyricLine;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

final class MenuKaraoke {
    private static final Font FONT = Fonts.b;
    private static final float SIZE = 8.6f;
    private static final float ROW_HEIGHT = 10.2f;
    private static final float LINE_SPACING = 29f;
    private static final float LYRIC_WIDTH = 81f;
    private static final long SCROLL_TIME = TimeUnit.MILLISECONDS.toNanos(460);

    private List<LyricLine> source = List.of();
    private List<Line> lines = List.of();
    private int target = -1;
    private float from;
    private long scrollStart;
    private long previousPosition = -1L;

    void reset() {
        target = -1;
        previousPosition = -1L;
    }

    void render(List<LyricLine> lyrics, long position, long duration, boolean seeking,
                float x, float top, float scale, float alpha) {
        if (source != lyrics) {
            source = lyrics;
            lines = lyrics.stream().map(MenuKaraoke::layout).toList();
            reset();
        }
        if (position < previousPosition && previousPosition - position < 650L && !seeking) position = previousPosition;
        previousPosition = position;

        int index = lineIndex(position);
        int centered = Math.max(0, index);
        long now = System.nanoTime();
        if (centered != target) {
            float before = target < 0 ? centered : center(now);
            from = Math.clamp(before, centered - 1.35f, centered + 1.35f);
            target = centered;
            scrollStart = now;
        }
        float center = center(now);
        int first = Math.max(0, (int) Math.floor(center) - 1);
        int last = Math.min(lines.size() - 1, (int) Math.ceil(center) + 1);
        for (int i = first; i <= last; i++) {
            Line line = lines.get(i);
            float relative = i - center;
            float focus = index < 0 ? 0f : ease(1f - Math.abs(relative));
            long nextTime = i + 1 < lines.size() ? lines.get(i + 1).timeMs : duration;
            float sweep = line.sweep(position, nextTime);
            float y = 51f + relative * LINE_SPACING - (line.rows.size() - 1) * ROW_HEIGHT * 0.5f;
            for (Row row : line.rows) {
                float edge = ease((y - 15f) / 12f) * ease((89f - y) / 12f);
                float rowAlpha = edge * alpha * (0.52f + 0.48f * focus);
                if (rowAlpha > 0.015f) {
                    int base = ColorUtil.withAlphaFloat(ColorUtil.lerp(0xFF81879B, 0xFF9DA5BF, focus), rowAlpha);
                    int highlight = ColorUtil.withAlphaFloat(ColorUtil.lerp(0xFF81879B, 0xFFF4EEFF, focus), rowAlpha);
                    float fontSize = SIZE * scale;
                    Font.getRenderer().drawSweptText(FONT.getName(), row.text, x, FONT.a(fontSize, top + y * scale),
                            fontSize, base, highlight, (sweep - row.offset) * scale, 5f * scale);
                }
                y += ROW_HEIGHT;
            }
        }
    }

    private float center(long now) {
        float t = ease((now - scrollStart) / (float) SCROLL_TIME);
        return from + (target - from) * t;
    }

    private int lineIndex(long position) {
        int low = 0;
        int high = lines.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (lines.get(mid).timeMs <= position) low = mid + 1;
            else high = mid;
        }
        return low - 1;
    }

    private static Line layout(LyricLine line) {
        String text = line.text().replace('\n', ' ').replace('\r', ' ');
        float width = FONT.a(text, SIZE);
        List<Row> rows = new ArrayList<>(3);
        int start = 0;
        while (start < text.length() && rows.size() < 3) {
            boolean lastRow = rows.size() == 2;
            String rest = text.substring(start);
            boolean clipped = FONT.a(rest, SIZE) > LYRIC_WIDTH;
            float limit = lastRow && clipped ? LYRIC_WIDTH - FONT.a("…", SIZE) : LYRIC_WIDTH;
            int length = clipped ? fittingPrefix(rest, limit) : rest.length();
            int end = start + length;
            if (!lastRow && clipped) {
                int space = text.lastIndexOf(' ', end);
                if (space > start) end = space;
            }
            if (end <= start) end = text.offsetByCodePoints(start, 1);
            String row = text.substring(start, end).stripTrailing();
            if (lastRow && clipped) row += "…";
            rows.add(new Row(row, FONT.a(text.substring(0, start), SIZE)));
            start = end;
            while (start < text.length() && Character.isWhitespace(text.charAt(start))) start++;
        }
        List<Cue> cues = new ArrayList<>(line.wordCues().size() + 1);
        cues.add(new Cue(line.timeMs(), 0f));
        for (LyricLine.WordCue word : line.wordCues()) {
            int offset = Math.clamp(word.textOffset(), 0, text.length());
            cues.add(new Cue(word.timeMs(), FONT.a(text.substring(0, offset), SIZE)));
        }
        return new Line(line.timeMs(), width, rows, cues);
    }

    private static int fittingPrefix(String text, float limit) {
        int low = 0;
        int high = text.codePointCount(0, text.length());
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            int end = text.offsetByCodePoints(0, mid);
            if (FONT.a(text.substring(0, end), SIZE) <= limit) low = mid;
            else high = mid - 1;
        }
        return text.offsetByCodePoints(0, low);
    }

    private static float ease(float value) {
        float t = Math.clamp(value, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private record Row(String text, float offset) {}
    private record Cue(long timeMs, float offset) {}

    private record Line(long timeMs, float width, List<Row> rows, List<Cue> cues) {
        float sweep(long position, long nextTime) {
            if (position <= timeMs) return -2.5f;
            long suggestedEnd = timeMs + Math.clamp((long) (750f + width * 12f), 1_250L, 6_500L);
            long lastCue = cues.getLast().timeMs;
            if (cues.size() > 1) suggestedEnd = Math.max(suggestedEnd, lastCue + 280L);
            long end = nextTime > lastCue ? Math.min(nextTime, suggestedEnd) : suggestedEnd;
            Cue start = cues.getFirst();
            Cue finish = new Cue(end, width + 2.5f);
            for (int i = 1; i < cues.size(); i++) {
                Cue cue = cues.get(i);
                if (cue.timeMs > position) {
                    finish = cue;
                    break;
                }
                start = cue;
            }
            if (start.offset >= width) return width + 2.5f;
            float progress = Math.clamp((position - start.timeMs) / (float) Math.max(1L, finish.timeMs - start.timeMs), 0f, 1f);
            return start.offset + (finish.offset - start.offset) * progress;
        }
    }
}
