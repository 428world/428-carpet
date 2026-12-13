package smp.carpet428.materials;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;

/** Construye archivos .litematic mínimos en memoria para los tests. */
final class Litematic {
    private final CompoundTag regions = new CompoundTag();

    /** Bloque de la paleta: id y propiedades como pares clave, valor. */
    record B(String id, String... props) {}

    /**
     * Añade una subregión. {@code blocks} va en el orden de Litematica (x más rápido, luego z, luego y)
     * y cada valor es el índice en {@code palette}.
     */
    Litematic region(String name, int px, int py, int pz, int sx, int sy, int sz, List<B> palette, int... blocks) {
        CompoundTag r = new CompoundTag();
        r.put("Position", xyz(px, py, pz));
        r.put("Size", xyz(sx, sy, sz));
        ListTag pal = new ListTag();
        for (B b : palette) {
            CompoundTag e = new CompoundTag();
            e.putString("Name", b.id());
            if (b.props().length > 0) {
                CompoundTag p = new CompoundTag();
                for (int i = 0; i < b.props().length; i += 2) p.putString(b.props()[i], b.props()[i + 1]);
                e.put("Properties", p);
            }
            pal.add(e);
        }
        r.put("BlockStatePalette", pal);
        int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
        long[] packed = new long[(int) (((long) blocks.length * bits + 63) / 64)];
        for (int i = 0; i < blocks.length; i++) {
            long start = (long) i * bits;
            int idx = (int) (start >>> 6);
            int off = (int) (start & 63);
            packed[idx] |= ((long) blocks[i]) << off;
            if (off + bits > 64) packed[idx + 1] |= ((long) blocks[i]) >>> (64 - off);
        }
        r.putLongArray("BlockStates", packed);
        regions.put(name, r);
        return this;
    }

    byte[] bytes() throws IOException {
        CompoundTag root = new CompoundTag();
        root.put("Regions", regions);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(root, out);
        return out.toByteArray();
    }

    static List<B> palette(B... entries) {
        List<B> list = new ArrayList<>();
        list.add(new B("minecraft:air"));
        list.addAll(List.of(entries));
        return list;
    }

    private static CompoundTag xyz(int x, int y, int z) {
        CompoundTag t = new CompoundTag();
        t.putInt("x", x);
        t.putInt("y", y);
        t.putInt("z", z);
        return t;
    }

    static Map<String, Integer> totals(MaterialList list) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (MaterialEntry e : list.entries) m.put(e.itemId, e.total);
        return m;
    }
}
