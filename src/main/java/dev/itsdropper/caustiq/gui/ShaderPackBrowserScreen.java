package dev.itsdropper.caustiq.gui;

import dev.itsdropper.caustiq.CaustiqClient;
import dev.itsdropper.caustiq.CaustiqConfig;
import dev.itsdropper.caustiq.shaderpack.ShaderPackBrowserModel;
import dev.itsdropper.caustiq.shaderpack.ShaderPackDescriptor;
import dev.itsdropper.caustiq.shaderpack.ShaderPackFavorites;
import dev.itsdropper.caustiq.shaderpack.ShaderPackRefreshStatus;
import dev.itsdropper.caustiq.shaderpack.ShaderPackScanResult;
import dev.itsdropper.caustiq.shaderpack.ShaderPackSourceType;
import dev.itsdropper.caustiq.shaderpack.ShaderRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Live-searchable, filterable and keyboard-accessible browser for discovered shader packs. */
public final class ShaderPackBrowserScreen extends Screen {
    private static final int ROW_HEIGHT = 23;
    private static final int RESULTS_TOP = 142;
    private static final int MAX_PAGE_SIZE = 8;

    private final Screen parent;
    private final List<Button> resultButtons = new ArrayList<>();
    private String query = "";
    private int page;
    private ShaderPackBrowserModel.SourceFilter sourceFilter = ShaderPackBrowserModel.SourceFilter.ALL;
    private ShaderPackBrowserModel.SortOrder sortOrder = ShaderPackBrowserModel.SortOrder.NAME;
    private EditBox searchField;
    private Button previousPageButton;
    private Button nextPageButton;
    private Button backButton;
    private Button refreshButton;
    private Button cleanMissingFavoritesButton;
    private Button filterButton;
    private ShaderPackScanResult cachedFavoriteScan;
    private Set<String> missingFavoriteKeys = Set.of();
    private Component actionFeedback;
    private int actionFeedbackColor = 0xFF88DD88;

    public ShaderPackBrowserScreen(Screen parent) {
        super(Component.translatable("caustiq.browser.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        clearWidgets();
        resultButtons.clear();
        int left = width / 2 - 155;

        searchField = new EditBox(font, left, 44, 258, 20,
                Component.translatable("caustiq.browser.search_label"));
        searchField.setMaxLength(80);
        searchField.setHint(Component.translatable("caustiq.browser.search_hint"));
        searchField.setValue(query);
        searchField.setResponder(value -> {
            query = value;
            page = 0;
            actionFeedback = null;
            rebuildResults();
        });
        addRenderableWidget(searchField);
        addRenderableWidget(Button.builder(Component.translatable("caustiq.browser.clear"),
                button -> {
                    searchField.setValue("");
                    setFocused(searchField);
                }).bounds(left + 262, 44, 48, 20).build());

        filterButton = Button.builder(filterLabel(), button -> {
            sourceFilter = sourceFilter.next();
            page = 0;
            actionFeedback = null;
            button.setMessage(filterLabel());
            rebuildResults();
        }).bounds(left, 70, 152, 20).build();
        addRenderableWidget(filterButton);
        addRenderableWidget(Button.builder(sortOrderLabel(), button -> {
            sortOrder = sortOrder.next();
            page = 0;
            actionFeedback = null;
            button.setMessage(sortOrderLabel());
            rebuildResults();
        }).bounds(left + 160, 70, 150, 20).build());

        refreshButton = Button.builder(Component.translatable("caustiq.browser.rescan"),
                button -> CaustiqClient.toggleShaderPackScan()).bounds(left, 96, 194, 20).build();
        ShaderPackScanProgressView.updateButton(refreshButton, CaustiqClient.refreshStatus(),
                "caustiq.browser.rescan", "caustiq.browser.retry_scan");
        addRenderableWidget(refreshButton);
        refreshMissingFavoriteKeys();
        cleanMissingFavoritesButton = Button.builder(cleanMissingFavoritesLabel(),
                button -> cleanMissingFavorites()).bounds(left + 200, 96, 110, 20).build();
        addRenderableWidget(cleanMissingFavoritesButton);

        previousPageButton = Button.builder(Component.translatable("caustiq.browser.previous"),
                button -> changePage(-1)).bounds(left, height - 56, 100, 20).build();
        nextPageButton = Button.builder(Component.translatable("caustiq.browser.next"),
                button -> changePage(1)).bounds(left + 210, height - 56, 100, 20).build();
        backButton = Button.builder(Component.translatable("caustiq.browser.back"),
                button -> Minecraft.getInstance().setScreen(parent))
                .bounds(width / 2 - 100, height - 28, 200, 20).build();

        rebuildResults();
        setFocused(searchField);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, getTitle(), width / 2, 20, 0xFFFFFFFF);

        ShaderPackScanResult scan = CaustiqClient.scanResult();
        ShaderPackRefreshStatus status = CaustiqClient.refreshStatus();
        List<ShaderPackDescriptor> packs = filteredPacks();
        if (actionFeedback != null) {
            graphics.drawCenteredString(font, actionFeedback, width / 2, 124, actionFeedbackColor);
        } else {
            graphics.drawCenteredString(font, Component.translatable("caustiq.browser.count",
                    packs.size(), scan == null ? 0 : scan.packs().size()), width / 2, 124, 0xFFCCCCCC);
        }
        if (packs.isEmpty()) {
            Component empty;
            if (scan == null) {
                empty = status.isScanning()
                        ? Component.translatable("caustiq.browser.scan_in_progress")
                        : Component.translatable("caustiq.browser.scan_not_completed");
            } else if (sourceFilter == ShaderPackBrowserModel.SourceFilter.SELECTED
                    && CaustiqConfig.get().selectedPackId().isBlank()) {
                empty = Component.translatable("caustiq.browser.no_selected_pack");
            } else if (sourceFilter == ShaderPackBrowserModel.SourceFilter.SELECTED && query.isBlank()) {
                empty = Component.translatable("caustiq.browser.selected_pack_unavailable");
            } else if (sourceFilter == ShaderPackBrowserModel.SourceFilter.FAVORITES
                    && CaustiqConfig.get().favoritePackCount() > 0 && query.isBlank()) {
                empty = Component.translatable("caustiq.browser.no_installed_favorites");
            } else if (scan.packs().isEmpty()) {
                empty = Component.translatable("caustiq.browser.empty");
            } else if (sourceFilter == ShaderPackBrowserModel.SourceFilter.FAVORITES
                    && CaustiqConfig.get().favoritePackCount() == 0) {
                empty = Component.translatable("caustiq.browser.no_favorites");
            } else {
                empty = Component.translatable("caustiq.browser.no_matches");
            }
            drawWrapped(graphics, empty, RESULTS_TOP + 8, width - 36, 0xFFAAAAAA);
        } else {
            graphics.drawCenteredString(font, Component.translatable("caustiq.browser.page",
                    page + 1, pageCount(packs.size())), width / 2, height - 70, 0xFFAAAAAA);
        }

        ShaderPackScanProgressView.updateButton(refreshButton, status,
                "caustiq.browser.rescan", "caustiq.browser.retry_scan");
        updateCleanMissingFavoritesButton(status);
        Component statusText = switch (status.state()) {
            case IDLE -> null;
            case STARTUP_SCANNING, SCANNING, CANCELLING ->
                    ShaderPackScanProgressView.message(status, width >= 480);
            case COMPLETE -> Component.translatable("caustiq.browser.scan_complete",
                    status.packCount(), status.rejectedCandidateCount());
            case CANCELLED -> Component.translatable("caustiq.scan.cancelled");
            case FAILED -> Component.translatable("caustiq.browser.scan_failed", status.failureMessage());
        };
        if (statusText != null) {
            int color = switch (status.state()) {
                case FAILED -> 0xFFFF7777;
                case STARTUP_SCANNING, SCANNING, CANCELLING -> 0xFFFFAA00;
                case CANCELLED, IDLE -> 0xFFAAAAAA;
                case COMPLETE -> 0xFF88DD88;
            };
            drawWrapped(graphics, statusText, height - 100, width - 36, color);
            ShaderPackScanProgressView.drawBar(graphics, width / 2 - 155, height - 88, 310, status);
        }
    }

    public void refreshView() {
        init();
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    private List<ShaderPackDescriptor> filteredPacks() {
        ShaderPackScanResult scan = CaustiqClient.scanResult();
        return scan == null ? List.of()
                : ShaderPackBrowserModel.apply(scan.packs(), query, sourceFilter, sortOrder,
                        CaustiqConfig.get().favoritePackKeys(), CaustiqConfig.get().selectedPackId());
    }

    private void rebuildResults() {
        if (previousPageButton != null) removeWidget(previousPageButton);
        if (nextPageButton != null) removeWidget(nextPageButton);
        if (backButton != null) removeWidget(backButton);
        for (Button button : resultButtons) {
            removeWidget(button);
        }
        resultButtons.clear();

        List<ShaderPackDescriptor> packs = filteredPacks();
        int pages = pageCount(packs.size());
        page = Math.clamp(page, 0, pages - 1);
        int pageSize = pageSize();
        int first = page * pageSize;
        int last = Math.min(first + pageSize, packs.size());
        int left = width / 2 - 155;

        for (int index = first; index < last; index++) {
            ShaderPackDescriptor pack = packs.get(index);
            boolean selected = pack.id().equals(CaustiqConfig.get().selectedPackId());
            Component source = Component.translatable(pack.sourceType() == ShaderPackSourceType.ZIP_ARCHIVE
                    ? "caustiq.settings.pack_source_archive" : "caustiq.settings.pack_source_directory");
            Component label = Component.translatable("caustiq.browser.pack_entry",
                    selected ? "✓ " : "", pack.displayName(), source, pack.shaderFileCount());
            int rowY = RESULTS_TOP + (index - first) * ROW_HEIGHT;
            resultButtons.add(addRenderableWidget(Button.builder(label, button -> select(pack))
                    .bounds(left, rowY, 176, 20).build()));
            resultButtons.add(addRenderableWidget(Button.builder(favoriteLabel(pack), button -> toggleFavorite(pack, button))
                    .bounds(left + 180, rowY, 70, 20).build()));
            resultButtons.add(addRenderableWidget(Button.builder(Component.translatable("caustiq.browser.inspect"),
                    button -> Minecraft.getInstance().setScreen(new ShaderPackInspectorScreen(this, pack)))
                    .bounds(left + 254, rowY, 56, 20).build()));
        }

        if (previousPageButton != null) {
            previousPageButton.active = page > 0;
            addRenderableWidget(previousPageButton);
        }
        if (nextPageButton != null) {
            nextPageButton.active = page + 1 < pages;
            addRenderableWidget(nextPageButton);
        }
        if (backButton != null) addRenderableWidget(backButton);
    }

    private int pageSize() {
        int availableRows = (height - RESULTS_TOP - 124) / ROW_HEIGHT;
        return Math.max(1, Math.min(MAX_PAGE_SIZE, availableRows));
    }

    private int pageCount(int resultCount) {
        return Math.max(1, (resultCount + pageSize() - 1) / pageSize());
    }

    private void changePage(int direction) {
        page = Math.clamp(page + direction, 0, pageCount(filteredPacks().size()) - 1);
        actionFeedback = null;
        rebuildResults();
        Button navigationTarget = direction < 0 ? previousPageButton : nextPageButton;
        setFocused(navigationTarget.active ? navigationTarget : searchField);
    }

    private Component filterLabel() {
        Component value = switch (sourceFilter) {
            case ALL -> Component.translatable("caustiq.browser.filter_all");
            case FOLDERS -> Component.translatable("caustiq.browser.filter_folders");
            case ZIP_ARCHIVES -> Component.translatable("caustiq.browser.filter_archives");
            case FAVORITES -> Component.translatable("caustiq.browser.filter_favorites",
                    CaustiqConfig.get().favoritePackCount());
            case SELECTED -> Component.translatable("caustiq.browser.filter_selected");
        };
        return Component.translatable("caustiq.browser.filter", value);
    }

    private Set<String> installedFavoriteKeys() {
        ShaderPackScanResult scan = CaustiqClient.scanResult();
        if (scan == null) return Set.of();
        return scan.packs().stream().map(ShaderPackDescriptor::favoriteKey)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    private void refreshMissingFavoriteKeys() {
        ShaderPackScanResult scan = CaustiqClient.scanResult();
        cachedFavoriteScan = scan;
        missingFavoriteKeys = scan == null ? Set.of()
                : ShaderPackFavorites.missing(CaustiqConfig.get().favoritePackKeys(), installedFavoriteKeys());
    }

    private Component cleanMissingFavoritesLabel() {
        return Component.translatable("caustiq.browser.clean_missing_favorites", missingFavoriteKeys.size());
    }

    private void updateCleanMissingFavoritesButton(ShaderPackRefreshStatus status) {
        if (CaustiqClient.scanResult() != cachedFavoriteScan) refreshMissingFavoriteKeys();
        cleanMissingFavoritesButton.setMessage(cleanMissingFavoritesLabel());
        cleanMissingFavoritesButton.active = cachedFavoriteScan != null
                && sourceFilter == ShaderPackBrowserModel.SourceFilter.FAVORITES
                && !status.isScanning() && !missingFavoriteKeys.isEmpty();
    }

    private void cleanMissingFavorites() {
        if (CaustiqClient.scanResult() == null || CaustiqClient.refreshStatus().isScanning()) {
            return;
        }
        ShaderPackFavorites.PruneResult result =
                CaustiqConfig.get().removeMissingFavoritePacks(installedFavoriteKeys());
        if (result.saveFailed()) {
            actionFeedback = Component.translatable("caustiq.browser.clean_missing_failed");
            actionFeedbackColor = 0xFFFF7777;
        } else if (result.removed() == 0) {
            actionFeedback = Component.translatable("caustiq.browser.clean_missing_none");
            actionFeedbackColor = 0xFFAAAAAA;
        } else {
            actionFeedback = Component.translatable("caustiq.browser.clean_missing_success", result.removed());
            actionFeedbackColor = 0xFF88DD88;
        }
        refreshMissingFavoriteKeys();
        if (filterButton != null) filterButton.setMessage(filterLabel());
        updateCleanMissingFavoritesButton(CaustiqClient.refreshStatus());
        rebuildResults();
        setFocused(cleanMissingFavoritesButton);
    }

    private Component favoriteLabel(ShaderPackDescriptor pack) {
        return Component.translatable(CaustiqConfig.get().isFavoritePack(pack.favoriteKey())
                ? "caustiq.browser.unfavorite" : "caustiq.browser.favorite");
    }

    private void toggleFavorite(ShaderPackDescriptor pack, Button button) {
        ShaderPackFavorites.ToggleResult result =
                CaustiqConfig.get().toggleFavoritePack(pack.favoriteKey());
        switch (result) {
            case ADDED -> {
                actionFeedback = Component.translatable("caustiq.browser.favorite_added");
                actionFeedbackColor = 0xFF88DD88;
            }
            case REMOVED -> {
                actionFeedback = Component.translatable("caustiq.browser.favorite_removed");
                actionFeedbackColor = 0xFF88DD88;
            }
            case LIMIT_REACHED -> {
                actionFeedback = Component.translatable("caustiq.browser.favorite_limit",
                        ShaderPackFavorites.MAX_FAVORITES);
                actionFeedbackColor = 0xFFFFAA00;
            }
            case SAVE_FAILED -> {
                actionFeedback = Component.translatable("caustiq.browser.favorite_save_failed");
                actionFeedbackColor = 0xFFFF7777;
            }
        }

        if (result == ShaderPackFavorites.ToggleResult.ADDED
                || result == ShaderPackFavorites.ToggleResult.REMOVED) {
            if (filterButton != null) filterButton.setMessage(filterLabel());
            if (sourceFilter == ShaderPackBrowserModel.SourceFilter.FAVORITES
                    && result == ShaderPackFavorites.ToggleResult.REMOVED) {
                rebuildResults();
                setFocused(searchField);
                return;
            }
            button.setMessage(favoriteLabel(pack));
        }
        setFocused(button);
    }

    private Component sortOrderLabel() {
        Component value = Component.translatable(switch (sortOrder) {
            case NAME -> "caustiq.browser.sort_name";
            case MOST_SHADERS -> "caustiq.browser.sort_shader_count";
            case LARGEST -> "caustiq.browser.sort_size";
        });
        return Component.translatable("caustiq.browser.sort_order", value);
    }

    private void select(ShaderPackDescriptor pack) {
        CaustiqConfig.get().selectPack(pack.id());
        ShaderRuntime.requestReload();
        if (parent instanceof CaustiqSettingsScreen settings) settings.refreshView();
        Minecraft.getInstance().setScreen(parent);
    }

    private void drawWrapped(GuiGraphics graphics, Component component, int y, int maxWidth, int color) {
        List<FormattedCharSequence> lines = font.split(component, maxWidth);
        for (int index = 0; index < lines.size(); index++) {
            graphics.drawCenteredString(font, lines.get(index), width / 2, y + index * 10, color);
        }
    }
}
