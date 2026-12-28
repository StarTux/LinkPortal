package com.cavetale.linkportal;

import com.cavetale.mytems.item.linkportal.LinkPortalColor;
import com.winthier.sql.SQLRow;
import com.winthier.sql.SQLRow.Key;
import com.winthier.sql.SQLRow.Name;
import com.winthier.sql.SQLRow.NotNull;
import com.winthier.sql.SQLRow.UniqueKey;
import java.util.Date;
import java.util.UUID;
import lombok.Data;
import org.bukkit.block.Block;

/**
 * One placed portal. The coordinates are those of the bottom block.
 *
 * Rings are ordered by id.
 */
@Data
@NotNull
@Name("portals")
@UniqueKey({"server", "world", "x", "y", "z"})
@Key({"owner", "color"})
public final class SQLPortal implements SQLRow {
    @Id private Integer id;
    @VarChar(40) private String server;
    @VarChar(40) private String world;
    private int x;
    private int y;
    private int z;
    private UUID owner;
    /** The name of a LinkPortalColor. */
    @VarChar(40) private String color;
    @Default("NOW()") private Date created;

    public SQLPortal() { }

    public SQLPortal(final String server, final Block block, final UUID owner, final LinkPortalColor color) {
        this.server = server;
        this.world = block.getWorld().getName();
        this.x = block.getX();
        this.y = block.getY();
        this.z = block.getZ();
        this.owner = owner;
        this.color = color.name();
        this.created = new Date();
    }

    /** Return the color or null. */
    public LinkPortalColor parseColor() {
        return LinkPortalColor.forName(color);
    }
}
