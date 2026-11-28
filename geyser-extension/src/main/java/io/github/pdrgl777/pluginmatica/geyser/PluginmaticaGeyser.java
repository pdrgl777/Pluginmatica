package io.github.pdrgl777.pluginmatica.geyser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.geysermc.event.subscribe.Subscribe;
import org.geysermc.geyser.api.entity.custom.CustomEntityDefinition;
import org.geysermc.geyser.api.entity.definition.GeyserEntityDefinition;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineEntitiesEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineResourcePacksEvent;
import org.geysermc.geyser.api.extension.Extension;
import org.geysermc.geyser.api.pack.PackCodec;
import org.geysermc.geyser.api.pack.ResourcePack;

/**
 * Extensão do Geyser do Pluginmatica: ensina o Bedrock a mostrar os blocos fantasmas do modo construir.
 *
 * <ul>
 *   <li>registra a entidade {@code pluginmatica:ghost} (o Bedrock só aceita entidades que conhece);</li>
 *   <li>manda pros jogadores o pacote de textura que desenha essa entidade como um cubo com as texturas
 *       do bloco. O pacote não tem imagens: ele usa as texturas que o próprio Bedrock já tem.</li>
 * </ul>
 * Quem cria e remove os fantasmas é o plugin Pluginmatica no servidor; esta extensão só prepara o Bedrock.
 */
public final class PluginmaticaGeyser implements Extension {
    static final String ENTITY = "pluginmatica:ghost";
    private static final String PACK = "pluginmatica_ghosts.mcpack";

    @Subscribe
    public void onDefineEntities(GeyserDefineEntitiesEvent event) {
        for (GeyserEntityDefinition d : event.entities()) {
            if (d.identifier().toString().equals(ENTITY)) return;
        }
        event.register(CustomEntityDefinition.of(ENTITY));
        logger().info("Entidade " + ENTITY + " registrada.");
    }

    @Subscribe
    public void onDefineResourcePacks(GeyserDefineResourcePacksEvent event) {
        Path out = dataFolder().resolve(PACK);
        try (InputStream in = PluginmaticaGeyser.class.getResourceAsStream("/" + PACK)) {
            if (in == null) {
                logger().error("O pacote " + PACK + " não está dentro do jar da extensão.");
                return;
            }
            Files.createDirectories(dataFolder());
            Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
            event.register(ResourcePack.create(PackCodec.path(out)));
            logger().info("Pacote de blocos fantasmas carregado.");
        } catch (IOException | RuntimeException e) {
            logger().error("Não deu pra carregar o pacote de blocos fantasmas", e);
        }
    }
}
