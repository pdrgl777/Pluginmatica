package io.github.pdrgl777.pluginmatica.build;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.block.data.BlockData;
import org.cloudburstmc.math.vector.Vector2f;
import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.protocol.bedrock.data.definitions.BlockDefinition;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityDataMap;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityDataTypes;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityFlag;
import org.cloudburstmc.protocol.bedrock.packet.AddEntityPacket;
import org.cloudburstmc.protocol.bedrock.packet.RemoveEntityPacket;
import org.geysermc.geyser.GeyserImpl;
import org.geysermc.geyser.registry.BlockRegistries;
import org.geysermc.geyser.session.GeyserSession;

/**
 * Blocos fantasmas pro Bedrock. O Bedrock não tem entidade de exibição (block_display), então o plugin
 * pede direto pro Geyser mandar um "bloco caindo" (falling_block) só pro cliente daquele jogador:
 * parado (sem gravidade), menor, sem caixa de colisão. O servidor Java nem fica sabendo dessa entidade,
 * então ela não atrapalha colocar blocos e ninguém mais vê.
 *
 * <p>Usa classes internas do Geyser (não é API oficial). Por isso tudo fica nesta classe, que só é
 * usada se o Geyser-Spigot estiver instalado (BuildManager confere antes), e qualquer erro desliga o
 * recurso e volta pros pontinhos.
 */
final class GeyserGhosts {
    private static final Map<String, Integer> JAVA_IDS = new HashMap<>();

    private GeyserGhosts() {}

    /** Testa se as classes internas do Geyser que usamos existem (lança LinkageError se não). */
    static void check() {
        GeyserImpl.getInstance();
        new AddEntityPacket();
    }

    /** O jogador está conectado pelo Geyser (Bedrock)? Usado quando não tem Floodgate. */
    static boolean isBedrock(UUID player) {
        return GeyserImpl.getInstance().connectionByUuid(player) != null;
    }

    /**
     * Mostra um bloco fantasma pro jogador. Devolve o id da entidade no cliente, ou -1 se não deu
     * (jogador não é Bedrock, ou o bloco não existe no Bedrock).
     */
    static long spawn(UUID player, int x, int y, int z, BlockData data, float scale) {
        GeyserSession session = GeyserImpl.getInstance().connectionByUuid(player);
        if (session == null || session.isClosed()) return -1;
        int javaId = javaId(data);
        if (javaId <= 0) return -1; // 0 = ar / desconhecido
        BlockDefinition block = session.getBlockMappings().getBedrockBlock(javaId);
        if (block == null) return -1;
        long id = session.getEntityCache().nextEntityId(); // mesmo contador do Geyser: nunca repete id

        AddEntityPacket pk = new AddEntityPacket();
        pk.setIdentifier("minecraft:falling_block");
        pk.setRuntimeEntityId(id);
        pk.setUniqueEntityId(id);
        // A base do bloco caindo fica na posição da entidade e o tamanho encolhe a partir dela,
        // então sobe metade do que diminuiu pra ficar no meio do espaço do bloco.
        pk.setPosition(Vector3f.from(x + 0.5f, y + (1f - scale) / 2f, z + 0.5f));
        pk.setMotion(Vector3f.ZERO);
        pk.setRotation(Vector2f.ZERO);
        EntityDataMap md = pk.getMetadata();
        md.put(EntityDataTypes.BLOCK, block);
        md.put(EntityDataTypes.SCALE, scale);
        md.put(EntityDataTypes.WIDTH, 0f);   // sem caixa: não bloqueia colocar bloco nem a mira
        md.put(EntityDataTypes.HEIGHT, 0f);
        md.setFlag(EntityFlag.HAS_GRAVITY, false);
        md.setFlag(EntityFlag.NO_AI, true);
        md.setFlag(EntityFlag.HAS_COLLISION, false);
        md.setFlag(EntityFlag.SILENT, true);
        session.ensureInEventLoop(() -> session.sendUpstreamPacket(pk));
        return id;
    }

    /** Remove fantasmas do cliente do jogador (se ele ainda estiver conectado). */
    static void remove(UUID player, Collection<Long> ids) {
        if (ids.isEmpty()) return;
        GeyserSession session = GeyserImpl.getInstance().connectionByUuid(player);
        if (session == null || session.isClosed()) return;
        long[] copy = ids.stream().mapToLong(Long::longValue).toArray();
        session.ensureInEventLoop(() -> {
            for (long id : copy) {
                RemoveEntityPacket pk = new RemoveEntityPacket();
                pk.setUniqueEntityId(id);
                session.sendUpstreamPacket(pk);
            }
        });
    }

    /** Id do estado de bloco no protocolo Java, do mesmo jeito que o Geyser-Spigot faz. */
    private static int javaId(BlockData data) {
        String key = data.getAsString();
        Integer cached = JAVA_IDS.get(key);
        if (cached != null) return cached;
        Object id = BlockRegistries.JAVA_BLOCK_STATE_IDENTIFIER_TO_ID.getOrDefault(key, 0);
        int v = id instanceof Integer i ? i : 0;
        JAVA_IDS.put(key, v);
        return v;
    }
}
