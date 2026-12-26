package unlucky.utility.client.gui.seeds;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/** Vanilla placement regions and biome gates. Terrain and template checks still belong to worldgen. */
final class SeedStructures {
	private final ChunkGeneratorStructureState state;
	private final NoiseBiomeResolver resolver;
	private final List<Holder.Reference<StructureSet>> sets;
	private final Map<TagKey<Biome>, List<Holder<Biome>>> tags;

	// VanillaRegistries supplies construction-time tag placeholders. Resolve their keys
	// from the bundled data pack once, without touching a live server or its registries.
	private static Map<TagKey<Biome>, List<Holder<Biome>>> vanillaTags;
	private static synchronized Map<TagKey<Biome>, List<Holder<Biome>>> tags(HolderLookup.Provider data) {
		if (vanillaTags == null) {
			var biomes = data.lookupOrThrow(Registries.BIOME);
			try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA,
					List.of(ServerPacksSource.createVanillaPackSource().fullResources()))) {
				vanillaTags = TagLoader.loadTagsForRegistry(resources, Registries.BIOME,
						TagLoader.ElementLookup.fromGetters(Registries.BIOME, biomes, biomes));
			}
		}
		return vanillaTags;
	}

	SeedStructures(HolderLookup.Provider data, long seed, BiomeSource source, RandomState random,
			Holder<NoiseGeneratorSettings> settings, NoiseBiomeResolver resolver) {
		this.resolver = resolver;
		var generator = new NoiseBasedChunkGenerator(source, settings);
		tags = tags(data);
		sets = data.lookupOrThrow(Registries.STRUCTURE_SET).listElements().toList();
		// Random spread uses the world seed and exclusion zones only. Supply the actual
		// placements below instead of asking the constructor to expand unbound biome tags.
		state = ChunkGeneratorStructureState.createForFlat(random, seed, generator.getOrigin(random), source,
				java.util.stream.Stream.empty());
	}

	static List<String> filters(SeedWorld.Dimension dim) {
		return switch (dim) {
			case OVERWORLD -> List.of("#villages", "#desert_pyramids", "#jungle_temples", "#igloos",
					"#swamp_huts", "#pillager_outposts", "#ocean_monuments", "#woodland_mansions",
					"#ruined_portals", "#shipwrecks", "#ocean_ruins", "#ancient_cities", "#trail_ruins", "#trial_chambers");
			case NETHER -> List.of("#nether_complexes", "#ruined_portals", "#nether_fossils");
			case END -> List.of("#end_cities");
		};
	}

	static String name(String filter) {
		return switch (filter) {
			case "#desert_pyramids" -> "Desert temples";
			case "#nether_complexes" -> "Fortresses & bastions";
			default -> Character.toUpperCase(filter.charAt(1)) + filter.substring(2).replace('_', ' ');
		};
	}

	record Site(int x, int z) {}

	List<Site> scan(String filter, int minX, int minZ, int maxX, int maxZ, BooleanSupplier canceled) {
		var sites = new ArrayList<Site>();
		int y = switch (filter) {
			case "#ancient_cities" -> -40;
			case "#trial_chambers" -> -20;
			default -> 72;
		};
		for (var holder : sets) {
			if (!holder.unwrapKey().orElseThrow().identifier().getPath().equals(filter.substring(1))) continue;
			var set = holder.value();
			if (!(set.placement() instanceof RandomSpreadStructurePlacement placement)) continue;
			int spacing = placement.spacing();
			int region = spacing * 16;
			for (int rz = Math.floorDiv(minZ, region); rz <= Math.floorDiv(maxZ, region); rz++) {
				for (int rx = Math.floorDiv(minX, region); rx <= Math.floorDiv(maxX, region); rx++) {
					if (canceled.getAsBoolean()) return List.of();
					var pos = placement.getPotentialStructureChunk(state.getLevelSeed(), rx * spacing, rz * spacing);
					int x = pos.getMiddleBlockX(), z = pos.getMiddleBlockZ();
					if (x < minX || x > maxX || z < minZ || z > maxZ || !pos.isValid()
							|| !placement.isStructureChunk(state, pos.x(), pos.z())) continue;
					var biome = resolver.getNoiseBiome(x >> 2, y >> 2, z >> 2);
					for (var entry : set.structures()) {
						var allowed = entry.structure().value().biomes();
						var key = allowed.unwrapKey();
						if (key.isPresent() ? tags.getOrDefault(key.get(), List.of()).contains(biome) : allowed.contains(biome)) {
							sites.add(new Site(x, z));
							break;
						}
					}
				}
			}
		}
		return sites;
	}

	SeedMap.Result nearest(String filter, int x, int z, BooleanSupplier canceled) {
		for (int r = 1024; r <= SeedMap.REACH && !canceled.getAsBoolean(); r *= 2) {
			Site best = null;
			double distance = r;
			for (var site : scan(filter, x - r, z - r, x + r, z + r, canceled)) {
				double d = Math.hypot(site.x - x, site.z - z);
				if (d <= distance) {
					best = site;
					distance = d;
				}
			}
			if (best != null) return new SeedMap.Result(filter, true, best.x, best.z, (int)Math.round(distance));
		}
		return new SeedMap.Result(filter, false, 0, 0, 0);
	}
}
