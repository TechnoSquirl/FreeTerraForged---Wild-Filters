package etcodehome.freeterraforged.client.gui.screen.presetconfig;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Function;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.gui.components.toasts.SystemToast.SystemToastId;
import net.minecraft.util.FormattedCharSequence;

import com.mojang.datafixers.util.Pair;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.levelgen.WorldOptions;
import etcodehome.freeterraforged.FTFCommon;
import etcodehome.freeterraforged.client.gui.Toasts;
import etcodehome.freeterraforged.client.gui.screen.page.LinkedPageScreen;
import etcodehome.freeterraforged.client.gui.screen.presetconfig.PresetListPage.PresetEntry;
import etcodehome.freeterraforged.data.worldgen.preset.FTFWorldPresetDataPacks;
import etcodehome.freeterraforged.data.worldgen.preset.FTFWorldPresets;
import etcodehome.freeterraforged.data.worldgen.preset.PresetManager;

public class PresetConfigScreen extends LinkedPageScreen {
	private CreateWorldScreen parent;
	private final PreviewComputationCache previewCache = new PreviewComputationCache();
	private final PreviewRequestPool previewRequests = new PreviewRequestPool();
	private final PreviewRequestKeyFactory previewRequestKeys = new PreviewRequestKeyFactory();
	private PreviewNavigation previewNavigation;
	private int lastRenderMouseX = PreviewNavigation.OBSCURED_MOUSE_COORD;
	private int lastRenderMouseY = PreviewNavigation.OBSCURED_MOUSE_COORD;
	private String seed;
	private boolean seedInitialized;
	private boolean resourcesClosed;

	/** The settings pages, listed down the left side of every page that edits a preset, to go straight to any of them. */
	private record Tab(String key, String label, Class<?> type, Function<PresetConfigScreen, Page> page) {
	}

	private static final List<Tab> TABS = List.of(
		new Tab("freeterraforged.gui.selectPreset.title", "Presets", PresetListPage.class, PresetListPage::new),
		new Tab("freeterraforged.gui.worldSettings.title", null, WorldSettingsPage.class, WorldSettingsPage::new),
		new Tab("freeterraforged.gui.surfaceSettings.title", null, SurfaceSettingsPage.class, SurfaceSettingsPage::new),
		new Tab("freeterraforged.gui.undergroundSettings.title", null, UndergroundSettingsPage.class, UndergroundSettingsPage::new),
		new Tab("freeterraforged.gui.climateSettings.title", null, ClimateSettingsPage.class, ClimateSettingsPage::new),
		new Tab("freeterraforged.gui.terrainSettings.title", null, TerrainSettingsPage.class, TerrainSettingsPage::new),
		new Tab("freeterraforged.gui.riverSettings.title", null, RiverSettingsPage.class, RiverSettingsPage::new),
		new Tab("freeterraforged.gui.islandSettings.title", null, IslandSettingsPage.class, IslandSettingsPage::new),
		new Tab("freeterraforged.gui.terrainFilters.title", "Additional Filters", TerrainFilterPage.class, TerrainFilterPage::new),
		new Tab("freeterraforged.gui.miscellaneousSettings.title", null, MiscellaneousPage.class, MiscellaneousPage::new)
	);
	private static final int MENU_LEFT = 10;
	private static final int MENU_TOP = 30;

	private static Component tabLabel(Tab tab) {
		if (tab.label() != null) {
			return Component.literal(tab.label());
		}
		String text = Component.translatable(tab.key()).getString();
		return Component.literal(text.endsWith(" Settings") ? text.substring(0, text.length() - " Settings".length()) : text);
	}

	/** Whether the page shown edits a preset (and so has the page menu beside it). */
	private boolean showsMenu() {
		return this.currentPage instanceof PresetEditorPage || this.currentPage instanceof TerrainFilterPage;
	}

	private int menuWidth() {
		if (!this.showsMenu()) {
			return 0;
		}
		int widest = 0;
		for (Tab tab : TABS) {
			widest = Math.max(widest, this.font.width(tabLabel(tab)) + this.font.width("> "));
		}
		return Math.min(Math.max(widest + 16, 70), Math.max(70, this.width / 6));
	}

	/** Where a page's own content may start, right of the page menu (the screen's left margin when there is none). */
	int contentLeft() {
		int width = this.menuWidth();
		return width > 0 ? MENU_LEFT + width + 8 : MENU_LEFT;
	}

	@Override
	public void init() {
		super.init();
		if (!this.showsMenu()) {
			return;
		}
		int width = this.menuWidth();
		int height = Math.max(12, Math.min(20, (this.height - MENU_TOP - 35) / TABS.size() - 2));
		int y = MENU_TOP;
		for (Tab tab : TABS) {
			if (this.world != null && tab.type() == PresetListPage.class) {
				continue;
			}
			boolean current = tab.type() == this.currentPage.getClass();
			Component label = tabLabel(tab);
			Button button = Button.builder(current ? Component.literal("> ").append(label).withStyle(ChatFormatting.YELLOW) : label,
					b -> this.setPage(tab.page().apply(this)))
				.bounds(MENU_LEFT, y, width, height)
				.build();
			button.active = !current;
			this.addRenderableWidget(button);
			y += height + 2;
		}
	}

	public PresetConfigScreen(CreateWorldScreen parent) {
		this.parent = parent;
		this.currentPage = new PresetListPage(this);
	}

	/** World Lab: set when the screen edits a running world's preset (see WorldLab) instead of a new world's. */
	private WorldLab.Session world;

	PresetConfigScreen(WorldLab.Session world) {
		this.world = world;
		this.currentPage = new TerrainFilterPage(this);
	}

	@Override
	public void onClose() {
		try {
			this.releaseResources();
		} finally {
			if (this.world != null) {
				WorldLab.restore(this.world);
			}
			this.minecraft.setScreen(this.parent);
		}
	}

	PreviewComputationCache previewCache() {
		return this.previewCache;
	}

	PreviewRequestPool previewRequests() {
		return this.previewRequests;
	}

	PreviewRequestKeyFactory previewRequestKeys() {
		return this.previewRequestKeys;
	}

	public <T extends GuiEventListener & Renderable & NarratableEntry> T addWidgetToScreen(T widget) {
		return this.addRenderableWidget(widget);
	}

	<T extends GuiEventListener & NarratableEntry> T addOverlayWidgetToScreen(T widget) {
		return this.addWidget(widget);
	}

	public void removeWidgetFromScreen(AbstractWidget widget) {
		this.removeWidget(widget);
	}

	void setPreviewNavigation(PreviewNavigation navigation) {
		this.previewNavigation = navigation;
	}

	void clearPreviewNavigation(PreviewNavigation navigation) {
		if (this.previewNavigation == navigation) {
			this.previewNavigation = null;
		}
	}

	@Override
	public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTicks) {
		this.lastRenderMouseX = mouseX;
		this.lastRenderMouseY = mouseY;
		boolean obscured = this.previewNavigation != null && this.previewNavigation.coversPoint(mouseX, mouseY);
		int backgroundMouseX = obscured ? PreviewNavigation.OBSCURED_MOUSE_COORD : mouseX;
		int backgroundMouseY = obscured ? PreviewNavigation.OBSCURED_MOUSE_COORD : mouseY;
		super.render(guiGraphics, backgroundMouseX, backgroundMouseY, partialTicks);
		if (this.previewNavigation != null) {
			this.previewNavigation.renderSuggestions(guiGraphics, mouseX, mouseY, partialTicks);
		}
	}

	@Override
	public void setTooltipForNextRenderPass(
		List<FormattedCharSequence> tooltip,
		ClientTooltipPositioner positioner,
		boolean override
	) {
		if (this.previewNavigation != null
			&& this.previewNavigation.shouldSuppressTooltip(this.lastRenderMouseX, this.lastRenderMouseY, override)) {
			return;
		}
		super.setTooltipForNextRenderPass(tooltip, positioner, override);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (this.previewNavigation != null
			&& this.previewNavigation.mouseClicked(this, mouseX, mouseY, button)) {
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (this.previewNavigation != null
			&& this.previewNavigation.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	public void setSeed(String seed) {
		this.seed = seed;
		this.seedInitialized = true;
	}

	public String getSeed() {
		if(!this.seedInitialized && this.world != null) {
			return String.valueOf(this.world.context().options().seed());
		}
		if(!this.seedInitialized) {
			String parentSeed = this.parent.getUiState().getSeed();
			this.seed = parentSeed == null || parentSeed.trim().isEmpty() ? String.valueOf(this.parent.getUiState().getSettings().options().seed()) : parentSeed;
			this.seedInitialized = true;
		}
		return this.seed;
	}

	public WorldCreationContext getSettings() {
		WorldCreationContext settings = this.world != null ? this.world.context() : this.parent.getUiState().getSettings();
		if(this.seedInitialized && this.seed != null && !this.seed.trim().isEmpty()) {
			settings = settings.withOptions((options) -> options.withSeed(WorldOptions.parseSeed(this.seed)));
		}
		return settings;
	}

	@Override
	public SaveResult onDone() {
		SaveResult result = super.onDone();
		if(result == SaveResult.SCREEN_TRANSITION) {
			this.releaseResources();
		}
		return result;
	}

	private void applySeedToParent() {
		this.parent.getUiState().setSeed(this.getSeed());
	}

	public SaveResult applyPreset(PresetEntry preset) throws IOException {
		if (this.world != null) {
			// World Lab: ask before the world is touched (WorldLab.confirm)
			this.minecraft.setScreen(WorldLab.confirm(this.world, preset.getPreset().copy()));
			return SaveResult.SCREEN_TRANSITION;
		}
		PresetManager.PM.ingestFromPreset(preset);
		Pair<Path, PackRepository> path = this.parent.getDataPackSelectionSettings(this.parent.getUiState().getSettings().dataConfiguration());
		if(path == null) {
			throw new IOException("Unable to create the temporary datapack repository");
		}
		Path exportPath = path.getFirst().resolve(FTFWorldPresets.GENERATED_PRESET_PACK_FILE_NAME);
		this.exportAsDatapack(exportPath, preset);
		PackRepository repository = path.getSecond();
		repository.reload();
		String generatedPackId = FTFWorldPresets.GENERATED_PRESET_PACK_ID;
		if (!repository.isAvailable(generatedPackId)) {
			throw new IOException("The generated FreeTerraForged preset datapack was not discovered by Minecraft");
		}
		if (!repository.getSelectedIds().contains(generatedPackId) && !repository.addPack(generatedPackId)) {
			throw new IOException("The generated FreeTerraForged preset datapack could not be selected");
		}
		// Publish the seed before reload captures WorldOptions.
		this.applySeedToParent();
		this.parent.tryApplyNewDataPacks(repository, false, (data) -> {
		});
		return SaveResult.SCREEN_TRANSITION;
	}

	public SaveResult reportPresetApplyFailure(IOException exception) {
		FTFCommon.LOGGER.error("Failed to stage the FreeTerraForged preset datapack", exception);
		Component message = exception.getMessage() == null ? Component.literal(exception.getClass().getSimpleName()) : Component.literal(exception.getMessage());
		Toasts.notify("dataPack.validation.failed", message, SystemToastId.PACK_LOAD_FAILURE);
		return SaveResult.STAY_OPEN;
	}

	public void updateDefaultPresetIfSource(PresetListPage.PresetEntry presetEntry) throws IOException {
	}

	public void exportAsDatapack(Path outputPath, PresetListPage.PresetEntry presetEntry) throws IOException {
		FTFWorldPresetDataPacks.exportPresetAsDatapack(
			outputPath,
			presetEntry.getPreset(),
			presetEntry.getName().getString(),
			this.getSettings().worldgenLoadContext()
		);
	}

	private void releaseResources() {
		if(this.resourcesClosed) {
			return;
		}
		this.resourcesClosed = true;
		closeAll(
			this.currentPage::onCancel,
			this.previewRequests::close,
			this.previewCache::close,
			this.previewRequestKeys::close
		);
	}

	private static void closeAll(Runnable... operations) {
		Throwable failure = null;
		for (Runnable operation : operations) {
			try {
				operation.run();
			} catch (RuntimeException | Error closeFailure) {
				if (failure == null) {
					failure = closeFailure;
				} else if (closeFailure instanceof Error && !(failure instanceof Error)) {
					closeFailure.addSuppressed(failure);
					failure = closeFailure;
				} else {
					failure.addSuppressed(closeFailure);
				}
			}
		}
		if (failure instanceof Error error) {
			throw error;
		}
		if (failure != null) {
			FTFCommon.LOGGER.error("Failed closing preset-screen resources", failure);
		}
	}
}
