package dev.levusach.macediveonly;

import com.mojang.logging.LogUtils;
import dev.levusach.macediveonly.modules.MaceDive;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.slf4j.Logger;

public class MaceDiveOnlyAddon extends MeteorAddon {
    public static final Logger LOG = LogUtils.getLogger();

    @Override
    public void onInitialize() {
        LOG.info("Initializing Mace Dive Only");
        Modules.get().add(new MaceDive());
    }

    @Override
    public String getPackage() {
        return "dev.levusach.macediveonly";
    }
}
