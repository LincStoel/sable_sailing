package com.lincstoel.sablesailing.client;

import com.lincstoel.sablesailing.statue.FigurePose;
import com.lincstoel.sablesailing.statue.FigurePosePayload;
import com.lincstoel.sablesailing.statue.FigureRig;
import com.lincstoel.sablesailing.statue.StatueBlock;
import com.lincstoel.sablesailing.statue.StatueBlockEntity;
import com.lincstoel.sablesailing.statue.StatueModel;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

/**
 * Poses a statue the way 3D modelling programs pose a rig. Click a part to select it, then drag one of its coloured
 * rings to turn it about that axis, or drag the part itself to turn it freely. The diamond between the legs is the hips,
 * which turn the whole figure, and the platform turns the figure to face another way. Dragging empty space orbits the
 * view, the right button pans, and the wheel zooms.
 */
public class StatueScreen extends Screen {
    private static final int VIEW_WIDTH = 240;
    private static final int VIEW_HEIGHT = 176;
    private static final int PADDING = 8;
    private static final int TITLE_HEIGHT = 18;
    private static final int BUTTON_HEIGHT = 20;
    /** How many GUI pixels a block takes up at the starting zoom. */
    private static final float BLOCK_PIXELS = 62;
    /** Seen from a little above and to the side, toward its face. */
    static final float START_YAW = 210;
    static final float START_PITCH = -20;
    /** The least room left between the panels and the window's edges. */
    private static final int MARGIN = 4;
    private static final int HISTORY = 100;
    /** Degrees of turn for each pixel the mouse moves when turning a part freely or orbiting. */
    private static final float DRAG_DEGREES = 0.7f;
    private static final float SNAP_DEGREES = 5;
    /** How close the mouse must be to a ring or the hips' diamond to grab it. */
    private static final float GRAB_PIXELS = 4;
    private static final float HIPS_PIXELS = 5;

    private static final int[] AXIS_COLORS = {0xFFF0464B, 0xFF7AC943, 0xFF4A8CF0};
    private static final int SELECTED_COLOR = 0xFFFFA733;
    private static final int HOVERED_COLOR = 0xB0FFFFFF;
    private static final int INVALID_COLOR = 0xFFFF4848;
    private static final int CORNER_COLOR = 0xFF4A4D55;

    private static final Component RESET = Component.translatable("sable_sailing.statue.reset");
    private static final Component DONE = Component.translatable("sable_sailing.statue.done");
    private static final Component NO_CONTACT = Component.translatable("sable_sailing.statue.no_contact");
    private static final Component NOTHING_SELECTED = Component.translatable("sable_sailing.statue.nothing_selected");
    private static final Component TURN = Component.translatable("sable_sailing.statue.turn");
    private static final Component HELP_BUTTON = Component.translatable("sable_sailing.statue.help");
    /** The faces a statue is shown placed on, a quarter turn of the view apart: a floor, a wall, a ceiling, a wall. */
    private static final Direction[] TURNED_ONTO = {Direction.UP, Direction.EAST, Direction.DOWN, Direction.WEST};
    /** The corner buttons, the help and the turn, and how far in from the view's top right edge they sit. */
    private static final int CORNER_BUTTON = 12;
    private static final int CORNER_INSET = 2;
    private static final List<Component> HELP = List.of(
            Component.translatable("sable_sailing.statue.help.title"),
            Component.translatable("sable_sailing.statue.help.select"),
            Component.translatable("sable_sailing.statue.help.rings"),
            Component.translatable("sable_sailing.statue.help.free"),
            Component.translatable("sable_sailing.statue.help.hips"),
            Component.translatable("sable_sailing.statue.help.sink"),
            Component.translatable("sable_sailing.statue.help.orbit"),
            Component.translatable("sable_sailing.statue.help.pan"),
            Component.translatable("sable_sailing.statue.help.zoom"),
            Component.translatable("sable_sailing.statue.help.undo"),
            Component.translatable("sable_sailing.statue.help.straighten"),
            Component.translatable("sable_sailing.statue.help.cancel"));

    /** What can be selected and turned: the platform, which turns the figure on it, or one of the figure's bones. */
    private record Handle(@Nullable StatueModel.Bone bone) {
        static final Handle BASE = new Handle(null);

        /** A root with no box of its own, as a figure's hips are, which is picked by its diamond. */
        boolean isDiamond() {
            return bone != null && bone.isRoot() && !bone.hasCubes();
        }

        String name() {
            return bone == null ? "base" : bone.name();
        }

        Component title() {
            return Component.translatable("sable_sailing.statue.part." + name());
        }
    }

    /** A circle to drag, about one axis of the selected handle, in the space {@code toGui} takes to the screen. */
    private record Ring(int axis, Matrix4fc toGui, Vector3fc center, Vector3fc normal, Vector3fc u, Vector3fc w,
            float radius) {
        Vector3f point(float angle) {
            return new Vector3f(center).fma(radius * Mth.cos(angle), u).fma(radius * Mth.sin(angle), w);
        }
    }

    private enum Mode {
        ORBIT, PAN, RING, FREE, SINK
    }

    /** What a drag of the mouse is doing, and what it started from. */
    private static final class Drag {
        final Mode mode;
        final FigurePose start;
        @Nullable
        Ring ring;
        /** The ring's angle under the mouse, followed all the way round so that it can turn past half a circle. */
        float angle;
        float turned;
        /** For a ring seen edge on, the screen direction that turns it, and where the mouse started. */
        @Nullable
        Vector3f tangent;
        double startX;
        double startY;
        /** Whether letting go should clear the selection: a click on empty space that didn't orbit. */
        boolean deselect;

        Drag(Mode mode, FigurePose start, double x, double y) {
            this.mode = mode;
            this.start = start;
            startX = x;
            startY = y;
        }
    }

    private final BlockPos pos;
    @Nullable
    private FigurePose pose;
    private FigureRig rig;
    private final Deque<FigurePose> undo = new ArrayDeque<>();
    private final Deque<FigurePose> redo = new ArrayDeque<>();
    private FigureDrawer drawer;
    private final SavedPosesDrawer savedPoses = new SavedPosesDrawer(this);
    private boolean rebuildDrawer;

    private float orbitYaw = START_YAW;
    private float pitch = START_PITCH;
    private float zoom = 1;
    private float panX;
    private float panY;
    /**
     * Quarter turns the figure is shown turned by, its head going round clockwise: 1 lays it on its side, sticking out
     * of a wall with its front up as it does there, 2 hangs it upside down as from a ceiling, and 3 shows the wall
     * from its other side. Only the view turns, not the pose. It starts out turned as the statue is placed.
     */
    private int turns;
    private HelpButton help;

    private int panelLeft;
    private int panelTop;
    private int panelWidth;
    private int panelHeight;
    private int viewX;
    private int viewY;
    private int viewWidth;
    private int viewHeight;

    @Nullable
    private Handle selected;
    @Nullable
    private Handle hovered;
    @Nullable
    private Ring hoveredRing;
    private boolean hoveredArrow;
    @Nullable
    private Drag drag;

    private StatueScreen(BlockPos pos) {
        super(Component.translatable("block.sable_sailing.statue"));
        this.pos = pos;
    }

    /** Opens the screen for the statue whose lower block is at {@code pos}. */
    public static void open(BlockPos pos) {
        Minecraft.getInstance().setScreen(new StatueScreen(pos));
    }

    @Nullable
    private StatueBlockEntity statue() {
        return minecraft != null && minecraft.level != null
                && minecraft.level.getBlockEntity(pos) instanceof StatueBlockEntity statue ? statue : null;
    }

    @Override
    protected void init() {
        StatueBlockEntity statue = statue();
        if (statue == null) {
            onClose();
            return;
        }
        // Called again when the window is resized, which keeps the pose being worked on.
        if (pose == null) {
            setPose(statue.getPose().copy());
            savedPoses.request(pose.model());
            turns = turnsFor(statue.getBlockState().getValue(StatueBlock.FACING));
        }
        drawer = new FigureDrawer(minecraft.getEntityModels());

        int right = width - MARGIN;
        // The view is as wide with the Saved Poses drawer open as closed: opening it slides the panel aside, to keep
        // the two together in the middle, but changes nothing in it.
        int besideDrawer = right - MARGIN - SavedPosesDrawer.WIDTH + 1;
        viewWidth = Mth.clamp(besideDrawer - 2 * PADDING, 120, VIEW_WIDTH);
        viewHeight = Math.max(80, Math.min(VIEW_HEIGHT, height - TITLE_HEIGHT - BUTTON_HEIGHT - 3 * PADDING));
        panelWidth = viewWidth + 2 * PADDING;
        panelHeight = TITLE_HEIGHT + viewHeight + 6 + BUTTON_HEIGHT + PADDING;
        // What stands out past the panel on the right: the drawer, or only its tab.
        int beside = SavedPosesDrawer.isOpen() ? SavedPosesDrawer.WIDTH - 1 : SavedPosesDrawer.TAB_WIDTH - 1;
        panelLeft = Math.max(MARGIN, Math.min((width - panelWidth - beside) / 2, right - beside - panelWidth));
        panelTop = (height - panelHeight) / 2;
        viewX = panelLeft + PADDING;
        viewY = panelTop + TITLE_HEIGHT;

        int buttonY = viewY + viewHeight + 6;
        int buttonWidth = (viewWidth - 6) / 2;
        addRenderableWidget(Button.builder(RESET, button -> reset())
                .bounds(viewX, buttonY, buttonWidth, BUTTON_HEIGHT).build());
        addRenderableWidget(new DoneButton(viewX + viewWidth - buttonWidth, buttonY, buttonWidth));
        addRenderableWidget(new TurnButton(viewX + viewWidth - 2 * (CORNER_BUTTON + CORNER_INSET),
                viewY + CORNER_INSET));
        help = addRenderableWidget(new HelpButton(viewX + viewWidth - CORNER_BUTTON - CORNER_INSET,
                viewY + CORNER_INSET));
        savedPoses.init(panelLeft + panelWidth, panelTop, panelHeight, viewY, buttonY);
    }

    <T extends GuiEventListener & Renderable & NarratableEntry> T addDrawerWidget(T widget) {
        return addRenderableWidget(widget);
    }

    /** A widget the drawer draws itself, over the others, but which takes clicks before those added after it. */
    <T extends GuiEventListener & NarratableEntry> T addDrawerChild(T widget) {
        return addWidget(widget);
    }

    void setFocusedForDrawer(@Nullable GuiEventListener widget) {
        setFocused(widget);
    }

    /**
     * Lays the screen out again for the drawer opened or closed, keeping the pose and the view. Not at once: the tab
     * asking is one of the widgets that would be thrown away while the screen is still handing it the click.
     */
    void rebuildDrawer() {
        rebuildDrawer = true;
    }

    SavedPosesDrawer savedPoses() {
        return savedPoses;
    }

    BlockPos statuePos() {
        return pos;
    }

    @Nullable
    StatueBlockEntity statueEntity() {
        return statue();
    }

    FigureDrawer figureDrawer() {
        return drawer;
    }

    /** Puts a saved pose on the figure, which keeps facing the way it does, as a change that can be undone. */
    void usePose(FigurePose saved) {
        if (saved.model() != pose.model() || drag != null) {
            return;
        }
        FigurePose used = saved.copy();
        used.setYaw(pose.yaw());
        if (!used.equals(pose)) {
            remember(pose);
            setPose(used);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        StatueBlockEntity statue = statue();
        if (statue == null || minecraft.player == null || !minecraft.player.canInteractWithBlock(pos, 4)) {
            onClose();
            return;
        }
        savedPoses.tick();
    }

    private void setPose(FigurePose pose) {
        this.pose = pose;
        rig = FigureRig.solve(pose);
    }

    /** Keeps the pose as it was before a change, to undo it. */
    private void remember(FigurePose before) {
        undo.push(before.copy());
        while (undo.size() > HISTORY) {
            undo.removeLast();
        }
        redo.clear();
    }

    private void undo() {
        if (!undo.isEmpty()) {
            redo.push(pose.copy());
            setPose(undo.pop());
        }
    }

    private void redo() {
        if (!redo.isEmpty()) {
            undo.push(pose.copy());
            setPose(redo.pop());
        }
    }

    private void reset() {
        FigurePose straight = pose.straightened();
        if (!straight.equals(pose)) {
            remember(pose);
            setPose(straight);
        }
    }

    /** Puts the selected part back as it stands straight, as Alt+R clears a rotation in Blender. */
    private void straightenSelected() {
        if (selected == null) {
            return;
        }
        FigurePose straightened = pose.copy();
        if (selected.bone == null) {
            straightened.setYaw(0);
        } else {
            straightened.straighten(selected.bone);
        }
        if (!straightened.equals(pose)) {
            remember(pose);
            setPose(straightened);
        }
    }

    /** Sets the figure back up on its platform, as Alt+G clears a move in Blender. */
    private void raise() {
        if (rig.sink() == 0) {
            return;
        }
        FigurePose raised = pose.copy();
        raised.setSink(0);
        remember(pose);
        setPose(raised);
    }

    private void finish() {
        if (!rig.touchesBase()) {
            return;
        }
        PacketDistributor.sendToServer(new FigurePosePayload(pos, pose));
        onClose();
    }

    // --- The view ---

    /** From the platform's space to the screen, turned by the turn button, first to match how the statue is placed. */
    private void applyView(PoseStack stack) {
        stack.translate(viewX + viewWidth / 2f + panX, viewY + viewHeight / 2f + panY, 0);
        // Framed to the blocks the figure takes up: an enderman smaller, a cat or a wolf larger.
        int segments = pose == null ? 2 : pose.model().segments();
        float fit = Math.min(1.6f, 2f / segments);
        stack.mulPose(OrbitView.matrix(BLOCK_PIXELS * zoom * fit, orbitYaw, pitch));
        // Turned just as the block turns it, so that down here is down there too: on a wall its front faces up.
        stack.mulPose(new Quaternionf().setFromNormalized(
                FigureRig.platformToBlock(TURNED_ONTO[turns]).get3x3(new Matrix3f())));
        // Looks at the middle of the figure rather than its feet.
        stack.translate(0, -(segments / 2f + 0.05f), 0);
    }

    private Matrix4f view() {
        PoseStack stack = new PoseStack();
        applyView(stack);
        return new Matrix4f(stack.last().pose());
    }

    /** From the figure's model space to the screen. */
    private Matrix4f modelView() {
        return view().mul(FigureRig.modelToPlatform(pose.yaw()));
    }

    /** The quarter turns that show a statue placed facing {@code facing} as it stands: on its side out of a wall. */
    static int turnsFor(Direction facing) {
        return switch (facing) {
            case UP -> 0;
            case DOWN -> 2;
            default -> 1;
        };
    }

    private void resetView() {
        orbitYaw = START_YAW;
        pitch = START_PITCH;
        zoom = 1;
        panX = 0;
        panY = 0;
    }

    private boolean inView(double x, double y) {
        return x >= viewX && x < viewX + viewWidth && y >= viewY && y < viewY + viewHeight;
    }

    /** Over the help or the turn button, in the view's top right corner, where no part is picked. */
    private boolean inCorner(double x, double y) {
        return x >= viewX + viewWidth - 2 * (CORNER_BUTTON + CORNER_INSET) && y < viewY + CORNER_BUTTON
                + 2 * CORNER_INSET;
    }

    /**
     * Where a line straight into the screen through a point leaves a box, as the screen depth there: the greater, the
     * nearer the player. Negative infinity if it misses.
     */
    private static float hitBox(Matrix4fc screenToBox, double x, double y, Vector3fc min, Vector3fc max) {
        Vector3f origin = screenToBox.transformPosition(new Vector3f((float) x, (float) y, 0));
        Vector3f along = screenToBox.transformDirection(new Vector3f(0, 0, 1));
        float near = Float.NEGATIVE_INFINITY;
        float far = Float.POSITIVE_INFINITY;
        for (int axis = 0; axis < 3; axis++) {
            float o = origin.get(axis);
            float d = along.get(axis);
            if (Math.abs(d) < 1e-8f) {
                if (o < min.get(axis) || o > max.get(axis)) {
                    return Float.NEGATIVE_INFINITY;
                }
                continue;
            }
            float t1 = (min.get(axis) - o) / d;
            float t2 = (max.get(axis) - o) / d;
            near = Math.max(near, Math.min(t1, t2));
            far = Math.min(far, Math.max(t1, t2));
        }
        return near <= far ? far : Float.NEGATIVE_INFINITY;
    }

    /** The handle under the mouse: the hips' diamond first, then whichever part or the platform is nearest. */
    @Nullable
    private Handle pick(double x, double y) {
        Matrix4f model = modelView();
        Handle diamond = diamond();
        if (diamond != null) {
            Vector3f hips = model.transformPosition(rig.pivot(diamond.bone));
            if (Mth.lengthSquared(hips.x - x, hips.y - y) <= HIPS_PIXELS * HIPS_PIXELS) {
                return diamond;
            }
        }
        Matrix4f screenToModel = model.invert(new Matrix4f());
        Handle nearest = null;
        float nearestDepth = Float.NEGATIVE_INFINITY;
        for (StatueModel.Bone bone : pose.bones()) {
            for (StatueModel.Cube cube : bone.cubes()) {
                Matrix4f screenToCube = rig.cube(bone, cube).invert().mul(screenToModel);
                float depth = hitBox(screenToCube, x, y, cube.grownMin(), cube.grownMax());
                if (depth > nearestDepth) {
                    nearestDepth = depth;
                    nearest = new Handle(bone);
                }
            }
        }
        float half = FigureRig.PLATFORM_HALF_WIDTH / 16;
        float platform = hitBox(view().invert(), x, y, new Vector3f(-half, -FigureRig.PLATFORM_THICKNESS / 16, -half),
                new Vector3f(half, 0, half));
        if (platform > nearestDepth) {
            nearest = Handle.BASE;
        }
        return nearest;
    }

    // --- The arrow that sinks the figure ---

    /**
     * The platform's arrow, while the platform is selected: from the middle of its top straight up past the figure's
     * head, in the platform's space. Dragging it down sinks the figure into the platform, as a move arrow does in a
     * modelling program.
     */
    @Nullable
    private Vector3f[] arrow() {
        if (selected == null || selected.bone != null) {
            return null;
        }
        float top = (rig.height() - rig.sink()) / 16 + ARROW_PAST_HEAD;
        return new Vector3f[] {new Vector3f(), new Vector3f(0, top, 0)};
    }

    private static final float ARROW_PAST_HEAD = 0.3f;

    /** Whether the mouse is close enough to the platform's arrow to grab it. */
    private boolean arrowAt(double x, double y) {
        Vector3f[] arrow = arrow();
        if (arrow == null) {
            return false;
        }
        Matrix4f view = view();
        Vector3f from = view.transformPosition(new Vector3f(arrow[0]));
        Vector3f to = view.transformPosition(new Vector3f(arrow[1]));
        return distanceToSegment(x, y, from, to) < GRAB_PIXELS;
    }

    /** Sinks or raises the figure by as far as the mouse has moved along the arrow, in whole pixels of the figure. */
    private void dragSink(Drag drag, double x, double y) {
        Matrix4f view = view();
        Vector3f origin = view.transformPosition(new Vector3f());
        Vector3f up = view.transformPosition(new Vector3f(0, 1, 0)).sub(origin);
        float length = up.x * up.x + up.y * up.y;
        if (length < 1) {
            // Looking straight down the arrow, which can't be dragged along then.
            return;
        }
        float raised = (float) ((x - drag.startX) * up.x + (y - drag.startY) * up.y) / length;
        float from = FigureRig.solve(drag.start).sink();
        FigurePose sunk = drag.start.copy();
        sunk.setSink(Mth.clamp(Math.round(from - raised * 16), 0, rig.maxSink()));
        setPose(sunk);
    }

    // --- Rings ---

    /** The figure's root, if it has no box of its own and so is picked by a diamond at its pivot. */
    @Nullable
    private Handle diamond() {
        Handle root = new Handle(pose.bones().getFirst());
        return root.isDiamond() ? root : null;
    }

    private static float ringRadius(Handle handle) {
        if (handle.bone == null) {
            return 0.72f;
        }
        if (handle.isDiamond()) {
            return 11;
        }
        return switch (handle.bone.name()) {
            case "torso", "body" -> 9;
            case "head" -> 7.5f;
            default -> 6;
        };
    }

    /** The rings of the selected handle, about its own axes as they are turned. The platform turns about one alone. */
    private List<Ring> rings() {
        List<Ring> rings = new ArrayList<>(3);
        if (selected == null) {
            return rings;
        }
        if (selected.bone == null) {
            rings.add(new Ring(1, view(), new Vector3f(), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1),
                    new Vector3f(1, 0, 0), ringRadius(Handle.BASE)));
            return rings;
        }
        StatueModel.Bone bone = selected.bone;
        Matrix4f toGui = modelView();
        Vector3f center = rig.pivot(bone);
        Quaternionf turn = rig.bone(bone).getNormalizedRotation(new Quaternionf());
        Vector3f[] axes = {turn.transform(new Vector3f(1, 0, 0)), turn.transform(new Vector3f(0, 1, 0)),
                turn.transform(new Vector3f(0, 0, 1))};
        for (int axis = 0; axis < 3; axis++) {
            rings.add(new Ring(axis, toGui, center, axes[axis], axes[(axis + 1) % 3], axes[(axis + 2) % 3],
                    ringRadius(selected)));
        }
        return rings;
    }

    private static final int RING_SEGMENTS = 64;

    /** The ring nearest the mouse, if it is close enough to grab, preferring the halves facing the player. */
    @Nullable
    private Ring ringAt(double x, double y) {
        Ring nearest = null;
        float nearestDistance = GRAB_PIXELS;
        for (Ring ring : rings()) {
            float centerDepth = ring.toGui.transformPosition(new Vector3f(ring.center)).z;
            Vector3f previous = ring.toGui.transformPosition(ring.point(0));
            for (int i = 1; i <= RING_SEGMENTS; i++) {
                Vector3f next = ring.toGui.transformPosition(ring.point(i * Mth.TWO_PI / RING_SEGMENTS));
                float distance = distanceToSegment(x, y, previous, next);
                if ((previous.z + next.z) / 2 < centerDepth) {
                    distance += 1.5f;
                }
                if (distance < nearestDistance) {
                    nearestDistance = distance;
                    nearest = ring;
                }
                previous = next;
            }
        }
        return nearest;
    }

    private static float distanceToSegment(double x, double y, Vector3f a, Vector3f b) {
        float dx = b.x - a.x;
        float dy = b.y - a.y;
        float length = dx * dx + dy * dy;
        float t = length < 1e-6f ? 0 : Mth.clamp((float) ((x - a.x) * dx + (y - a.y) * dy) / length, 0, 1);
        return (float) Math.sqrt(Mth.lengthSquared(a.x + t * dx - x, a.y + t * dy - y));
    }

    /**
     * The angle around a ring under the mouse, found where a line into the screen meets the ring's plane. Not a number
     * when the ring is seen so nearly edge on that the angle would jump about.
     */
    private static float angleOnRing(Ring ring, double x, double y) {
        Matrix4f toRing = ring.toGui.invert(new Matrix4f());
        Vector3f origin = toRing.transformPosition(new Vector3f((float) x, (float) y, 0));
        Vector3f along = toRing.transformDirection(new Vector3f(0, 0, 1));
        float facing = ring.normal.dot(along);
        if (Math.abs(facing) < 0.15f * along.length()) {
            return Float.NaN;
        }
        float t = ring.normal.dot(new Vector3f(ring.center).sub(origin)) / facing;
        Vector3f fromCenter = origin.fma(t, along).sub(ring.center);
        return (float) Math.atan2(fromCenter.dot(ring.w), fromCenter.dot(ring.u));
    }

    private void startRing(Ring ring, double x, double y) {
        Drag drag = new Drag(Mode.RING, pose.copy(), x, y);
        drag.ring = ring;
        drag.angle = angleOnRing(ring, x, y);
        if (Float.isNaN(drag.angle)) {
            // Seen edge on: turn it by how far the mouse moves along the ring where it was grabbed.
            float grabbed = 0;
            float best = Float.POSITIVE_INFINITY;
            for (int i = 0; i < RING_SEGMENTS; i++) {
                float angle = i * Mth.TWO_PI / RING_SEGMENTS;
                Vector3f point = ring.toGui.transformPosition(ring.point(angle));
                float distance = (float) Mth.lengthSquared(point.x - x, point.y - y);
                if (distance < best) {
                    best = distance;
                    grabbed = angle;
                }
            }
            Vector3f ahead = ring.toGui.transformPosition(ring.point(grabbed + 0.01f));
            Vector3f behind = ring.toGui.transformPosition(ring.point(grabbed - 0.01f));
            drag.tangent = ahead.sub(behind).div(0.02f);
        }
        this.drag = drag;
    }

    private void dragRing(Drag drag, double x, double y) {
        Ring ring = drag.ring;
        if (drag.tangent != null) {
            Vector3f tangent = drag.tangent;
            float length = tangent.x * tangent.x + tangent.y * tangent.y;
            drag.turned = length < 1e-6f ? 0
                    : (float) ((x - drag.startX) * tangent.x + (y - drag.startY) * tangent.y) / length;
        } else {
            float angle = angleOnRing(ring, x, y);
            if (Float.isNaN(angle)) {
                return;
            }
            drag.turned += Mth.wrapDegrees((angle - drag.angle) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
            drag.angle = angle;
        }
        float turn = drag.turned;
        if (hasControlDown()) {
            turn = Math.round(turn * Mth.RAD_TO_DEG / SNAP_DEGREES) * SNAP_DEGREES * Mth.DEG_TO_RAD;
        }
        FigurePose turned = drag.start.copy();
        if (selected.bone == null) {
            turned.setYaw(drag.start.yaw() + turn * Mth.RAD_TO_DEG);
        } else {
            StatueModel.Bone bone = selected.bone;
            Quaternionf local = drag.start.rotation(bone);
            switch (ring.axis) {
                case 0 -> local.rotateX(turn);
                case 1 -> local.rotateY(turn);
                default -> local.rotateZ(turn);
            }
            turned.setRotation(bone, local);
        }
        setPose(turned);
    }

    /** Turns the selected handle as if the mouse rolled a ball: the point under it follows the mouse. */
    private void dragFree(double dx, double dy) {
        if (dx == 0 && dy == 0) {
            return;
        }
        boolean base = selected.bone == null;
        Matrix4f fromScreen = (base ? view() : modelView()).invert();
        Vector3f toPlayer = fromScreen.transformDirection(new Vector3f(0, 0, 1)).normalize();
        Vector3f moved = fromScreen.transformDirection(new Vector3f((float) dx, (float) dy, 0)).normalize();
        Vector3f axis = toPlayer.cross(moved).normalize();
        float angle = (float) Math.sqrt(dx * dx + dy * dy) * DRAG_DEGREES * Mth.DEG_TO_RAD * (hasShiftDown() ? 0.1f : 1);
        FigurePose turned = pose.copy();
        if (base) {
            turned.setYaw(pose.yaw() + angle * axis.y * Mth.RAD_TO_DEG);
        } else {
            StatueModel.Bone bone = selected.bone;
            Quaternionf parent = bone.isRoot() ? new Quaternionf()
                    : rig.bone(pose.bones().get(bone.parent())).getNormalizedRotation(new Quaternionf());
            Quaternionf roll = new Quaternionf().rotationAxis(angle, axis);
            turned.setRotation(bone, new Quaternionf(parent).conjugate().mul(roll).mul(parent).mul(pose.rotation(bone)));
        }
        setPose(turned);
    }

    // --- Input ---

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (savedPoses.isPrompting()) {
            return savedPoses.promptMouseClicked(x, y, button);
        }
        if (drag != null && button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && cancelTurning()) {
            return true;
        }
        if (super.mouseClicked(x, y, button)) {
            return true;
        }
        // Nothing behind the corner buttons is picked, nor between them, as nothing there lights up.
        if (!inView(x, y) || inCorner(x, y) || drag != null) {
            return false;
        }
        // Keys go to the view again, not a search box typed in before.
        setFocused(null);
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            Ring ring = ringAt(x, y);
            if (ring != null) {
                startRing(ring, x, y);
                return true;
            }
            if (arrowAt(x, y)) {
                drag = new Drag(Mode.SINK, pose.copy(), x, y);
                return true;
            }
            Handle handle = pick(x, y);
            if (handle != null) {
                selected = handle;
                drag = new Drag(Mode.FREE, pose.copy(), x, y);
            } else {
                drag = new Drag(Mode.ORBIT, pose.copy(), x, y);
                drag.deselect = true;
            }
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            drag = new Drag(hasShiftDown() ? Mode.PAN : Mode.ORBIT, pose.copy(), x, y);
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            drag = new Drag(Mode.PAN, pose.copy(), x, y);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (savedPoses.isPrompting()) {
            return true;
        }
        if (drag == null) {
            return super.mouseDragged(x, y, button, dx, dy);
        }
        switch (drag.mode) {
            case ORBIT -> {
                orbitYaw = Mth.wrapDegrees(orbitYaw + (float) dx * DRAG_DEGREES);
                pitch = Mth.clamp(pitch - (float) dy * DRAG_DEGREES, -89, 89);
                if (Mth.lengthSquared(x - drag.startX, y - drag.startY) > 9) {
                    drag.deselect = false;
                }
            }
            case PAN -> {
                panX += (float) dx;
                panY += (float) dy;
            }
            case RING -> dragRing(drag, x, y);
            case SINK -> dragSink(drag, x, y);
            case FREE -> dragFree(dx, dy);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (drag == null) {
            return super.mouseReleased(x, y, button);
        }
        if ((drag.mode == Mode.RING || drag.mode == Mode.FREE || drag.mode == Mode.SINK) && !drag.start.equals(pose)) {
            remember(drag.start);
        }
        if (drag.deselect) {
            selected = null;
        }
        drag = null;
        return true;
    }

    /** Puts a part being turned back where it was, as Escape or the right button does in Blender. */
    private boolean cancelTurning() {
        if (drag == null || (drag.mode != Mode.RING && drag.mode != Mode.FREE && drag.mode != Mode.SINK)) {
            return false;
        }
        setPose(drag.start);
        drag = null;
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (savedPoses.isPrompting()) {
            return true;
        }
        if (!inView(x, y)) {
            return super.mouseScrolled(x, y, scrollX, scrollY);
        }
        zoom = Mth.clamp(zoom * (float) Math.pow(1.15, scrollY), 0.5f, 3);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (savedPoses.isPrompting()) {
            return savedPoses.promptKeyPressed(key, scanCode, modifiers);
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            // Escape steps back one thing at a time, and the screen closes, losing the pose, only when nothing else
            // is left: a part being turned, then the search typed in, then a second Escape pressed quickly after the
            // first closed a box.
            if (cancelTurning() || savedPoses.isRepeatedEscape()) {
                return true;
            }
            if (getFocused() instanceof EditBox box && box.isFocused()) {
                setFocused(null);
                return true;
            }
        }
        // Typing in the search box is typing, not shortcuts for the view.
        if (key != GLFW.GLFW_KEY_ESCAPE && getFocused() instanceof EditBox box && box.isFocused()) {
            return super.keyPressed(key, scanCode, modifiers);
        }
        // From the key press itself rather than the keyboard's state now, which may have changed since.
        boolean control = (modifiers & (Minecraft.ON_OSX ? GLFW.GLFW_MOD_SUPER : GLFW.GLFW_MOD_CONTROL)) != 0;
        boolean shift = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;
        boolean alt = (modifiers & GLFW.GLFW_MOD_ALT) != 0;
        if (drag == null) {
            if (control && !alt) {
                if (key == GLFW.GLFW_KEY_Z) {
                    if (shift) {
                        redo();
                    } else {
                        undo();
                    }
                    return true;
                }
                if (key == GLFW.GLFW_KEY_Y) {
                    redo();
                    return true;
                }
            }
            if (alt && key == GLFW.GLFW_KEY_R) {
                straightenSelected();
                return true;
            }
            if (alt && key == GLFW.GLFW_KEY_G) {
                raise();
                return true;
            }
            if (key == GLFW.GLFW_KEY_HOME) {
                resetView();
                return true;
            }
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (savedPoses.isPrompting()) {
            return savedPoses.promptCharTyped(c, modifiers);
        }
        return super.charTyped(c, modifiers);
    }

    // --- For the client harness in src/dev, which works the screen as a player would ---

    /** Where on screen the middle of a bone's first box is drawn, or the hips' diamond. */
    Vector2f pointOn(String name) {
        StatueModel.Bone bone = pose.model().bone(name);
        Vector3f middle;
        if (bone.hasCubes()) {
            StatueModel.Cube cube = bone.cubes().getFirst();
            middle = rig.cube(bone, cube).transformPosition(new Vector3f(cube.min()).add(cube.max()).mul(0.5f));
        } else {
            middle = rig.pivot(bone);
        }
        Vector3f onScreen = modelView().transformPosition(middle);
        return new Vector2f(onScreen.x, onScreen.y);
    }

    /** A point on the platform's arrow near its head, or null when the platform isn't selected. */
    @Nullable
    Vector2f arrowPoint() {
        Vector3f[] arrow = arrow();
        if (arrow == null) {
            return null;
        }
        Vector3f at = view().transformPosition(new Vector3f(arrow[1]).mul(0.85f));
        return new Vector2f(at.x, at.y);
    }

    /** The left and right edges of the panel, without the drawer. */
    int[] panelSpan() {
        return new int[] {panelLeft, panelLeft + panelWidth};
    }

    /** Where on screen the front edge of the platform is. */
    Vector2f pointOnPlatform() {
        Vector3f onScreen = view().transformPosition(new Vector3f(0, 0, FigureRig.PLATFORM_HALF_WIDTH / 16 - 0.05f));
        return new Vector2f(onScreen.x, onScreen.y);
    }

    /** Where on screen the middle of the platform's top is. */
    Vector2f platformMiddle() {
        Vector3f onScreen = view().transformPosition(new Vector3f());
        return new Vector2f(onScreen.x, onScreen.y);
    }

    /** Where on screen a point at {@code angle} around one of the selected part's rings is. */
    @Nullable
    Vector2f ringPoint(int axis, float angle) {
        for (Ring ring : rings()) {
            if (ring.axis == axis) {
                Vector3f onScreen = ring.toGui.transformPosition(ring.point(angle));
                return new Vector2f(onScreen.x, onScreen.y);
            }
        }
        return null;
    }

    /** The middle of the help button in the view's corner. */
    Vector2f helpPoint() {
        return new Vector2f(viewX + viewWidth - CORNER_INSET - CORNER_BUTTON / 2f,
                viewY + CORNER_INSET + CORNER_BUTTON / 2f);
    }

    /** The middle of the button beside it, which turns the view a quarter turn. */
    Vector2f turnPoint() {
        return new Vector2f(viewX + viewWidth - 2 * (CORNER_INSET + CORNER_BUTTON) + CORNER_BUTTON / 2f,
                viewY + CORNER_INSET + CORNER_BUTTON / 2f);
    }

    int turns() {
        return turns;
    }

    /** A point in the view with nothing drawn at it, beside the figure. */
    Vector2f emptyPoint() {
        return new Vector2f(viewX + 10, viewY + viewHeight / 2f);
    }

    FigurePose workingPose() {
        return pose;
    }

    boolean standsOnPlatform() {
        return rig.touchesBase();
    }

    @Nullable
    String selectedPart() {
        return selected == null ? null : selected.name();
    }

    // --- Drawing ---

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(panelLeft, panelTop, panelLeft + panelWidth, panelTop + panelHeight, 0xF0202226);
        graphics.renderOutline(panelLeft, panelTop, panelWidth, panelHeight, 0xFF4A4D55);
        // Named for what it is carved as: "Wolf Statue", or just "Statue" for a player's.
        Component name = pose == null ? title : pose.model().displayName();
        graphics.drawCenteredString(font, name, panelLeft + panelWidth / 2, panelTop + 6, 0xFFFFFFFF);
        graphics.fill(viewX, viewY, viewX + viewWidth, viewY + viewHeight, 0xFF33363D);
        graphics.renderOutline(viewX - 1, viewY - 1, viewWidth + 2, viewHeight + 2, 0xFF101114);
        StatueBlockEntity statue = statue();
        if (statue != null && pose != null) {
            renderViewport(graphics, statue, mouseX, mouseY, partialTick);
        }
        savedPoses.renderBackground(graphics);
    }

    private void renderViewport(GuiGraphics graphics, StatueBlockEntity statue, int mouseX, int mouseY,
            float partialTick) {
        boolean overView = drag == null && inView(mouseX, mouseY) && !inCorner(mouseX, mouseY);
        hoveredRing = overView ? ringAt(mouseX, mouseY) : null;
        hoveredArrow = overView && hoveredRing == null && arrowAt(mouseX, mouseY);
        hovered = overView && hoveredRing == null && !hoveredArrow ? pick(mouseX, mouseY) : null;

        graphics.flush();
        graphics.enableScissor(viewX, viewY, viewX + viewWidth, viewY + viewHeight);
        // The panel behind would otherwise hide whatever of the figure is further away than it.
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        drawGrid(graphics);

        PoseStack stack = graphics.pose();
        stack.pushPose();
        applyView(stack);
        Lighting.setupForEntityInInventory();
        // Not cut at the platform's top, so that what is sunk into it can still be seen and posed.
        drawer.draw(statue, rig, stack, graphics.bufferSource(), LightTexture.FULL_BRIGHT, partialTick, false);
        graphics.flush();
        Lighting.setupFor3DItems();
        stack.popPose();

        // Outlines and rings show through the figure, as in any modelling program.
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        drawOverlays(graphics);
        graphics.flush();
        graphics.disableScissor();
        drawLabels(graphics);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (rebuildDrawer) {
            rebuildDrawer = false;
            boolean tabFocused = getFocused() != null && getFocused() == savedPoses.tab();
            rebuildWidgets();
            if (tabFocused) {
                setFocused(savedPoses.tab());
            }
        }
        // Under the box naming a pose, nothing else answers to the mouse.
        boolean prompting = savedPoses.isPrompting();
        super.render(graphics, prompting ? -1000 : mouseX, prompting ? -1000 : mouseY, partialTick);
        if (pose == null) {
            return;
        }
        if (prompting) {
            savedPoses.renderPrompt(graphics, mouseX, mouseY, partialTick);
            return;
        }
        savedPoses.renderOverWidgets(graphics, mouseX, mouseY, partialTick);
        if (drag == null) {
            if (help.isHovered()) {
                graphics.renderComponentTooltip(font, HELP, mouseX, mouseY);
            } else if (help.keyboardFocused()) {
                graphics.renderComponentTooltip(font, HELP, help.getX(), help.getBottom());
            }
        }
    }

    private void drawLabels(GuiGraphics graphics) {
        int x = viewX + 4;
        int y = viewY + 4;
        if (selected == null) {
            graphics.drawString(font, NOTHING_SELECTED, x, y, 0xFFA0A4AC, false);
        } else {
            graphics.drawString(font, selected.title(), x, y, SELECTED_COLOR, true);
            Component angles;
            if (selected.bone == null) {
                angles = Component.translatable("sable_sailing.statue.facing", Math.round(pose.yaw()),
                        Math.round(rig.sink()));
            } else {
                Vector3fc a = pose.angles(selected.bone);
                angles = Component.translatable("sable_sailing.statue.angles", Math.round(a.x()),
                        Math.round(a.y()), Math.round(a.z()));
            }
            graphics.drawString(font, angles, x, y + 11, 0xFFC8CCD4, false);
        }

        if (!rig.touchesBase()) {
            List<FormattedCharSequence> lines = font.split(NO_CONTACT, viewWidth - 12);
            int top = viewY + viewHeight - 4 - lines.size() * 10;
            graphics.fill(viewX, top - 3, viewX + viewWidth, viewY + viewHeight, 0xC0200C0C);
            for (int i = 0; i < lines.size(); i++) {
                graphics.drawCenteredString(font, lines.get(i), viewX + viewWidth / 2, top + i * 10, INVALID_COLOR);
            }
        }
    }

    /** A faint grid under the platform, a block across a square, which the figure can stand in front of. */
    private void drawGrid(GuiGraphics graphics) {
        Matrix4f view = view();
        VertexConsumer lines = graphics.bufferSource().getBuffer(RenderType.gui());
        Matrix4f screen = graphics.pose().last().pose();
        float y = -FigureRig.PLATFORM_THICKNESS / 16 - 0.002f;
        for (int i = -4; i <= 4; i++) {
            float at = i / 2f;
            int color = i == 0 ? 0x50FFFFFF : 0x28FFFFFF;
            line3d(lines, screen, view, new Vector3f(at, y, -2), new Vector3f(at, y, 2), 1, color);
            line3d(lines, screen, view, new Vector3f(-2, y, at), new Vector3f(2, y, at), 1, color);
        }
        graphics.flush();
    }

    private void drawOverlays(GuiGraphics graphics) {
        VertexConsumer lines = graphics.bufferSource().getBuffer(RenderType.gui());
        Matrix4f screen = graphics.pose().last().pose();
        Matrix4f view = view();
        Matrix4f model = modelView();
        float half = FigureRig.PLATFORM_HALF_WIDTH / 16;
        Vector3f platformMin = new Vector3f(-half, -FigureRig.PLATFORM_THICKNESS / 16, -half);
        Vector3f platformMax = new Vector3f(half, 0, half);

        if (!rig.touchesBase()) {
            box(lines, screen, view, platformMin, platformMax, 1.5f, INVALID_COLOR);
        }
        for (Handle handle : new Handle[] {hovered, selected}) {
            if (handle == null || handle.isDiamond()) {
                continue;
            }
            int color = handle.equals(selected) ? SELECTED_COLOR : HOVERED_COLOR;
            if (handle.bone == null) {
                box(lines, screen, view, platformMin, platformMax, 1, color);
            } else {
                for (StatueModel.Cube cube : handle.bone.cubes()) {
                    box(lines, screen, new Matrix4f(model).mul(rig.cube(handle.bone, cube)), cube.grownMin(),
                            cube.grownMax(), 1, color);
                }
            }
        }

        // The hips' diamond, which is how they are picked.
        Handle diamond = diamond();
        if (diamond != null) {
            Vector3f hips = model.transformPosition(rig.pivot(diamond.bone));
            int hipsColor = diamond.equals(selected) ? SELECTED_COLOR
                    : diamond.equals(hovered) ? 0xFFFFFFFF : 0xFFB8BCC4;
            diamond(lines, screen, hips.x, hips.y, 4, 0xFF15161A);
            diamond(lines, screen, hips.x, hips.y, 3, hipsColor);
        }

        Vector3f[] arrow = arrow();
        if (arrow != null) {
            boolean hot = drag != null ? drag.mode == Mode.SINK : hoveredArrow;
            int color = hot ? 0xFFFFFFFF & (AXIS_COLORS[1] | 0x00303030) : AXIS_COLORS[1];
            Vector3f from = view.transformPosition(new Vector3f(arrow[0]));
            Vector3f to = view.transformPosition(new Vector3f(arrow[1]));
            line(lines, screen, from.x, from.y, to.x, to.y, hot ? 2.5f : 1.5f, color);
            // Its head, a triangle pointing along it.
            float dx = to.x - from.x;
            float dy = to.y - from.y;
            float length = (float) Math.sqrt(dx * dx + dy * dy);
            if (length > 1) {
                dx /= length;
                dy /= length;
                for (float i = 0; i < 7; i += 0.5f) {
                    float back = 7 - i;
                    float spread = back * 0.5f;
                    line(lines, screen, to.x - dx * back - dy * spread, to.y - dy * back + dx * spread,
                            to.x - dx * back + dy * spread, to.y - dy * back - dx * spread, 1, color);
                }
            }
        }

        for (Ring ring : rings()) {
            boolean hot = drag != null ? drag.ring != null && drag.ring.axis == ring.axis
                    : hoveredRing != null && hoveredRing.axis == ring.axis;
            int color = AXIS_COLORS[ring.axis];
            float centerDepth = ring.toGui.transformPosition(new Vector3f(ring.center)).z;
            Vector3f previous = ring.toGui.transformPosition(ring.point(0));
            for (int i = 1; i <= RING_SEGMENTS; i++) {
                Vector3f next = ring.toGui.transformPosition(ring.point(i * Mth.TWO_PI / RING_SEGMENTS));
                boolean behind = (previous.z + next.z) / 2 < centerDepth;
                int shade = hot ? 0xFFFFFFFF & (color | 0x00303030) : behind ? (color & 0x00FFFFFF) | 0x50000000 : color;
                line(lines, screen, previous.x, previous.y, next.x, next.y, hot ? 2.5f : 1.5f, shade);
                previous = next;
            }
        }
    }

    private static final int[][] EDGES = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4},
            {1, 5}, {2, 6}, {3, 7}};

    private static void box(VertexConsumer lines, Matrix4f screen, Matrix4fc toGui, Vector3fc min, Vector3fc max,
            float width, int color) {
        Vector3f[] corners = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            corners[i] = toGui.transformPosition(new Vector3f((i & 1) == 0 ? min.x() : max.x(),
                    (i & 2) == 0 ? min.y() : max.y(), (i & 4) == 0 ? min.z() : max.z()));
        }
        for (int[] edge : EDGES) {
            Vector3f a = corners[edge[0]];
            Vector3f b = corners[edge[1]];
            line(lines, screen, a.x, a.y, b.x, b.y, width, color);
        }
    }

    /** A line between two points in the space {@code toGui} takes to the screen, kept at its depth there. */
    private static void line3d(VertexConsumer lines, Matrix4f screen, Matrix4fc toGui, Vector3fc from, Vector3fc to,
            float width, int color) {
        Vector3f a = toGui.transformPosition(new Vector3f(from));
        Vector3f b = toGui.transformPosition(new Vector3f(to));
        quadLine(lines, screen, a.x, a.y, a.z, b.x, b.y, b.z, width, color);
    }

    private static void line(VertexConsumer lines, Matrix4f screen, float x0, float y0, float x1, float y1, float width,
            int color) {
        quadLine(lines, screen, x0, y0, 0, x1, y1, 0, width, color);
    }

    private static void quadLine(VertexConsumer lines, Matrix4f screen, float x0, float y0, float z0, float x1,
            float y1, float z1, float width, int color) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        if (length < 1e-4f) {
            return;
        }
        float nx = -dy / length * width / 2;
        float ny = dx / length * width / 2;
        quad(lines, screen, new float[] {x0 + nx, y0 + ny, z0, x0 - nx, y0 - ny, z0, x1 - nx, y1 - ny, z1,
                x1 + nx, y1 + ny, z1}, color);
    }

    private static void diamond(VertexConsumer lines, Matrix4f screen, float x, float y, float size, int color) {
        quad(lines, screen, new float[] {x, y - size, 0, x - size, y, 0, x, y + size, 0, x + size, y, 0}, color);
    }

    /** Four corners, drawn from both sides so that it shows whichever way round they go. */
    private static void quad(VertexConsumer lines, Matrix4f screen, float[] corners, int color) {
        for (int i = 0; i < 4; i++) {
            lines.addVertex(screen, corners[i * 3], corners[i * 3 + 1], corners[i * 3 + 2]).setColor(color);
        }
        for (int i = 3; i >= 0; i--) {
            lines.addVertex(screen, corners[i * 3], corners[i * 3 + 1], corners[i * 3 + 2]).setColor(color);
        }
    }

    /** A small square button in the view's top right corner, lit while the mouse is over it or the keyboard is on it. */
    private abstract class CornerButton extends AbstractButton {
        CornerButton(int x, int y, Component message) {
            super(x, y, CORNER_BUTTON, CORNER_BUTTON, message);
        }

        /** Focused from the keyboard, rather than left focused by a click. */
        boolean keyboardFocused() {
            return isFocused() && minecraft.getLastInputType().isKeyboard();
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean keyboard = keyboardFocused();
            graphics.fill(getX(), getY(), getRight(), getBottom(), isHovered() || keyboard ? 0xFF6A6E78 : CORNER_COLOR);
            if (keyboard) {
                graphics.renderOutline(getX(), getY(), width, height, 0xFFFFFFFF);
            }
            drawIcon(graphics);
        }

        abstract void drawIcon(GuiGraphics graphics);
    }

    /**
     * Shows how to pose while the mouse is over it or the keyboard is on it. The screen draws that, over everything
     * else; a click only stops here rather than picking what is behind.
     */
    private final class HelpButton extends CornerButton {
        HelpButton(int x, int y) {
            super(x, y, HELP_BUTTON);
        }

        @Override
        public void onPress() {
        }

        /** Silent, as nothing more happens than already shows. */
        @Override
        public void playDownSound(SoundManager sounds) {
        }

        @Override
        void drawIcon(GuiGraphics graphics) {
            graphics.drawCenteredString(font, "?", getX() + width / 2, getY() + 2, 0xFFFFFFFF);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, getMessage());
            MutableComponent all = Component.empty();
            for (Component line : HELP) {
                all.append(line).append(". ");
            }
            output.add(NarratedElementType.HINT, all);
        }
    }

    /**
     * Turns the view a quarter turn each click, the figure's head going round clockwise, to pose a statue as it will be
     * placed: on its side with its front up for a wall, upside down for a ceiling. Its tooltip says which.
     */
    private final class TurnButton extends CornerButton {
        /** A circle with an arrow head on its right, going round clockwise, as {@code ↻}. */
        private static final String[] ICON = {
                "..####..",
                ".#....#.",
                "#....###",
                "#.....#.",
                "#.......",
                "#.......",
                ".#....#.",
                "..####.."};

        TurnButton(int x, int y) {
            super(x, y, TURN);
            updateTooltip();
        }

        @Override
        public void onPress() {
            turns = (turns + 1) % 4;
            updateTooltip();
        }

        private void updateTooltip() {
            Component now = Component.translatable("sable_sailing.statue.turn." + switch (turns) {
                case 0 -> "floor";
                case 2 -> "ceiling";
                default -> "wall";
            });
            setTooltip(Tooltip.create(Component.translatable("sable_sailing.statue.turn.tooltip", now)));
        }

        @Override
        void drawIcon(GuiGraphics graphics) {
            int left = getX() + (width - ICON[0].length()) / 2;
            int top = getY() + (height - ICON.length) / 2;
            for (int row = 0; row < ICON.length; row++) {
                for (int column = 0; column < ICON[row].length(); column++) {
                    if (ICON[row].charAt(column) == '#') {
                        graphics.fill(left + column, top + row, left + column + 1, top + row + 1, 0xFFFFFFFF);
                    }
                }
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** Sends the pose, but only one that stands on the platform; otherwise it is lit red, as the message says why. */
    private final class DoneButton extends Button {
        DoneButton(int x, int y, int width) {
            super(x, y, width, BUTTON_HEIGHT, DONE, button -> finish(), DEFAULT_NARRATION);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            super.renderWidget(graphics, mouseX, mouseY, partialTick);
            if (rig != null && !rig.touchesBase()) {
                graphics.fill(getX() + 1, getY() + 1, getRight() - 1, getBottom() - 1, 0x60FF2020);
                graphics.renderOutline(getX(), getY(), getWidth(), getHeight(), INVALID_COLOR);
            }
        }
    }
}
