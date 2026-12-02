package egg.client.crosshair;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

public final class CrosshairProfiles {
    public static final int SIZE = 25;
    public static final int LIMIT = 32;
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static CrosshairProfiles instance;

    public static final List<Profile> TEMPLATES = List.of(
            template("Классика", "     #     ", "     #     ", "     #     ", "           ", "           ",
                    "###     ###", "           ", "           ", "     #     ", "     #     ", "     #     "),
            template("Точка", " # ", "###", " # "),
            template("Кольцо", "  ###  ", " #   # ", "#     #", "#     #", "#     #", " #   # ", "  ###  "),
            template("Крест", "   #   ", "   #   ", "   #   ", "#######", "   #   ", "   #   ", "   #   "),
            template("Ромб", "  #  ", " # # ", "#   #", " # # ", "  #  "),
            template("Уголки", "##     ##", "#       #", "         ", "         ", "    #    ", "         ",
                    "         ", "#       #", "##     ##")
    );

    public record Profile(String name, int[] pixels) {
        public Profile copy(String name) {
            return new Profile(name, pixels.clone());
        }
    }

    private record FileData(List<Profile> profiles, int active) {}

    private final Path file;
    public final List<Profile> profiles = new ArrayList<>();
    public int active = -1;

    private CrosshairProfiles(Path file) {
        this.file = file;
        try {
            if (Files.isRegularFile(file)) {
                FileData data = JSON.fromJson(Files.readString(file), FileData.class);
                if (data != null && data.profiles() != null) {
                    for (int i = 0; i < Math.min(LIMIT, data.profiles().size()); i++) {
                        Profile profile = validated(data.profiles().get(i));
                        if (profile == null) continue;
                        if (i == data.active()) active = profiles.size();
                        profiles.add(profile);
                    }
                }
            }
        } catch (IOException | JsonParseException ignored) {
        }
        if (profiles.isEmpty()) profiles.add(TEMPLATES.getFirst().copy("Мой прицел"));
    }

    public static CrosshairProfiles get() {
        if (instance == null) {
            instance = new CrosshairProfiles(MinecraftClient.getInstance().runDirectory.toPath()
                    .resolve("egg").resolve("crosshairs.json"));
        }
        return instance;
    }

    public Profile activeProfile() {
        return active >= 0 && active < profiles.size() ? profiles.get(active) : null;
    }

    public void remove(int index) {
        profiles.remove(index);
        if (active == index) active = -1;
        else if (active > index) active--;
    }

    public boolean save() {
        try {
            Files.createDirectories(file.getParent());
            Path temporary = Files.createTempFile(file.getParent(), "crosshairs-", ".json");
            try {
                Files.writeString(temporary, JSON.toJson(new FileData(profiles, active)));
                try {
                    Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ignored) {
                    Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temporary);
            }
            return true;
        } catch (IOException ignored) {
            return false;
        }
    }

    public static String exportProfile(Profile profile) {
        return JSON.toJson(profile);
    }

    public static Profile importProfile(String source) {
        if (source == null || source.length() > 20000) return null;
        try {
            return validated(JSON.fromJson(source, Profile.class));
        } catch (JsonParseException ignored) {
            return null;
        }
    }

    private static Profile validated(Profile profile) {
        if (profile == null || profile.name() == null || profile.pixels() == null
                || profile.pixels().length != SIZE * SIZE) return null;
        String name = profile.name().strip();
        if (name.isEmpty() || name.length() > 24 || name.codePoints().anyMatch(Character::isISOControl)) return null;
        return profile;
    }

    private static Profile template(String name, String... pattern) {
        int[] pixels = new int[SIZE * SIZE];
        int top = (SIZE - pattern.length) / 2;
        for (int y = 0; y < pattern.length; y++) {
            int left = (SIZE - pattern[y].length()) / 2;
            for (int x = 0; x < pattern[y].length(); x++) {
                if (pattern[y].charAt(x) == '#') pixels[(y + top) * SIZE + x + left] = 0xFFFFFFFF;
            }
        }
        return new Profile(name, pixels);
    }

    public static void draw(DrawContext context, Profile profile, int centerX, int centerY, int pixelSize) {
        draw(context, profile, centerX, centerY, pixelSize, SIZE);
    }

    public static void draw(DrawContext context, Profile profile, int centerX, int centerY, int pixelSize, int visibleSize) {
        int[] pixels = profile.pixels();
        int startPixel = (SIZE - visibleSize) / 2;
        int endPixel = startPixel + visibleSize;
        int left = centerX - (SIZE / 2) * pixelSize;
        int top = centerY - (SIZE / 2) * pixelSize;
        for (int y = startPixel; y < endPixel; y++) {
            int x = startPixel;
            while (x < endPixel) {
                int start = x;
                int color = pixels[y * SIZE + x++];
                while (x < endPixel && pixels[y * SIZE + x] == color) x++;
                if ((color >>> 24) != 0) {
                    int py = top + y * pixelSize;
                    context.fill(left + start * pixelSize, py, left + x * pixelSize, py + pixelSize, color);
                }
            }
        }
    }
}
