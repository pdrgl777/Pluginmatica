package io.github.pdrgl777.pluginmatica.player;

import io.github.pdrgl777.pluginmatica.lang.Lang;
import io.github.pdrgl777.pluginmatica.schematic.Schematic;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Candle;
import org.bukkit.block.data.type.FlowerBed;
import org.bukkit.block.data.type.SeaPickle;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Snow;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.TrapDoor;
import org.bukkit.block.data.type.TurtleEgg;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.WritableBookMeta;

/** /sch materiais: quantos itens de cada tipo a schematic precisa, no chat ou num livro. */
public final class Materials {
    private static final int LINES_PER_PAGE = 10;

    private Materials() {}

    public record Entry(Material item, int count) {}

    /** Itens necessários, do que mais aparece pro que menos aparece. */
    public static List<Entry> count(Schematic s) {
        int[] perState = new int[s.palette().length];
        for (int cell : s.blocks()) perState[cell]++;
        Map<Material, Integer> counts = new EnumMap<>(Material.class);
        for (int i = 0; i < perState.length; i++) {
            BlockData data = s.palette()[i];
            if (data == null || perState[i] == 0) continue;
            int per = itemsFor(data);
            if (per <= 0) continue;
            Material item = data.getPlacementMaterial();
            if (item == null || item.isAir() || !item.isItem()) continue;
            counts.merge(item, per * perState[i], Integer::sum);
        }
        List<Entry> out = new ArrayList<>();
        counts.forEach((m, n) -> out.add(new Entry(m, n)));
        out.sort((a, b) -> b.count() != a.count() ? Integer.compare(b.count(), a.count()) : a.item().compareTo(b.item()));
        return out;
    }

    /** Quantos itens um bloco gasta (porta e cama contam uma vez; laje dupla conta 2...). */
    private static int itemsFor(BlockData d) {
        Material m = d.getMaterial();
        if (m == Material.PISTON_HEAD || m == Material.MOVING_PISTON) return 0;
        if (d instanceof Bed bed && bed.getPart() == Bed.Part.HEAD) return 0;
        // Metade de cima de porta, flor alta etc. (escada e alçapão "de cima" são blocos inteiros).
        if (d instanceof Bisected b && !(d instanceof Stairs) && !(d instanceof TrapDoor)
                && b.getHalf() == Bisected.Half.TOP) return 0;
        if (d instanceof Slab slab && slab.getType() == Slab.Type.DOUBLE) return 2;
        if (d instanceof Candle c) return c.getCandles();
        if (d instanceof SeaPickle sp) return sp.getPickles();
        if (d instanceof TurtleEgg te) return te.getEggs();
        if (d instanceof Snow snow) return snow.getLayers();
        if (d instanceof FlowerBed fb) return fb.getFlowerAmount();
        return 1;
    }

    /** Mostra no chat e, se estiver segurando um livro vazio, escreve a lista nele. */
    public static void show(Player p, Schematic s, Lang lang) {
        List<Entry> list = count(s);
        if (list.isEmpty()) {
            lang.send(p, "materials.none");
            return;
        }
        int total = list.stream().mapToInt(Entry::count).sum();
        lang.send(p, "materials.header", "name", s.name(), "total", total, "types", list.size());
        for (Entry e : list) {
            lang.line(p, "materials.entry", "count", e.count(), "item", Component.translatable(e.item().translationKey()),
                    "stacks", stacks(p, lang, e));
        }

        ItemStack hand = p.getInventory().getItemInMainHand();
        boolean book = hand.getType() == Material.BOOK;
        boolean writable = hand.getType() == Material.WRITABLE_BOOK;
        if (!book && !writable) {
            lang.send(p, "materials.hint-book");
            return;
        }
        if (writable && hand.getItemMeta() instanceof WritableBookMeta wm && wm.hasPages()
                && wm.getPages().stream().anyMatch(pg -> !pg.isBlank())) {
            lang.send(p, "materials.book-not-empty");
            return;
        }
        // Um livro escrito usa os nomes traduzidos pelo próprio jogo (no idioma de quem lê).
        ItemStack written = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta = (BookMeta) written.getItemMeta();
        String title = lang.raw(p, "materials.book-title") + " " + s.name();
        meta.title(Component.text(title.length() > 32 ? title.substring(0, 32) : title));
        meta.author(Component.text(p.getName()));
        List<Component> pages = new ArrayList<>();
        Component page = Lang.format(lang.raw(p, "materials.book-first-line"), "name", s.name()).appendNewline();
        int lines = 2;
        for (Entry e : list) {
            if (lines >= LINES_PER_PAGE) {
                pages.add(page);
                if (pages.size() >= 100) break;
                page = Component.empty();
                lines = 0;
            }
            page = page.append(Component.text(e.count() + " ", NamedTextColor.DARK_BLUE))
                    .append(Component.translatable(e.item().translationKey(), NamedTextColor.BLACK))
                    .appendNewline();
            lines++;
        }
        if (pages.size() < 100) pages.add(page);
        meta.pages(pages);
        written.setItemMeta(meta);
        if (hand.getAmount() > 1) {
            // Pilha de livros: usa só um e dá o livro escrito à parte.
            hand.setAmount(hand.getAmount() - 1);
            p.getInventory().addItem(written).values().forEach(left -> p.getWorld().dropItem(p.getLocation(), left));
        } else {
            p.getInventory().setItem(EquipmentSlot.HAND, written);
        }
        lang.send(p, "materials.book-written");
    }

    private static String stacks(Player p, Lang lang, Entry e) {
        int max = e.item().getMaxStackSize();
        if (max <= 1 || e.count() < max) return "";
        int full = e.count() / max, rest = e.count() % max;
        return rest == 0
                ? lang.raw(p, "materials.stacks").replace("<stacks>", String.valueOf(full)).replace("<size>", String.valueOf(max))
                : lang.raw(p, "materials.stacks-rest").replace("<stacks>", String.valueOf(full))
                        .replace("<size>", String.valueOf(max)).replace("<rest>", String.valueOf(rest));
    }
}
