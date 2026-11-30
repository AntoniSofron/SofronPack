package pl.sofron.extended;

import net.caffeinemc.mods.sodium.api.config.structure.BooleanOptionBuilder;
import net.caffeinemc.mods.sodium.api.config.structure.ConfigBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Creates an in-place Sodium option next to vanilla render distance. */
public final class ExtendedWorldOptions {
    private ExtendedWorldOptions() {}

    public static BooleanOptionBuilder leafDetail(ConfigBuilder builder, boolean top) {
        var option = builder.createBooleanOption(Identifier.parse(top ? "sofronpack:top_leaves" : "sofronpack:bottom_leaves"));
        option.setName(Component.literal(top ? "Górne detale liści" : "Dolne detale liści"));
        option.setTooltip(Component.literal(top ? "Wyświetla dodatkowe liście nad koroną drzewa."
                : "Wyświetla dodatkowe liście zwisające spod korony drzewa."));
        var config = ExtendedWorldConfig.get();
        option.setBinding(value -> {
            if (top) config.topLeaves = value;
            else config.bottomLeaves = value;
        }, () -> top ? config.topLeaves : config.bottomLeaves);
        option.setDefaultValue(true);
        option.setFlags(net.caffeinemc.mods.sodium.api.config.option.OptionFlag.REQUIRES_RENDERER_RELOAD);
        option.setStorageHandler(config::save);
        return option;
    }

    public static BooleanOptionBuilder build(ConfigBuilder builder) {
        var option = builder.createBooleanOption(Identifier.parse("sofronpack:extended_world"));
        option.setName(Component.literal("Większy świat (tekstury bloków, 128 chunków)"));
        option.setTooltip(Component.literal("SofronPack samodzielnie wyświetla i zapisuje wokselowy " +
                "teren do 128 chunków. Zwykły zasięg renderowania i symulacji " +
                "pozostaje bez zmian. Generowanie nowego terenu działa stopniowo " +
                "w trybie jednoosobowym. W multiplayerze klient zapisuje odwiedzony teren na dysku gracza."));
        option.setBinding(value -> ExtendedWorldConfig.get().setEnabled(value),
                () -> ExtendedWorldConfig.get().enabled);
        option.setDefaultValue(false);
        option.setStorageHandler(() -> ExtendedWorldConfig.get().save());
        return option;
    }
}
