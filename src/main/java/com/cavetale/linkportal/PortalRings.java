package com.cavetale.linkportal;

import com.cavetale.core.connect.NetworkServer;
import com.cavetale.mytems.item.linkportal.LinkPortalColor;
import com.winthier.sql.SQLDatabase;
import com.winthier.sql.SQLTable;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.bukkit.block.Block;

/**
 * Database access. Everything runs on the async worker of the
 * database, in the order it was requested. Callbacks run on the main
 * thread.
 *
 * If disabled, portals are neither saved, deleted, nor found.
 */
@RequiredArgsConstructor
public final class PortalRings {
    private final SQLDatabase database;
    private final boolean enabled;

    private static String thisServer() {
        return NetworkServer.current().registeredName;
    }

    private SQLTable<SQLPortal>.Finder at(final Block block) {
        return database.find(SQLPortal.class)
            .eq("server", thisServer())
            .eq("world", block.getWorld().getName())
            .eq("x", block.getX())
            .eq("y", block.getY())
            .eq("z", block.getZ());
    }

    /** Find the portal with this bottom block, or null. */
    public void find(final Block block, final Consumer<SQLPortal> callback) {
        if (!enabled) {
            callback.accept(null);
            return;
        }
        at(block).findUniqueAsync(callback);
    }

    /**
     * Put a portal at the end of its ring. This replaces any row at the
     * same position, such as a leftover from before a world reset.
     */
    public void append(final Block block, final UUID owner, final LinkPortalColor color) {
        if (!enabled) return;
        at(block).deleteAsync(null);
        database.insertAsync(new SQLPortal(thisServer(), block, owner, color), null);
    }

    /**
     * Move a portal to the end of another ring. It keeps its creation
     * date. This is one task, so nothing can get in between.
     */
    public void move(final Block block, final UUID owner, final LinkPortalColor color) {
        if (!enabled) return;
        final SQLPortal portal = new SQLPortal(thisServer(), block, owner, color);
        final SQLTable<SQLPortal>.Finder finder = at(block);
        final SQLTable<SQLPortal>.Finder deleter = at(block);
        database.scheduleAsyncTask(() -> {
                final SQLPortal old = finder.findUnique();
                if (old != null) portal.setCreated(old.getCreated());
                deleter.delete();
                database.insert(portal);
            });
    }

    public void delete(final Block block) {
        if (!enabled) return;
        at(block).deleteAsync(null);
    }

    public void delete(final int id) {
        database.find(SQLPortal.class).idEq(id).deleteAsync(null);
    }

    /** Delete all portals in some worlds of this server. */
    public void deleteWorlds(final List<String> worldNames, final Consumer<Integer> callback) {
        if (worldNames.isEmpty()) return;
        database.find(SQLPortal.class)
            .eq("server", thisServer())
            .in("world", worldNames)
            .deleteAsync(callback);
    }

    private SQLTable<SQLPortal>.Finder ring(final UUID owner, final LinkPortalColor color) {
        return database.find(SQLPortal.class)
            .eq("owner", owner)
            .eq("color", color.name())
            .orderByAscending("id");
    }

    /**
     * Find the portal which follows an id in the ring, starting over
     * after the last one. There may or may not be a portal with said
     * id. If there is, and it is the only one, it will be found.
     */
    public void findNext(final UUID owner, final LinkPortalColor color, final int id, final Consumer<SQLPortal> callback) {
        ring(owner, color).gt("id", id).findUniqueAsync(next -> {
                if (next != null) {
                    callback.accept(next);
                } else {
                    ring(owner, color).findUniqueAsync(callback);
                }
            });
    }
}
