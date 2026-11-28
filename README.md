# Pluginmatica

Plugin para **Paper 26.3** que coloca schematics (`.litematic` e `.schem`) no mundo como **blocos reais, temporários e protegidos**, com *undo* e recuperação automática se o servidor cair. Funciona para Java e Bedrock (via Geyser/Floodgate), porque são blocos normais.

## Como funciona

1. Coloque arquivos `.litematic` (Litematica) ou `.schem` (WorldEdit/FAWE, Sponge v2/v3) em `plugins/Pluginmatica/schematics/`. Eles são carregados **sozinhos** quando o arquivo aparece ou muda, sem reiniciar.
2. O jogador escolhe com `/sch selecionar <nome>`, pega o item com `/sch colocar` e clica num bloco.
3. A schematic aparece com o **canto** no bloco ao lado da face clicada (como no Litematica) e cresce a partir dele. Girar e espelhar acontecem em volta desse canto.
4. `/sch desfazer` remove e devolve tudo como era. Ou use `/sch construir` pra ver em partículas o que falta construir de verdade.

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


## Modo construir (partículas)

Mostra a schematic **só pra você**, sem colocar nenhum bloco, comparando com o que já existe no mundo:

| Visual | Significado |
|---|---|
| Bloco fantasma pela metade, só seu e sem colisão *(Java: com contorno azul; Bedrock: cubinho com a textura, puxado pro azul)* | Falta colocar |
| Contorno vermelho, visto através do bloco *(Java)* / pontinho vermelho na frente do bloco *(Bedrock)* | Bloco errado |
| O mesmo, em laranja | Bloco certo, virado errado |
| Nada | Certo |

A **action bar** mostra o nome do bloco que você está mirando (traduzido pelo próprio jogo) e o que precisa ali; quando não está mirando nada, mostra quantos faltam.

- `/sch construir` (ou `build`): se a prévia estiver colada, ela é removida e o modo construir começa no mesmo lugar; senão, começa onde você colou por último ou no bloco que está olhando.
- No Bedrock o modo construir começa **por camada** (mais leve); `/sch construir completo` mostra tudo, com aviso de que pode lagar. O raio, a quantidade e a frequência dos pontinhos também são menores (`build.bedrock` na config).
- **Blocos fantasmas no Bedrock:** coloque `Pluginmatica-Geyser-<versão>.jar` em `plugins/Geyser-Spigot/extensions/` e reinicie. A extensão manda pros jogadores do Bedrock um pacote de textura pequeno (uns 12 KB, baixado uma vez) que desenha o que falta como um cubinho com as texturas do bloco. O pacote não tem imagens: usa as texturas que o próprio Bedrock já tem. Blocos que não são cubo (escada, cerca, tocha...) aparecem como cubinho com a textura deles. Sem a extensão, ou com `build.bedrock.textured-ghosts: false`, o Bedrock usa pontinhos azuis.
- `completo` / `full` (padrão): a schematic toda, escondendo blocos que ficam por dentro.
- `camada` / `layer`: uma camada por vez. O item **Trocar Camada** sobe (clique direito) e desce (clique esquerdo ou agachado). Se o inventário estiver cheio, use `/sch camada subir|descer|<número>`.
- No modo construir, clicar com o item **Colocar Schematic** move as partículas pra outro lugar.
- `/sch construir parar` (ou o mesmo comando de novo) desliga.

## Idiomas

Português e inglês, por jogador: `/sch idioma pt` ou `/sch language en`. Sem escolha, usa o idioma do jogo do jogador (`default-language: auto` na config). Os textos ficam em `plugins/Pluginmatica/lang/pt.yml` e `en.yml` e podem ser editados.

## Comandos

Todos os subcomandos funcionam em português e inglês.

| Português | English | O que faz |
|---|---|---|
| `/sch listar` | `/sch list` | Lista as schematics (clique para selecionar) |
| `/sch selecionar <nome>` | `/sch select <name>` | Seleciona uma schematic |
| `/sch colocar` | `/sch place` | Dá o item; clique direito num bloco para colocar |
| `/sch colocar aqui` | `/sch place here` | Coloca em cima do bloco que você está olhando |
| `/sch girar [direita\|esquerda]` | `/sch rotate [right\|left]` | Gira 90° (se já estiver colocada, recoloca) |
| `/sch espelhar` | `/sch mirror` | Espelha |
| `/sch desfazer` | `/sch undo` | Remove e restaura o que existia |
| `/sch construir [completo\|camada] [aqui]` | `/sch build [full\|layer] [here]` | Modo construir com partículas |
| `/sch construir parar` | `/sch build off` | Sai do modo construir |
| `/sch camada subir\|descer\|<n>` | `/sch layer up\|down\|<n>` | Troca de camada |
| `/sch info` | `/sch info` | De quem é a schematic que você está olhando |
| `/sch idioma pt\|en` | `/sch language en\|pt` | Muda o idioma |
| `/sch recarregar` | `/sch reload` | *(admin)* Recarrega config, idiomas, zonas e schematics |
| `/sch zona adicionar <nome> <raio>` | `/sch zone add <name> <radius>` | *(admin)* Zona proibida em volta de onde você está |
| `/sch zona remover <nome>` / `listar` | `/sch zone remove <name>` / `list` | *(admin)* Gerencia as zonas |
| `/sch restaurartudo` | `/sch restoreall` | *(admin)* Remove todas as schematics colocadas |

Aliases: `/pluginmatica`, `/pm`.

## Permissões

| Permissão | Padrão | |
|---|---|---|
| `pluginmatica.use` | todos | Usar as schematics e o modo construir |
| `pluginmatica.admin` | op | Recarregar, zonas, restaurar tudo |
| `pluginmatica.bypass` | op | Ignora cooldown, limite global e zonas |

## Compilar

Requer **Java 25**.

```
./gradlew build
```

O plugin fica em `build/libs/Pluginmatica-<versão>.jar` e a extensão do Geyser em `geyser-extension/build/libs/Pluginmatica-Geyser-<versão>.jar`.

O pacote de textura do Bedrock (`geyser-extension/src/main/pack`) e a tabela `src/main/resources/bedrock_ghosts.txt` são gerados por `python tools/gen_bedrock_ghosts.py`, a partir dos arquivos de referência públicos da Mojang ([bedrock-samples](https://github.com/Mojang/bedrock-samples)).

## Ainda não feito

- Menu nativo para Bedrock (Floodgate forms).
- Integração com plugin de proteção/territórios.
