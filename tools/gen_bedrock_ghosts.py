"""
Gera o pacote de textura dos blocos fantasmas do Bedrock e a tabela que o plugin usa.

O pacote NÃO copia nenhuma imagem: ele só diz qual textura do próprio Bedrock usar em cada face
(todo celular/console já tem essas texturas). Os nomes vêm dos arquivos de referência públicos da
Mojang (github.com/Mojang/bedrock-samples).

Saídas (commitadas no repositório, então o build não precisa de internet):
  geyser-extension/src/main/pack/...      pacote de recursos (entidade pluginmatica:ghost)
  src/main/resources/bedrock_ghosts.txt   bloco do Bedrock -> número do conjunto de texturas

Uso: python tools/gen_bedrock_ghosts.py
"""
import json
import os
import urllib.request

TAG = "v1.26.60.5"  # versão do bedrock-samples usada
PACK_VERSION = [1, 0, 0]  # aumente quando o pacote mudar (o Bedrock guarda em cache pela versão)
HEADER_UUID = "c461bcc6-4085-4e92-9a2c-a1bc522df52d"
MODULE_UUID = "5eb2bf96-1b78-4574-a3f7-dcd871b2212a"

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PACK = os.path.join(ROOT, "geyser-extension", "src", "main", "pack")
TABLE = os.path.join(ROOT, "src", "main", "resources", "bedrock_ghosts.txt")
RAW = "https://raw.githubusercontent.com/Mojang/bedrock-samples/" + TAG + "/"

# Nome atual do bloco no Bedrock -> chave antiga no blocks.json
ALIASES = {
    "grass_block": "grass",
    "sea_lantern": "seaLantern",
    "iron_chain": "chain",
    "trip_wire": "tripWire",
    "underwater_torch": "torch",
    "underwater_tnt": "tnt",
    "colored_torch_blue": "torch",
    "colored_torch_green": "torch",
    "colored_torch_purple": "torch",
    "colored_torch_red": "torch",
}


def fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": "pluginmatica-generator"})
    with urllib.request.urlopen(req) as r:
        return r.read().decode("utf-8-sig")


def load_json(path):
    txt = fetch(RAW + path)
    # alguns arquivos de referência têm comentários com //
    return json.loads("\n".join(l for l in txt.splitlines() if not l.strip().startswith("//")))


def tokens(s):
    return set(s.replace("/", "_").replace("-", "_").split("_"))


def main():
    blocks = load_json("resource_pack/blocks.json")
    terrain = load_json("resource_pack/textures/terrain_texture.json")["texture_data"]
    ids = [d["name"].split(":", 1)[1] for d in load_json("metadata/vanilladata_modules/mojang-blocks.json")["data_items"]]
    tree = json.loads(fetch("https://api.github.com/repos/Mojang/bedrock-samples/git/trees/" + TAG + "?recursive=1"))
    existing = set()
    for e in tree["tree"]:
        p = e["path"]
        if p.startswith("resource_pack/textures/") and (p.endswith(".png") or p.endswith(".tga")):
            existing.add(p[len("resource_pack/"):-4])

    def paths_of(key):
        """[(caminho, tem_tinta)] de uma chave do terrain_texture.json."""
        entry = terrain.get(key)
        if entry is None:
            return []
        t = entry["textures"]
        items = t if isinstance(t, list) else [t]
        out = []
        for it in items:
            if isinstance(it, str):
                out.append((it, False))
            elif isinstance(it, dict) and "path" in it:
                out.append((it["path"], "overlay_color" in it or "tint_color" in it))
            elif isinstance(it, dict) and "variations" in it:
                for v in it["variations"]:
                    out.append((v["path"], False))
        return out

    def resolve(key, block):
        """Escolhe o caminho da textura (entre variações, a que mais combina com o nome do bloco)."""
        cands = paths_of(key)
        if not cands:
            return None
        bt = tokens(block)
        best = max(cands, key=lambda c: len(bt & tokens(os.path.basename(c[0]))))
        path, tinted = best
        # Texturas pintadas pelo jogo (ex.: lado da grama) têm versão "_carried" já colorida.
        if tinted and path + "_carried" in existing:
            path = path + "_carried"
        return path if path in existing else None

    def faces(spec):
        if spec is None:
            return None
        if isinstance(spec, str):
            return spec, spec, spec
        side = spec.get("side") or spec.get("south") or spec.get("north") or spec.get("east") or spec.get("west")
        up = spec.get("up") or side
        down = spec.get("down") or side
        side = side or up or down
        if not (up and down and side):
            return None
        return up, down, side

    sets = []          # (up, down, side) caminhos
    set_index = {}
    table = {}
    skipped = []
    for name in sorted(ids):
        key = name if name in blocks else ALIASES.get(name)
        if key is None or key not in blocks:
            skipped.append(name)
            continue
        b = blocks[key]
        chosen = None
        for spec in (b.get("carried_textures"), b.get("textures")):
            f = faces(spec)
            if f is None:
                continue
            resolved = tuple(resolve(k, name) for k in f)
            if all(resolved):
                chosen = resolved
                break
        if chosen is None:
            skipped.append(name)
            continue
        if chosen not in set_index:
            set_index[chosen] = len(sets)
            sets.append(chosen)
        table[name] = set_index[chosen]

    write_pack(sets)
    with open(TABLE, "w", encoding="utf-8", newline="\n") as f:
        f.write("# Gerado por tools/gen_bedrock_ghosts.py (bedrock-samples " + TAG + "). Não edite.\n")
        f.write("# bloco do Bedrock -> conjunto de texturas no pacote pluginmatica_ghosts\n")
        for name in sorted(table):
            f.write(name + " " + str(table[name]) + "\n")
    print(f"{len(table)} blocos, {len(sets)} conjuntos de texturas, {len(skipped)} sem textura")
    print("sem textura:", ", ".join(s for s in skipped if not s.startswith("element_")))


def write_json(rel, data):
    path = os.path.join(PACK, rel)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=1, ensure_ascii=False)
        f.write("\n")


def write_pack(sets):
    write_json("manifest.json", {
        "format_version": 2,
        "header": {
            "name": "Pluginmatica",
            "description": "Blocos fantasmas do modo construir",
            "uuid": HEADER_UUID,
            "version": PACK_VERSION,
            "min_engine_version": [1, 21, 0],
        },
        "modules": [{"type": "resources", "uuid": MODULE_UUID, "version": PACK_VERSION}],
    })

    textures = {}
    tex_name = {}
    for s in sets:
        for p in s:
            if p not in tex_name:
                tex_name[p] = "t" + str(len(tex_name))
                textures[tex_name[p]] = p

    write_json("entity/pluginmatica_ghost.entity.json", {
        "format_version": "1.10.0",
        "minecraft:client_entity": {
            "description": {
                "identifier": "pluginmatica:ghost",
                "materials": {"default": "entity_alphatest"},
                "textures": textures,
                "geometry": {"default": "geometry.pluginmatica.ghost"},
                "render_controllers": [
                    "controller.render.pluginmatica.ghost_up",
                    "controller.render.pluginmatica.ghost_down",
                    "controller.render.pluginmatica.ghost_side",
                ],
            }
        },
    })

    full = {"uv": [0, 0], "uv_size": [16, 16]}

    def bone(name, faces_):
        return {
            "name": name,
            "pivot": [0, 0, 0],
            "cubes": [{"origin": [-8, 0, -8], "size": [16, 16, 16], "uv": {f: full for f in faces_}}],
        }

    write_json("models/entity/pluginmatica_ghost.geo.json", {
        "format_version": "1.12.0",
        "minecraft:geometry": [{
            "description": {
                "identifier": "geometry.pluginmatica.ghost",
                "texture_width": 16,
                "texture_height": 16,
                "visible_bounds_width": 2,
                "visible_bounds_height": 2,
                "visible_bounds_offset": [0, 0.5, 0],
            },
            "bones": [
                bone("up", ["up"]),
                bone("down", ["down"]),
                bone("side", ["north", "south", "east", "west"]),
            ],
        }],
    })

    controllers = {}
    for i, face in enumerate(["up", "down", "side"]):
        arr = "Array." + face
        controllers["controller.render.pluginmatica.ghost_" + face] = {
            "arrays": {"textures": {arr: ["Texture." + tex_name[s[i]] for s in sets]}},
            "geometry": "Geometry.default",
            "materials": [{"*": "Material.default"}],
            "textures": [arr + "[query.variant]"],
            "part_visibility": [{"*": False}, {face: True}],
            # puxa pro azul: deixa claro que é fantasma, não bloco de verdade
            "overlay_color": {"r": 0.3, "g": 0.65, "b": 1.0, "a": 0.3},
        }
    write_json("render_controllers/pluginmatica_ghost.render_controllers.json", {
        "format_version": "1.8.0",
        "render_controllers": controllers,
    })


if __name__ == "__main__":
    main()
