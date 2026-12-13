package smp.carpet428;

import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;

/** Arranca los registros de Minecraft (bloques, ítems y sus componentes) para tests que los necesitan. */
public final class TestMinecraft {
    private static boolean ready;

    private TestMinecraft() {}

    public static synchronized void boot() {
        if (ready) return;
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Los componentes de los ítems (nombre, tamaño de stack…) normalmente los liga el servidor al cargar.
        BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(VanillaRegistries.createWorldLookup())
            .forEach(DataComponentInitializers.PendingComponents::apply);
        ready = true;
    }
}
