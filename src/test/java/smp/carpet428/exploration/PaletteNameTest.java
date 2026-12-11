package smp.carpet428.exploration;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import org.junit.jupiter.api.Test;

/** 26.x guarda la paleta de block_states como strings; antes eran compounds {Name:…}. El mapa tiene que leer las dos. */
class PaletteNameTest {
    @Test
    void leePaletaDeStrings() {
        ListTag palette = new ListTag();
        palette.add(StringTag.valueOf("minecraft:bedrock"));
        palette.add(StringTag.valueOf("minecraft:oak_log[axis=y]"));
        assertEquals("minecraft:bedrock", ExplorationMapService.paletteName(palette, 0));
        assertEquals("minecraft:oak_log", ExplorationMapService.paletteName(palette, 1));
    }

    @Test
    void leePaletaMixta() {
        // Bloques con propiedades fuera de las de por defecto (hojas, troncos tumbados…) van como {id, properties}.
        CompoundTag leaves = new CompoundTag();
        leaves.putString("id", "minecraft:acacia_leaves");
        CompoundTag props = new CompoundTag();
        props.putString("distance", "3");
        leaves.put("properties", props);
        ListTag palette = new ListTag();
        palette.add(StringTag.valueOf("minecraft:grass_block"));
        palette.add(leaves);
        assertEquals("minecraft:grass_block", ExplorationMapService.paletteName(palette, 0));
        assertEquals("minecraft:acacia_leaves", ExplorationMapService.paletteName(palette, 1));
    }

    @Test
    void leePaletaAntigua() {
        CompoundTag entry = new CompoundTag();
        entry.putString("Name", "minecraft:grass_block");
        ListTag palette = new ListTag();
        palette.add(entry);
        assertEquals("minecraft:grass_block", ExplorationMapService.paletteName(palette, 0));
        assertEquals("minecraft:air", ExplorationMapService.paletteName(new ListTag(), 3));
    }
}
