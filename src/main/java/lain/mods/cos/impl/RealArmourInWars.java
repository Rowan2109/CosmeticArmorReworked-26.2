package lain.mods.cos.impl;

import lain.mods.cos.impl.inventory.InventoryCosArmor;
import lain.mods.cos.impl.network.payload.PayloadSyncCosArmor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Real armour in wars (MC Warfare): a player whose faction is at war with the viewer's faction is sent to that viewer
 * with empty cosmetic slots and no hidden pieces, so the viewer's client draws the real armour. Everyone else gets the
 * cosmetic slots as before.<br>
 * The war check is Faction War's FactionWarApi.atWar (true from the acceptance of a war until peace, surrender or the
 * end of the War Score, open land included; a declared war that was not accepted yet is false). It is looked up by
 * reflection, so without Faction War nothing changes. Switched by CosArmorRealArmourInWars in the common config.
 */
public class RealArmourInWars {

    private static final String WAR_API = "net.mcwarfare.factionwar.api.FactionWarApi";
    private static final String WAR_MODID = "factionwar";
    private static final int CHECK_INTERVAL = 20;

    // viewer -> wearers this viewer was last sent with empty cosmetic slots
    private final Map<UUID, Set<UUID>> sentReal = new HashMap<>();
    private Method atWar;
    private boolean looked;
    private boolean failedLogged;
    private int ticks;

    private static Method findWar() {
        if (!ModList.get().isLoaded(WAR_MODID)) {
            ModObjects.logger.info("Faction War is not installed, cosmetic armor is shown in wars as everywhere else");
            return null;
        }
        for (ClassLoader loader : new ClassLoader[]{RealArmourInWars.class.getClassLoader(), Thread.currentThread().getContextClassLoader()}) {
            if (loader == null)
                continue;
            try {
                Method method = Class.forName(WAR_API, true, loader).getMethod("atWar", UUID.class, UUID.class);
                if (!Modifier.isStatic(method.getModifiers()) || method.getReturnType() != boolean.class) {
                    ModObjects.logger.warn("{}.atWar is not a static boolean method, cosmetic armor is shown in wars", WAR_API);
                    return null;
                }
                ModObjects.logger.info("Faction War found, players at war see each other's real armor (CosArmorRealArmourInWars)");
                return method;
            } catch (ClassNotFoundException | NoSuchMethodException ignored) {
                // try the next loader
            } catch (Throwable t) {
                ModObjects.logger.warn("Faction War API not usable, cosmetic armor is shown in wars: {}", t.toString());
                return null;
            }
        }
        ModObjects.logger.warn("Faction War is installed but {} was not found, cosmetic armor is shown in wars", WAR_API);
        return null;
    }

    private Method atWar() {
        if (!looked) {
            atWar = findWar();
            looked = true;
        }
        return atWar;
    }

    /**
     * @return true if the viewer should see the wearer's real armour instead of the cosmetic slots
     */
    public boolean showsRealArmour(UUID wearer, UUID viewer) {
        if (wearer == null || viewer == null || wearer.equals(viewer) || !ModConfigs.CosArmorRealArmourInWars.get())
            return false;
        Method method = atWar();
        if (method == null)
            return false;
        try {
            return (Boolean) method.invoke(null, wearer, viewer);
        } catch (Throwable t) {
            if (!failedLogged) {
                failedLogged = true;
                ModObjects.logger.error("Faction War API call failed, cosmetic armor is shown in wars", t);
            }
            return false;
        }
    }

    /**
     * The sync of one cosmetic slot of the wearer as this viewer should get it.
     */
    public PayloadSyncCosArmor payloadFor(ServerPlayer viewer, UUID wearer, InventoryCosArmor inventory, int slot) {
        boolean real = showsRealArmour(wearer, viewer.getUUID());
        Set<UUID> wearers = sentReal.computeIfAbsent(viewer.getUUID(), key -> new HashSet<>());
        if (real)
            wearers.add(wearer);
        else
            wearers.remove(wearer);
        return real ? new PayloadSyncCosArmor(wearer, slot, false, ItemStack.EMPTY) : new PayloadSyncCosArmor(wearer, inventory, slot);
    }

    /**
     * Once a second: a war that started or ended, a faction change or the config switch re-sends the wearer's slots to
     * the viewers whose answer changed.
     */
    public void tick(InventoryManager manager) {
        if (++ticks < CHECK_INTERVAL)
            return;
        ticks = 0;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null)
            return;
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            Set<UUID> wearers = sentReal.getOrDefault(viewer.getUUID(), Set.of());
            for (ServerPlayer wearer : server.getPlayerList().getPlayers()) {
                if (wearer == viewer)
                    continue;
                UUID uuid = wearer.getUUID();
                if (showsRealArmour(uuid, viewer.getUUID()) == wearers.contains(uuid))
                    continue;
                InventoryCosArmor inv = manager.getCosArmorInventory(uuid);
                for (int i = 0; i < inv.getSlots(); i++)
                    PacketDistributor.sendToPlayer(viewer, payloadFor(viewer, uuid, inv, i));
                wearers = sentReal.getOrDefault(viewer.getUUID(), Set.of());
            }
        }
    }

    public void forget(UUID player) {
        sentReal.remove(player);
        sentReal.values().forEach(wearers -> wearers.remove(player));
    }

    public void clear() {
        sentReal.clear();
    }

}
