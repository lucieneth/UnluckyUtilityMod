package unlucky.utility.client.module;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import unlucky.utility.client.module.modules.client.ThemeModule;
import unlucky.utility.client.module.modules.combat.AnchorAura;
import unlucky.utility.client.module.modules.combat.AutoCity;
import unlucky.utility.client.module.modules.combat.AutoWeapon;
import unlucky.utility.client.module.modules.combat.AutoWeb;
import unlucky.utility.client.module.modules.combat.BedAura;
import unlucky.utility.client.module.modules.combat.Quiver;
import unlucky.utility.client.module.modules.combat.SelfTrap;
import unlucky.utility.client.module.modules.combat.ShieldBreaker;
import unlucky.utility.client.module.modules.combat.ArrowDodge;
import unlucky.utility.client.module.modules.combat.AutoClicker;
import unlucky.utility.client.module.modules.combat.AutoLog;
import unlucky.utility.client.module.modules.combat.AutoTotem;
import unlucky.utility.client.module.modules.combat.Aura;
import unlucky.utility.client.module.modules.combat.BlatantMaceKill;
import unlucky.utility.client.module.modules.combat.Criticals;
import unlucky.utility.client.module.modules.combat.CrystalAura;
import unlucky.utility.client.module.modules.combat.Dodge;
import unlucky.utility.client.module.modules.combat.ElytraMace;
import unlucky.utility.client.module.modules.combat.ElytraTarget;
import unlucky.utility.client.module.modules.combat.LegitMaceKill;
import unlucky.utility.client.module.modules.combat.LegitAimbot;
import unlucky.utility.client.module.modules.combat.Hitboxes;
import unlucky.utility.client.module.modules.combat.BowAimbot;
import unlucky.utility.client.module.modules.combat.Reach;
import unlucky.utility.client.module.modules.combat.AutoTrap;
import unlucky.utility.client.module.modules.combat.Burrow;
import unlucky.utility.client.module.modules.combat.HoleFill;
import unlucky.utility.client.module.modules.combat.Surround;
import unlucky.utility.client.module.modules.combat.MaceCombo;
import unlucky.utility.client.module.modules.combat.TriggerBot;
import unlucky.utility.client.module.modules.hud.HudModule;
import unlucky.utility.client.module.modules.misc.AdBlocker;
import unlucky.utility.client.module.modules.misc.Friends;
import unlucky.utility.client.module.modules.misc.UnluckyUsers;
import unlucky.utility.client.module.modules.misc.AntiToS;
import unlucky.utility.client.module.modules.misc.AutoReconnect;
import unlucky.utility.client.module.modules.misc.BetterChat;
import unlucky.utility.client.module.modules.misc.BibleBot;
import unlucky.utility.client.module.modules.misc.BookTools;
import unlucky.utility.client.module.modules.misc.Greentext;
import unlucky.utility.client.module.modules.misc.Spam;
import unlucky.utility.client.module.modules.misc.ChatTag;
import unlucky.utility.client.module.modules.misc.ChatWaypoints;
import unlucky.utility.client.module.modules.misc.DiscordRPC;
import unlucky.utility.client.module.modules.misc.GamemodeNotifier;
import unlucky.utility.client.module.modules.misc.Notifier;
import unlucky.utility.client.module.modules.misc.InventoryInfo;
import unlucky.utility.client.module.modules.misc.SoundLocator;
import unlucky.utility.client.module.modules.misc.Spinbot;
import unlucky.utility.client.module.modules.movement.AFKVanillaFly;
import unlucky.utility.client.module.modules.movement.AutoSprint;
import unlucky.utility.client.module.modules.movement.AutoWalk;
import unlucky.utility.client.module.modules.combat.TargetStrafe;
import unlucky.utility.client.module.modules.movement.BunnyHop;
import unlucky.utility.client.module.modules.movement.BoatFly;
import unlucky.utility.client.module.modules.movement.EntityControl;
import unlucky.utility.client.module.modules.movement.EntitySpeed;
import unlucky.utility.client.module.modules.movement.FakeFly;
import unlucky.utility.client.module.modules.movement.CreativeFlight;
import unlucky.utility.client.module.modules.movement.ElytraFly;
import unlucky.utility.client.module.modules.movement.ElytraRecast;
import unlucky.utility.client.module.modules.movement.EventlessFly;
import unlucky.utility.client.module.modules.movement.NoPush;
import unlucky.utility.client.module.modules.movement.Parkour;
import unlucky.utility.client.module.modules.movement.ReverseStep;
import unlucky.utility.client.module.modules.movement.SafeWalk;
import unlucky.utility.client.module.modules.movement.Step;
import unlucky.utility.client.module.modules.movement.Jetpack;
import unlucky.utility.client.module.modules.movement.NoJumpDelay;
import unlucky.utility.client.module.modules.movement.Timer;
import unlucky.utility.client.module.modules.movement.Speed;
import unlucky.utility.client.module.modules.movement.Velocity;
import unlucky.utility.client.module.modules.movement.RoadTrip;
import unlucky.utility.client.module.modules.movement.RocketJump;
import unlucky.utility.client.module.modules.movement.RocketMan;
import unlucky.utility.client.module.modules.movement.Updraft;
import unlucky.utility.client.module.modules.movement.WindChargeJump;
import unlucky.utility.client.module.modules.movement.AntiLevitation;
import unlucky.utility.client.module.modules.movement.AntiVoid;
import unlucky.utility.client.module.modules.movement.AirJump;
import unlucky.utility.client.module.modules.movement.Blink;
import unlucky.utility.client.module.modules.movement.ClickTP;
import unlucky.utility.client.module.modules.movement.FastClimb;
import unlucky.utility.client.module.modules.movement.Jesus;
import unlucky.utility.client.module.modules.movement.InventoryMove;
import unlucky.utility.client.module.modules.movement.NoFall;
import unlucky.utility.client.module.modules.movement.NoSlow;
import unlucky.utility.client.module.modules.movement.Line;
import unlucky.utility.client.module.modules.movement.LongJump;
import unlucky.utility.client.module.modules.movement.Phase;
import unlucky.utility.client.module.modules.movement.TridentFly;
import unlucky.utility.client.module.modules.movement.Spider;
import unlucky.utility.client.module.modules.movement.Yaw;
import unlucky.utility.client.module.modules.player.AntiAFK;
import unlucky.utility.client.module.modules.player.AntiHunger;
import unlucky.utility.client.module.modules.player.AutoCraft;
import unlucky.utility.client.module.modules.player.AutoArmor;
import unlucky.utility.client.module.modules.player.FreezeGuard;
import unlucky.utility.client.module.modules.player.ChestCleaner;
import unlucky.utility.client.module.modules.player.ElytraSwap;
import unlucky.utility.client.module.modules.player.InventoryCleaner;
import unlucky.utility.client.module.modules.player.Offhand;
import unlucky.utility.client.module.modules.player.AutoEat;
import unlucky.utility.client.module.modules.player.AutoReplenish;
import unlucky.utility.client.module.modules.player.AutoTool;
import unlucky.utility.client.module.modules.player.AutoExtinguish;
import unlucky.utility.client.module.modules.player.AutoFish;
import unlucky.utility.client.module.modules.player.AutoRespawn;
import unlucky.utility.client.module.modules.player.Capes;
import unlucky.utility.client.module.modules.player.ChestStealer;
import unlucky.utility.client.module.modules.player.QuickStash;
import unlucky.utility.client.module.modules.player.EndermanLook;
import unlucky.utility.client.module.modules.player.XCarry;
import unlucky.utility.client.module.modules.player.FastUse;
import unlucky.utility.client.module.modules.player.AutoOminousBottle;
import unlucky.utility.client.module.modules.player.MiddleClickAction;
import unlucky.utility.client.module.modules.player.NoMissDelay;
import unlucky.utility.client.module.modules.player.FakePlayer;
import unlucky.utility.client.module.modules.player.AutoXPRepair;
import unlucky.utility.client.module.modules.player.DonkeyRitual;
import unlucky.utility.client.module.modules.player.Honker;
import unlucky.utility.client.module.modules.player.HotbarLoadout;
import unlucky.utility.client.module.modules.player.InfiniteInteract;
import unlucky.utility.client.module.modules.player.GhostHand;
import unlucky.utility.client.module.modules.player.LiquidInteract;
import unlucky.utility.client.module.modules.player.NoRotate;
import unlucky.utility.client.module.modules.player.PagePirate;
import unlucky.utility.client.module.modules.render.AutoDrawDistance;
import unlucky.utility.client.module.modules.render.AntiInvis;
import unlucky.utility.client.module.modules.render.HideArmor;
import unlucky.utility.client.module.modules.render.Chams;
import unlucky.utility.client.module.modules.render.ElytraPhysics;
import unlucky.utility.client.module.modules.render.FoodOverlay;
import unlucky.utility.client.module.modules.render.EntityOwner;
import unlucky.utility.client.module.modules.render.Freecam;
import unlucky.utility.client.module.modules.render.Freelook;
import unlucky.utility.client.module.modules.render.ItemFrames;
import unlucky.utility.client.module.modules.render.ItemHighlight;
import unlucky.utility.client.module.modules.render.BetterTab;
import unlucky.utility.client.module.modules.render.BlockOutline;
import unlucky.utility.client.module.modules.render.Breadcrumbs;
import unlucky.utility.client.module.modules.render.HitEffects;
import unlucky.utility.client.module.modules.render.ItemESP;
import unlucky.utility.client.module.modules.render.ItemPhysics;
import unlucky.utility.client.module.modules.render.LogoutSpots;
import unlucky.utility.client.module.modules.render.RainbowEnchant;
import unlucky.utility.client.module.modules.render.ViewModel;
import unlucky.utility.client.module.modules.render.VoidESP;
import unlucky.utility.client.module.modules.render.SpikeESP;
import unlucky.utility.client.module.modules.render.PopChams;
import unlucky.utility.client.module.modules.render.Atlas;
import unlucky.utility.client.module.modules.render.ChunkFade;
import unlucky.utility.client.module.modules.render.MiningInfo;
import unlucky.utility.client.module.modules.render.ContainerMemory;
import unlucky.utility.client.module.modules.render.Waypoints;
import unlucky.utility.client.module.modules.render.SkinLayers3D;
import unlucky.utility.client.module.modules.render.Heads;
import unlucky.utility.client.module.modules.render.NoFog;
import unlucky.utility.client.module.modules.render.NoRender;
import unlucky.utility.client.module.modules.render.NoWeather;
import unlucky.utility.client.module.modules.render.TimeChanger;
import unlucky.utility.client.module.modules.render.BreakIndicators;
import unlucky.utility.client.module.modules.render.HoleESP;
import unlucky.utility.client.module.modules.render.LightOverlay;
import unlucky.utility.client.module.modules.render.TNTTimer;
import unlucky.utility.client.module.modules.render.FocusFps;
import unlucky.utility.client.module.modules.render.Weather;
import unlucky.utility.client.module.modules.render.CameraTweaks;
import unlucky.utility.client.module.modules.render.NameTags;
import unlucky.utility.client.module.modules.render.NBTTooltip;
import unlucky.utility.client.module.modules.render.PlayerESP;
import unlucky.utility.client.module.modules.render.PearlChecker;
import unlucky.utility.client.module.modules.render.Slice;
import unlucky.utility.client.module.modules.render.Tracers;
import unlucky.utility.client.module.modules.render.Trajectories;
import unlucky.utility.client.module.modules.render.TunnelESP;
import unlucky.utility.client.module.modules.render.XRay;
import unlucky.utility.client.module.modules.visuals.Fullbright;
import unlucky.utility.client.module.modules.visuals.NoHurtCam;
import unlucky.utility.client.module.modules.visuals.Zoom;
import unlucky.utility.client.module.modules.world.Archaeology;
import unlucky.utility.client.module.modules.world.AutoBrew;
import unlucky.utility.client.module.modules.world.AutoDoors;
import unlucky.utility.client.module.modules.world.AutoFarm;
import unlucky.utility.client.module.modules.world.AutoBreed;
import unlucky.utility.client.module.modules.world.AutoMount;
import unlucky.utility.client.module.modules.world.AutoNametag;
import unlucky.utility.client.module.modules.world.AutoShear;
import unlucky.utility.client.module.modules.world.AutoSign;
import unlucky.utility.client.module.modules.world.AutoWither;
import unlucky.utility.client.module.modules.world.BannerData;
import unlucky.utility.client.module.modules.world.BaseFinder;
import unlucky.utility.client.module.modules.world.BlockAirPlace;
import unlucky.utility.client.module.modules.world.ObsidianFarm;
import unlucky.utility.client.module.modules.world.ChestManager;
import unlucky.utility.client.module.modules.world.Excavator;
import unlucky.utility.client.module.modules.world.HighwayBuilder;
import unlucky.utility.client.module.modules.world.Nuker;
import unlucky.utility.client.module.modules.world.LiquidFiller;
import unlucky.utility.client.module.modules.world.NewChunks;
import unlucky.utility.client.module.modules.world.Printer;
import unlucky.utility.client.module.modules.world.Search;
import unlucky.utility.client.module.modules.world.AutoSmelt;
import unlucky.utility.client.module.modules.world.Scaffold;
import unlucky.utility.client.module.modules.world.TreasureESP;
import unlucky.utility.client.module.modules.world.VanityESP;
import unlucky.utility.client.module.modules.world.StrongholdFinder;
import unlucky.utility.client.module.modules.world.SpawnProofer;
import unlucky.utility.client.module.modules.world.SpeedMine;
import unlucky.utility.client.module.modules.world.StashFinder;
import unlucky.utility.client.module.modules.world.VeinMiner;
import unlucky.utility.client.module.modules.world.ChatSigns;
import unlucky.utility.client.module.modules.world.WaxAura;
import unlucky.utility.client.module.modules.world.VillagerRoller;
import unlucky.utility.client.util.PerfDebug;
import unlucky.utility.client.util.PerformanceMonitor;
import unlucky.utility.client.util.Keys;

public final class ModuleManager {
	private final List<Module> modules = new ArrayList<>();
	// get(Class) sits on per-entity-per-frame render paths (chams, glow, nametag
	// hiding), so it must be a map lookup, not a scan over the module list
	private final java.util.Map<Class<?>, Module> byClass = new java.util.IdentityHashMap<>();

	public void init() {
		register(new Fullbright());
		register(new Zoom());
		register(new NoHurtCam());
		register(new HudModule());
		register(new ThemeModule());
		register(new AutoDrawDistance());
		register(new AdBlocker());
		register(new BetterChat());
		register(new ChatWaypoints());
		register(new ChunkFade());
		register(new Atlas());
		register(new MiningInfo());
		register(new ContainerMemory());
		register(new AutoReconnect());
		register(new ChatSigns());
		register(new AutoDoors());
		register(new AutoBrew());
		register(new WaxAura());
		register(new VillagerRoller());
		register(new Honker());
		register(new ElytraFly());
		register(new ElytraRecast());
		register(new EventlessFly());
		register(new BoatFly());
		register(new EntityControl());
		register(new EntitySpeed());
		register(new RocketMan());
		register(new RocketJump());
		register(new Updraft());
		register(new WindChargeJump());
		register(new RoadTrip());
		register(new AutoSprint());
		register(new AutoWalk());
		register(new AntiToS());
		register(new BookTools());
		register(new PagePirate());
		register(new BannerData());
		register(new BaseFinder());
		register(new PlayerESP());
		register(new PearlChecker());
		register(new NameTags());
		register(new NBTTooltip());
		register(new Heads());
		register(new FoodOverlay());
		register(new SkinLayers3D());
		register(new unlucky.utility.client.module.modules.render.Shader());
		register(new Chams());
		register(new AntiInvis());
		register(new ElytraPhysics());
		register(new EntityOwner());
		register(new Freecam());
		register(new Freelook());
		register(new HideArmor());
		register(new Waypoints());
		register(new LogoutSpots());
		register(new ItemPhysics());
		register(new ItemESP());
		register(new ItemFrames());
		register(new ItemHighlight());
		register(new PopChams());
		register(new HitEffects());
		register(new Breadcrumbs());
		register(new BetterTab());
		register(new BlockOutline());
		register(new ViewModel());
		register(new VoidESP());
		register(new SpikeESP());
		register(new RainbowEnchant());
		register(new CreativeFlight());
		register(new Jetpack());
		register(new Speed());
		register(new BunnyHop());
		register(new TargetStrafe());
		register(new NoJumpDelay());
		register(new Timer());
		register(new Step());
		register(new ReverseStep());
		register(new Parkour());
		register(new SafeWalk());
		register(new NoPush());
		register(new Velocity());
		register(new VanityESP());
		register(new SoundLocator());
		register(new Spinbot());
		register(new AutoExtinguish());
		register(new Capes());
		register(new FakeFly());
		register(new AutoFarm());
		register(new AutoXPRepair());
		register(new HotbarLoadout());
		register(new InfiniteInteract());
		register(new DonkeyRitual());
		register(new ObsidianFarm());
		register(new AFKVanillaFly());
		register(new BlockAirPlace());
		register(new Printer());
		register(new AutoWither());
		register(new NoFog());
		register(new Tracers());
		register(new Trajectories());
		register(new TunnelESP());
		register(new TreasureESP());
		register(new Search());
		register(new LiquidFiller());
		register(new NewChunks());
		register(new Scaffold());
		register(new Nuker());
		register(new HighwayBuilder());
		register(new Excavator());
		register(new ChestManager());
		register(new VeinMiner());
		register(new AutoSmelt());
		register(new StashFinder());
		register(new SpawnProofer());
		register(new SpeedMine());
		register(new StrongholdFinder());
		register(new Archaeology());
		register(new Aura());
		register(new LegitAimbot());
		register(new Reach());
		register(new Hitboxes());
		register(new TriggerBot());
		register(new AutoClicker());
		register(new AutoTotem());
		register(new AutoLog());
		register(new Surround());
		register(new HoleFill());
		register(new Burrow());
		register(new AutoTrap());
		register(new ArrowDodge());
		register(new ElytraTarget());
		register(new CrystalAura());
		register(new AnchorAura());
		register(new BedAura());
		register(new AutoCity());
		register(new SelfTrap());
		register(new AutoWeb());
		register(new ShieldBreaker());
		register(new AutoWeapon());
		register(new Quiver());
		register(new XRay());
		register(new Slice());
		register(new NoFall());
		register(new AntiVoid());
		register(new AirJump());
		register(new Blink());
		register(new Line());
		register(new LongJump());
		register(new FastClimb());
		register(new Spider());
		register(new NoSlow());
		register(new Phase());
		register(new InventoryMove());
		register(new AntiHunger());
		register(new FastUse());
		register(new NoMissDelay());
		register(new AntiLevitation());
		register(new Yaw());
		register(new NoWeather());
		register(new Weather());
		register(new TimeChanger());
		register(new TNTTimer());
		register(new FocusFps());
		register(new LightOverlay());
		register(new BreakIndicators());
		register(new HoleESP());
		register(new CameraTweaks());
		register(new NoRender());
		register(new Jesus());
		register(new TridentFly());
		register(new ClickTP());
		register(new AutoEat());
		register(new AutoOminousBottle());
		register(new MiddleClickAction());
		register(new AntiAFK());
		register(new AutoCraft());
		register(new AutoArmor());
		register(new FreezeGuard());
		register(new unlucky.utility.client.module.modules.world.CaveFinder());
		register(new ElytraSwap());
		register(new Offhand());
		register(new InventoryCleaner());
		register(new ChestCleaner());
		register(new AutoTool());
		register(new AutoReplenish());
		register(new ChestStealer());
		register(new QuickStash());
		register(new NoRotate());
		register(new GhostHand());
		register(new LiquidInteract());
		register(new FakePlayer());
		register(new XCarry());
		register(new EndermanLook());
		register(new AutoRespawn());
		register(new AutoFish());
		register(new InventoryInfo());
		register(new Friends());
		register(new unlucky.utility.client.module.modules.misc.JukeboxControls());
		register(new UnluckyUsers());
		register(new ChatTag());
		register(new Spam());
		register(new BibleBot());
		register(new Greentext());
		register(new GamemodeNotifier());
		register(new Notifier());
		register(new unlucky.utility.client.module.modules.misc.Panic());
		register(new Criticals());
		register(new BowAimbot());
		register(new LegitMaceKill());
		register(new BlatantMaceKill());
		register(new MaceCombo());
		register(new ElytraMace());
		register(new Dodge());
		register(new DiscordRPC());
		register(new unlucky.utility.client.module.modules.render.HealthIndicators());
		register(new AutoBreed());
		register(new AutoMount());
		register(new AutoNametag());
		register(new AutoShear());
		register(new AutoSign());
		modules.sort(Comparator.comparing(Module::getName));
	}

	private void register(Module module) {
		module.registerHiddenSetting();
		modules.add(module);
		byClass.put(module.getClass(), module);
	}

	public List<Module> all() {
		return modules;
	}

	public List<Module> byCategory(Category category) {
		List<Module> result = new ArrayList<>();
		for (Module module : modules) {
			if (module.getCategory() == category) {
				result.add(module);
			}
		}
		return result;
	}

	@SuppressWarnings("unchecked")
	public <T extends Module> T get(Class<T> type) {
		Module module = byClass.get(type);
		if (module == null) {
			throw new IllegalStateException("Module not registered: " + type.getSimpleName());
		}
		return (T) module;
	}

	public Module byName(String name) {
		for (Module module : modules) {
			if (module.getName().equals(name)) {
				return module;
			}
		}
		return null;
	}

	public void tick() {
		boolean measuring = PerformanceMonitor.active();
		for (Module module : modules) {
			if (module.isEnabled()) {
				long start = PerfDebug.ENABLED || measuring ? PerfDebug.begin() : 0L;
				module.onTick();
				if (measuring) PerformanceMonitor.tick(module.getName(), System.nanoTime() - start);
				if (PerfDebug.ENABLED) {
					PerfDebug.end("tick." + module.getName(), start);
				}
			}
		}
	}

	public void onKeyPress(int key) {
		// KEY_UNKNOWN is the unbound-key sentinel. Dispatching it would match
		// every unbound module when the input backend reports an unmapped media/consumer key.
		if (key == Keys.NONE) {
			return;
		}
		for (Module module : modules) {
			if (module.getKeyBind() == key) {
				module.onKeyBind();
			}
		}
	}
}
