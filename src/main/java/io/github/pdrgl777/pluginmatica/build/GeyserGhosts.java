package io.github.pdrgl777.pluginmatica.build;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.block.data.BlockData;
import org.cloudburstmc.math.vector.Vector2f;
import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityDataMap;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityDataTypes;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityFlag;
import org.cloudburstmc.protocol.bedrock.packet.AddEntityPacket;
import org.cloudburstmc.protocol.bedrock.packet.RemoveEntityPacket;
import org.geysermc.geyser.GeyserImpl;
import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.registry.BlockRegistries;
import org.geysermc.geyser.registry.type.GeyserBedrockBlock;
import org.geysermc.geyser.session.GeyserSession;

/**
 * Blocos fantasmas com textura pro Bedrock.
 *
 * <p>O Bedrock não tem entidade de exibição (block_display). A extensão do Geyser do Pluginmatica
 * (pasta geyser-extension) registra a entidade {@code pluginmatica:ghost} e manda um pacote de textura
 * que desenha essa entidade como um cubo com as texturas do bloco (as do próprio Bedrock). Aqui o
 * plugin manda essa entidade direto pro cliente de um jogador: parada, menor, sem caixa de colisão.
 * O servidor Java nem fica sabendo dela, então não atrapalha colocar blocos e ninguém mais vê.
 * Qual bloco desenhar vai no "variant" da entidade (número do conjunto de texturas no pacote).
 *
 * <p>Usa classes internas do Geyser. Tudo fica nesta classe, que só é usada se o Geyser-Spigot estiver
 * instalado (o BuildManager confere antes), e qualquer erro desliga o recurso e volta pros pontinhos.
 */
final class GeyserGhosts {
    static final String ENTITY = "pluginmatica:ghost";
    /** spawn(): o jogador não está no Geyser. */
    static final long NO_SESSION = -1;
    /** spawn(): o pacote não tem textura pra esse bloco (o plugin mostra um pontinho no lugar). */
    static final long NO_TEXTURE = -2;

    private static final Map<String, Integer> JAVA_IDS = new HashMap<>();
    private static final Map<Integer, Integer> TEXTURE_BY_JAVA_ID = new HashMap<>();
    private static Map<String, Integer> textures;

    private GeyserGhosts() {}

    /** true se a extensão do Pluginmatica está instalada no Geyser (lança LinkageError se o Geyser mudou). */
    static boolean ready() {
        GeyserImpl.getInstance();
        new AddEntityPacket();
        loadTable();
        return GeyserApi.api().extensionManager().extension("pluginmatica") != null;
    }

    /** O jogador está conectado pelo Geyser (Bedrock)? Usado quando não tem Floodgate. */
    static boolean isBedrock(UUID player) {
        return GeyserImpl.getInstance().connectionByUuid(player) != null;
    }

    /**
     * Mostra um bloco fantasma pro jogador. Devolve o id da entidade no cliente,
     * {@link #NO_SESSION} ou {@link #NO_TEXTURE}.
     */
    static long spawn(UUID player, int x, int y, int z, BlockData data, float scale) {
        GeyserSession session = GeyserImpl.getInstance().connectionByUuid(player);
        if (session == null || session.isClosed()) return NO_SESSION;
        int texture = textureIndex(session, data);
        if (texture < 0) return NO_TEXTURE;
        long id = session.getEntityCache().nextEntityId(); // mesmo contador do Geyser: nunca repete id

        AddEntityPacket pk = new AddEntityPacket();
        pk.setIdentifier(ENTITY);
        pk.setRuntimeEntityId(id);
        pk.setUniqueEntityId(id);
        // O cubo começa no pé da entidade e encolhe a partir dele: sobe metade do que diminuiu pra ficar no meio.
        pk.setPosition(Vector3f.from(x + 0.5f, y + (1f - scale) / 2f, z + 0.5f));
        pk.setMotion(Vector3f.ZERO);
        pk.setRotation(Vector2f.ZERO);
        EntityDataMap md = pk.getMetadata();
        md.put(EntityDataTypes.VARIANT, texture);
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

    /** Número do conjunto de texturas no pacote pra esse bloco, ou -1. */
    private static int textureIndex(GeyserSession session, BlockData data) {
        int javaId = javaId(data);
        if (javaId <= 0) return -1; // 0 = ar / desconhecido
        Integer cached = TEXTURE_BY_JAVA_ID.get(javaId);
        if (cached != null) return cached;
        int index = -1;
        GeyserBedrockBlock block = session.getBlockMappings().getBedrockBlock(javaId);
        if (block != null && block.getState() != null) {
            String name = block.getState().getString("name", "");
            int colon = name.indexOf(':');
            index = textures.getOrDefault(colon >= 0 ? name.substring(colon + 1) : name, -1);
        }
        TEXTURE_BY_JAVA_ID.put(javaId, index);
        return index;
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

    /** Tabela bloco do Bedrock -> conjunto de texturas, gerada junto com o pacote (tools/gen_bedrock_ghosts.py). */
    private static void loadTable() {
        if (textures != null) return;
        Map<String, Integer> map = new HashMap<>();
        try (InputStream in = GeyserGhosts.class.getResourceAsStream("/bedrock_ghosts.txt")) {
            if (in == null) throw new IllegalStateException("bedrock_ghosts.txt não está no jar");
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] parts = line.trim().split(" ");
                map.put(parts[0], Integer.parseInt(parts[1]));
            }
        } catch (IOException e) {
            throw new IllegalStateException("não deu pra ler bedrock_ghosts.txt", e);
        }
        textures = map;
    }
}
