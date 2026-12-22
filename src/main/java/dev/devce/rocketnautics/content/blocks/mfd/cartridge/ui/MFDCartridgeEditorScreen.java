package dev.devce.rocketnautics.content.blocks.mfd.cartridge.ui;

import dev.devce.rocketnautics.client.ui.imgui.ImGuiManager;
import dev.devce.rocketnautics.content.blocks.mfd.cartridge.CartridgeManager;
import dev.devce.rocketnautics.content.blocks.mfd.cartridge.CartridgeManager.CartridgeMetadata;
import dev.devce.rocketnautics.lua.LuaSandbox;
import imgui.ImColor;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiInputTextFlags;
import imgui.flag.ImGuiTabBarFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;
import imgui.type.ImString;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaValue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.List;
import java.util.stream.Stream;

public class MFDCartridgeEditorScreen extends Screen {

    private static class OpenTab {
        final Path path;
        final ImString content;
        String lastSavedContent;
        boolean isDirty;
        int cachedLines;
        int cachedChars;

        OpenTab(Path path, String text) {
            this.path = path;
            this.content = new ImString(text, 250000);
            this.lastSavedContent = text;
            this.isDirty = false;
            recomputeCounts(text);
        }

        void recomputeCounts(String text) {
            int lines = 1;
            for (int i = 0; i < text.length(); i++) {
                if (text.charAt(i) == '\n') lines++;
            }
            this.cachedLines = lines;
            this.cachedChars = text.length();
        }

        String getFileName() {
            return path.getFileName().toString();
        }
    }

    private static class LogEntry {
        final String time;
        final String level;
        final String message;
        final int color;

        LogEntry(String time, String level, String message, int color) {
            this.time = time;
            this.level = level;
            this.message = message;
            this.color = color;
        }
    }

    private static final java.time.format.DateTimeFormatter TIME_FORMAT =
            java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final java.util.concurrent.ExecutorService IO_EXECUTOR =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "Cosmonautics-Cartridge-IO");
                t.setDaemon(true);
                return t;
            });

    private final String cartridgeId;
    private final Path cartridgeDir;
    private final java.util.Queue<Runnable> uiTasks = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private final java.util.Set<Path> pendingOpens = new java.util.HashSet<>();
    private volatile boolean screenClosed = false;
    private final ImBoolean tabKeepOpenScratch = new ImBoolean(true);

    private final List<OpenTab> openTabs = new ArrayList<>();
    private int activeTabIndex = 0;
    private final List<Path> cartridgeFiles = new ArrayList<>();

    private CartridgeMetadata metadata;
    private boolean metadataDirty = false;
    private final ImString metaTitle = new ImString(128);
    private final ImString metaAuthor = new ImString(128);
    private final ImString metaVersion = new ImString(64);
    private final ImString metaDescription = new ImString(2048);

    private final Deque<LogEntry> terminalLogs = new ArrayDeque<>();
    private final ImString replInput = new ImString(2048);
    private final ImString newFileNameInput = new ImString(128);
    private boolean openNewFileModal = false;
    private boolean newFileModalActive = false;
    private Path pendingDeletePath = null;
    private boolean openDeleteConfirmModal = false;
    private boolean deleteConfirmModalActive = false;
    private boolean closeDeleteConfirmModalRequested = false;
    private Globals cachedSyntaxGlobals = null;

    private long lastSavedNotificationTime = 0;
    private final ImBoolean autoScrollLogs = new ImBoolean(true);

    public MFDCartridgeEditorScreen(String cartridgeId) {
        super(Component.literal("MFD Cartridge Studio - " + cartridgeId));
        this.cartridgeId = (cartridgeId != null && !cartridgeId.isEmpty()) ? cartridgeId : "default";
        this.cartridgeDir = CartridgeManager.getCartridgeDir(this.cartridgeId);

        this.metadata = new CartridgeMetadata();
        this.metaTitle.set(this.cartridgeId);
        this.metaAuthor.set("Anonymous");
        this.metaVersion.set("1.0.0");
        this.metaDescription.set("");

        log("INFO", "Initialized MFD Cartridge Studio for [" + this.cartridgeId + "]", ImColor.rgb(100, 255, 140));
        log("INFO", "Location: " + cartridgeDir.toAbsolutePath(), ImColor.rgb(160, 160, 160));

        // Load metadata, file list, and initial script off the render thread
        IO_EXECUTOR.submit(() -> {
            CartridgeMetadata loadedMeta = CartridgeManager.getMetadata(this.cartridgeId);
            List<Path> found = scanFilesOffThread();
            Path initial = null;
            Path mainLua = cartridgeDir.resolve("main.lua");
            if (Files.exists(mainLua)) {
                initial = mainLua;
            } else if (!found.isEmpty()) {
                initial = found.get(0);
            }
            final Path toOpen = initial;
            enqueueUi(() -> {
                this.metadata = loadedMeta;
                this.metaTitle.set(loadedMeta.title != null ? loadedMeta.title : this.cartridgeId);
                this.metaAuthor.set(loadedMeta.author != null ? loadedMeta.author : "Anonymous");
                this.metaVersion.set(loadedMeta.version != null ? loadedMeta.version : "1.0.0");
                this.metaDescription.set(loadedMeta.description != null ? loadedMeta.description : "");
                this.cartridgeFiles.clear();
                this.cartridgeFiles.addAll(found);
                if (toOpen != null) {
                    openFileInTab(toOpen);
                }
            });
        });
    }

    private void enqueueUi(Runnable task) {
        if (!screenClosed) {
            uiTasks.add(task);
        }
    }

    private void drainUiTasks() {
        Runnable task;
        while ((task = uiTasks.poll()) != null) {
            task.run();
        }
    }

    private List<Path> scanFilesOffThread() {
        List<Path> result = new ArrayList<>();
        if (Files.exists(cartridgeDir)) {
            try (Stream<Path> stream = Files.walk(cartridgeDir, 3)) {
                stream.filter(Files::isRegularFile)
                      .filter(p -> !p.getFileName().toString().equals("metadata.json"))
                      .forEach(result::add);
            } catch (IOException e) {
                String msg = e.getMessage();
                enqueueUi(() -> log("ERROR", "Failed to refresh file list: " + msg, ImColor.rgb(255, 90, 90)));
            }
        }
        return result;
    }

    private void log(String level, String msg, int color) {
        String time = java.time.LocalTime.now().format(TIME_FORMAT);
        terminalLogs.addLast(new LogEntry(time, level, msg, color));
        while (terminalLogs.size() > 300) {
            terminalLogs.removeFirst();
        }
    }

    private void refreshFiles() {
        IO_EXECUTOR.submit(() -> {
            List<Path> found = scanFilesOffThread();
            enqueueUi(() -> {
                cartridgeFiles.clear();
                cartridgeFiles.addAll(found);
            });
        });
    }

    private void openFileInTab(Path path) {
        for (int i = 0; i < openTabs.size(); i++) {
            if (openTabs.get(i).path.equals(path)) {
                activeTabIndex = i;
                return;
            }
        }
        String lower = path.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        if (!lower.endsWith(".lua") && !lower.endsWith(".txt") && !lower.endsWith(".json") && !lower.endsWith(".md") && !lower.endsWith(".cfg")) {
            log("WARN", "Binary/unsupported file cannot be edited: " + path.getFileName(), ImColor.rgb(255, 200, 80));
            return;
        }
        if (!pendingOpens.add(path)) {
            return;
        }
        IO_EXECUTOR.submit(() -> {
            try {
                if (Files.exists(path)) {
                    long size = Files.size(path);
                    if (size > 240_000L) {
                        enqueueUi(() -> {
                            pendingOpens.remove(path);
                            log("WARN", "File too large to edit safely (" + (size / 1024) + " KB > 240 KB): " + path.getFileName(), ImColor.rgb(255, 200, 80));
                        });
                        return;
                    }
                }
                String content = Files.exists(path) ? Files.readString(path) : "";
                enqueueUi(() -> {
                    pendingOpens.remove(path);
                    for (int i = 0; i < openTabs.size(); i++) {
                        if (openTabs.get(i).path.equals(path)) {
                            activeTabIndex = i;
                            return;
                        }
                    }
                    OpenTab tab = new OpenTab(path, content);
                    openTabs.add(tab);
                    activeTabIndex = openTabs.size() - 1;
                    log("INFO", "Opened " + path.getFileName(), ImColor.rgb(120, 200, 255));
                });
            } catch (IOException e) {
                String msg = e.getMessage();
                enqueueUi(() -> {
                    pendingOpens.remove(path);
                    log("ERROR", "Failed to open " + path.getFileName() + ": " + msg, ImColor.rgb(255, 90, 90));
                });
            }
        });
    }

    private void saveTab(OpenTab tab) {
        if (tab == null) return;
        final Path path = tab.path;
        final String fileName = tab.getFileName();
        final String code = tab.content.get();
        IO_EXECUTOR.submit(() -> {
            try {
                if (path.getParent() != null) {
                    Files.createDirectories(path.getParent());
                }
                Files.writeString(path, code);
                enqueueUi(() -> {
                    tab.lastSavedContent = code;
                    if (code.equals(tab.content.get())) {
                        tab.isDirty = false;
                    }
                    lastSavedNotificationTime = System.currentTimeMillis();
                    log("INFO", "Saved " + fileName, ImColor.rgb(100, 255, 140));
                });
            } catch (IOException e) {
                String msg = e.getMessage();
                enqueueUi(() -> log("ERROR", "Failed to save " + fileName + ": " + msg, ImColor.rgb(255, 90, 90)));
            }
        });
    }

    private void saveCurrentTab() {
        if (activeTabIndex >= 0 && activeTabIndex < openTabs.size()) {
            saveTab(openTabs.get(activeTabIndex));
        }
    }

    private void saveAll() {
        for (OpenTab tab : openTabs) {
            if (tab.isDirty) {
                saveTab(tab);
            }
        }
        if (metadataDirty) {
            saveMetadataChanges();
        }
    }

    private void saveMetadataChanges() {
        final CartridgeMetadata snapshot = new CartridgeMetadata();
        snapshot.title = metaTitle.get().trim();
        snapshot.author = metaAuthor.get().trim();
        snapshot.version = metaVersion.get().trim();
        snapshot.description = metaDescription.get().trim();
        metadata.title = snapshot.title;
        metadata.author = snapshot.author;
        metadata.version = snapshot.version;
        metadata.description = snapshot.description;
        IO_EXECUTOR.submit(() -> {
            boolean ok = CartridgeManager.saveMetadata(cartridgeId, snapshot);
            enqueueUi(() -> {
                if (ok) {
                    metadataDirty = false;
                    lastSavedNotificationTime = System.currentTimeMillis();
                    log("INFO", "Updated cartridge metadata.", ImColor.rgb(100, 255, 140));
                } else {
                    log("ERROR", "Failed to save cartridge metadata to disk.", ImColor.rgb(255, 90, 90));
                }
            });
        });
    }

    private void createNewFile(String name) {
        String clean = name.trim();
        if (clean.isEmpty()) return;
        if (!clean.endsWith(".lua")) clean += ".lua";
        Path root = cartridgeDir.toAbsolutePath().normalize();
        Path target = root.resolve(clean).normalize();
        if (!target.startsWith(root)) {
            log("ERROR", "Invalid file path (outside cartridge folder): " + clean, ImColor.rgb(255, 90, 90));
            return;
        }
        final String finalClean = clean;
        IO_EXECUTOR.submit(() -> {
            if (Files.exists(target)) {
                enqueueUi(() -> {
                    log("WARN", "File already exists: " + finalClean, ImColor.rgb(255, 200, 80));
                    openFileInTab(target);
                });
                return;
            }
            try {
                if (target.getParent() != null) {
                    Files.createDirectories(target.getParent());
                }
                Files.writeString(target, """
                        function init()
                        end

                        function update()
                            clear(0x0C1018)
                        end
                        """);
                List<Path> found = scanFilesOffThread();
                enqueueUi(() -> {
                    cartridgeFiles.clear();
                    cartridgeFiles.addAll(found);
                    openFileInTab(target);
                    log("INFO", "Created new script: " + finalClean, ImColor.rgb(100, 255, 140));
                });
            } catch (IOException e) {
                String msg = e.getMessage();
                enqueueUi(() -> log("ERROR", "Failed to create file: " + msg, ImColor.rgb(255, 90, 90)));
            }
        });
    }

    private void deleteFile(Path path) {
        IO_EXECUTOR.submit(() -> {
            try {
                Files.deleteIfExists(path);
                List<Path> found = scanFilesOffThread();
                enqueueUi(() -> {
                    for (int i = openTabs.size() - 1; i >= 0; i--) {
                        if (openTabs.get(i).path.equals(path)) {
                            openTabs.remove(i);
                            if (i < activeTabIndex) {
                                activeTabIndex--;
                            }
                        }
                    }
                    if (activeTabIndex >= openTabs.size()) {
                        activeTabIndex = Math.max(0, openTabs.size() - 1);
                    }
                    cartridgeFiles.clear();
                    cartridgeFiles.addAll(found);
                    log("INFO", "Deleted file: " + path.getFileName(), ImColor.rgb(255, 150, 100));
                });
            } catch (IOException e) {
                String msg = e.getMessage();
                enqueueUi(() -> log("ERROR", "Failed to delete file: " + msg, ImColor.rgb(255, 90, 90)));
            }
        });
    }

    private void validateSyntax(OpenTab tab) {
        if (tab == null) return;
        try {
            if (cachedSyntaxGlobals == null) {
                cachedSyntaxGlobals = LuaSandbox.createSandboxedGlobals();
            }
            LuaSandbox.loadTextScript(cachedSyntaxGlobals, tab.content.get(), tab.getFileName());
            log("INFO", "[Syntax OK] " + tab.getFileName() + " compiled without errors.", ImColor.rgb(100, 255, 140));
        } catch (LuaError e) {
            log("ERROR", "[Syntax Error] " + tab.getFileName() + ": " + e.getMessage(), ImColor.rgb(255, 90, 90));
        } catch (Throwable t) {
            log("ERROR", "[Validation Error] " + (t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName()), ImColor.rgb(255, 90, 90));
        }
    }

    private void runRepl(String expr) {
        String clean = expr.trim();
        if (clean.isEmpty()) return;
        log("INPUT", "> " + clean, ImColor.rgb(200, 200, 200));
        try {
            Globals globals = LuaSandbox.createSandboxedGlobals();
            LuaValue chunk;
            try {
                chunk = LuaSandbox.loadTextScript(globals, "return " + clean, "repl");
            } catch (Exception ignored) {
                chunk = LuaSandbox.loadTextScript(globals, clean, "repl");
            }
            LuaSandbox.resetBudget(globals);
            LuaValue result = chunk.call();
            log("RESULT", "= " + (result.isnil() ? "nil" : result.tojstring()), ImColor.rgb(120, 220, 255));
        } catch (LuaError e) {
            log("ERROR", e.getMessage(), ImColor.rgb(255, 90, 90));
        } catch (Throwable t) {
            log("ERROR", t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName(), ImColor.rgb(255, 90, 90));
        }
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void renderMenuBackground(GuiGraphics guiGraphics) {
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        drainUiTasks();
        ImGuiManager.getInstance().renderScreen(this::renderStudio);
    }

    @Override
    public void removed() {
        screenClosed = true;
        uiTasks.clear();
        super.removed();
    }

    private void renderStudio() {
        ImGuiIO io = ImGui.getIO();
        ImGui.setNextWindowPos(0.0f, 0.0f, ImGuiCond.Always);
        ImGui.setNextWindowSize(io.getDisplaySizeX(), io.getDisplaySizeY(), ImGuiCond.Always);

        int flags = ImGuiWindowFlags.NoTitleBar | ImGuiWindowFlags.NoResize | ImGuiWindowFlags.NoMove
                | ImGuiWindowFlags.NoCollapse | ImGuiWindowFlags.MenuBar | ImGuiWindowFlags.NoBringToFrontOnFocus;

        try {
            if (ImGui.begin("MFDCartridgeStudioWindow", flags)) {
                renderMenuBar(io);

                float leftPanelWidth = Math.min(230.0f, Math.max(120.0f, io.getDisplaySizeX() * 0.25f));
                float totalHeight = ImGui.getContentRegionAvailY();

                ImGui.beginChild("FileExplorerPanel", leftPanelWidth, totalHeight, true);
                try {
                    renderFileExplorer();
                } finally {
                    ImGui.endChild();
                }

                ImGui.sameLine();

                ImGui.beginChild("CenterEditorArea", 0.0f, totalHeight, false);
                try {
                    renderMainWorkspace();
                } finally {
                    ImGui.endChild();
                }

                renderModals();
            }
        } finally {
            ImGui.end();
        }
    }

    private void renderMenuBar(ImGuiIO io) {
        if (ImGui.beginMenuBar()) {
            if (ImGui.beginMenu("File")) {
                if (ImGui.menuItem("Save Script", "Ctrl+S", false, !openTabs.isEmpty())) {
                    saveCurrentTab();
                }
                if (ImGui.menuItem("Save All", null, false, !openTabs.isEmpty())) {
                    saveAll();
                }
                ImGui.separator();
                if (ImGui.menuItem("New Lua Script...")) {
                    newFileNameInput.set("new_script.lua");
                    openNewFileModal = true;
                }
                ImGui.separator();
                if (ImGui.menuItem("Close Studio", "Esc")) {
                    this.onClose();
                }
                ImGui.endMenu();
            }

            if (ImGui.beginMenu("Project")) {
                if (ImGui.menuItem("Refresh Files")) {
                    refreshFiles();
                    log("INFO", "File list refreshed.", ImColor.rgb(180, 180, 180));
                }
                if (ImGui.menuItem("Open In File Explorer")) {
                    Util.getPlatform().openFile(cartridgeDir.toFile());
                }
                ImGui.endMenu();
            }

            if (ImGui.beginMenu("Lua")) {
                if (ImGui.menuItem("Check Syntax", "F5", false, !openTabs.isEmpty())) {
                    if (activeTabIndex >= 0 && activeTabIndex < openTabs.size()) {
                        validateSyntax(openTabs.get(activeTabIndex));
                    }
                }
                if (ImGui.menuItem("Clear Console Output")) {
                    terminalLogs.clear();
                }
                ImGui.endMenu();
            }

            if (System.currentTimeMillis() - lastSavedNotificationTime < 2500) {
                ImGui.sameLine(io.getDisplaySizeX() - 260.0f);
                ImGui.textColored(0.35f, 1.0f, 0.45f, 1.0f, "[SAVED TO DISK]");
            }

            ImGui.sameLine(io.getDisplaySizeX() - 150.0f);
            ImGui.textDisabled("Cartridge: " + cartridgeId);

            ImGui.endMenuBar();
        }
    }

    private void renderFileExplorer() {
        ImGui.textColored(0.4f, 0.85f, 1.0f, 1.0f, "PROJECT EXPLORER");
        ImGui.textDisabled(cartridgeId + "/");
        ImGui.separator();

        if (ImGui.button("+ New", 70.0f, 22.0f)) {
            newFileNameInput.set("script.lua");
            openNewFileModal = true;
        }
        ImGui.sameLine();
        if (ImGui.button("Refresh", 70.0f, 22.0f)) {
            refreshFiles();
        }
        ImGui.sameLine();
        if (ImGui.button("Dir", 60.0f, 22.0f)) {
            Util.getPlatform().openFile(cartridgeDir.toFile());
        }

        ImGui.spacing();
        ImGui.separator();
        ImGui.spacing();

        ImGui.beginChild("FilesListScroll", 0.0f, 0.0f, false);
        for (Path file : cartridgeFiles) {
            String fileName = file.getFileName().toString();
            String fullKey = file.toString();
            boolean isSelected = (!openTabs.isEmpty() && activeTabIndex >= 0
                    && activeTabIndex < openTabs.size() && openTabs.get(activeTabIndex).path.equals(file));

            if (ImGui.selectable(fileName + "##file_" + fullKey, isSelected)) {
                openFileInTab(file);
            }

            if (ImGui.beginPopupContextItem("file_ctx_" + fullKey)) {
                if (ImGui.menuItem("Open In Editor")) {
                    openFileInTab(file);
                }
                ImGui.separator();
                if (ImGui.menuItem("Delete File...")) {
                    pendingDeletePath = file;
                    openDeleteConfirmModal = true;
                }
                ImGui.endPopup();
            }
        }
        ImGui.endChild();
    }

    private void renderMainWorkspace() {
        if (ImGui.beginTabBar("WorkspaceTabBar", ImGuiTabBarFlags.None)) {

            if (ImGui.beginTabItem("Code Editor")) {
                renderCodeEditorView();
                ImGui.endTabItem();
            }

            if (ImGui.beginTabItem("Cartridge Properties")) {
                renderMetadataView();
                ImGui.endTabItem();
            }

            ImGui.endTabBar();
        }
    }

    private void renderCodeEditorView() {
        float totalHeight = ImGui.getContentRegionAvailY();
        float bottomConsoleHeight = Math.min(totalHeight * 0.45f, Math.max(100.0f, totalHeight * 0.32f));
        float editorHeight = Math.max(80.0f, totalHeight - bottomConsoleHeight - 12.0f);

        if (openTabs.isEmpty()) {
            ImGui.beginChild("EmptyEditorPlaceholder", 0.0f, editorHeight, true);
            ImGui.spacing();
            ImGui.textDisabled("No script open. Select a file from the explorer or click '+ New' to create one.");
            ImGui.endChild();
        } else {
            if (ImGui.beginTabBar("OpenTabsBar", ImGuiTabBarFlags.Reorderable | ImGuiTabBarFlags.AutoSelectNewTabs)) {
                for (int i = 0; i < openTabs.size(); i++) {
                    OpenTab tab = openTabs.get(i);
                    String label = tab.getFileName() + (tab.isDirty ? " *###tab_" : "###tab_") + tab.path.toString();
                    tabKeepOpenScratch.set(true);

                    if (ImGui.beginTabItem(label, tabKeepOpenScratch)) {
                        activeTabIndex = i;

                        ImGui.beginChild("EditorContainer", 0.0f, editorHeight - 34.0f, false);
                        int inputFlags = ImGuiInputTextFlags.AllowTabInput;
                        if (ImGui.inputTextMultiline("##source_code", tab.content, -1.0f, -1.0f, inputFlags)) {
                            String text = tab.content.get();
                            tab.isDirty = !text.equals(tab.lastSavedContent);
                            tab.recomputeCounts(text);
                        }
                        ImGui.endChild();

                        renderEditorStatusBar(tab);

                        ImGui.endTabItem();
                    }

                    if (!tabKeepOpenScratch.get()) {
                        if (tab.isDirty) {
                            saveTab(tab);
                        }
                        openTabs.remove(i);
                        if (i < activeTabIndex) {
                            activeTabIndex--;
                        } else if (activeTabIndex >= openTabs.size()) {
                            activeTabIndex = Math.max(0, openTabs.size() - 1);
                        }
                        break;
                    }
                }
                ImGui.endTabBar();
            }
        }

        ImGui.separator();
        ImGui.beginChild("BottomConsoleChild", 0.0f, 0.0f, true);
        renderConsolePanel();
        ImGui.endChild();
    }

    private void renderEditorStatusBar(OpenTab tab) {
        ImGui.separator();
        ImGui.textDisabled("Lines: " + tab.cachedLines + " | Chars: " + tab.cachedChars);
        ImGui.sameLine();
        if (tab.isDirty) {
            ImGui.textColored(1.0f, 0.7f, 0.2f, 1.0f, "[MODIFIED]");
        } else {
            ImGui.textColored(0.4f, 0.9f, 0.4f, 1.0f, "[CLEAN]");
        }

        ImGui.sameLine();
        if (ImGui.button("Check Syntax", 95.0f, 20.0f)) {
            validateSyntax(tab);
        }
        ImGui.sameLine();
        if (ImGui.button("Save (Ctrl+S)", 95.0f, 20.0f)) {
            saveTab(tab);
        }
    }

    private void renderConsolePanel() {
        if (ImGui.beginTabBar("ConsoleTabs", ImGuiTabBarFlags.None)) {

            if (ImGui.beginTabItem("Console Log")) {
                if (ImGui.button("Clear Output", 90.0f, 20.0f)) {
                    terminalLogs.clear();
                }
                ImGui.sameLine();
                ImGui.checkbox("Auto-scroll", autoScrollLogs);

                ImGui.separator();
                ImGui.beginChild("LogTextScrolling", 0.0f, 0.0f, false);
                for (LogEntry entry : terminalLogs) {
                    ImGui.textDisabled("[" + entry.time + "]");
                    ImGui.sameLine();
                    ImGui.textColored((entry.color >> 16 & 0xFF) / 255.0f,
                                      (entry.color >> 8 & 0xFF) / 255.0f,
                                      (entry.color & 0xFF) / 255.0f,
                                      1.0f,
                                      "[" + entry.level + "]");
                    ImGui.sameLine();
                    ImGui.textUnformatted(entry.message);
                }
                if (autoScrollLogs.get() && ImGui.getScrollY() >= ImGui.getScrollMaxY() - 20.0f) {
                    ImGui.setScrollHereY(1.0f);
                }
                ImGui.endChild();

                ImGui.endTabItem();
            }

            if (ImGui.beginTabItem("Lua REPL")) {
                ImGui.textDisabled("Execute test expressions directly in the sandboxed Lua environment:");

                boolean execute = false;
                ImGui.pushItemWidth(ImGui.getContentRegionAvailX() - 85.0f);
                if (ImGui.inputText("##repl_input", replInput, ImGuiInputTextFlags.EnterReturnsTrue)) {
                    execute = true;
                }
                ImGui.popItemWidth();

                ImGui.sameLine();
                if (ImGui.button("Execute", 75.0f, 22.0f)) {
                    execute = true;
                }

                if (execute) {
                    runRepl(replInput.get());
                    replInput.set("");
                }

                ImGui.separator();
                ImGui.beginChild("ReplOutputScroll", 0.0f, 0.0f, false);
                for (LogEntry entry : terminalLogs) {
                    if ("INPUT".equals(entry.level) || "RESULT".equals(entry.level) || "ERROR".equals(entry.level)) {
                        ImGui.textColored((entry.color >> 16 & 0xFF) / 255.0f,
                                          (entry.color >> 8 & 0xFF) / 255.0f,
                                          (entry.color & 0xFF) / 255.0f,
                                          1.0f,
                                          entry.message);
                    }
                }
                if (autoScrollLogs.get() && ImGui.getScrollY() >= ImGui.getScrollMaxY() - 20.0f) {
                    ImGui.setScrollHereY(1.0f);
                }
                ImGui.endChild();

                ImGui.endTabItem();
            }

            ImGui.endTabBar();
        }
    }

    private void renderMetadataView() {
        ImGui.spacing();
        ImGui.textColored(0.4f, 0.85f, 1.0f, 1.0f, "CARTRIDGE MANIFEST & CONFIGURATION");
        ImGui.textDisabled("Edit package properties stored in metadata.json:");
        ImGui.spacing();
        ImGui.separator();
        ImGui.spacing();

        ImGui.text("Package Title:");
        if (ImGui.inputText("##meta_title", metaTitle)) metadataDirty = true;

        ImGui.spacing();
        ImGui.text("Author:");
        if (ImGui.inputText("##meta_author", metaAuthor)) metadataDirty = true;

        ImGui.spacing();
        ImGui.text("Version:");
        if (ImGui.inputText("##meta_version", metaVersion)) metadataDirty = true;

        ImGui.spacing();
        ImGui.text("Description:");
        if (ImGui.inputTextMultiline("##meta_desc", metaDescription, -1.0f, 120.0f, 0)) metadataDirty = true;

        ImGui.spacing();
        ImGui.separator();
        ImGui.spacing();

        if (ImGui.button("Save Metadata Changes", 200.0f, 30.0f)) {
            saveMetadataChanges();
        }
    }

    private boolean closeNewFileModalRequested = false;

    private void renderModals() {
        if (openNewFileModal) {
            ImGui.openPopup("Create New Script##NewFileModal");
            openNewFileModal = false;
        }

        newFileModalActive = false;
        if (ImGui.beginPopupModal("Create New Script##NewFileModal", ImGuiWindowFlags.AlwaysAutoResize)) {
            newFileModalActive = true;
            if (closeNewFileModalRequested) {
                closeNewFileModalRequested = false;
                ImGui.closeCurrentPopup();
                ImGui.endPopup();
                return;
            }
            ImGui.text("Enter file name for new Lua script:");
            ImGui.spacing();

            boolean create = false;
            if (ImGui.inputText("##new_file_name", newFileNameInput, ImGuiInputTextFlags.EnterReturnsTrue)) {
                create = true;
            }

            ImGui.spacing();
            ImGui.separator();
            ImGui.spacing();

            if (ImGui.button("Create", 120.0f, 26.0f) || create) {
                createNewFile(newFileNameInput.get());
                ImGui.closeCurrentPopup();
            }
            ImGui.sameLine();
            if (ImGui.button("Cancel", 120.0f, 26.0f)) {
                ImGui.closeCurrentPopup();
            }

            ImGui.endPopup();
        }

        if (openDeleteConfirmModal && pendingDeletePath != null) {
            ImGui.openPopup("Confirm File Deletion##DeleteFileModal");
            openDeleteConfirmModal = false;
        }

        deleteConfirmModalActive = false;
        if (ImGui.beginPopupModal("Confirm File Deletion##DeleteFileModal", ImGuiWindowFlags.AlwaysAutoResize)) {
            deleteConfirmModalActive = true;
            if (closeDeleteConfirmModalRequested || pendingDeletePath == null) {
                closeDeleteConfirmModalRequested = false;
                pendingDeletePath = null;
                ImGui.closeCurrentPopup();
                ImGui.endPopup();
                return;
            }

            boolean hasUnsaved = false;
            for (OpenTab t : openTabs) {
                if (t.path.equals(pendingDeletePath) && t.isDirty) {
                    hasUnsaved = true;
                    break;
                }
            }

            ImGui.text("Permanently delete \"" + pendingDeletePath.getFileName() + "\"?");
            if (hasUnsaved) {
                ImGui.textColored(1.0f, 0.55f, 0.25f, 1.0f, "Warning: This file has unsaved changes!");
            }
            ImGui.spacing();
            ImGui.separator();
            ImGui.spacing();

            if (ImGui.button("Delete", 120.0f, 26.0f)) {
                Path toDelete = pendingDeletePath;
                pendingDeletePath = null;
                deleteFile(toDelete);
                ImGui.closeCurrentPopup();
            }
            ImGui.sameLine();
            if (ImGui.button("Cancel", 120.0f, 26.0f)) {
                pendingDeletePath = null;
                ImGui.closeCurrentPopup();
            }
            ImGui.endPopup();
        }
    }

    @Override
    public void onClose() {
        saveAll();
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getWindow() != null) {
            double[] xpos = new double[1];
            double[] ypos = new double[1];
            GLFW.glfwGetCursorPos(mc.getWindow().getWindow(), xpos, ypos);
            ImGuiManager.getInstance().onMouseMove(mc.getWindow().getWindow(), xpos[0], ypos[0]);
        }
        super.mouseMoved(mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getWindow() != null) {
            ImGuiManager.getInstance().onMouseClick(mc.getWindow().getWindow(), button, GLFW.GLFW_PRESS, 0);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getWindow() != null) {
            ImGuiManager.getInstance().onMouseClick(mc.getWindow().getWindow(), button, GLFW.GLFW_RELEASE, 0);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        ImGuiManager.getInstance().onMouseScroll(scrollX, scrollY);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (deleteConfirmModalActive) {
                closeDeleteConfirmModalRequested = true;
            } else if (newFileModalActive) {
                closeNewFileModalRequested = true;
            } else {
                this.onClose();
            }
            return true;
        }

        boolean ctrl = (modifiers & GLFW.GLFW_MOD_CONTROL) != 0 || hasControlDown();
        if (ctrl && keyCode == GLFW.GLFW_KEY_S) {
            saveCurrentTab();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_F5) {
            if (activeTabIndex >= 0 && activeTabIndex < openTabs.size()) {
                validateSyntax(openTabs.get(activeTabIndex));
            }
            return true;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.getWindow() != null) {
            ImGuiManager.getInstance().onKey(mc.getWindow().getWindow(), keyCode, scanCode, GLFW.GLFW_PRESS, modifiers);
        }
        return true;
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getWindow() != null) {
            ImGuiManager.getInstance().onKey(mc.getWindow().getWindow(), keyCode, scanCode, GLFW.GLFW_RELEASE, modifiers);
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getWindow() != null) {
            ImGuiManager.getInstance().onChar(mc.getWindow().getWindow(), codePoint);
        }
        return true;
    }
}
