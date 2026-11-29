package egg.client.module.misc;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;

public class Fun extends Module {
    private static Fun instance;

    private final BooleanSetting raisedArms = new BooleanSetting("Поднятые руки", true, "Противники бегают с поднятыми руками как в старом майнкрафте");
    private final BooleanSetting bedrockRun = new BooleanSetting("Bedrock Бег", false, "Руки и ноги игроков едва двигаются во время спринта");
    private final BooleanSetting realisticWalk = new BooleanSetting("Реалист. ходьба", false, "Тестовая походка со сгибами коленей, локтей и наклоном тела");

    public Fun() {
        super("Fun", "Визуальные эффекты вращения и движения персонажа", Category.MISC);
        instance = this;
        addSettings(raisedArms, bedrockRun, realisticWalk);
    }

    public static Fun getInstance() {
        return instance;
    }

    public boolean isRaisedArms() {
        return this.raisedArms.isEnabled();
    }

    public boolean isBedrockRun() {
        return isEnabled() && bedrockRun.isEnabled();
    }

    public boolean isRealisticWalk() {
        return isEnabled() && realisticWalk.isEnabled();
    }
}
