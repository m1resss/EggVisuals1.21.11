package egg.client.module.render;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ModeSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Arm;

public class LeftHand extends Module {
    private static LeftHand instance;

    private final ModeSetting mode = new ModeSetting("Режим", "Переключение",
            "Переключение ведущей руки по нажатию бинда или пока клавиша зажата",
            "Переключение", "Удержание");
    private final BooleanSetting syncServer = new BooleanSetting("Синхр. сервер", true,
            "Отправлять смену ведущей руки на сервер, как в настройках скина");

    private Arm previousArm = Arm.RIGHT;
    private long lastSyncMs = 0L;

    public LeftHand() {
        super("LeftHand", "По бинду меняет ведущую руку на левую, как в настройках скина Minecraft", Category.ESP);
        instance = this;
        addSettings(mode, syncServer);
    }

    public static LeftHand getInstance() {
        return instance;
    }

    public boolean isHoldMode() {
        return mode.is("Удержание");
    }

    @Override
    public void onEnable() {
        if (mc.options != null) {
            Arm current = mc.options.getMainArm().getValue();
            previousArm = (current == Arm.LEFT) ? Arm.RIGHT : current;
        } else {
            previousArm = Arm.RIGHT;
        }
        applyMainArm(Arm.LEFT, true);
    }

    @Override
    public void onDisable() {
        Arm restore = (previousArm != null && previousArm != Arm.LEFT) ? previousArm : Arm.RIGHT;
        applyMainArm(restore, true);
    }

    @Override
    public void onTick(MinecraftClient client) {
        if (client == null) return;
        if (client.options != null && client.options.getMainArm().getValue() != Arm.LEFT) {
            client.options.getMainArm().setValue(Arm.LEFT);
        }
        if (client.player != null && client.player.getMainArm() != Arm.LEFT) {
            boolean canSync = syncServer.isEnabled() && (System.currentTimeMillis() - lastSyncMs >= 1000L);
            applyMainArm(Arm.LEFT, canSync);
        }
    }

    private void applyMainArm(Arm arm, boolean sendSettings) {
        if (mc.options != null && mc.options.getMainArm().getValue() != arm) {
            mc.options.getMainArm().setValue(arm);
        }
        if (mc.player != null && mc.player.getMainArm() != arm) {
            mc.player.setMainArm(arm);
        }
        if (sendSettings && syncServer.isEnabled() && mc.options != null && mc.player != null && mc.player.networkHandler != null) {
            mc.options.sendClientSettings();
            lastSyncMs = System.currentTimeMillis();
        }
    }
}
