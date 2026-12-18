package pl.sofron.cycles;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import pl.sofron.cycles.CalendarRules.*;

public final class Cycles {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final State OFF = disabled();
    private static CalendarRules rules;
    private static volatile State server = OFF;
    static volatile State client = OFF;
    static State off() { return OFF; }

    private static State disabled() {
        var config = new CalendarRules();
        config.enabled = false;
        return config.calculate(0,3);
    }

    private static CalendarRules load() {
        var file = FabricLoader.getInstance().getConfigDir().resolve("sofronpack-cycles.json");
        var defaults = new CalendarRules();
        try {
            if (!Files.exists(file)) Files.writeString(file,JSON.toJson(defaults));
            var config = JSON.fromJson(Files.readString(file),CalendarRules.class);
            for (var field : CalendarRules.class.getFields()) {
                if (field.getType()!=double.class) continue;
                double n = field.getDouble(config);
                if (!(n>=0 && n<=10)) throw new IllegalArgumentException(field.getName());
            }
            if (config.moonInfluence>1 || config.scales.values().stream().anyMatch(x -> x==null || !(x>=0 && x<=10)))
                throw new IllegalArgumentException("Invalid scale or moon influence");
            return config;
        } catch (Exception e) {
            System.err.println("[SofronPack] Using default cycles for " + file + " (" + e + ")");
            return defaults;
        }
    }

    record Sync(State state) implements CustomPacketPayload {
        static final Type<Sync> ID = new Type<>(net.minecraft.resources.Identifier.parse("sofronpack:cycles"));
        public Type<Sync> type() { return ID; }
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(Sync.ID, CustomPacketPayload.codec(
                (packet,buf) -> buf.writeUtf(JSON.toJson(packet.state())),
                buf -> new Sync(JSON.fromJson(buf.readUtf(),State.class))));
        ServerLifecycleEvents.SERVER_STARTED.register(s -> {
            rules = load();
            server = OFF;
            refresh(s);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> server = OFF);
        ServerTickEvents.START_SERVER_TICK.register(Cycles::refresh);
        ServerTickEvents.END_SERVER_TICK.register(Cycles::refresh);
        ServerPlayConnectionEvents.JOIN.register((handler,sender,s) -> send(handler.player));
    }
    private static void send(ServerPlayer player) {
        if (ServerPlayNetworking.canSend(player,Sync.ID)) ServerPlayNetworking.send(player,new Sync(server));
    }
    private static void refresh(MinecraftServer s) {
        if (rules == null || !rules.enabled) return;
        long ticks = s.overworld().getOverworldClockTime(), day = Math.floorDiv(ticks,24000);
        int hour = CalendarRules.hour(ticks);
        if (server!=OFF && server.day()==day && server.hour()==hour) return;
        double oldEnchantRate=bonus(Animal.MONKEY);
        server = rules.calculate(day,hour);
        for (var player : s.getPlayerList().getPlayers()) {
            send(player);
            if (oldEnchantRate!=bonus(Animal.MONKEY) &&
                    player.containerMenu instanceof net.minecraft.world.inventory.EnchantmentMenu menu)
                menu.slotsChanged(menu.getSlot(0).container);
        }
    }
    public static double bonus(Animal sign) { return server.animal(sign); }
    public static double bonus(Level level, Animal sign) {
        return (level.isClientSide() ? client : server).animal(sign);
    }
    public static boolean chance(RandomSource rng, Animal sign) {
        double rate=bonus(sign);
        return rate>0 && rng.nextDouble()<rate;
    }
    public static double value(Effect effect) { return server.get(effect); }
    public static double motion(Level level, Effect effect) {
        return (level.isClientSide() ? client : server).get(effect);
    }
    public static int roll(RandomSource random, double amount) {
        int n = (int)Math.min(64,amount);
        return n + (amount>n && n<64 && random.nextDouble()<amount-n ? 1 : 0);
    }
    public static int delay(int ticks, Effect effect, RandomSource random) {
        double rate = value(effect);
        return rate==0 ? ticks : Math.max(1,roll(random,ticks/(1+rate)));
    }
}
