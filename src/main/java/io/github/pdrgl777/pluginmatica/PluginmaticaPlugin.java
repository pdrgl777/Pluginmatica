package io.github.pdrgl777.pluginmatica;

import io.github.pdrgl777.pluginmatica.command.SchCommand;
import io.github.pdrgl777.pluginmatica.listener.PlayerListener;
import io.github.pdrgl777.pluginmatica.listener.ProtectionListener;
import io.github.pdrgl777.pluginmatica.paste.SessionManager;
import io.github.pdrgl777.pluginmatica.player.PlayerActions;
import io.github.pdrgl777.pluginmatica.schematic.SchematicRegistry;
import io.github.pdrgl777.pluginmatica.util.ActionLog;
import io.github.pdrgl777.pluginmatica.zone.ZoneManager;
import java.io.File;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class PluginmaticaPlugin extends JavaPlugin {
    private PluginConfig cfg;
    private ActionLog actionLog;
    private ZoneManager zones;
    private SchematicRegistry registry;
    private SessionManager sessions;
    private PlayerActions actions;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        cfg = PluginConfig.from(getConfig(), getLogger());
        actionLog = new ActionLog(getDataFolder().toPath().resolve("log.txt"), getLogger());
        zones = new ZoneManager(new File(getDataFolder(), "zones.yml"), getLogger());
        zones.load();

        getLogger().info("Orientação dos blocos: " + io.github.pdrgl777.pluginmatica.paste.Transform.calibrateNow());

        sessions = new SessionManager(this);
        // Antes de qualquer coisa: se o servidor caiu com schematic colocada, devolve o que tinha antes.
        sessions.recoverJournals();
        sessions.startExpiryTask();

        registry = new SchematicRegistry(this);
        registry.loadAll(n -> getLogger().info(n + " schematic(s) carregada(s)."));
        registry.startWatching();

        actions = new PlayerActions(this);
        getServer().getPluginManager().registerEvents(new ProtectionListener(sessions), this);
        getServer().getPluginManager().registerEvents(new PlayerListener(this), this);

        PluginCommand cmd = getCommand("sch");
        if (cmd != null) {
            SchCommand executor = new SchCommand(this);
            cmd.setExecutor(executor);
            cmd.setTabCompleter(executor);
        }
    }

    @Override
    public void onDisable() {
        if (sessions != null) {
            sessions.stopExpiryTask();
            int n = sessions.restoreAll("servidor desligando");
            if (n > 0) getLogger().info(n + " schematic(s) removida(s) ao desligar.");
        }
        if (registry != null) registry.stopWatching();
        if (actionLog != null) actionLog.close();
    }

    public void reloadSettings() {
        reloadConfig();
        cfg = PluginConfig.from(getConfig(), getLogger());
        zones.load();
    }

    public PluginConfig cfg() { return cfg; }
    public ActionLog actionLog() { return actionLog; }
    public ZoneManager zones() { return zones; }
    public SchematicRegistry registry() { return registry; }
    public SessionManager sessions() { return sessions; }
    public PlayerActions actions() { return actions; }
}
