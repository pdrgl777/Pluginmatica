package io.github.pdrgl777.pluginmatica.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class Msg {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final String PREFIX = "<gold>[Pluginmatica]</gold> ";

    private Msg() {}

    public static Component parse(String miniMessage) {
        return MM.deserialize(miniMessage);
    }

    public static void send(CommandSender to, String miniMessage) {
        to.sendMessage(MM.deserialize(PREFIX + miniMessage));
    }

    public static void raw(CommandSender to, String miniMessage) {
        to.sendMessage(MM.deserialize(miniMessage));
    }

    public static void bar(Player to, String miniMessage) {
        to.sendActionBar(MM.deserialize(miniMessage));
    }

    /** Escapa texto vindo de jogadores/arquivos pra não virar tag do MiniMessage. */
    public static String esc(String text) {
        return MM.escapeTags(text);
    }
}
