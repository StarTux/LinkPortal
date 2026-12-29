package com.cavetale.linkportal;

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
    private final PortalRings rings = new PortalRings(database);
    private final PortalTravel travel = new PortalTravel(this, rings);
    private PortalBlock portalBlock;

    @Override
    public void onEnable() {
        database.registerTable(SQLPortal.class);
        if (!database.createAllTables()) {
            throw new IllegalStateException("Database setup failed");
        }
        portalBlock = new PortalBlock(this, rings);
        MytemsPlugin.registerMytem(this, new PlaceableLinkPortal(Mytems.LINK_PORTAL, this));
        getServer().getPluginManager().registerEvents(new PortalListener(portalBlock, travel), this);
        getServer().getPluginManager().registerEvents(travel, this);
        getServer().getPluginManager().registerEvents(this, this);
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
