package io.github.pdrgl777.pluginmatica.paste;

import java.util.UUID;
import org.bukkit.block.data.BlockData;
import org.bukkit.scheduler.BukkitTask;

/** Uma schematic colocada no mundo. keys/original/placed são paralelos. */
public final class PasteSession {
    public enum State { PLACING, ACTIVE }

    final UUID id;
    final UUID owner;
    final String ownerName;
    final String schematic;
    final UUID worldId;
    final String worldName;
    final long[] keys;
    final BlockData[] original;
    final BlockData[] placed;
    final int anchorX, anchorY, anchorZ;
    final Transform transform;
    final long createdAt;

    State state = State.PLACING;
    int placedCount;
    BukkitTask task;
    long ownerQuitAt = -1;

    PasteSession(UUID id, UUID owner, String ownerName, String schematic, UUID worldId, String worldName,
                 long[] keys, BlockData[] original, BlockData[] placed,
                 int anchorX, int anchorY, int anchorZ, Transform transform, long createdAt) {
        this.id = id;
        this.owner = owner;
        this.ownerName = ownerName;
        this.schematic = schematic;
        this.worldId = worldId;
        this.worldName = worldName;
        this.keys = keys;
        this.original = original;
        this.placed = placed;
        this.anchorX = anchorX;
        this.anchorY = anchorY;
        this.anchorZ = anchorZ;
        this.transform = transform;
        this.createdAt = createdAt;
    }

    public UUID id() { return id; }
    public UUID owner() { return owner; }
    public String ownerName() { return ownerName; }
    public String schematic() { return schematic; }
    public UUID worldId() { return worldId; }
    public int size() { return keys.length; }
    public State state() { return state; }
    public Transform transform() { return transform; }
    public long createdAt() { return createdAt; }
    public int anchorX() { return anchorX; }
    public int anchorY() { return anchorY; }
    public int anchorZ() { return anchorZ; }
}
