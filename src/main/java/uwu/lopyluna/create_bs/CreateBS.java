package uwu.lopyluna.create_bs;

import com.simibubi.create.foundation.data.CreateRegistrate;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import uwu.lopyluna.create_bs.content.TierMaterials;
import uwu.lopyluna.create_bs.registry.BSBlockEntities;
import uwu.lopyluna.create_bs.registry.BSBlocks;
import uwu.lopyluna.create_bs.registry.BSMovementChecks;
import uwu.lopyluna.create_bs.registry.BSSpriteShifts;

import java.util.HashSet;
import java.util.Set;

@Mod(CreateBS.MOD_ID)
public class CreateBS {
    public static final String MOD_ID = "create_bs";
    public static final String NAME = "Create Better Storages";
    public static final CreateRegistrate REGISTRATE = CreateRegistrate.create(MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

    public CreateBS(IEventBus modBus, ModContainer container, Dist dist) {
        REGISTRATE.registerEventListeners(modBus);
        BSBlocks.register();
        BSBlockEntities.register();

        // Populate our own tab only. Never append vaults to another tab's event.
        TABS.register("vaults", () -> CreativeModeTab.builder()
                .title(Component.translatableWithFallback("itemGroup.create_bs.vaults", NAME))
                .icon(() -> BSBlocks.VAULTS.get(TierMaterials.DIAMOND).get().asItem().getDefaultInstance())
                .displayItems((parameters, output) -> {
                    Set<Item> added = new HashSet<>();
                    for (var vault : BSBlocks.VAULTS) {
                        if (vault == null) continue;
                        Item item = vault.get().asItem();
                        if (added.add(item)) output.accept(item);
                    }
                })
                .build());
        TABS.register(modBus);

        modBus.addListener(BSBlockEntities::registerCapabilities);
        modBus.addListener((FMLCommonSetupEvent event) ->
                event.enqueueWork(BSMovementChecks::register));

        if (dist == Dist.CLIENT) {
            BSSpriteShifts.register();
        }
    }

    public static ResourceLocation asResource(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
