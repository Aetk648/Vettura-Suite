package suite;

import java.util.List;
import java.util.function.Consumer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

/**
 * Contribution subset of the shared NeoForge entry point. Keep the component IDs for saved data,
 * resource keys, key mappings and network channels. No client classes here.
 */
@Mod(VetturaSuite.ID)
public final class VetturaSuite {
    public static final String ID = "vettura_suite";

    private record Feature(String id, Consumer<IEventBus> init) {}

    // Providers before consumers, in particular the hitch, kitchen and rescue systems.
    private static final List<Feature> FEATURES = List.of(
        new Feature("pinecamp_living", pinecamp.Living::new),
        new Feature("pinecamp_outrider", outrider.Living::new),
        new Feature("borealis_living", borealis.living.Living::new),
        new Feature("badlands_camp", badlands.camp.Camp::new),
        new Feature("pinecamp_galley", galley.Galley::new),
        new Feature("pinecamp_hitch", sandline.Hitch::new),
        new Feature("pinecamp_winch", winch.Winch::new),
        new Feature("icefield_works", iceworks.Living::new),
        new Feature("westwind_road", bus -> new westwind.road.Road()),
        new Feature("wayfarer_egg_link", bus -> new wayfarer.coupling.EggLink()),
        new Feature("pinecamp_roadwear", roadwear.Roadwear::new)
    );

    private static final java.util.Set<String> IDS = FEATURES.stream()
            .map(Feature::id).collect(java.util.stream.Collectors.toUnmodifiableSet());

    public static boolean includes(String id) {
        return id != null && IDS.contains(id);
    }

    public VetturaSuite(IEventBus bus) {
        for (Feature feature : FEATURES) {
            feature.init().accept(bus);
        }
        com.mojang.logging.LogUtils.getLogger().info("Vettura Suite initialized {} features", FEATURES.size());
    }
}
