package com.lincstoel.sablesailing.client;

import com.lincstoel.sablesailing.statue.FigurePose;
import com.lincstoel.sablesailing.statue.FigureRig;
import com.lincstoel.sablesailing.statue.SavedPose;
import com.lincstoel.sablesailing.statue.SavedPosePayloads;
import com.lincstoel.sablesailing.statue.SavedPoses;
import com.lincstoel.sablesailing.statue.StatueBlockEntity;
import com.lincstoel.sablesailing.statue.StatueModel;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import org.lwjgl.glfw.GLFW;

/**
 * The Saved Poses drawer beside the posing screen's view: the poses saved in this world for the statue's model, as
 * cards to click to put a pose on the figure, with a search above and a button below to save the pose being worked on
 * under a name. On a server a box shows other players' poses too. Holding the delete key turns the pictures of the
 * poses the player may delete into bins that delete them; a pose just deleted can be put back for a few seconds, and an
 * operator is asked first before deleting another player's.
 */
final class SavedPosesDrawer {
    /** How wide it is open, the tab's gutter included. */
    static final int WIDTH = 140;
    /** How far the tab stands out past the panel while the drawer is closed. */
    static final int TAB_WIDTH = 12;
    private static final int TAB_HEIGHT = 44;
    private static final int INSET = 5;
    private static final int CARD_HEIGHT = 28;
    /** A card and the gap below it. */
    private static final int CARD_PITCH = 30;
    private static final int SEARCH_HEIGHT = 16;
    private static final int UNDO_HEIGHT = 18;
    /** How long the screen offers to undo a delete; the server allows longer, for an Undo clicked at the last moment. */
    private static final long UNDO_SHOWN_MILLIS = 6_000;
    /** How often the list is asked for again while the drawer is open, for poses other players save and delete. */
    private static final int REFRESH_TICKS = 200;
    /** How soon after the naming box closes a second Escape is taken as a repeat, not a wish to leave the screen. */
    private static final long ESCAPE_REPEAT_MILLIS = 300;
    /** Seen nearly from the front, so that arms and legs stand clear of the body in a small picture. */
    private static final float PICTURE_YAW = 196;
    private static final float PICTURE_PITCH = -12;

    private static final int PANEL_COLOR = 0xF0202226;
    private static final int EDGE_COLOR = 0xFF4A4D55;
    private static final int WELL_COLOR = 0xFF17181B;
    private static final int WELL_EDGE_COLOR = 0xFF101114;
    private static final int CARD_COLOR = 0xFF2C2E34;
    private static final int CARD_HOVER_COLOR = 0xFF3A3D45;
    /** Behind a dark figure, such as stone, so that it shows as a silhouette; and behind a light one, such as quartz. */
    private static final int LIGHT_PICTURE_COLOR = 0xFFB8C4D0;
    private static final int DARK_PICTURE_COLOR = 0xFF33363D;
    private static final int NAME_COLOR = 0xFFFFFFFF;
    private static final int OWNER_COLOR = 0xFFB4B8C0;
    private static final int CARD_HOVER_EDGE_COLOR = 0xFF80848E;
    private static final int USED_COLOR = 0xFFFFA733;
    private static final int TRASH_COLOR = 0xFF6E2222;
    private static final int TRASH_HOVER_COLOR = 0xFFA83030;
    private static final int TRASH_ICON_COLOR = 0xFFF4DCDC;
    private static final int ERROR_COLOR = 0xFFFF6B6B;
    private static final int WARNING_COLOR = 0xFFFFC857;
    private static final int ICON_COLOR = 0xFFE0E2E6;

    private static final Component TITLE = Component.translatable("sable_sailing.saved_poses");
    private static final Component SEARCH = Component.translatable("sable_sailing.saved_poses.search");
    private static final Component OTHERS = Component.translatable("sable_sailing.saved_poses.others");
    private static final Component OTHERS_TIP = Component.translatable("sable_sailing.saved_poses.others.tip");
    private static final Component SAVE = Component.translatable("sable_sailing.saved_poses.save");
    private static final Component NAME = Component.translatable("sable_sailing.saved_poses.name");
    private static final Component NAME_HINT = Component.translatable("sable_sailing.saved_poses.name.hint",
            SavedPose.MAX_NAME_LENGTH);
    private static final Component CANCEL = Component.translatable("gui.cancel");
    private static final Component CONFIRM = Component.translatable("sable_sailing.saved_poses.confirm");
    private static final Component BACK = Component.translatable("gui.back");
    private static final Component REPLACE = Component.translatable("sable_sailing.saved_poses.replace");
    private static final Component DELETE = Component.translatable("sable_sailing.saved_poses.delete");
    private static final Component SAVED_LABEL = Component.translatable("sable_sailing.saved_poses.replace.saved");
    private static final Component NEW_LABEL = Component.translatable("sable_sailing.saved_poses.replace.new");
    private static final Component SAVING = Component.translatable("sable_sailing.saved_poses.saving");
    private static final Component LOADING = Component.translatable("sable_sailing.saved_poses.loading");
    private static final Component UNDO = Component.translatable("sable_sailing.saved_poses.undo");
    private static final Component NO_CONTACT = Component.translatable("sable_sailing.statue.no_contact");

    /** Kept between openings of the screen while the game runs, as a player would expect a drawer to stay put. */
    private static boolean open;
    private static boolean showOthers;
    private static String search = "";
    private static double scroll;

    /** For the client harness, which plays alone: acts as if on a server, where others' poses can be hidden. */
    static boolean onServerForTests;
    /** For the client harness, whose player hosts the world and so is always an operator: acts as if it weren't. */
    static boolean notOperatorForTests;

    private final StatueScreen screen;
    private final Minecraft minecraft = Minecraft.getInstance();
    /** All the poses saved for the model, or null until the server says. */
    @Nullable
    private List<SavedPosePayloads.Entry> entries;
    /** A pose just saved or put back, to pick out when the list comes back with it. */
    @Nullable
    private String justSaved;
    private int ticks;

    /** A pose just deleted, which can be put back until {@link #UNDO_SHOWN_MILLIS} after. */
    private record Undoable(String key, String name, long since) {
    }

    @Nullable
    private Undoable undoable;
    private long promptClosedAt;

    private int left;
    private int top;
    private int height;
    private int contentLeft;
    private int contentWidth;

    private DrawerTab tab;
    @Nullable
    private EditBox searchBox;
    @Nullable
    private PoseList list;
    @Nullable
    private Button saveButton;
    @Nullable
    private UndoBar undoBar;
    @Nullable
    private Component saveWhy;
    /** The card whose picture the mouse is over this frame, for the larger view in a tooltip. */
    @Nullable
    private Card hoveredPicture;

    @Nullable
    private Prompt prompt;

    SavedPosesDrawer(StatueScreen screen) {
        this.screen = screen;
    }

    /** Asks the server for the poses saved for a model. */
    void request(StatueModel model) {
        PacketDistributor.sendToServer(new SavedPosePayloads.Request(model));
    }

    AbstractButton tab() {
        return tab;
    }

    static boolean isOpen() {
        return open;
    }

    /** Lays out the drawer beside the panel, whose right edge it shares, and adds its widgets to the screen. */
    void init(int panelRight, int panelTop, int panelHeight, int viewY, int buttonY) {
        left = panelRight - 1;
        top = panelTop;
        height = panelHeight;
        contentLeft = left + TAB_WIDTH + INSET;
        contentWidth = WIDTH - TAB_WIDTH - 2 * INSET;
        Font font = minecraft.font;

        tab = screen.addDrawerWidget(new DrawerTab(left, viewY));
        searchBox = null;
        list = null;
        saveButton = null;
        undoBar = null;
        if (open) {
            searchBox = new EditBox(font, contentLeft, viewY, contentWidth, SEARCH_HEIGHT, SEARCH);
            searchBox.setHint(SEARCH.copy().withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            searchBox.setMaxLength(48);
            searchBox.setValue(search);
            searchBox.setResponder(text -> {
                search = text;
                refill();
                list.setScrollAmount(0);
            });
            screen.addDrawerWidget(searchBox);
            int listTop = viewY + SEARCH_HEIGHT + 3;
            if (isOnServer()) {
                Checkbox others = Checkbox.builder(OTHERS, font).pos(contentLeft, listTop).selected(showOthers)
                        .maxWidth(contentWidth).tooltip(Tooltip.create(OTHERS_TIP)).onValueChange((box, value) -> {
                            showOthers = value;
                            refill();
                            list.setScrollAmount(0);
                        }).build();
                screen.addDrawerWidget(others);
                listTop += others.getHeight() + 3;
            }
            int listBottom = buttonY - 5;
            // Before the list, to be clicked first where it lies over the list's foot; drawn after it, on top.
            undoBar = screen.addDrawerChild(new UndoBar(contentLeft, listBottom - UNDO_HEIGHT, contentWidth));
            list = screen.addDrawerWidget(new PoseList(contentWidth, listBottom - listTop, listTop));
            list.setX(contentLeft);
            refill();
            list.setScrollAmount(scroll);
            saveButton = screen.addDrawerWidget(Button.builder(SAVE, button -> openPrompt())
                    .bounds(contentLeft, buttonY, contentWidth, 20).build());
            saveWhy = null;
            updateSaveButton();
        }
        if (prompt != null) {
            prompt = new Prompt(prompt);
        }
    }

    /** Whether others can be saving poses here too: on a server, or a world opened to LAN. */
    private boolean isOnServer() {
        return onServerForTests || !minecraft.hasSingleplayerServer() || minecraft.getSingleplayerServer().isPublished();
    }

    private void toggle() {
        open = !open;
        if (open) {
            request(screen.workingPose().model());
        }
        screen.rebuildDrawer();
    }

    /** Asks for the list again now and then while the drawer is open, for what other players save and delete. */
    void tick() {
        if (open && ++ticks % REFRESH_TICKS == 0) {
            request(screen.workingPose().model());
        }
    }

    // --- The list ---

    /** The poses to show: this player's, or everyone's when they ask, that match the search. */
    private List<SavedPosePayloads.Entry> shown() {
        List<SavedPosePayloads.Entry> shown = new ArrayList<>();
        if (entries == null) {
            return shown;
        }
        String needle = search.strip().toLowerCase(Locale.ROOT);
        boolean everyone = showOthers || !isOnServer();
        for (SavedPosePayloads.Entry entry : entries) {
            if (!everyone && !entry.mine()) {
                continue;
            }
            if (!needle.isEmpty() && !entry.name().toLowerCase(Locale.ROOT).contains(needle)
                    && !entry.owner().toLowerCase(Locale.ROOT).contains(needle)) {
                continue;
            }
            shown.add(entry);
        }
        return shown;
    }

    private void refill() {
        if (list == null) {
            return;
        }
        Card selected = list.getSelected();
        Card stillSelected = null;
        List<Card> cards = new ArrayList<>();
        for (SavedPosePayloads.Entry entry : shown()) {
            Card card = new Card(entry);
            cards.add(card);
            if (selected != null && selected.entry.key().equals(entry.key())) {
                stillSelected = card;
            }
        }
        list.setCards(cards);
        list.setSelected(stillSelected);
    }

    void receive(SavedPosePayloads.Listing listing) {
        if (listing.model() != screen.workingPose().model()) {
            return;
        }
        entries = listing.entries();
        if (list != null) {
            double kept = list.getScrollAmount();
            refill();
            list.setScrollAmount(kept);
        }
        if (justSaved != null && list != null) {
            showSaved(justSaved);
        }
        justSaved = null;
        updateSaveButton();
    }

    /** Scrolls to and picks out a pose just saved, clearing a search that would hide it. */
    private void showSaved(String key) {
        Card card = list.find(key);
        if (card == null && !search.isEmpty() && searchBox != null) {
            searchBox.setValue("");
            card = list.find(key);
        }
        if (card != null) {
            list.setSelected(card);
            list.show(card);
        }
    }

    void receive(SavedPosePayloads.Saved saved) {
        if (prompt == null || !prompt.waiting) {
            return;
        }
        prompt.waiting = false;
        if (saved.result() == SavedPoses.Result.SAVED) {
            justSaved = SavedPose.key(minecraft.getUser().getName(), saved.name());
            closePrompt();
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1));
        } else if (saved.result() == SavedPoses.Result.TAKEN) {
            prompt.confirmReplacing(saved.existing().orElse(null));
        } else {
            prompt.error = switch (saved.result()) {
                case TOO_MANY -> Component.translatable("sable_sailing.saved_poses.too_many", saved.limit());
                case BAD_NAME -> Component.translatable("sable_sailing.saved_poses.bad_name");
                default -> Component.translatable("sable_sailing.saved_poses.failed");
            };
            prompt.update();
        }
    }

    /** A delete done, which can now be undone, or a pose put back. */
    void receive(SavedPosePayloads.Deleted deleted) {
        if (deleted.deleted()) {
            undoable = new Undoable(deleted.key(), deleted.name(), Util.getMillis());
        } else if (deleted.restored()) {
            justSaved = deleted.key();
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.2f));
        }
    }

    /** Whether this player has a pose by this name for this model, as far as the list knows. */
    private boolean isMine(String name) {
        if (entries != null) {
            for (SavedPosePayloads.Entry entry : entries) {
                if (entry.mine() && entry.name().equalsIgnoreCase(name.strip())) {
                    return true;
                }
            }
        }
        return false;
    }

    private void use(SavedPosePayloads.Entry entry) {
        screen.usePose(entry.pose());
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
    }

    private static boolean deletable(SavedPosePayloads.Entry entry) {
        return entry.deletable() && (entry.mine() || !notOperatorForTests);
    }

    /** Deletes one's own pose at once, as it can be undone; asks first before deleting another player's. */
    private void askToDelete(Card card) {
        if (card.entry.mine()) {
            delete(card.entry);
        } else {
            prompt = new Prompt(null);
            prompt.confirmDeleting(card.entry);
        }
    }

    private void delete(SavedPosePayloads.Entry entry) {
        if (list != null) {
            Card card = list.find(entry.key());
            if (card != null) {
                card.deleting = true;
            }
        }
        PacketDistributor.sendToServer(new SavedPosePayloads.Delete(screen.workingPose().model(), entry.key()));
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 0.7f));
    }

    private void undo() {
        if (undoable != null) {
            PacketDistributor.sendToServer(new SavedPosePayloads.Undo(screen.workingPose().model(), undoable.key));
            undoable = null;
        }
    }

    /** The pose just deleted, while it can still be put back. */
    @Nullable
    private Undoable undoable() {
        if (undoable != null && Util.getMillis() - undoable.since > UNDO_SHOWN_MILLIS) {
            undoable = null;
        }
        return undoable;
    }

    /** Whether a saved pose is the one on the figure now, whichever way the figure faces. */
    private boolean isWorn(FigurePose saved) {
        FigurePose working = screen.workingPose();
        FigurePose turned = saved.copy();
        turned.setYaw(working.yaw());
        return turned.equals(working);
    }

    private void updateSaveButton() {
        if (saveButton == null) {
            return;
        }
        boolean stands = screen.standsOnPlatform();
        saveButton.active = stands && entries != null && prompt == null;
        // Says why it can't be pressed; the tooltip is only made again when the reason changes.
        Component why = !stands ? NO_CONTACT : entries == null ? LOADING : null;
        if (why != saveWhy) {
            saveWhy = why;
            saveButton.setTooltip(why == null ? null : Tooltip.create(why));
        }
    }

    // --- Drawing ---

    /** The drawer's panel behind its widgets, when open. */
    void renderBackground(GuiGraphics graphics) {
        hoveredPicture = null;
        updateSaveButton();
        if (undoBar != null) {
            undoBar.visible = undoable() != null;
        }
        // Kept for a resized window or the next time the screen opens.
        if (list != null) {
            scroll = list.getScrollAmount();
        }
        if (!open) {
            return;
        }
        graphics.fill(left, top, left + WIDTH, top + height, PANEL_COLOR);
        graphics.renderOutline(left, top, WIDTH, height, EDGE_COLOR);
        graphics.drawCenteredString(minecraft.font, TITLE, contentLeft + contentWidth / 2, top + 6, 0xFFFFFFFF);
    }

    /** What is drawn over the widgets: the bar to undo a delete, and the larger view of a pose under the mouse. */
    void renderOverWidgets(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (undoBar != null && undoBar.visible) {
            undoBar.render(graphics, mouseX, mouseY, partialTick);
        }
        Card card = hoveredPicture;
        if (card == null || prompt != null) {
            return;
        }
        Font font = minecraft.font;
        List<Component> above = List.of(Component.literal(card.entry.name()).withColor(NAME_COLOR),
                Component.translatable("sable_sailing.saved_poses.by", card.entry.owner()).withColor(OWNER_COLOR));
        List<Component> below = tooltipHints(card);
        int segments = card.entry.pose().model().segments();
        int viewWidth = 80;
        int viewHeight = segments == 1 ? 72 : 104;
        int width = viewWidth;
        for (Component line : above) {
            width = Math.max(width, font.width(line));
        }
        for (Component line : below) {
            width = Math.max(width, font.width(line));
        }
        int height = above.size() * 10 + 2 + viewHeight + 3 + below.size() * 10;
        int x = mouseX + 12;
        int y = mouseY - 12;
        if (x + width + 4 > screen.width) {
            x = mouseX - 16 - width;
        }
        y = Math.max(4, Math.min(y, screen.height - height - 4));

        PoseStack stack = graphics.pose();
        stack.pushPose();
        TooltipRenderUtil.renderTooltipBackground(graphics, x, y, width, height, 400);
        stack.translate(0, 0, 400);
        int lineY = y;
        for (Component line : above) {
            graphics.drawString(font, line, x, lineY, 0xFFFFFFFF);
            lineY += 10;
        }
        int viewX = x + (width - viewWidth) / 2;
        int viewY = lineY + 2;
        lineY = viewY + viewHeight + 3;
        for (Component line : below) {
            graphics.drawString(font, line, x, lineY, 0xFFFFFFFF);
            lineY += 10;
        }
        drawPicture(graphics, card.rig, viewX, viewY, viewWidth, viewHeight, 150);
        stack.popPose();
    }

    /** What clicking a card's picture does now, and what holding the delete key would. */
    private List<Component> tooltipHints(Card card) {
        List<Component> lines = new ArrayList<>();
        boolean held = ClientSavedPoses.deleteHeld();
        if (held && deletable(card.entry)) {
            lines.add(Component.translatable(card.entry.mine() ? "sable_sailing.saved_poses.click_to_delete"
                    : "sable_sailing.saved_poses.click_to_delete_theirs").withColor(ERROR_COLOR));
            return lines;
        }
        lines.add(Component.translatable("sable_sailing.saved_poses.click_to_use").withStyle(ChatFormatting.GRAY));
        if (held) {
            lines.add(Component.translatable("sable_sailing.saved_poses.no_permission").withColor(WARNING_COLOR));
        } else if (deletable(card.entry)) {
            lines.add(Component.translatable("sable_sailing.saved_poses.hold_to_delete",
                    ClientSavedPoses.DELETE.getTranslatedKeyMessage().copy().withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.GRAY));
        }
        return lines;
    }

    /**
     * Behind a picture: light behind a dark figure, as stone is, so that it shows as a silhouette, and dark behind a
     * light one, as quartz or gold.
     */
    private int pictureColor() {
        BlockState figure = figureLook();
        int rgb = figure.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col;
        float luminance = 0.2126f * linear(rgb >> 16) + 0.7152f * linear(rgb >> 8) + 0.0722f * linear(rgb);
        return luminance > 0.3f ? DARK_PICTURE_COLOR : LIGHT_PICTURE_COLOR;
    }

    private static float linear(int channel) {
        float c = (channel & 0xFF) / 255f;
        return c <= 0.04045f ? c / 12.92f : (float) Math.pow((c + 0.055f) / 1.055f, 2.4f);
    }

    private BlockState figureLook() {
        StatueBlockEntity statue = screen.statueEntity();
        return statue != null ? statue.look(StatueBlockEntity.Part.FIGURE) : StatueBlockEntity.FIGURE;
    }

    /** A pose on its platform, seen nearly from the front on its own background, fitted into a box. */
    private void drawPicture(GuiGraphics graphics, FigureRig rig, int x, int y, int width, int height, float depth) {
        graphics.fill(x, y, x + width, y + height, pictureColor());
        StatueBlockEntity statue = screen.statueEntity();
        BlockState platform = statue != null ? statue.look(StatueBlockEntity.Part.PLATFORM) : StatueBlockEntity.PLATFORM;
        int segments = rig.model().segments();
        float scale = Math.min(height / (segments + 0.7f), width / 1.5f);
        graphics.flush();
        graphics.enableScissor(x, y, x + width, y + height);
        PoseStack stack = graphics.pose();
        stack.pushPose();
        stack.translate(x + width / 2f, y + height / 2f, depth);
        stack.mulPose(OrbitView.matrix(scale, PICTURE_YAW, PICTURE_PITCH));
        stack.translate(0, -(segments / 2f + 0.05f), 0);
        Lighting.setupForEntityInInventory();
        screen.figureDrawer().drawFigure(figureLook(), platform, null, BlockPos.ZERO, rig, stack,
                graphics.bufferSource(), LightTexture.FULL_BRIGHT);
        graphics.flush();
        Lighting.setupFor3DItems();
        stack.popPose();
        graphics.disableScissor();
    }

    /** A bin in chunky pixels, two screen pixels to one, ten across and twelve down. */
    private static void drawTrash(GuiGraphics graphics, int x, int y, int color) {
        int[][] rows = {{3, 6}, {0, 9}, {}, {1, 8}, {1, 8}, {1, 8}, {1, 8}, {1, 8}, {1, 8}, {1, 8}, {1, 8}, {2, 7}};
        for (int row = 0; row < rows.length; row++) {
            if (rows[row].length == 0) {
                continue;
            }
            for (int column = rows[row][0]; column <= rows[row][1]; column++) {
                // Grooves down the bin's sides.
                boolean groove = row >= 4 && row <= 10 && (column == 3 || column == 6);
                if (!groove) {
                    graphics.fill(x + column * 2, y + row * 2, x + column * 2 + 2, y + row * 2 + 2, color);
                }
            }
        }
    }

    /** A small figure on a platform with an arm raised, eight pixels across and twelve down: the tab's sign. */
    private static void drawFigureIcon(GuiGraphics graphics, int x, int y, int color) {
        int[][] pixels = {{3, 0}, {4, 0}, {3, 1}, {4, 1}, {6, 0}, {6, 1}, {5, 2}, {2, 3}, {3, 3}, {4, 3}, {1, 4},
                {3, 4}, {4, 4}, {1, 5}, {3, 5}, {4, 5}, {3, 6}, {4, 6}, {3, 7}, {4, 7}, {2, 8}, {5, 8}, {2, 9}, {5, 9},
                {0, 11}, {1, 11}, {2, 11}, {3, 11}, {4, 11}, {5, 11}, {6, 11}, {7, 11}};
        for (int[] pixel : pixels) {
            graphics.fill(x + pixel[0], y + pixel[1], x + pixel[0] + 1, y + pixel[1] + 1, color);
        }
    }

    private static String fit(Font font, String text, int width) {
        if (font.width(text) <= width) {
            return text;
        }
        return font.plainSubstrByWidth(text, width - font.width("…")) + "…";
    }

    // --- The box over the screen ---

    boolean isPrompting() {
        return prompt != null;
    }

    private void closePrompt() {
        prompt = null;
        promptClosedAt = Util.getMillis();
    }

    /**
     * Whether an Escape is the second of two pressed quickly, the first of which closed the box over the screen: a
     * repeat, which mustn't also close the screen and lose the pose.
     */
    boolean isRepeatedEscape() {
        return Util.getMillis() - promptClosedAt < ESCAPE_REPEAT_MILLIS;
    }

    private void openPrompt() {
        if (!screen.standsOnPlatform()) {
            return;
        }
        prompt = new Prompt(null);
    }

    void renderPrompt(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (prompt != null) {
            prompt.render(graphics, mouseX, mouseY, partialTick);
        }
    }

    boolean promptMouseClicked(double x, double y, int button) {
        if (prompt != null) {
            for (AbstractWidget widget : prompt.widgets()) {
                if (widget.mouseClicked(x, y, button)) {
                    return true;
                }
            }
        }
        return true;
    }

    boolean promptKeyPressed(int key, int scanCode, int modifiers) {
        if (prompt == null) {
            return false;
        }
        switch (key) {
            case GLFW.GLFW_KEY_ESCAPE -> prompt.back();
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> prompt.submit();
            default -> {
                if (prompt.mode == Mode.NAMING) {
                    prompt.nameBox.keyPressed(key, scanCode, modifiers);
                }
            }
        }
        return true;
    }

    boolean promptCharTyped(char c, int modifiers) {
        if (prompt != null && prompt.mode == Mode.NAMING) {
            prompt.nameBox.charTyped(c, modifiers);
        }
        return true;
    }

    private enum Mode {
        /** Asking what to call the pose. */
        NAMING,
        /** Asking whether to replace a pose saved under the name, shown beside the new one. */
        REPLACING,
        /** Asking whether to delete another player's pose, as an operator may. */
        DELETING
    }

    /**
     * A box over the screen. It asks what to call the pose; a name the player has used already, which only the server
     * can be sure of, turns it into a question whether to replace that pose. It also asks an operator before they
     * delete another player's pose. A button that would replace or delete waits a moment before it can be pressed.
     */
    private final class Prompt {
        private static final int WIDTH = 200;
        private static final int NAMING_HEIGHT = 100;
        private static final int CONFIRMING_HEIGHT = 168;
        private static final int PICTURE_WIDTH = 80;
        private static final int PICTURE_HEIGHT = 76;
        /** How long Replace or Delete waits, so that a second click meant for what was there before can't press it. */
        private static final long ARMING_MILLIS = 500;
        final EditBox nameBox;
        final Button saveButton;
        final Button cancelButton;
        int x;
        int y;
        int height;
        Mode mode = Mode.NAMING;
        @Nullable
        Component error;
        boolean waiting;
        /** The pose saved under the name, if the server sent it, while asking whether to replace it. */
        @Nullable
        FigureRig replacing;
        /** Another player's pose, while asking whether to delete it. */
        @Nullable
        SavedPosePayloads.Entry deleting;
        long askedSince;

        /** A new box, or one laid out again for a resized window with all that was in it. */
        Prompt(@Nullable Prompt before) {
            Font font = minecraft.font;
            nameBox = new EditBox(font, 0, 0, WIDTH - 16, 18, NAME);
            nameBox.setMaxLength(SavedPose.MAX_NAME_LENGTH);
            nameBox.setFilter(text -> text.chars().allMatch(SavedPose::allowed));
            nameBox.setHint(NAME.copy().withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            int buttonWidth = (WIDTH - 16 - 4) / 2;
            cancelButton = Button.builder(CANCEL, button -> back()).size(buttonWidth, 20).build();
            saveButton = Button.builder(CONFIRM, button -> submit()).size(buttonWidth, 20).build();
            if (before != null) {
                nameBox.setValue(before.nameBox.getValue());
                mode = before.mode;
                error = before.error;
                waiting = before.waiting;
                replacing = before.replacing;
                deleting = before.deleting;
                askedSince = before.askedSince;
            }
            nameBox.setResponder(text -> {
                this.error = null;
                update();
            });
            nameBox.setFocused(true);
            layout();
        }

        private void layout() {
            height = mode == Mode.NAMING ? NAMING_HEIGHT : CONFIRMING_HEIGHT;
            x = (screen.width - WIDTH) / 2;
            y = (screen.height - height) / 2;
            nameBox.setPosition(x + 8, y + 22);
            cancelButton.setPosition(x + 8, y + height - 28);
            saveButton.setPosition(x + WIDTH - 8 - saveButton.getWidth(), y + height - 28);
            cancelButton.setMessage(mode == Mode.REPLACING ? BACK : CANCEL);
            update();
        }

        List<AbstractWidget> widgets() {
            return mode == Mode.NAMING ? List.of(nameBox, cancelButton, saveButton) : List.of(cancelButton, saveButton);
        }

        String name() {
            return nameBox.getValue().strip();
        }

        /** Says while typing when a name is already one of this player's poses for this model. */
        @Nullable
        Component warning() {
            String name = name();
            return mode == Mode.NAMING && error == null && isMine(name)
                    ? Component.translatable("sable_sailing.saved_poses.taken", name) : null;
        }

        void update() {
            boolean armed = Util.getMillis() - askedSince >= ARMING_MILLIS;
            switch (mode) {
                case NAMING -> {
                    saveButton.active = !waiting && error == null && SavedPose.isValidName(name());
                    saveButton.setMessage(waiting ? SAVING : CONFIRM);
                }
                case REPLACING -> {
                    saveButton.active = !waiting && armed;
                    saveButton.setMessage(waiting ? SAVING : REPLACE);
                }
                case DELETING -> {
                    saveButton.active = armed;
                    saveButton.setMessage(DELETE);
                }
            }
        }

        void submit() {
            update();
            if (!saveButton.active) {
                return;
            }
            if (mode == Mode.DELETING) {
                SavedPosePayloads.Entry entry = deleting;
                closePrompt();
                delete(entry);
                return;
            }
            waiting = true;
            update();
            PacketDistributor.sendToServer(new SavedPosePayloads.Save(screen.statuePos(), name(),
                    screen.workingPose().copy(), mode == Mode.REPLACING));
        }

        /** The server says the name is taken: asks whether to replace the pose saved under it. */
        void confirmReplacing(@Nullable FigurePose existing) {
            mode = Mode.REPLACING;
            replacing = existing == null ? null : FigureRig.solve(existing);
            askedSince = Util.getMillis();
            layout();
        }

        void confirmDeleting(SavedPosePayloads.Entry entry) {
            mode = Mode.DELETING;
            deleting = entry;
            askedSince = Util.getMillis();
            layout();
        }

        /** Escape, Back or Cancel: from the question to the name, or from the name or a delete to the screen. */
        void back() {
            if (mode == Mode.REPLACING && !waiting) {
                mode = Mode.NAMING;
                replacing = null;
                layout();
                nameBox.setFocused(true);
            } else if (mode != Mode.REPLACING) {
                closePrompt();
            }
        }

        void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            update();
            PoseStack stack = graphics.pose();
            stack.pushPose();
            // Above the figures drawn in the cards and the view.
            stack.translate(0, 0, 500);
            graphics.fill(0, 0, screen.width, screen.height, 0xA0000000);
            graphics.fill(x, y, x + WIDTH, y + height, 0xFF202226);
            graphics.renderOutline(x, y, WIDTH, height, EDGE_COLOR);
            Font font = minecraft.font;
            String title = switch (mode) {
                case NAMING -> "sable_sailing.saved_poses.save_title";
                case REPLACING -> "sable_sailing.saved_poses.replace_title";
                case DELETING -> "sable_sailing.saved_poses.delete_title";
            };
            graphics.drawCenteredString(font, Component.translatable(title), x + WIDTH / 2, y + 7, 0xFFFFFFFF);
            switch (mode) {
                case NAMING -> {
                    nameBox.render(graphics, mouseX, mouseY, partialTick);
                    Component warning = warning();
                    Component message = error != null ? error : warning != null ? warning : NAME_HINT;
                    int color = error != null ? ERROR_COLOR : warning != null ? WARNING_COLOR : OWNER_COLOR;
                    drawLines(graphics, font, message, y + 44, color);
                }
                case REPLACING -> renderReplacing(graphics, font);
                case DELETING -> renderDeleting(graphics, font);
            }
            cancelButton.render(graphics, mouseX, mouseY, partialTick);
            saveButton.render(graphics, mouseX, mouseY, partialTick);
            stack.popPose();
        }

        /** The pose saved under the name and the new one, side by side, and what replacing does. */
        private void renderReplacing(GuiGraphics graphics, Font font) {
            int pictureTop = y + 22;
            int leftX = x + 8;
            int rightX = x + WIDTH - 8 - PICTURE_WIDTH;
            FigurePose working = screen.workingPose().copy();
            working.setYaw(0);
            graphics.drawCenteredString(font, "→", x + WIDTH / 2, pictureTop + PICTURE_HEIGHT / 2 - 4, ICON_COLOR);
            graphics.drawCenteredString(font, SAVED_LABEL, leftX + PICTURE_WIDTH / 2, pictureTop + PICTURE_HEIGHT + 3,
                    OWNER_COLOR);
            graphics.drawCenteredString(font, NEW_LABEL, rightX + PICTURE_WIDTH / 2, pictureTop + PICTURE_HEIGHT + 3,
                    OWNER_COLOR);
            Component question;
            if (replacing != null && replacing.model() != screen.workingPose().model()) {
                question = Component.translatable("sable_sailing.saved_poses.replace_other_model",
                        replacing.model().displayName(), name());
            } else {
                question = Component.translatable("sable_sailing.saved_poses.replace_question", name());
            }
            drawLines(graphics, font, error != null ? error : question, pictureTop + PICTURE_HEIGHT + 16,
                    error != null ? ERROR_COLOR : 0xFFFFFFFF);
            if (replacing != null) {
                drawPicture(graphics, replacing, leftX, pictureTop, PICTURE_WIDTH, PICTURE_HEIGHT, 150);
            } else {
                graphics.fill(leftX, pictureTop, leftX + PICTURE_WIDTH, pictureTop + PICTURE_HEIGHT, pictureColor());
            }
            drawPicture(graphics, FigureRig.solve(working), rightX, pictureTop, PICTURE_WIDTH, PICTURE_HEIGHT, 150);
        }

        /** Another player's pose, and whose it is, before an operator deletes it. */
        private void renderDeleting(GuiGraphics graphics, Font font) {
            int pictureTop = y + 22;
            int pictureX = x + (WIDTH - PICTURE_WIDTH) / 2;
            drawLines(graphics, font, Component.translatable("sable_sailing.saved_poses.delete_question",
                    deleting.owner(), deleting.name()), pictureTop + PICTURE_HEIGHT + 16, 0xFFFFFFFF);
            drawPicture(graphics, FigureRig.solve(deleting.pose()), pictureX, pictureTop, PICTURE_WIDTH,
                    PICTURE_HEIGHT, 150);
        }

        private void drawLines(GuiGraphics graphics, Font font, Component message, int top, int color) {
            List<FormattedCharSequence> lines = font.split(message, WIDTH - 16);
            for (int i = 0; i < Math.min(2, lines.size()); i++) {
                graphics.drawString(font, lines.get(i), x + 8, top + i * 10, color, false);
            }
        }
    }

    // --- Widgets ---

    /** The handle the drawer is opened and closed by: a small posed figure, and a chevron the way it will move. */
    private final class DrawerTab extends AbstractButton {
        DrawerTab(int x, int y) {
            super(x, y, TAB_WIDTH, TAB_HEIGHT, TITLE);
            setTooltip(Tooltip.create(TITLE));
        }

        @Override
        public void onPress() {
            toggle();
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int x = getX();
            int y = getY();
            graphics.fill(x, y, x + width, y + height, isHoveredOrFocused() ? 0xFF3A3D45 : 0xFF2A2C31);
            graphics.renderOutline(x, y, width, height, isFocused() ? 0xFFFFFFFF : EDGE_COLOR);
            drawFigureIcon(graphics, x + 2, y + 6, ICON_COLOR);
            int cx = x + width / 2;
            int cy = y + height - 12;
            for (int i = 0; i < 4; i++) {
                int column = open ? cx + 1 - i : cx - 2 + i;
                graphics.fill(column, cy - 3 + i, column + 1, cy + 4 - i, ICON_COLOR);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** Across the foot of the list for a few seconds after a delete: what was deleted, and Undo, with time running out. */
    private final class UndoBar extends AbstractButton {
        UndoBar(int x, int y, int width) {
            super(x, y, width, UNDO_HEIGHT, UNDO);
            visible = false;
        }

        @Override
        public void onPress() {
            undo();
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            Undoable shown = undoable();
            if (shown == null) {
                return;
            }
            PoseStack stack = graphics.pose();
            stack.pushPose();
            // Over the pictures in the cards beneath.
            stack.translate(0, 0, 300);
            int x = getX();
            int y = getY();
            graphics.fill(x, y, x + width, y + height, isHoveredOrFocused() ? 0xFF3A3D45 : 0xFF26282D);
            graphics.renderOutline(x, y, width, height, isFocused() ? 0xFFFFFFFF : EDGE_COLOR);
            Font font = minecraft.font;
            int undoWidth = font.width(UNDO);
            graphics.drawString(font, UNDO.copy().withStyle(ChatFormatting.UNDERLINE), x + width - 5 - undoWidth,
                    y + 5, WARNING_COLOR, false);
            String deleted = Component.translatable("sable_sailing.saved_poses.deleted", shown.name).getString();
            graphics.drawString(font, fit(font, deleted, width - undoWidth - 14), x + 5, y + 5, OWNER_COLOR, false);
            // Time running out, as a line shrinking along the bottom.
            float left = 1 - (Util.getMillis() - shown.since) / (float) UNDO_SHOWN_MILLIS;
            graphics.fill(x + 1, y + height - 2, x + 1 + Math.round((width - 2) * left), y + height - 1, WARNING_COLOR);
            stack.popPose();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            Undoable shown = undoable();
            output.add(net.minecraft.client.gui.narration.NarratedElementType.TITLE, Component.translatable(
                    "sable_sailing.saved_poses.undo.narration", shown == null ? "" : shown.name));
        }
    }

    private final class PoseList extends ObjectSelectionList<Card> {
        PoseList(int width, int height, int y) {
            super(Minecraft.getInstance(), width, height, y, CARD_PITCH);
        }

        void setCards(List<Card> cards) {
            replaceEntries(cards);
        }

        @Nullable
        Card find(String key) {
            for (Card card : children()) {
                if (card.entry.key().equals(key)) {
                    return card;
                }
            }
            return null;
        }

        void show(Card card) {
            centerScrollOn(card);
        }

        int rowTop(Card card) {
            return getRowTop(children().indexOf(card));
        }

        /** Whether a point is on the list itself, not the bar to undo a delete over its foot. */
        boolean isOnCards(double x, double y) {
            return isMouseOver(x, y) && (undoBar == null || !undoBar.visible || !undoBar.isMouseOver(x, y));
        }

        @Override
        public int getRowWidth() {
            return width;
        }

        @Override
        public int getRowLeft() {
            return getX();
        }

        @Override
        protected int getScrollbarPosition() {
            return getRight() - 6;
        }

        /** The cards leave room on the right for the scroll bar, when there is one. */
        int cardWidth() {
            return width - (scrollbarVisible() ? 8 : 0);
        }

        @Override
        protected void renderListBackground(GuiGraphics graphics) {
            graphics.fill(getX(), getY(), getRight(), getBottom(), WELL_COLOR);
            graphics.renderOutline(getX() - 1, getY() - 1, width + 2, height + 2, WELL_EDGE_COLOR);
        }

        @Override
        protected void renderListSeparators(GuiGraphics graphics) {
        }

        @Override
        protected void renderSelection(GuiGraphics graphics, int top, int width, int height, int outer, int inner) {
            // Each card draws its own.
        }

        @Override
        protected void renderDecorations(GuiGraphics graphics, int mouseX, int mouseY) {
            if (!children().isEmpty()) {
                return;
            }
            Component message;
            if (entries == null) {
                message = LOADING;
            } else if (!search.isBlank()) {
                message = Component.translatable("sable_sailing.saved_poses.no_match", search.strip());
            } else if (isOnServer() && !showOthers && !entries.isEmpty()) {
                message = Component.translatable("sable_sailing.saved_poses.none_of_yours", OTHERS);
            } else {
                message = Component.translatable("sable_sailing.saved_poses.none",
                        screen.workingPose().model().displayName(), SAVE);
            }
            Font font = minecraft.font;
            List<FormattedCharSequence> lines = font.split(message, width - 8);
            int y = getY() + 8;
            for (FormattedCharSequence line : lines) {
                graphics.drawString(font, line, getX() + (width - font.width(line)) / 2, y, OWNER_COLOR, false);
                y += 10;
            }
        }
    }

    /** One saved pose: its picture, its name, and who saved it. */
    private final class Card extends ObjectSelectionList.Entry<Card> {
        final SavedPosePayloads.Entry entry;
        final FigureRig rig;
        boolean deleting;
        private int lastLeft;
        private int lastTop;

        Card(SavedPosePayloads.Entry entry) {
            this.entry = entry;
            this.rig = FigureRig.solve(entry.pose());
        }

        /**
         * Whether the picture is a bin that deletes the pose, as while the delete key is held over one the player
         * may delete. Others keep their picture, and say why when the mouse is over it.
         */
        boolean isTrash() {
            return deletable(entry) && !deleting && ClientSavedPoses.deleteHeld();
        }

        private boolean overPicture(double x, double y) {
            return x >= lastLeft && x < lastLeft + CARD_HEIGHT && y >= lastTop && y < lastTop + CARD_HEIGHT;
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX,
                int mouseY, boolean hovering, float partialTick) {
            lastLeft = left;
            lastTop = top;
            PoseList cards = SavedPosesDrawer.this.list;
            int cardWidth = cards.cardWidth();
            boolean over = hovering && mouseX < left + cardWidth && cards.isOnCards(mouseX, mouseY) && !deleting;
            boolean overPicture = over && overPicture(mouseX, mouseY);
            graphics.fill(left, top, left + cardWidth, top + CARD_HEIGHT, over ? CARD_HOVER_COLOR : CARD_COLOR);

            if (isTrash()) {
                graphics.fill(left, top, left + CARD_HEIGHT, top + CARD_HEIGHT, overPicture ? TRASH_HOVER_COLOR : TRASH_COLOR);
                drawTrash(graphics, left + 4, top + 2, TRASH_ICON_COLOR);
            } else {
                drawPicture(graphics, rig, left, top, CARD_HEIGHT, CARD_HEIGHT, 100);
            }
            if (overPicture) {
                hoveredPicture = this;
            }

            Font font = minecraft.font;
            int textLeft = left + CARD_HEIGHT + 5;
            int textWidth = cardWidth - CARD_HEIGHT - 8;
            graphics.drawString(font, fit(font, entry.name(), textWidth), textLeft, top + 5, NAME_COLOR, true);
            graphics.drawString(font, fit(font, entry.owner(), textWidth), textLeft, top + 16, OWNER_COLOR, false);

            if (deleting) {
                graphics.fill(left, top, left + cardWidth, top + CARD_HEIGHT, 0xA0101114);
            } else if (isWorn(entry.pose())) {
                graphics.renderOutline(left, top, cardWidth, CARD_HEIGHT, USED_COLOR);
            } else if (over) {
                graphics.renderOutline(left, top, cardWidth, CARD_HEIGHT, CARD_HOVER_EDGE_COLOR);
            }
            if (cards.getSelected() == this && cards.isFocused() && minecraft.getLastInputType().isKeyboard()) {
                graphics.renderOutline(left - 1, top - 1, cardWidth + 2, CARD_HEIGHT + 2, 0xFFFFFFFF);
            }
        }

        @Override
        public boolean mouseClicked(double x, double y, int button) {
            // The scroll bar beside the card is the list's.
            if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || x >= lastLeft + SavedPosesDrawer.this.list.cardWidth()
                    || deleting) {
                return false;
            }
            if (isTrash() && overPicture(x, y)) {
                askToDelete(this);
                return true;
            }
            use(entry);
            return true;
        }

        @Override
        public boolean keyPressed(int key, int scanCode, int modifiers) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_SPACE) {
                use(entry);
                return true;
            }
            return false;
        }

        @Override
        public Component getNarration() {
            return Component.translatable("sable_sailing.saved_poses.narration", entry.name(), entry.owner());
        }
    }

    // --- For the client harness ---

    @Nullable
    List<String> shownNames() {
        if (list == null) {
            return null;
        }
        List<String> names = new ArrayList<>();
        for (Card card : list.children()) {
            names.add(card.entry.name());
        }
        return names;
    }

    boolean hasLoaded() {
        return entries != null;
    }

    /** The middle of the tab, of a card's picture, or of its name. */
    Vector2f tabPoint() {
        return new Vector2f(tab.getX() + TAB_WIDTH / 2f, tab.getY() + TAB_HEIGHT / 2f);
    }

    /** Scrolls a card into view, as a player would before pointing at it. */
    @Nullable
    Vector2f picturePoint(String name) {
        Card card = findByName(name);
        if (card != null && (list.rowTop(card) < list.getY() || list.rowTop(card) + CARD_HEIGHT > list.getBottom())) {
            list.show(card);
        }
        if (card != null) {
            card.lastLeft = list.getRowLeft();
            card.lastTop = list.rowTop(card);
        }
        return card == null ? null : new Vector2f(card.lastLeft + CARD_HEIGHT / 2f, card.lastTop + CARD_HEIGHT / 2f);
    }

    @Nullable
    Vector2f namePoint(String name) {
        Card card = findByName(name);
        return card == null ? null : new Vector2f(card.lastLeft + CARD_HEIGHT + 30, card.lastTop + 8);
    }

    @Nullable
    private Card findByName(String name) {
        if (list != null) {
            for (Card card : list.children()) {
                if (card.entry.name().equals(name)) {
                    return card;
                }
            }
        }
        return null;
    }

    Vector2f saveButtonPoint() {
        return new Vector2f(saveButton.getX() + saveButton.getWidth() / 2f, saveButton.getY() + 10);
    }

    void typeName(String name) {
        prompt.nameBox.setValue(name);
    }

    Vector2f promptSavePoint() {
        return new Vector2f(prompt.saveButton.getX() + prompt.saveButton.getWidth() / 2f, prompt.saveButton.getY() + 10);
    }

    boolean isConfirming() {
        return prompt != null && prompt.mode != Mode.NAMING;
    }

    boolean promptSaveActive() {
        return prompt != null && prompt.saveButton.active;
    }

    @Nullable
    String promptWarning() {
        Component warning = prompt == null ? null : prompt.warning();
        return warning == null ? null : warning.getString();
    }

    @Nullable
    String promptError() {
        return prompt == null || prompt.error == null ? null : prompt.error.getString();
    }

    void search(String text) {
        searchBox.setValue(text);
    }

    @Nullable
    Vector2f undoPoint() {
        return undoBar == null || !undoBar.visible ? null
                : new Vector2f(undoBar.getX() + undoBar.getWidth() - 10, undoBar.getY() + UNDO_HEIGHT / 2f);
    }

    /** The lines under the larger view in the tooltip for a card's picture, as they would be now. */
    List<String> tooltipHints(String name) {
        Card card = findByName(name);
        return card == null ? List.of() : tooltipHints(card).stream().map(Component::getString).toList();
    }

    boolean searchFocused() {
        return searchBox != null && searchBox.isFocused();
    }

    void focusSearch() {
        screen.setFocusedForDrawer(searchBox);
    }
}
