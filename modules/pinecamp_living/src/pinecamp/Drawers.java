package pinecamp;

import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.item.ItemStack;

/** Server-thread-only. Inventories live in the vehicle's NeoForgeData; the map shares open menus only. */
final class Drawers {
    private static final int COUNT = Furniture.DRAWERS;
    private static final int SLOTS = 9;
    private static final Map<UUID, Rack> ACTIVE = new WeakHashMap<>();

    private Drawers() {}

    static void open(ServerPlayer player, Entity vehicle, int drawer) {
        if (drawer < 0 || drawer >= COUNT || !canOpen(player, vehicle)) return;
        var rv=Cabin.from(vehicle);
        boolean twin=Cabin.compact(rv);
        int polar=PolarCabin.id(rv);
        if(twin && drawer>=TwinFurniture.COUNT || polar>=0 && drawer>=PolarCabin.count(polar))return;
        String title = polar>=0 ? PolarCabin.label(polar,drawer) : twin ? TwinFurniture.name(drawer) : Furniture.name(drawer);
        player.openMenu(new SimpleMenuProvider((id, inventory, user) -> {
            // ServerPlayer closes the previous menu before invoking this factory.
            // Acquire the current shared inventory here, never before the old menu closes.
            if (user != player || !canOpen(user, vehicle)) return null;
            Drawer box = acquire(vehicle, drawer);
            if (box == null) {
                player.displayClientMessage(Component.literal("抽屉物品无法完整读取，已保留原数据。"), true);
                return null;
            }
            return new DispenserMenu(id, inventory, box);
        }, Component.literal(title)));
    }

    private static boolean canOpen(Player player, Entity vehicle) {
        if (vehicle == null || !vehicle.isAlive() || !player.isAlive() || player.isSpectator()
                || player.level().isClientSide || player.level() != vehicle.level()) return false;
        var rv = Cabin.from(vehicle);
        return rv != null && rv.entity() == vehicle && Cabin.canUse(player, rv);
    }

    static int mask(Entity vehicle) {
        Rack rack = ACTIVE.get(vehicle.getUUID());
        return rack != null && rack.owner.get() == vehicle ? rack.viewers.mask() : 0;
    }

    private static Drawer acquire(Entity vehicle, int index) {
        UUID id = vehicle.getUUID();
        Rack rack = ACTIVE.get(id);
        if (rack == null || rack.owner.get() != vehicle) {
            // A reloaded entity may have the same UUID but must never share a stale menu.
            ACTIVE.remove(id);
            rack = new Rack(vehicle);
            ACTIVE.put(id, rack);
        }
        if (rack.drawers[index] == null) {
            String key = key(id, index);
            ItemStack[] contents = read(vehicle.getPersistentData(), key, vehicle.registryAccess());
            if (contents == null) {
                if (rack.viewers.mask() == 0) ACTIVE.remove(id);
                return null;
            }
            rack.drawers[index] = new Drawer(rack, index, key, contents);
        }
        return rack.drawers[index];
    }

    static String key(UUID id, int index) {
        return "pinecamp:drawer/" + id + "/" + index;
    }

    // Preserve slot numbers and decode against the owning level's registries.
    // ItemStack.parse can return partial results, so accept only full component decodes.
    static ItemStack[] read(CompoundTag data, String key, HolderLookup.Provider registries) {
        ItemStack[] items = new ItemStack[SLOTS];
        java.util.Arrays.fill(items, ItemStack.EMPTY);
        if (!data.contains(key)) return items;
        if (!(data.get(key) instanceof CompoundTag saved)
                || !(saved.get("Items") instanceof ListTag list) || list.size() > SLOTS) return null;
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        for (var tag : list) {
            if (!(tag instanceof CompoundTag entry) || !(entry.get("Slot") instanceof ByteTag)
                    || entry.contains("Count") || entry.contains("tag")) return null;
            int slot = entry.getByte("Slot") & 255;
            if (slot >= SLOTS || !items[slot].isEmpty()) return null;
            ItemStack item = ItemStack.CODEC.parse(ops, entry).result().orElse(ItemStack.EMPTY);
            if (item.isEmpty()) return null;
            items[slot] = item;
        }
        return items;
    }

    static void write(CompoundTag data, String key, SimpleContainer box, HolderLookup.Provider registries) {
        if (box.isEmpty()) {
            data.remove(key);
            return;
        }
        data.put(key, ContainerHelper.saveAllItems(new CompoundTag(), box.getItems(), registries));
    }

    static final class Viewers {
        private final Map<Integer, Set<UUID>> users = new java.util.HashMap<>();
        private int mask;

        int mask() { return mask; }
        boolean contains(int index, UUID id) {
            return users.getOrDefault(index, Set.of()).contains(id);
        }
        boolean firstIn(int index, UUID id) {
            Set<UUID> group = users.computeIfAbsent(index, x -> new HashSet<>());
            if (!group.add(id) || group.size() > 1) return false;
            mask |= 1 << index;
            return true;
        }
        boolean lastOut(int index, UUID id) {
            Set<UUID> group = users.get(index);
            if (group == null || !group.remove(id) || !group.isEmpty()) return false;
            users.remove(index);
            mask &= ~(1 << index);
            return true;
        }
    }

    private static final class Rack {
        final WeakReference<Entity> owner;
        final Drawer[] drawers = new Drawer[COUNT];
        final Viewers viewers = new Viewers();
        Rack(Entity owner) { this.owner = new WeakReference<>(owner); }
    }

    private static final class Drawer extends SimpleContainer {
        private final Rack rack;
        private final int index;
        private final String key;

        Drawer(Rack rack, int index, String key, ItemStack[] items) {
            super(items);
            this.rack = rack;
            this.index = index;
            this.key = key;
        }

        private Entity current() {
            Entity v = rack.owner.get();
            return v != null && ACTIVE.get(v.getUUID()) == rack && rack.drawers[index] == this ? v : null;
        }

        @Override public boolean stillValid(Player player) { // Checked by vanilla every tick
            return rack.viewers.contains(index, player.getUUID()) && canOpen(player, current());
        }

        @Override public void startOpen(Player player) {
            Entity v = current();
            if (v != null && rack.viewers.firstIn(index, player.getUUID())) {
                Living.sync(v, rack.viewers.mask());
            }
        }

        @Override public void stopOpen(Player player) { // Includes automatic close on invalidation
            Entity v = current();
            if (v == null || !rack.viewers.lastOut(index, player.getUUID())) return;
            if (v.isAlive()) write(v.getPersistentData(), key, this, v.registryAccess());
            rack.drawers[index] = null;
            if (rack.viewers.mask() == 0) ACTIVE.remove(v.getUUID());
            if (v.isAlive()) Living.sync(v, rack.viewers.mask());
        }

        @Override public void setChanged() { // Includes shift-click and stack size changes
            Entity v = current();
            if (v != null) write(v.getPersistentData(), key, this, v.registryAccess());
            super.setChanged();
        }

        @Override public ItemStack removeItemNoUpdate(int slot) { // Persist even when no change notification fires.
            ItemStack removed = super.removeItemNoUpdate(slot);
            if (!removed.isEmpty()) setChanged();
            return removed;
        }
    }
}
