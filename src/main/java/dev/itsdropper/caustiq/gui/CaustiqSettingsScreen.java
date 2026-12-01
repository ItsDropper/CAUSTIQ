package dev.itsdropper.caustiq.gui;

import dev.itsdropper.caustiq.CaustiqClient;
import dev.itsdropper.caustiq.CaustiqConfig;
import dev.itsdropper.caustiq.CompileBudget;
import dev.itsdropper.caustiq.diagnostics.CaustiqDiagnostics;
import dev.itsdropper.caustiq.shaderpack.ShaderPackDescriptor;
import dev.itsdropper.caustiq.shaderpack.ShaderPackIssue;
import dev.itsdropper.caustiq.shaderpack.ShaderPackMetadata;
import dev.itsdropper.caustiq.shaderpack.ShaderPackMetadataLoader;
import dev.itsdropper.caustiq.shaderpack.ShaderPackOptionRange;
import dev.itsdropper.caustiq.shaderpack.ShaderPackRefreshStatus;
import dev.itsdropper.caustiq.shaderpack.ShaderPackScanResult;
import dev.itsdropper.caustiq.shaderpack.ShaderRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Renderer-independent shader-pack selection and option screen. */
public final class CaustiqSettingsScreen extends Screen {
    private static final int PAGE_SIZE = 5;
    private final Screen parent;
    private int optionPage;
    private String metadataCachePackId;
    private ShaderPackScanResult metadataScanResult;
    private ShaderPackMetadata metadataCache;
    private MetadataState metadataState = MetadataState.IDLE;
    private String metadataFailureMessage = "";
    private long metadataRequest;
    private Button refreshButton;
    private String focusOptionAfterReset;
    private GuiEventListener optionFocusTarget;

    private enum MetadataState {
        IDLE,
        LOADING,
        LOADED,
        FAILED
    }

    public CaustiqSettingsScreen(Screen parent) {
        super(Component.translatable("caustiq.settings.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        clearWidgets();
        optionFocusTarget = null;
        CaustiqConfig config = CaustiqConfig.get();
        ShaderPackScanResult scan = CaustiqClient.scanResult();
        addRenderableWidget(Button.builder(enabledLabel(config.enabled()), button -> {
            config.setEnabled(!config.enabled());
            ShaderRuntime.requestReload();
            init();
        }).bounds(width / 2 - 155, 42, 150, 20).build());

        List<ShaderPackDescriptor> packs = scan == null ? List.of() : scan.packs();
        ShaderPackDescriptor selected = packs.stream()
                .filter(pack -> pack.id().equals(config.selectedPackId()))
                .findFirst().orElse(null);
        if (selected == null) clearMetadata();
        else ensureMetadataLoaded(selected, scan);

        addRenderableWidget(Button.builder(Component.translatable("caustiq.settings.browse_packs", packs.size()),
                button -> Minecraft.getInstance().setScreen(new ShaderPackBrowserScreen(this)))
                .bounds(width / 2 + 5, 42, 150, 20).build());

        ShaderPackRefreshStatus refreshStatus = CaustiqClient.refreshStatus();
        refreshButton = Button.builder(Component.translatable("caustiq.settings.refresh_short"),
                button -> CaustiqClient.toggleShaderPackScan())
                .bounds(width / 2 - 155, 68, 100, 20).build();
        ShaderPackScanProgressView.updateButton(refreshButton, refreshStatus,
                "caustiq.settings.refresh_short", "caustiq.settings.retry_scan");
        addRenderableWidget(refreshButton);
        addRenderableWidget(Button.builder(Component.translatable("caustiq.settings.copy_diagnostics_short"),
                button -> {
                    Minecraft.getInstance().keyboardHandler.setClipboard(CaustiqDiagnostics.createReport());
                    button.setMessage(Component.translatable("caustiq.settings.diagnostics_copied"));
                }).bounds(width / 2 - 50, 68, 100, 20).build());
        addRenderableWidget(Button.builder(compileBudgetLabel(config.compileBudget()), button -> {
            int nextBudget = CompileBudget.next(config.compileBudget());
            config.setCompileBudget(nextBudget);
            button.setMessage(compileBudgetLabel(nextBudget));
        }).bounds(width / 2 + 55, 68, 100, 20).build());
        int actionButtonWidth = Math.max(70, Math.min(100, (width - 30) / 3));
        int actionGap = 5;
        int actionLeft = Math.max(4, (width - (actionButtonWidth * 3 + actionGap * 2)) / 2);
        addRenderableWidget(Button.builder(Component.translatable("caustiq.settings.scan_details",
                scan == null ? 0 : scan.issues().size()), button ->
                Minecraft.getInstance().setScreen(new ShaderPackDiagnosticsScreen(this)))
                .bounds(actionLeft, 164, actionButtonWidth, 20).build());
        Button inspectPack = Button.builder(Component.translatable("caustiq.settings.inspect_pack"), button ->
                Minecraft.getInstance().setScreen(new ShaderPackInspectorScreen(this, selected)))
                .bounds(actionLeft + actionButtonWidth + actionGap, 164, actionButtonWidth, 20).build();
        inspectPack.active = selected != null;
        addRenderableWidget(inspectPack);
        addRenderableWidget(Button.builder(Component.translatable("caustiq.settings.runtime_status"), button ->
                Minecraft.getInstance().setScreen(new ShaderRuntimeStatusScreen(this)))
                .bounds(actionLeft + (actionButtonWidth + actionGap) * 2, 164, actionButtonWidth, 20).build());

        if (selected != null) {
            if (metadataState == MetadataState.FAILED) {
                addRenderableWidget(Button.builder(Component.translatable("caustiq.settings.retry_pack_options"),
                        button -> retryMetadata(selected, scan))
                        .bounds(width / 2 - 75, height - 56, 150, 20).build());
            } else if (metadataState == MetadataState.LOADED) {
                addOptionButtons(selected, metadataCache, config);
            }
        }

        addRenderableWidget(Button.builder(Component.translatable("gui.done"),
                button -> Minecraft.getInstance().setScreen(parent))
                .bounds(width / 2 - 100, height - 28, 200, 20).build());
        if (focusOptionAfterReset != null) {
            if (optionFocusTarget != null) setFocused(optionFocusTarget);
            focusOptionAfterReset = null;
            optionFocusTarget = null;
        }
    }

    public void refreshView() { init(); }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        ShaderPackScanResult scan = CaustiqClient.scanResult();
        List<ShaderPackDescriptor> packs = scan == null ? List.of() : scan.packs();
        ShaderPackDescriptor selected = packs.stream()
                .filter(pack -> pack.id().equals(CaustiqConfig.get().selectedPackId()))
                .findFirst().orElse(null);
        ShaderPackRefreshStatus status = CaustiqClient.refreshStatus();
        Component packName = selected == null
                ? Component.translatable(packs.isEmpty()
                        ? status.isScanning() ? "caustiq.settings.scan_startup" : "caustiq.settings.no_packs"
                        : "caustiq.settings.select_pack")
                : Component.literal(selected.displayName());
        graphics.drawCenteredString(font, packName, width / 2, 108, 0xFFFFFFFF);
        if (selected != null) {
            graphics.drawCenteredString(font, Component.translatable("caustiq.settings.pack_summary",
                    sourceTypeLabel(selected), selected.shaderFileCount()),
                    width / 2, 120, 0xFFCCCCCC);
            graphics.drawCenteredString(font, Component.translatable("caustiq.settings.pack_detail",
                    selected.pipelineEntryPointCount(), formatSize(selected.declaredUncompressedBytes())),
                    width / 2, 132, 0xFFAAAAAA);
            graphics.drawCenteredString(font, Component.translatable("caustiq.settings.structural_only"),
                    width / 2, 144, 0xFF888888);
            Component metadataSummary = switch (metadataState) {
                case LOADING, IDLE -> Component.translatable("caustiq.settings.pack_options_loading");
                case LOADED -> Component.translatable("caustiq.settings.pack_options_count",
                        Integer.toString(metadataCache.options().size()));
                case FAILED -> Component.translatable("caustiq.settings.pack_options_unavailable");
            };
            graphics.drawCenteredString(font, metadataSummary, width / 2, 156, 0xFFAAAAAA);
            if (metadataState == MetadataState.LOADED
                    && metadataCache.options().stream().anyMatch(ShaderPackMetadata.Option::slider)) {
                graphics.drawCenteredString(font, Component.translatable("caustiq.settings.options_hint"),
                        width / 2, 176, 0xFF888888);
            }
        } else {
            graphics.drawCenteredString(font, Component.translatable(
                            scan == null && status.isScanning()
                                    ? "caustiq.settings.scan_startup_hint" : "caustiq.settings.no_selection"),
                    width / 2, 198, 0xFFAAAAAA);
        }
        if (selected != null) {
            if (metadataState == MetadataState.FAILED) {
                drawCenteredWrapped(graphics,
                        Component.translatable("caustiq.settings.pack_options_load_failed", metadataFailureMessage),
                        190, width - 32, 0xFFFF7777);
            } else if (metadataState == MetadataState.LOADED && metadataCache.options().isEmpty()) {
                graphics.drawCenteredString(font, Component.translatable("caustiq.settings.no_options"),
                        width / 2, 198, 0xFFAAAAAA);
            }
        }

        ShaderPackScanProgressView.updateButton(refreshButton, status,
                "caustiq.settings.refresh_short", "caustiq.settings.retry_scan");
        Component message = refreshStatusMessage(status);
        if (message != null) {
            int color = switch (status.state()) {
                case STARTUP_SCANNING, SCANNING, CANCELLING -> 0xFFFFAA00;
                case COMPLETE -> 0xFF55FF55;
                case CANCELLED, IDLE -> 0xFFAAAAAA;
                case FAILED -> 0xFFFF5555;
            };
            if (status.isScanning()) {
                drawCenteredWrapped(graphics, message, 92, width - 32, color);
                ShaderPackScanProgressView.drawBar(graphics, width / 2 - 100, 103, 200, status);
            } else {
                graphics.drawCenteredString(font, message, width / 2, 92, color);
            }
        }
    }

    private void drawCenteredWrapped(
            GuiGraphics graphics,
            Component message,
            int startY,
            int maxWidth,
            int color
    ) {
        int y = startY;
        for (var line : font.split(message, maxWidth)) {
            graphics.drawCenteredString(font, line, width / 2, y, color);
            y += 10;
        }
    }

    private static Component compileBudgetLabel(int budget) {
        return Component.translatable("caustiq.settings.compile_budget_short", budget);
    }

    private static Component refreshStatusMessage(ShaderPackRefreshStatus status) {
        return switch (status.state()) {
            case IDLE -> null;
            case STARTUP_SCANNING, SCANNING, CANCELLING -> ShaderPackScanProgressView.message(status, false);
            case COMPLETE -> Component.translatable("caustiq.settings.scan_complete",
                    status.packCount(), status.rejectedCandidateCount());
            case CANCELLED -> Component.translatable("caustiq.scan.cancelled");
            case FAILED -> Component.translatable("caustiq.settings.scan_failed");
        };
    }

    private static Component sourceTypeLabel(ShaderPackDescriptor pack) {
        return Component.translatable(pack.sourceType() == dev.itsdropper.caustiq.shaderpack.ShaderPackSourceType.DIRECTORY
                ? "caustiq.settings.pack_source_directory" : "caustiq.settings.pack_source_archive");
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024L * 1024) return String.format(java.util.Locale.ROOT, "%.1f KiB", bytes / 1024.0);
        return String.format(java.util.Locale.ROOT, "%.1f MiB", bytes / (1024.0 * 1024.0));
    }

    private void addOptionButtons(
            ShaderPackDescriptor pack,
            ShaderPackMetadata metadata,
            CaustiqConfig config
    ) {
        if (metadata.options().isEmpty()) return;
        int pageSize = optionPageSize();
        int pages = (metadata.options().size() + pageSize - 1) / pageSize;
        int start = optionPage * pageSize;
        if (start >= metadata.options().size()) {
            optionPage = 0;
            start = 0;
        }
        int end = Math.min(start + pageSize, metadata.options().size());
        ShaderPackOptionRowLayout rowLayout = ShaderPackOptionRowLayout.forScreenWidth(width);
        int y = 190;
        boolean normalizedOptions = false;
        for (ShaderPackMetadata.Option option : metadata.options().subList(start, end)) {
            if (option.values().isEmpty()) {
                CaustiqClient.LOGGER.warn("Ignoring shader option '{}' in pack '{}': it has no allowed values.",
                        option.name(), pack.displayName());
                continue;
            }

            String configuredValue = config.option(pack.id(), option.name(), option.defaultValue());
            int selectedIndex = ShaderPackOptionRange.indexForValue(
                    option.values(), configuredValue, option.defaultValue());
            String value = option.values().get(selectedIndex);
            if (!value.equals(configuredValue)) {
                config.setOption(pack.id(), option.name(), value);
                normalizedOptions = true;
            }

            GuiEventListener optionControl;
            if (option.slider() && option.values().size() > 1) {
                ShaderPackOptionSlider slider = new ShaderPackOptionSlider(
                        rowLayout.controlX(), y, rowLayout.controlWidth(), 20,
                        option.label(), option.values(), selectedIndex,
                        nextIndex -> {
                            String nextValue = option.values().get(nextIndex);
                            if (nextValue.equals(config.option(pack.id(), option.name(), option.defaultValue()))) {
                                return;
                            }
                            config.setOption(pack.id(), option.name(), nextValue);
                            ShaderRuntime.requestReload();
                        });
                addRenderableWidget(slider);
                optionControl = slider;
            } else {
                int currentIndex = selectedIndex;
                Button optionButton = Button.builder(Component.literal(option.label() + ": " + value), button -> {
                    int nextIndex = (currentIndex + 1) % option.values().size();
                    config.setOption(pack.id(), option.name(), option.values().get(nextIndex));
                    ShaderRuntime.requestReload();
                    init();
                }).bounds(rowLayout.controlX(), y, rowLayout.controlWidth(), 20).build();
                optionButton.active = option.values().size() > 1;
                addRenderableWidget(optionButton);
                optionControl = optionButton;
            }
            if (option.name().equals(focusOptionAfterReset) && option.values().size() > 1) {
                optionFocusTarget = optionControl;
            }

            Button resetButton = Button.builder(Component.translatable("caustiq.settings.reset_option"), button -> {
                if (!config.resetOption(pack.id(), option.name())) {
                    button.setMessage(Component.translatable("caustiq.settings.reset_option_failed"));
                    return;
                }
                ShaderRuntime.requestReload();
                focusOptionAfterReset = option.name();
                init();
            }).bounds(rowLayout.resetX(), y, rowLayout.resetWidth(), 20).build();
            resetButton.active = config.hasOptionOverride(pack.id(), option.name());
            addRenderableWidget(resetButton);
            y += 24;
        }
        if (normalizedOptions) ShaderRuntime.requestReload();
        if (pages > 1) {
            addRenderableWidget(Button.builder(Component.translatable("caustiq.settings.options_page", optionPage + 1, pages),
                    button -> {
                        optionPage = (optionPage + 1) % pages;
                        init();
                    }).bounds(rowLayout.left(), height - 56, rowLayout.rowWidth(), 20).build());
        }
    }

    private int optionPageSize() {
        return Math.max(1, Math.min(PAGE_SIZE, (height - 242) / 24));
    }

    private void ensureMetadataLoaded(ShaderPackDescriptor pack, ShaderPackScanResult scan) {
        if (metadataState != MetadataState.IDLE
                && pack.id().equals(metadataCachePackId)
                && metadataScanResult == scan) {
            return;
        }

        long request = ++metadataRequest;
        metadataCachePackId = pack.id();
        metadataScanResult = scan;
        metadataCache = null;
        metadataFailureMessage = "";
        metadataState = MetadataState.LOADING;
        optionPage = 0;

        CompletableFuture.supplyAsync(() -> {
            try {
                return ShaderPackMetadataLoader.load(pack);
            } catch (IOException | IllegalArgumentException exception) {
                throw new CompletionException(exception);
            }
        }).whenComplete((metadata, failure) -> Minecraft.getInstance().execute(() -> {
            if (request != metadataRequest
                    || !pack.id().equals(metadataCachePackId)
                    || metadataScanResult != scan) {
                return;
            }

            if (failure == null) {
                metadataCache = metadata;
                metadataState = MetadataState.LOADED;
            } else {
                metadataFailureMessage = summarizeFailure(failure);
                metadataState = MetadataState.FAILED;
                CaustiqClient.LOGGER.warn("Unable to read options for shader pack '{}': {}",
                        pack.displayName(), metadataFailureMessage);
            }

            if (Minecraft.getInstance().screen == this) {
                init();
            }
        }));
    }

    private void retryMetadata(ShaderPackDescriptor pack, ShaderPackScanResult scan) {
        metadataState = MetadataState.IDLE;
        metadataCachePackId = null;
        ensureMetadataLoaded(pack, scan);
        init();
    }

    private void clearMetadata() {
        metadataRequest++;
        metadataCachePackId = null;
        metadataScanResult = null;
        metadataCache = null;
        metadataFailureMessage = "";
        metadataState = MetadataState.IDLE;
    }

    private static String summarizeFailure(Throwable failure) {
        Throwable cause = failure;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        String message = cause.getMessage();
        return ShaderPackIssue.sanitizeDisplayText(
                message == null || message.isBlank() ? cause.getClass().getSimpleName() : message);
    }

    private static Component enabledLabel(boolean enabled) {
        return Component.translatable(enabled ? "caustiq.settings.enabled" : "caustiq.settings.disabled");
    }
}
