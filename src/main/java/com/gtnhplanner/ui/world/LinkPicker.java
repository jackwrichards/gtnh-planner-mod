package com.gtnhplanner.ui.world;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.StatCollector;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.ui.Planner;
import com.gtnhplanner.ui.gt.StructureGhosts;
import com.gtnhplanner.ui.theme.Hyb;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Placing a plan card in the world. Started from the card's place key: the planner closes, and the card's machine shows
 * as a ghost on an imaginary block in front of the face under the crosshair (a multiblock standing on it); a left-click
 * places the card there (taking the spot from any other card), and the player stays in the world. R turns it, [ and ]
 * size a structure that comes in sizes. A right-click or Esc gives up; opening the planner ends it too. Also picks up
 * one placement to put it down elsewhere ({@link #move}).
 */
public final class LinkPicker {

    public static final LinkPicker INSTANCE = new LinkPicker();

    @Nullable
    private Graph graph;
    @Nullable
    private UUID nodeId;
    private String name = "";
    @Nullable
    private ItemStack machine;
    private StructureGhosts.Needs needs = StructureGhosts.Needs.NONE;
    /** How many of the card's machines can be placed, and how many have been this time. */
    private int max = 1, placed;
    /**
     * Quarter turns clockwise from the facing it takes (toward the player, or a moved placement's own), and the
     * structure's size (0: as its recipe needs).
     */
    private int turn, size;
    /** The placement being moved, or null when placing. */
    @Nullable
    private int[] moving;
    /** Set from a menu or an event: the screen changes on the next tick, outside them. */
    private boolean starting, finishing;

    private LinkPicker() {}

    /**
     * Starts picking spots for a card, one for each of its {@code machines} (at least one); the planner closes on the
     * next tick.
     */
    public static void start(final Graph graph, final UUID nodeId, final String name, @Nullable final ItemStack machine,
        final StructureGhosts.Needs needs, final int machines) {
        begin(graph, nodeId, name, machine, needs);
        INSTANCE.max = Math.max(1, machines);
    }

    /** Picks up one of a card's placements, to put it down elsewhere as it is (its facing and size kept). */
    static void move(final Graph graph, final UUID nodeId, final String name, @Nullable final ItemStack machine,
        final StructureGhosts.Needs needs, final int[] link) {
        begin(graph, nodeId, name, machine, needs);
        INSTANCE.moving = link.clone();
        INSTANCE.size = WorldLinks.size(link);
    }

    private static void begin(final Graph graph, final UUID nodeId, final String name,
        @Nullable final ItemStack machine, final StructureGhosts.Needs needs) {
        // Placing is done looking at the plan over the world: it comes on, if it was off.
        if (!com.gtnhplanner.ui.PlannerSettings.arLens()) com.gtnhplanner.ui.PlannerSettings.setArLens(true);
        INSTANCE.graph = graph;
        INSTANCE.nodeId = nodeId;
        INSTANCE.name = name == null ? "" : name;
        INSTANCE.machine = machine;
        INSTANCE.needs = needs == null ? StructureGhosts.Needs.NONE : needs;
        INSTANCE.max = 1;
        INSTANCE.placed = 0;
        INSTANCE.turn = 0;
        INSTANCE.size = 0;
        INSTANCE.moving = null;
        INSTANCE.starting = true;
        INSTANCE.finishing = false;
    }

    public static boolean active() {
        return INSTANCE.graph != null && !INSTANCE.starting;
    }

    /** The machine of the card being placed, for its ghost. */
    @Nullable
    static ItemStack machine() {
        return INSTANCE.machine;
    }

    /** The placement picked up to move, while it is: it shows where it goes, not where it was. Else null. */
    @Nullable
    static int[] moving() {
        return active() ? INSTANCE.moving : null;
    }

    /**
     * Where the machine in hand would go now, as a placement {dim, x, y, z, facing, size}, or null when the crosshair
     * is
     * on no block.
     */
    @Nullable
    static int[] preview() {
        final MovingObjectPosition hit = active() ? aim() : null;
        if (hit == null) return null;
        final int[] at = spot(hit);
        return WorldLinks
            .link(Minecraft.getMinecraft().theWorld.provider.dimensionId, at[0], at[1], at[2], facing(), INSTANCE.size);
    }

    /**
     * Whether putting it down takes the card off where it was: moving one placement takes that one, the first of a
     * card's placements all of them.
     */
    static boolean replacing() {
        return INSTANCE.moving != null || INSTANCE.placed == 0;
    }

    /** What the card being placed asks of its structure. */
    static StructureGhosts.Needs needs() {
        return INSTANCE.needs;
    }

    /** The size the structure being placed is set to: 0 for as its recipe needs. */
    static int size() {
        return INSTANCE.size;
    }

    /** The structure being placed, once its ghost is built; null for a single block. */
    @Nullable
    static StructureGhosts.Ghost ghost() {
        return StructureGhosts.peek(INSTANCE.machine, INSTANCE.needs, INSTANCE.size);
    }

    /** How far the crosshair reaches when placing: past the game's reach, to stand back from a big structure. */
    private static final double REACH = 48;

    /**
     * The block face under the crosshair, as far as placing reaches, or null. The plan's placed machines count as
     * blocks: placing builds against their ghosts as against real blocks, so the next machine can go on top of or
     * beside the last.
     */
    @Nullable
    static MovingObjectPosition aim() {
        final Minecraft mc = Minecraft.getMinecraft();
        final net.minecraft.entity.EntityLivingBase eye = mc.renderViewEntity;
        if (eye == null || mc.theWorld == null) return null;
        final MovingObjectPosition hit = eye.rayTrace(REACH, 1f);
        MovingObjectPosition best = hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK ? hit
            : null;
        final Graph g = INSTANCE.graph;
        if (g == null) return best;
        final net.minecraft.util.Vec3 from = eye.getPosition(1f), dir = eye.getLook(1f);
        double limit = best == null ? REACH : best.hitVec.distanceTo(from);
        final int dim = mc.theWorld.provider.dimensionId;
        final Node inHand = node();
        for (final WorldIndex.Entry e : WorldIndex.along(dim, from, dir, limit)) {
            if (e.graph != g || e.node == inHand && hidden(e.link)) continue;
            final double[] box = e.box;
            final double[] face = WorldLinks.enterFace(from, dir, box);
            if (face == null || face[0] >= limit) continue;
            limit = face[0];
            best = onFace(from, dir, face, box);
        }
        return best;
    }

    /**
     * Whether one of the in-hand card's own placements is gone while it is in hand: the one being moved, or all of
     * them before its first placing.
     */
    static boolean hidden(final int[] l) {
        final int[] m = INSTANCE.moving;
        return m != null ? l[1] == m[1] && l[2] == m[2] && l[3] == m[3] : replacing();
    }

    /** A ray's hit on a face of a placed machine's box, as the game reports a block's: the block inside that face. */
    private static MovingObjectPosition onFace(final net.minecraft.util.Vec3 from, final net.minecraft.util.Vec3 dir,
        final double[] face, final double[] box) {
        final double t = face[0];
        final int side = (int) face[1];
        final double px = from.xCoord + dir.xCoord * t, py = from.yCoord + dir.yCoord * t,
            pz = from.zCoord + dir.zCoord * t;
        final int x = side == 4 ? (int) box[0] : side == 5 ? (int) box[3] - 1 : inside(px, box[0], box[3]);
        final int y = side == 0 ? (int) box[1] : side == 1 ? (int) box[4] - 1 : inside(py, box[1], box[4]);
        final int z = side == 2 ? (int) box[2] : side == 3 ? (int) box[5] - 1 : inside(pz, box[2], box[5]);
        return new MovingObjectPosition(x, y, z, side, net.minecraft.util.Vec3.createVectorHelper(px, py, pz));
    }

    private static int inside(final double v, final double lo, final double hi) {
        return (int) Math.max(lo, Math.min(hi - 1, Math.floor(v)));
    }

    /**
     * Where the machine being placed would go for a block face hit: on the spot in front of it, or, for a multiblock,
     * its controller as high above that spot as stands the structure's bottom on it.
     */
    static int[] spot(final MovingObjectPosition hit) {
        final int[] at = WorldLinks.inFront(hit);
        at[1] += StructureGhosts.lift(INSTANCE.machine, INSTANCE.needs, INSTANCE.size);
        return at;
    }

    /**
     * The way the machine being placed would face: its front toward the player (a moved one as it faced), turned by R.
     */
    static int facing() {
        final int[] was = INSTANCE.moving;
        final net.minecraft.entity.EntityLivingBase eye = Minecraft.getMinecraft().renderViewEntity;
        final int base = was != null ? WorldLinks.facing(was)
            : eye == null ? 0 : WorldLinks.facingToward(eye.rotationYaw);
        return (base + INSTANCE.turn) & 3;
    }

    /** The card being placed, while picking. */
    @Nullable
    static Node node() {
        return WorldLinks.node(INSTANCE.graph, INSTANCE.nodeId);
    }

    private void stop() {
        graph = null;
        nodeId = null;
        machine = null;
        moving = null;
        starting = finishing = false;
    }

    @SubscribeEvent
    public void onTick(final TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || graph == null) return;
        final Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || node() == null) {
            stop();
            return;
        }
        if (starting) {
            starting = false;
            mc.displayGuiScreen(null);
        } else if (finishing) stop();
    }

    /**
     * The rotate key (R) turns what is being placed a quarter; the minimap's zoom keys ([ and ]) size a structure that
     * comes in sizes. Each as set in Controls.
     */
    @SubscribeEvent
    public void onKey(final InputEvent.KeyInputEvent event) {
        if (!active() || Minecraft.getMinecraft().currentScreen != null || !Keyboard.getEventKeyState()) return;
        final int key = Keyboard.getEventKey();
        if (PlannerKeys.is(PlannerKeys.ROTATE, key)) {
            turn = (turn + 1) & 3;
            Hyb.click();
        } else if (PlannerKeys.is(PlannerKeys.ZOOM_OUT, key)) resize(-1);
        else if (PlannerKeys.is(PlannerKeys.ZOOM_IN, key)) resize(1);
    }

    private void resize(final int step) {
        final StructureGhosts.Ghost g = ghost();
        if (g == null || !g.sized()) return;
        final int next = Math.max(1, Math.min(g.sizes(), g.size() + step));
        if (next == g.size()) return;
        // Back at the size its recipe needs, it follows the recipe again.
        final StructureGhosts.Ghost auto = StructureGhosts.get(machine, needs, 0);
        size = auto != null && auto.size() == next ? 0 : next;
        Hyb.click();
    }

    /** Left-click places the card on the block; right-click gives up. Neither reaches the game while picking. */
    @SubscribeEvent
    public void onMouse(final MouseEvent event) {
        if (!active() || event.button < 0 || event.button > 1 || Minecraft.getMinecraft().currentScreen != null) return;
        event.setCanceled(true);
        if (!event.buttonstate) return;
        if (event.button == 0) pick();
        else finishing = true;
    }

    /** Esc gives up instead of pausing; the planner opening (its key) ends picking. */
    @SubscribeEvent
    public void onGuiOpen(final GuiOpenEvent event) {
        if (!active()) return;
        if (event.gui instanceof GuiIngameMenu) {
            event.setCanceled(true);
            finishing = true;
        } else if (Planner.isPlanner(event.gui)) stop();
    }

    private void pick() {
        final Minecraft mc = Minecraft.getMinecraft();
        final Node node = node();
        final MovingObjectPosition hit = aim();
        if (node == null || hit == null) return;
        final int[] at = spot(hit);
        final int dim = mc.theWorld.provider.dimensionId;
        // One of this card's machines there already: placing it again would count it twice.
        if (moving == null && placed > 0 && WorldLinks.indexOf(node, dim, at[0], at[1], at[2]) >= 0) {
            WorldView.say(StatCollector.translateToLocal("gtnhplanner.ui.world.already_placed"));
            com.gtnhplanner.ui.sound.Sfx.DENY.play();
            return;
        }
        com.gtnhplanner.ui.sound.Sfx.WORLD_PLACE.play();
        if (moving != null) {
            WorldLinks.relink(graph, node, moving, WorldLinks.link(dim, at[0], at[1], at[2], facing(), size), true);
            WorldView.say("Moved " + name + " to " + at[0] + ", " + at[1] + ", " + at[2]);
            finishing = true;
            return;
        }
        // The first spot this time replaces where the card was; the rest are its other machines.
        final WorldLinks.Hit was = WorldLinks.assign(graph, node, dim, at[0], at[1], at[2], facing(), size, placed > 0);
        placed++;
        WorldView.say(
            "Placed " + name
                + (max > 1 ? " " + placed + " of " + max : "")
                + " at "
                + at[0]
                + ", "
                + at[1]
                + ", "
                + at[2]
                + (was == null || was.node() == node ? "" : ". Taken from " + WorldView.cardName(was.node())));
        if (placed >= max) finishing = true;
    }

    /** What the block under the crosshair is, as its pick-block item, or null. */
    @Nullable
    static ItemStack pickBlock(final Minecraft mc, final MovingObjectPosition hit) {
        try {
            final Block block = mc.theWorld.getBlock(hit.blockX, hit.blockY, hit.blockZ);
            return block == null ? null : block.getPickBlock(hit, mc.theWorld, hit.blockX, hit.blockY, hit.blockZ);
        } catch (final RuntimeException e) {
            return null;
        }
    }

    // region HUD

    /** A picking crosshair in place of the game's. */
    @SubscribeEvent
    public void onCrosshair(final RenderGameOverlayEvent.Pre event) {
        if (event.type != RenderGameOverlayEvent.ElementType.CROSSHAIRS || !active()) return;
        event.setCanceled(true);
        final ScaledResolution sr = event.resolution;
        final float cx = sr.getScaledWidth() / 2f, cy = sr.getScaledHeight() / 2f;
        final boolean onBlock = aim() != null;
        final int c = onBlock ? Hyb.GOLD : Hyb.MUTED;
        // Four corners of a square, and a dot.
        final float r = 6, l = 3;
        for (final int sx : new int[] { -1, 1 }) for (final int sy : new int[] { -1, 1 }) {
            final float x = cx + sx * r, y = cy + sy * r;
            Hyb.rect(sx < 0 ? x : x - l + 1, y, l, 1, c);
            Hyb.rect(x, sy < 0 ? y : y - l + 1, 1, l, c);
        }
        Hyb.rect(cx - 0.5f, cy - 0.5f, 1, 1, c);
        // The hotbar draws next and expects textures on.
        GL11.glColor4f(1, 1, 1, 1);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
    }

    /** What is being placed and how, at the top of the screen. */
    @SubscribeEvent
    public void onOverlay(final RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || !active()) return;
        final Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen != null || mc.gameSettings.hideGUI) return;
        final StructureGhosts.Ghost g = ghost();
        final String title = (moving != null
            ? StatCollector.translateToLocalFormatted("gtnhplanner.ui.placement.move", name)
            : StatCollector.translateToLocalFormatted("gtnhplanner.ui.placement.place", name))
            + (max > 1 ? StatCollector.translateToLocalFormatted("gtnhplanner.ui.placement.progress", placed + 1, max)
                : "")
            + (g == null ? "" : "   " + dimensions(g));
        final String rotate = PlannerKeys.label(PlannerKeys.ROTATE);
        final String how = placed > 0 ? StatCollector.translateToLocalFormatted("gtnhplanner.ui.placement.next", rotate)
            : g != null && g.sized()
                ? StatCollector.translateToLocalFormatted(
                    "gtnhplanner.ui.placement.sized",
                    rotate,
                    PlannerKeys.label(PlannerKeys.ZOOM_OUT),
                    PlannerKeys.label(PlannerKeys.ZOOM_IN))
                : StatCollector.translateToLocalFormatted("gtnhplanner.ui.placement.first", rotate);
        final int w = Math.max(Hyb.width(title) + 22, Hyb.width(how)) + 12, h = 29;
        final float x = (event.resolution.getScaledWidth() - w) / 2f, y = 6;
        titleAt = new int[] { (int) x - 1, (int) y - 1, w + 2, h + 2 };
        Hyb.rect(x - 1, y - 1, w + 2, h + 2, Hyb.FRAME);
        Hyb.rect(x, y, w, h, 0xE0141414);
        if (machine != null) Hyb.item(machine, x + 5, y + 3, 12, 0);
        GL11.glDisable(GL11.GL_LIGHTING);
        Hyb.text(title, x + (machine != null ? 21 : 6), y + 5, Hyb.GOLD);
        Hyb.text(how, x + 6, y + 17, Hyb.MUTED);
        GL11.glColor4f(1, 1, 1, 1);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }

    @Nullable
    private static int[] titleAt;

    /** Where the title is drawn {x, y, w, h} while placing, or null: the note and the cards keep out of its way. */
    @Nullable
    static int[] titleBounds() {
        return active() ? titleAt : null;
    }

    /** A structure's size in blocks, across, high and deep as it faces you: "3 x 7 x 3". */
    static String dimensions(final StructureGhosts.Ghost g) {
        return (g.maxX() - g.minX() + 1) + " x " + (g.maxY() - g.minY() + 1) + " x " + (g.maxZ() - g.minZ() + 1);
    }

    // endregion
}
