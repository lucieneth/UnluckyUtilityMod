package unlucky.utility.client.gui.seeds;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.biome.TheEndBiomeSource;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * The biomes of one seed in one dimension at one height, worked out by the game's own world
 * generator from the built-in vanilla data. It needs no world and no server, and is safe to
 * sample from several threads.
 */
final class SeedWorld {
	enum Dimension {
		OVERWORLD("Overworld", Level.OVERWORLD),
		NETHER("Nether", Level.NETHER),
		END("End", Level.END);

		final String label;
		final ResourceKey<Level> level;

		Dimension(String label, ResourceKey<Level> level) {
			this.label = label;
			this.level = level;
		}
	}

	/** Above all terrain: cave biomes never win here, so this reads as the surface. */
	static final int SURFACE_Y = 256;

	/** Built on first use, off the render thread: it takes a fifth of a second. */
	private static final class Data {
		static final HolderLookup.Provider LOOKUP = VanillaRegistries.createWorldLookup();
	}

	private final NoiseBiomeResolver resolver;
	private final long seed;
	private final BiomeSource source;
	private final RandomState random;
	private final Holder<NoiseGeneratorSettings> generatorSettings;
	private SeedStructures structures;

	synchronized SeedStructures structures() {
		if (structures == null) {
			structures = new SeedStructures(Data.LOOKUP, seed, source, random, generatorSettings, resolver);
		}
		return structures;
	}
	private final int quartY;
	/** Biome paths, sorted; a sample is an index into this. */
	final List<String> biomes = new ArrayList<>();
	private final Map<Holder<Biome>, Integer> indices = new IdentityHashMap<>();

	SeedWorld(long seed, Dimension dimension, int blockY) {
		HolderLookup.Provider data = Data.LOOKUP;
		var presets = data.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST);
		this.seed = seed;
		source = switch (dimension) {
			case OVERWORLD -> MultiNoiseBiomeSource.createFromPreset(
					presets.getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
			case NETHER -> MultiNoiseBiomeSource.createFromPreset(
					presets.getOrThrow(MultiNoiseBiomeSourceParameterLists.NETHER));
			case END -> TheEndBiomeSource.create(data.lookupOrThrow(Registries.BIOME));
		};
		ResourceKey<NoiseGeneratorSettings> settings = switch (dimension) {
			case OVERWORLD -> NoiseGeneratorSettings.OVERWORLD;
			case NETHER -> NoiseGeneratorSettings.NETHER;
			case END -> NoiseGeneratorSettings.END;
		};
		generatorSettings = data.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(settings);
		random = RandomState.createForTesting(data.lookupOrThrow(Registries.NOISE), seed, generatorSettings.value());
		resolver = source.createUncachedResolver(random);
		quartY = blockY >> 2;
		List<Holder<Biome>> holders = new ArrayList<>(source.possibleBiomes());
		holders.sort(Comparator.comparing(SeedWorld::path));
		for (Holder<Biome> holder : holders) {
			indices.put(holder, biomes.size());
			biomes.add(path(holder));
		}
	}

	private static String path(Holder<Biome> holder) {
		return holder.unwrapKey().orElseThrow().identifier().getPath();
	}

	/** Index into {@link #biomes} of the biome at a block column. */
	int sample(int blockX, int blockZ) {
		return indices.getOrDefault(resolver.getNoiseBiome(blockX >> 2, quartY, blockZ >> 2), -1);
	}

	/** The height worth looking at for a biome: cave biomes are not on the surface map at all. */
	static int heightFor(String biome) {
		if (biome == null) {
			return SURFACE_Y;
		}
		return switch (biome) {
			case "deep_dark" -> -52;
			case "lush_caves", "dripstone_caves", "ice_caves", "sulfur_caves" -> 0;
			default -> SURFACE_Y;
		};
	}

	/** Map colour of a biome, opaque. */
	static int color(String biome) {
		return 0xFF000000 | switch (biome) {
			case "ocean" -> 0x1F3F9E;
			case "deep_ocean" -> 0x162C70;
			case "cold_ocean" -> 0x2B5AA8;
			case "deep_cold_ocean" -> 0x1E4080;
			case "lukewarm_ocean" -> 0x2C7FC4;
			case "deep_lukewarm_ocean" -> 0x1F5F9A;
			case "warm_ocean" -> 0x2FB3C9;
			case "frozen_ocean" -> 0x8FA8DC;
			case "deep_frozen_ocean" -> 0x6F88BE;
			case "river" -> 0x3F76E4;
			case "frozen_river" -> 0xA9C1F2;
			case "beach" -> 0xEFDF9A;
			case "snowy_beach" -> 0xF1EFD2;
			case "stony_shore" -> 0x8B8D86;
			case "plains" -> 0x8DB360;
			case "sunflower_plains" -> 0xB5CF50;
			case "meadow" -> 0x63B86E;
			case "cherry_grove" -> 0xF2A7CC;
			case "forest" -> 0x2F7A2B;
			case "flower_forest" -> 0x5FA24A;
			case "birch_forest" -> 0x5A9367;
			case "old_growth_birch_forest" -> 0x47805A;
			case "dappled_forest" -> 0xB98A3A;
			case "dark_forest" -> 0x2C4A1C;
			case "pale_garden" -> 0xB4B9B1;
			case "taiga" -> 0x1E6A5E;
			case "snowy_taiga" -> 0x5D8F89;
			case "old_growth_pine_taiga" -> 0x6B6A45;
			case "old_growth_spruce_taiga" -> 0x4F5E3E;
			case "jungle" -> 0x4E9A06;
			case "sparse_jungle" -> 0x7BB02B;
			case "bamboo_jungle" -> 0x93C516;
			case "swamp" -> 0x3F5F4A;
			case "mangrove_swamp" -> 0x2F7D62;
			case "desert" -> 0xF2C45A;
			case "savanna" -> 0xBDB25F;
			case "savanna_plateau" -> 0xA79D64;
			case "windswept_savanna" -> 0xD3C98A;
			case "badlands" -> 0xD94515;
			case "wooded_badlands" -> 0xB0733C;
			case "eroded_badlands" -> 0xFF7A3D;
			case "snowy_plains" -> 0xF4F7FA;
			case "ice_spikes" -> 0xB4DCDC;
			case "grove" -> 0x9FC3B5;
			case "snowy_slopes" -> 0xD8E4EE;
			case "frozen_peaks" -> 0xBFD3F0;
			case "jagged_peaks" -> 0xCBCBD6;
			case "stony_peaks" -> 0x9C9A90;
			case "windswept_hills" -> 0x6E7F6C;
			case "windswept_gravelly_hills" -> 0x8A8F8A;
			case "windswept_forest" -> 0x4C7355;
			case "mushroom_fields" -> 0xC04FD0;
			case "lush_caves" -> 0x86C232;
			case "dripstone_caves" -> 0x9B6B4A;
			case "ice_caves" -> 0x7FD6F5;
			case "sulfur_caves" -> 0xE3D32F;
			case "deep_dark" -> 0x0B4A55;
			case "nether_wastes" -> 0x9E3230;
			case "soul_sand_valley" -> 0x5E4A3C;
			case "crimson_forest" -> 0xDD1F2B;
			case "warped_forest" -> 0x3FA796;
			case "basalt_deltas" -> 0x5B5862;
			case "the_end" -> 0x8E86C0;
			case "end_highlands" -> 0xE0DC96;
			case "end_midlands" -> 0xBDB878;
			case "end_barrens" -> 0x8C8860;
			case "small_end_islands" -> 0x2C2A44;
			// a biome this table has not heard of still gets a steady colour of its own
			default -> biome.hashCode() * 0x9E3779B1 >>> 8 | 0x404040;
		};
	}
}
