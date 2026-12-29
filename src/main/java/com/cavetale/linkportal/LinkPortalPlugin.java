package com.cavetale.linkportal;

import com.cavetale.core.connect.NetworkServer;
import com.cavetale.core.event.world.MineResetEvent;
import com.cavetale.mytems.Mytems;
import com.cavetale.mytems.MytemsPlugin;
import com.winthier.sql.SQLDatabase;
import lombok.Getter;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

@Getter
public final class LinkPortalPlugin extends JavaPlugin implements Listener {
    private final SQLDatabase database = new SQLDatabase(this);
    private PortalRings rings;
    private PortalBlock portalBlock;

    @Override
    public void onEnable() {
        // Creative players may build with portals, but not travel.
        final boolean active = !NetworkServer.CREATIVE.isThisServer();
        rings = new PortalRings(database, active);
        if (active) {
            database.registerTable(SQLPortal.class);
            if (!database.createAllTables()) {
                throw new IllegalStateException("Database setup failed");
            }
            getServer().getPluginManager().registerEvents(new PortalTravel(this, rings), this);
            getServer().getPluginManager().registerEvents(this, this);
        }
        portalBlock = new PortalBlock(this, rings);
        MytemsPlugin.registerMytem(this, new PlaceableLinkPortal(Mytems.LINK_PORTAL, this));
        getServer().getPluginManager().registerEvents(new PortalListener(portalBlock), this);
        new LinkPortalAdminCommand(this).enable();
    }

    @EventHandler
    private void onMineReset(final MineResetEvent event) {
        rings.deleteWorlds(event.getWorldNames(), count -> {
                getLogger().info("Mine reset: Deleted " + count + " portals in " + event.getWorldNames());
            });
    }

    @Override
    public void onDisable() {
        database.waitForAsyncTask();
        database.close();
    }
}
