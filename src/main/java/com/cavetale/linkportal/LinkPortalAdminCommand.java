package com.cavetale.linkportal;

import com.cavetale.core.command.AbstractCommand;
import com.cavetale.core.command.CommandWarn;
import com.cavetale.core.playercache.PlayerCache;
import com.cavetale.mytems.block.PlacedBlock;
import com.cavetale.mytems.item.linkportal.LinkPortalColor;
import java.text.SimpleDateFormat;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.Component.textOfChildren;
import static net.kyori.adventure.text.format.NamedTextColor.*;

/** All subcommands concern the portal the player looks at. */
public final class LinkPortalAdminCommand extends AbstractCommand<LinkPortalPlugin> {
    public LinkPortalAdminCommand(final LinkPortalPlugin plugin) {
        super(plugin, "linkportaladmin");
    }

    @Override
    protected void onEnable() {
        rootNode.addChild("adminportal").denyTabCompletion()
            .description("Turn portal into an admin portal")
            .playerCaller(this::adminPortal);
        rootNode.addChild("info").denyTabCompletion()
            .description("Print portal info")
            .playerCaller(this::info);
        rootNode.addChild("transfer").arguments("<player>")
            .description("Transfer portal to a player")
            .completers(PlayerCache.NAME_COMPLETER)
            .playerCaller(this::transfer);
    }

    private PlacedBlock requirePortal(final Player player) {
        final PlacedBlock root = plugin.getPortalBlock().rootInSight(player);
        if (root == null) throw new CommandWarn("You must look at a portal!");
        return root;
    }

    private boolean adminPortal(final Player player, final String[] args) {
        if (args.length != 0) return false;
        final PlacedBlock root = requirePortal(player);
        if (PortalBlock.ADMIN_OWNER.equals(PortalBlock.getOwner(root))) {
            throw new CommandWarn("This already is an admin portal!");
        }
        plugin.getPortalBlock().setOwner(root, PortalBlock.ADMIN_OWNER);
        player.sendMessage(textOfChildren(text("Portal changed: ", YELLOW), PortalBlock.describe(root)));
        return true;
    }

    private boolean info(final Player player, final String[] args) {
        if (args.length != 0) return false;
        final PlacedBlock root = requirePortal(player);
        final UUID owner = PortalBlock.getOwner(root);
        final LinkPortalColor color = PortalBlock.getColor(root);
        plugin.getRings().find(root.block(), portal -> {
                player.sendMessage(PortalBlock.describe(root));
                player.sendMessage(line("ID", text(portal != null ? "" + portal.getId() : "None", WHITE)));
                player.sendMessage(line("Owner", text(describeOwner(owner), WHITE)));
                player.sendMessage(line("Color", text(color.displayName, color.textColor)));
                player.sendMessage(
                    line(
                        "Created",
                        text(
                            portal != null
                                ? new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(portal.getCreated())
                                : "Unknown",
                            WHITE
                        )
                    )
                );
            });
        return true;
    }

    private static Component line(final String key, final Component value) {
        return textOfChildren(text(key + " ", GRAY), value);
    }

    private static String describeOwner(final UUID owner) {
        if (owner == null) return "Unknown";
        if (PortalBlock.ADMIN_OWNER.equals(owner)) return "Admin";
        final String name = PlayerCache.nameForUuid(owner);
        return name != null ? name + " (" + owner + ")" : owner.toString();
    }

    private boolean transfer(final Player player, final String[] args) {
        if (args.length != 1) return false;
        final PlacedBlock root = requirePortal(player);
        final PlayerCache target = PlayerCache.require(args[0]);
        if (target.uuid.equals(PortalBlock.getOwner(root))) {
            throw new CommandWarn("This portal already belongs to " + target.name + "!");
        }
        plugin.getPortalBlock().setOwner(root, target.uuid);
        player.sendMessage(textOfChildren(text("Portal transferred: ", YELLOW), PortalBlock.describe(root)));
        return true;
    }
}
