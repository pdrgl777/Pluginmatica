# Pluginmatica

Plugin para **Paper 26.3** que coloca schematics (`.litematic` e `.schem`) no mundo como **blocos reais, temporários e protegidos**, com *undo* e recuperação automática se o servidor cair. Funciona para Java e Bedrock (via Geyser/Floodgate), porque são blocos normais.

## Como funciona

1. Coloque arquivos `.litematic` (Litematica) ou `.schem` (WorldEdit/FAWE, Sponge v2/v3) em `plugins/Pluginmatica/schematics/`. Eles são carregados **sozinhos** quando o arquivo aparece ou muda, sem reiniciar.
2. O jogador escolhe com `/sch select <nome>`, pega o item com `/sch place` e clica num bloco.
3. A schematic aparece com o **canto** no bloco ao lado da face clicada (como no Litematica) e cresce a partir dele. Girar e espelhar acontecem em volta desse canto.
4. `/sch undo` remove e devolve tudo como era.

### Segurança

- **Não destrutivo:** a schematic só ocupa ar e blocos substituíveis (grama alta, flores, neve fina). Blocos sólidos, baús e qualquer coisa com dados ficam intactos; essas posições simplesmente ficam de fora.
- **Já construído é do jogador:** se o bloco do mundo já é igual ao da schematic, ele não é tocado.
- **Backup antes de colar:** o que existia é gravado em disco (`sessions/*.pmj`, com `fsync` e rename atômico) **antes** de qualquer bloco ser colocado. Se o servidor cair, no próximo boot a área é restaurada e a schematic **não** volta.
- **Ao desligar o servidor** todas as schematics são removidas.
- **Dono saiu:** depois de 15 min (configurável) offline, a schematic é removida. Se ele voltar antes, nada acontece.
- **Proteção:** ninguém quebra, explode, queima, empurra com pistão, pega com balde, abre baú, faz crescer ou altera os blocos. Só portas, alçapões e portões abrem e fecham.
- **Sem itens:** blocos com inventário entram vazios; nada dropa. Command blocks, spawners, TNT, portais, água, lava etc. nunca são colocados (`blacklist` na config).
- **Sem física:** nada cai, escorre ou quebra ao colar ou restaurar, e o terreno embaixo não muda (grama não vira terra, plantação não seca).
- **Não cola:** em cima de entidades (animais, jogadores, armor stands, item frames, carrinhos), perto de outros jogadores, por cima de outra schematic, ou dentro de zonas proibidas.
- **Log:** toda colagem e remoção vai para `plugins/Pluginmatica/log.txt`.

## Comandos

| Comando | O que faz |
|---|---|
| `/sch list` | Lista as schematics (clique para selecionar) |
| `/sch select <nome>` | Seleciona uma schematic |
| `/sch place` | Dá o item; clique direito num bloco para colocar |
| `/sch place aqui` | Coloca em cima do bloco que você está olhando (sem precisar de espaço no inventário) |
| `/sch rotate [direita\|esquerda]` | Gira 90° (se já estiver colocada, recoloca no mesmo lugar) |
| `/sch mirror` | Espelha |
| `/sch undo` | Remove e restaura o que existia |
| `/sch info` | Mostra de quem é a schematic que você está olhando |
| `/sch reload` | *(admin)* Recarrega config, zonas e schematics |
| `/sch zone add <nome> <raio>` | *(admin)* Zona proibida em volta de onde você está (capitório, spawn, prisão) |
| `/sch zone remove <nome>` / `/sch zone list` | *(admin)* Gerencia as zonas |
| `/sch restoreall` | *(admin)* Remove todas as schematics colocadas |

Aliases: `/pluginmatica`, `/pm`.

## Permissões

| Permissão | Padrão | |
|---|---|---|
| `pluginmatica.use` | todos | Usar as schematics |
| `pluginmatica.admin` | op | Reload, zonas, restoreall |
| `pluginmatica.bypass` | op | Ignora cooldown, limite global e zonas |

## Compilar

Requer **Java 25**.

```
./gradlew build
```

O jar fica em `build/libs/Pluginmatica-<versão>.jar`.

## Ainda não feito

- `/sch build -full | -layer`: visualização em partículas, mostrando o que falta e o que está errado.
- Menu nativo para Bedrock (Floodgate forms).
- Integração com plugin de proteção/territórios.
