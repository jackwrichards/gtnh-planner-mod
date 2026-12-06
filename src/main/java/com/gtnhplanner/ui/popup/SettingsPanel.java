package com.gtnhplanner.ui.popup;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiControls;
import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.Widget;
import com.gtnhplanner.ui.PlannerScale;
import com.gtnhplanner.ui.PlannerSettings;
import com.gtnhplanner.ui.card.CardPaint;
import com.gtnhplanner.ui.sound.Sfx;
import com.gtnhplanner.ui.theme.Hyb;
import com.gtnhplanner.ui.world.PlannerKeys;

/**
 * The planner's settings (the top bar's gear): a box in the middle of the screen in the card's look, its sections down
 * the left and the chosen one's settings on the right, each with the control that fits it: a switch, a row of
 * choices, a slider, the minimap's corner. A change saves at once; the wheel over a control steps it, as on the cards
 * (unless "Scroll changes values" is off).
 */
public final class SettingsPanel extends Widget<SettingsPanel> implements Interactable {

    /** How a setting is shown and set. */
    public enum Kind {
        /** On or off: a switch; a click anywhere on the row flips it. */
        SWITCH,
        /** One of a few named values, side by side. */
        CHOICE,
        /** One of many values in order, along a track. */
        SLIDER,
        /** A corner of the screen, picked on a little screen. */
        CORNER,
        /** Does something (its one name is the key's). */
        BUTTON
    }

    /**
     * A setting: its name, a quiet hint after it (a key, a unit), its control, the names of its values, which one it
     * has now and how to set one by its index; and what it does, small under its name, when it says.
     */
    public record Row(String label, @Nullable String hint, Kind kind, String[] names, IntSupplier at, IntConsumer to,
        @Nullable String about) {

        public Row(final String label, @Nullable final String hint, final Kind kind, final String[] names,
            final IntSupplier at, final IntConsumer to) {
            this(label, hint, kind, names, at, to, null);
        }

        /** The same setting, saying what it does under its name. */
        Row about(final String text) {
            return new Row(label, hint, kind, names, at, to, text);
        }

        public String value() {
            return names[index()];
        }

        int index() {
            return Math.max(0, Math.min(names.length - 1, at.getAsInt()));
        }
    }

    /** A section: its name on the left, a line or two on what it is for (or none), and its settings. */
    private record Section(String name, @Nullable String intro, List<Row> rows) {

        Section(final String name, final List<Row> rows) {
            this(name, null, rows);
        }
    }

    // The box: a title bar, the sections on the left, the settings on the right.
    private static final int W = 380, TITLE = 22, SIDE = 96, SIDE_ROW = 18, ROW = 22, PAD = 6, MIN_ROWS = 7;
    /** A setting's explanation: its size against the names', and its lines' height; a section intro's lines' height. */
    private static final float ABOUT_SCALE = 0.75f;

    private static final int ABOUT_LINE = 8, INTRO_LINE = 10;
    /** The settings box's panel, found again to centre it when the planner's size changes. */
    private static final String PANEL = "gtnhplanner_settings_panel";
    // The controls, right-aligned in their row.
    private static final int RIGHT = W - 10, SWITCH_W = 22, SWITCH_H = 12, CHOICE_H = 16, TRACK_W = 96, VALUE_W = 30,
        SCREEN_W = 28, SCREEN_H = 18, CLOSE = 14;

    private static final int SIDE_FILL = 0xFF1D1F23, SIDE_PICKED = 0xFF2C2F35, SIDE_HOVER = 0xFF26282D,
        ROW_HOVER = 0xFF282A2F, CONTROL = 0xFF2A2C31, CONTROL_HOVER = 0xFF33363C, CONTROL_PICKED = 0xFF4A4D55,
        TRACK = 0xFF3A3C42, TRACK_FILLED = 0xFF8F939C, SWITCH_ON = 0xFF3E8F72;

    /** The section showing, kept while the game runs so the box opens where it was left. */
    private static int shown;

    private final List<Section> sections;
    /** The slider being dragged, or null. */
    @Nullable
    private Row dragging;

    /** The box's height: room for its tallest section. */
    private final int h;

    private SettingsPanel(final List<Section> sections) {
        this.sections = sections;
        int most = MIN_ROWS * ROW;
        for (final Section s : sections) {
            int tall = introH(s);
            for (final Row r : s.rows()) tall += rowH(r);
            most = Math.max(most, tall);
        }
        h = TITLE + PAD + most + PAD;
        size(width(), h);
    }

    /** Opens the settings in the middle of the screen. */
    public static void open(final ModularPanel parent) {
        if (Popup.toggled("settings")) return;
        final SettingsPanel settings = new SettingsPanel(sections());
        final int H = settings.h;
        final int wide = settings.width();
        final Popup popup = new Popup(PANEL, wide, H) {

            @Override
            public void drawBackground(final ModularGuiContext context, final WidgetThemeEntry<?> widgetTheme) {
                // The board behind dims a little; the box in the card's colours, with the card's shadow.
                Hyb.rect(-getArea().x, -getArea().y, PlannerScale.width(), PlannerScale.height(), 0x60000000);
                Hyb.dropShadow(0, 0, getArea().width, getArea().height);
                CardPaint.surface(getArea().width, getArea().height);
            }
        };
        popup.toggledBy("settings");
        popup.child(settings.pos(0, 0));
        Popup.open(parent, popup, (PlannerScale.width() - wide) / 2, (PlannerScale.height() - H) / 2);
    }

    // region The settings

    private static Row toggle(final String label, @Nullable final String hint, final BooleanSupplier get,
        final Consumer<Boolean> set) {
        return new Row(
            label,
            hint,
            Kind.SWITCH,
            new String[] { "gtnhplanner.ui.settings.off", "gtnhplanner.ui.settings.on" },
            () -> get.getAsBoolean() ? 1 : 0,
            i -> set.accept(i == 1));
    }

    /** A key as bound in Controls, for a setting's hint; null when it is bound to none. */
    @Nullable
    private static String key(final net.minecraft.client.settings.KeyBinding binding) {
        return binding.getKeyCode() == 0 ? null : PlannerKeys.label(binding);
    }

    private static Row choice(final String label, @Nullable final String hint, final String[] names,
        final IntSupplier at, final IntConsumer to) {
        return new Row(label, hint, Kind.CHOICE, names, at, to);
    }

    /** A new size lays the planner out again at once, as a resized window would (NEI's list keeps its own). */
    public static void setSize(final int size) {
        if (size == PlannerSettings.size()) return;
        PlannerSettings.setSize(size);
        final Minecraft mc = Minecraft.getMinecraft();
        final net.minecraft.client.gui.ScaledResolution sr = new net.minecraft.client.gui.ScaledResolution(
            mc,
            mc.displayWidth,
            mc.displayHeight);
        if (mc.currentScreen != null)
            mc.currentScreen.setWorldAndResolution(mc, sr.getScaledWidth(), sr.getScaledHeight());
        // ModularUI lays out again only when the game's size changes, which this does not.
        if (!(com.gtnhplanner.ui.Planner.screenOf(mc.currentScreen) instanceof final com.gtnhplanner.ui.BoardScreen board))
            return;
        board.onResize(sr.getScaledWidth(), sr.getScaledHeight());
        // This box stays open, in the middle of the board as it now measures.
        for (final ModularPanel p : board.getPanelManager()
            .getOpenPanels()) {
            if (p.getName() == null || !p.getName()
                .startsWith(PANEL + "_")) continue;
            p.pos((PlannerScale.width() - p.getArea().width) / 2, (PlannerScale.height() - p.getArea().height) / 2);
            p.scheduleResize();
        }
    }

    private static List<Section> sections() {
        final List<Section> out = new ArrayList<>();

        final String[] seeThrough = new String[100 / PlannerSettings.SEE_THROUGH_STEP + 1];
        for (int i = 0; i < seeThrough.length; i++) seeThrough[i] = i * PlannerSettings.SEE_THROUGH_STEP + "%";
        final String[] zoomedOut = new String[(PlannerSettings.ZOOMED_OUT_MAX - PlannerSettings.ZOOMED_OUT_MIN)
            / PlannerSettings.ZOOMED_OUT_STEP + 1];
        for (int i = 0; i < zoomedOut.length; i++)
            zoomedOut[i] = PlannerSettings.ZOOMED_OUT_MIN + i * PlannerSettings.ZOOMED_OUT_STEP + "%";
        out.add(
            new Section(
                StatCollector.translateToLocal("gtnhplanner.ui.settings.board"),
                List.of(
                    choice(
                        "gtnhplanner.ui.settings.size",
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.of_planner"),
                        PlannerSettings.SIZE_NAMES,
                        PlannerSettings::size,
                        SettingsPanel::setSize)
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.size_help")),
                    toggle(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.distant_names"),
                        null,
                        PlannerSettings::zoomedOutNames,
                        PlannerSettings::setZoomedOutNames)
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.distant_names_help")),
                    new Row(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.distant_view"),
                        null,
                        Kind.SLIDER,
                        zoomedOut,
                        () -> (PlannerSettings.zoomedOutPercent() - PlannerSettings.ZOOMED_OUT_MIN)
                            / PlannerSettings.ZOOMED_OUT_STEP,
                        i -> PlannerSettings
                            .setZoomedOutPercent(PlannerSettings.ZOOMED_OUT_MIN + i * PlannerSettings.ZOOMED_OUT_STEP))
                                .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.distant_view_help")),
                    toggle(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.problem_outlines"),
                        null,
                        PlannerSettings::problemOutlines,
                        PlannerSettings::setProblemOutlines)
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.problem_outlines_help")),
                    toggle(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.scroll_values"),
                        null,
                        PlannerSettings::scrollChangesValues,
                        PlannerSettings::setScrollChangesValues)
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.scroll_values_help")),
                    new Row(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.transparency"),
                        null,
                        Kind.SLIDER,
                        seeThrough,
                        () -> PlannerSettings.seeThrough() / PlannerSettings.SEE_THROUGH_STEP,
                        i -> PlannerSettings.setSeeThrough(i * PlannerSettings.SEE_THROUGH_STEP))
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.transparency_help")))));

        final String[] mapSeeThrough = new String[PlannerSettings.MINIMAP_SEE_THROUGH_MAX
            / PlannerSettings.MINIMAP_SEE_THROUGH_STEP + 1];
        for (int i = 0; i < mapSeeThrough.length; i++)
            mapSeeThrough[i] = i * PlannerSettings.MINIMAP_SEE_THROUGH_STEP + "%";
        final String[] zooms = new String[PlannerSettings.MINIMAP_ZOOMS.length];
        for (int i = 0; i < zooms.length; i++) zooms[i] = Math.round(PlannerSettings.MINIMAP_ZOOMS[i] * 100) + "%";
        final PlannerSettings.Corner[] corners = PlannerSettings.Corner.values();
        final String[] cornerNames = new String[corners.length];
        for (int i = 0; i < corners.length; i++) cornerNames[i] = corners[i].label;
        out.add(
            new Section(
                "gtnhplanner.ui.settings.minimap",
                List.of(
                    toggle(
                        "gtnhplanner.ui.settings.show_minimap",
                        key(PlannerKeys.MINIMAP),
                        PlannerSettings::minimap,
                        PlannerSettings::setMinimap),
                    choice(
                        "gtnhplanner.ui.settings.size",
                        null,
                        PlannerSettings.MINIMAP_SIZE_NAMES,
                        PlannerSettings::minimapSizeIndex,
                        PlannerSettings::setMinimapSizeIndex),
                    choice(
                        "gtnhplanner.ui.settings.shape",
                        null,
                        new String[] { "gtnhplanner.ui.settings.circle", "gtnhplanner.ui.settings.square" },
                        () -> PlannerSettings.minimapCircle() ? 0 : 1,
                        i -> PlannerSettings.setMinimapCircle(i == 0)),
                    new Row(
                        "gtnhplanner.ui.settings.position",
                        null,
                        Kind.CORNER,
                        cornerNames,
                        () -> PlannerSettings.minimapCorner()
                            .ordinal(),
                        i -> PlannerSettings.setMinimapCorner(corners[i])),
                    new Row(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.zoom"),
                        key(PlannerKeys.ZOOM_OUT) == null || key(PlannerKeys.ZOOM_IN) == null ? null
                            : key(PlannerKeys.ZOOM_OUT) + " " + key(PlannerKeys.ZOOM_IN),
                        Kind.SLIDER,
                        zooms,
                        PlannerSettings::minimapZoomIndex,
                        PlannerSettings::setMinimapZoomIndex),
                    toggle(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.minimap_focus"),
                        null,
                        PlannerSettings::minimapFollows,
                        PlannerSettings::setMinimapFollows),
                    new Row(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.transparency"),
                        null,
                        Kind.SLIDER,
                        mapSeeThrough,
                        () -> PlannerSettings.minimapSeeThrough() / PlannerSettings.MINIMAP_SEE_THROUGH_STEP,
                        i -> PlannerSettings.setMinimapSeeThrough(i * PlannerSettings.MINIMAP_SEE_THROUGH_STEP)))));

        out.add(
            new Section(
                StatCollector.translateToLocal("gtnhplanner.ui.settings.sound"),
                List.of(
                    choice(
                        "gtnhplanner.ui.settings.sounds",
                        null,
                        PlannerSettings.SOUND_NAMES,
                        PlannerSettings::soundIndex,
                        PlannerSettings::setSoundIndex)
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.sounds_help")))));

        out.add(
            new Section(
                "gtnhplanner.ui.settings.pins",
                List.of(
                    toggle(
                        "gtnhplanner.ui.settings.show_pins",
                        key(PlannerKeys.PIN_LIST),
                        PlannerSettings::pinList,
                        PlannerSettings::setPinList),
                    new Row(
                        "gtnhplanner.ui.settings.position",
                        null,
                        Kind.CORNER,
                        cornerNames,
                        () -> PlannerSettings.pinListCorner()
                            .ordinal(),
                        i -> PlannerSettings.setPinListCorner(corners[i])))));

        final String[] ranges = new String[PlannerSettings.AR_RANGES.length];
        for (int i = 0; i < ranges.length; i++) ranges[i] = Integer.toString(PlannerSettings.AR_RANGES[i]);
        out.add(
            new Section(
                "gtnhplanner.ui.settings.world",
                List.of(
                    toggle(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.world_plan"),
                        PlannerKeys.label(PlannerKeys.AR),
                        PlannerSettings::arLens,
                        PlannerSettings::setArLens)
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.world_plan_help")),
                    toggle(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.cards"),
                        PlannerKeys.held(PlannerKeys.FOCUS),
                        PlannerSettings::arFocus,
                        PlannerSettings::setArFocus)
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.cards_help")),
                    toggle(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.machine_labels"),
                        PlannerKeys.held(PlannerKeys.LABELS),
                        PlannerSettings::arLabels,
                        PlannerSettings::setArLabels)
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.machine_labels_help")),
                    choice(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.wire_labels"),
                        null,
                        PlannerSettings.AR_WIRE_LABEL_NAMES,
                        PlannerSettings::arWireLabels,
                        PlannerSettings::setArWireLabels)
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.wire_labels_help")),
                    choice(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.machines"),
                        null,
                        PlannerSettings.AR_GHOST_NAMES,
                        PlannerSettings::arGhosts,
                        PlannerSettings::setArGhosts)
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.machines_help")),
                    toggle(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.keys_list"),
                        null,
                        PlannerSettings::arKeys,
                        PlannerSettings::setArKeys)
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.keys_list_help")),
                    choice(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.range"),
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.blocks"),
                        ranges,
                        PlannerSettings::arRangeIndex,
                        PlannerSettings::setArRangeIndex)
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.range_help")))));

        final String[] near = new String[PlannerSettings.TASK_DISTANCES.length];
        for (int i = 0; i < near.length; i++) near[i] = Integer.toString(PlannerSettings.TASK_DISTANCES[i]);
        out.add(
            new Section(
                StatCollector.translateToLocal("gtnhplanner.ui.settings.task_locations"),
                List.of(
                    choice(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.locations"),
                        key(PlannerKeys.TASK_SHOW),
                        PlannerSettings.TASK_SHOW_NAMES,
                        PlannerSettings::taskShow,
                        PlannerSettings::setTaskShow)
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.locations_help")),
                    choice(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.distance"),
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.blocks"),
                        near,
                        PlannerSettings::taskDistanceIndex,
                        PlannerSettings::setTaskDistanceIndex)
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.distance_help")),
                    toggle(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.beam"),
                        null,
                        PlannerSettings::taskBeam,
                        PlannerSettings::setTaskBeam)
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.beam_help")),
                    toggle(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.label"),
                        null,
                        PlannerSettings::taskLabel,
                        PlannerSettings::setTaskLabel)
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.label_help")))));

        out.add(
            new Section(
                StatCollector.translateToLocal("gtnhplanner.ui.settings.controls"),
                List.of(
                    new Row(
                        StatCollector.translateToLocal("gtnhplanner.ui.help.controls_title"),
                        null,
                        Kind.BUTTON,
                        new String[] { "gtnhplanner.ui.settings.open" },
                        () -> 0,
                        i -> com.gtnhplanner.ui.BoardScreen.openControls())
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.open_keys_help")),
                    new Row(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.bindings"),
                        null,
                        Kind.BUTTON,
                        new String[] { "gtnhplanner.ui.settings.open" },
                        () -> 0,
                        i -> {
                            final Minecraft mc = Minecraft.getMinecraft();
                            mc.displayGuiScreen(new GuiControls(mc.currentScreen, mc.gameSettings));
                        }).about(StatCollector.translateToLocal("gtnhplanner.ui.settings.bindings_help")),
                    new Row(
                        StatCollector.translateToLocal("gtnhplanner.ui.settings.tour"),
                        null,
                        Kind.BUTTON,
                        new String[] { "gtnhplanner.ui.settings.start_tour" },
                        () -> 0,
                        i -> com.gtnhplanner.ui.tutorial.Tutorial.start())
                            .about(StatCollector.translateToLocal("gtnhplanner.ui.settings.tour_help")))));
        return out;
    }

    // endregion

    // region Where things are (widget-local)

    private Section section() {
        shown = Math.max(0, Math.min(sections.size() - 1, shown));
        return sections.get(shown);
    }

    /** Where the showing section's {@code i}th setting starts: under its intro and the settings before it. */
    private int rowY(final int i) {
        final Section s = section();
        int y = TITLE + PAD + introH(s);
        for (int k = 0; k < i; k++) y += rowH(
            s.rows()
                .get(k));
        return y;
    }

    /** A setting's height: a line, and its explanation's lines under it. */
    private static int rowH(final Row row) {
        return (row.about() == null ? ROW : ROW + aboutLines(row).size() * ABOUT_LINE + 2) + stackedH(row);
    }

    /** Whether a picker is too wide to sit beside its label: it goes on a line of its own under it. */
    private static boolean stacked(final Row row) {
        return row.kind() == Kind.CHOICE
            && RIGHT - choicesWidth(row) < SIDE + 10 + Hyb.width(StatCollector.translateToLocal(row.label())) + 8;
    }

    private static int stackedH(final Row row) {
        return stacked(row) ? CHOICE_H + 4 : 0;
    }

    private static List<String> aboutLines(final Row row) {
        return wrap(row.about(), (W - SIDE - 20) / ABOUT_SCALE);
    }

    /** A section's intro's height, and its lines. */
    private static int introH(final Section s) {
        return s.intro() == null ? 0 : introLines(s).size() * INTRO_LINE + 6;
    }

    private static List<String> introLines(final Section s) {
        return wrap(s.intro(), W - SIDE - 20);
    }

    /** Words in lines no wider than {@code room}. */
    private static List<String> wrap(final String text, final float room) {
        final List<String> lines = new ArrayList<>();
        String line = "";
        for (final String word : text.split(" ")) {
            final String next = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && Hyb.width(next) > room) {
                lines.add(line);
                line = word;
            } else line = next;
        }
        if (!line.isEmpty()) lines.add(line);
        return lines;
    }

    private static int[] sideRect(final int i) {
        return new int[] { 1, TITLE + PAD + i * SIDE_ROW, SIDE - 1, SIDE_ROW };
    }

    private int[] closeRect() {
        return new int[] { width() - 4 - CLOSE, (TITLE - CLOSE) / 2, CLOSE, CLOSE };
    }

    /** The room the pictures of what a section changes take, right of its settings. */
    private static final int PREVIEW_W = 260;

    /** Whether the showing section has a picture of what it changes, and the board has room for it. */
    private boolean previewing() {
        final String name = section().name();
        return (name.equals("gtnhplanner.ui.settings.world") || name.equals("gtnhplanner.ui.settings.minimap"))
            && PlannerScale.width() >= W + PREVIEW_W + 8;
    }

    /** The box's width: its settings, and a picture beside them when the section has one. */
    private int width() {
        return W + (previewing() ? PREVIEW_W : 0);
    }

    /** After the section changes: the box as wide as it now needs, in the middle of the board again. */
    private void relayout() {
        final int w = width();
        if (getArea().width == w) return;
        size(w, h);
        final ModularPanel p = getPanel();
        if (p == null) return;
        p.size(w, h);
        p.pos((PlannerScale.width() - w) / 2, (PlannerScale.height() - h) / 2);
        p.scheduleResize();
    }

    /** The control's box in a row at {@code y}. */
    private static int[] controlRect(final Row row, final int y) {
        return switch (row.kind()) {
            case SWITCH -> new int[] { RIGHT - SWITCH_W, y + (ROW - SWITCH_H) / 2, SWITCH_W, SWITCH_H };
            case CHOICE -> {
                final int w = choicesWidth(row);
                yield stacked(row) ? new int[] { SIDE + 10, y + ROW - 2, w, CHOICE_H }
                    : new int[] { RIGHT - w, y + (ROW - CHOICE_H) / 2, w, CHOICE_H };
            }
            case SLIDER -> new int[] { RIGHT - VALUE_W - 6 - TRACK_W, y + 4, TRACK_W, ROW - 8 };
            case CORNER -> new int[] { RIGHT - SCREEN_W, y + (ROW - SCREEN_H) / 2, SCREEN_W, SCREEN_H };
            case BUTTON -> {
                final int w = Hyb.width(StatCollector.translateToLocal(row.names()[0])) + 16;
                yield new int[] { RIGHT - w, y + (ROW - CHOICE_H) / 2, w, CHOICE_H };
            }
        };
    }

    private static int choiceWidth(final String name) {
        return Hyb.width(name) + 12;
    }

    private static int choicesWidth(final Row row) {
        int w = 1;
        for (final String n : row.names()) w += choiceWidth(StatCollector.translateToLocal(n)) + 1;
        return w;
    }

    /** One choice's box, {@code i} of the row's names, in a row at {@code y}. */
    private static int[] choiceRect(final Row row, final int y, final int i) {
        final int[] c = controlRect(row, y);
        if (row.kind() == Kind.CORNER) {
            // The screen's corners: top right, top left, bottom right, bottom left (the order of Corner).
            final int cw = 10, ch = 6;
            final boolean right = i == 0 || i == 2, bottom = i >= 2;
            return new int[] { right ? c[0] + c[2] - 2 - cw : c[0] + 2, bottom ? c[1] + c[3] - 2 - ch : c[1] + 2, cw,
                ch };
        }
        int x = c[0] + 1;
        for (int k = 0; k < i; k++) x += choiceWidth(StatCollector.translateToLocal(row.names()[k])) + 1;
        return new int[] { x, c[1] + 1, choiceWidth(StatCollector.translateToLocal(row.names()[i])), c[3] - 2 };
    }

    private static boolean in(final int[] r, final int x, final int y) {
        return x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3];
    }

    // endregion

    // region For the tour and the harness (GUI coordinates)

    private int[] abs(final int[] r) {
        return r == null ? null : new int[] { getArea().x + r[0], getArea().y + r[1], r[2], r[3] };
    }

    private int rowIndex(final String label) {
        final List<Row> rows = section().rows();
        for (int i = 0; i < rows.size(); i++) if (rows.get(i)
            .label()
            .equals(label)) return i;
        return -1;
    }

    /** The GUI rectangle {x, y, w, h} of the showing setting whose name contains {@code label}; null for none. */
    public int[] rowRect(final String label) {
        final int i = rowIndex(label);
        return i < 0 ? null
            : abs(
                new int[] { SIDE + 1, rowY(i), W - SIDE - 2, rowH(
                    section().rows()
                        .get(i)) });
    }

    /** The GUI rectangle of one value's choice on a showing setting (a corner too); null for none. */
    public int[] choiceRect(final String label, final String choice) {
        final int i = rowIndex(label);
        if (i < 0) return null;
        final Row row = section().rows()
            .get(i);
        for (int k = 0; k < row.names().length; k++)
            if (row.names()[k].equals(choice)) return abs(choiceRect(row, rowY(i), k));
        return null;
    }

    /** The GUI rectangle of a section's name on the left; null for none. */
    public int[] sectionRect(final String name) {
        for (int i = 0; i < sections.size(); i++) if (sections.get(i)
            .name()
            .equals(name)) return abs(sideRect(i));
        return null;
    }

    /** What a setting shows now, by its name, in whichever section; null for none. */
    public String value(final String label) {
        for (final Section s : sections) for (final Row r : s.rows()) if (r.label()
            .equals(label)) return r.value();
        return null;
    }

    // endregion

    // region Drawing

    private int mouseX() {
        return getContext().getAbsMouseX() - getArea().x;
    }

    private int mouseY() {
        return getContext().getAbsMouseY() - getArea().y;
    }

    @Override
    public boolean canHover() {
        return true;
    }

    @Override
    public void draw(final ModularGuiContext context, final WidgetThemeEntry<?> widgetTheme) {
        final boolean hovering = isHovering();
        final int mx = hovering ? mouseX() : -1, my = hovering ? mouseY() : -1;
        final List<Row> rows = section().rows();

        // The title, and the key that closes the box.
        Hyb.text(StatCollector.translateToLocal("gtnhplanner.ui.settings.title"), 10, (TITLE - 8) / 2f + 1, Hyb.INK);
        final int[] close = closeRect();
        final boolean closeHot = in(close, mx, my);
        if (closeHot) Hyb.rect(close[0], close[1], close[2], close[3], CONTROL_HOVER);
        cross(close[0] + close[2] / 2f, close[1] + close[3] / 2f, closeHot ? Hyb.INK : Hyb.MUTED);
        Hyb.rect(1, TITLE, width() - 2, 1, CardPaint.HAIR);

        // The sections, the one showing marked in gold.
        Hyb.rect(1, TITLE + 1, SIDE - 1, h - TITLE - 2, SIDE_FILL);
        Hyb.rect(SIDE, TITLE + 1, 1, h - TITLE - 2, CardPaint.HAIR);
        // What the section is for, when it says.
        final Section s = section();
        if (s.intro() != null) {
            final List<String> intro = introLines(s);
            for (int i = 0; i < intro.size(); i++)
                Hyb.text(intro.get(i), SIDE + 10, TITLE + PAD + 1 + i * INTRO_LINE, Hyb.MUTED);
        }
        for (int i = 0; i < sections.size(); i++) {
            final int[] r = sideRect(i);
            final boolean picked = i == shown, hot = !picked && in(r, mx, my);
            if (picked || hot) Hyb.rect(r[0], r[1], r[2], r[3], picked ? SIDE_PICKED : SIDE_HOVER);
            if (picked) Hyb.rect(r[0], r[1], 2, r[3], Hyb.GOLD);
            Hyb.text(
                StatCollector.translateToLocal(
                    sections.get(i)
                        .name()),
                r[0] + 9,
                r[1] + (SIDE_ROW - 8) / 2f + 1,
                picked || hot ? Hyb.INK : Hyb.MUTED);
        }

        // The settings, a hairline between them.
        for (int i = 0; i < rows.size(); i++) {
            final Row row = rows.get(i);
            final int y = rowY(i);
            final int rh = rowH(row);
            final boolean rowHot = mx > SIDE && my >= y && my < y + rh && mx < W - 1;
            if (rowHot) Hyb.rect(SIDE + 1, y, W - SIDE - 2, rh, ROW_HOVER);
            if (i > 0 || s.intro() != null) Hyb.rect(SIDE + 8, y, W - SIDE - 16, 1, CardPaint.HAIR);
            if (row.about() != null) {
                final List<String> about = aboutLines(row);
                for (int k = 0; k < about.size(); k++) Hyb.text(
                    about.get(k),
                    SIDE + 10,
                    y + ROW - 3 + stackedH(row) + k * ABOUT_LINE,
                    ABOUT_SCALE,
                    Hyb.MUTED);
            }
            Hyb.text(StatCollector.translateToLocal(row.label()), SIDE + 10, y + (ROW - 8) / 2f + 1, Hyb.INK);
            final int hintX = SIDE + 10 + Hyb.width(StatCollector.translateToLocal(row.label())) + 5;
            if (row.hint() != null
                && hintX + Hyb.width(row.hint()) + 6 <= (stacked(row) ? RIGHT : controlRect(row, y)[0]))
                Hyb.text(row.hint(), hintX, y + (ROW - 8) / 2f + 1, Hyb.MUTED);
            drawControl(row, y, rowHot, mx, my);
        }
        // The picture of what the section changes, beside its settings.
        if (previewing()) {
            Hyb.rect(W, TITLE + 1, 1, h - TITLE - 2, CardPaint.HAIR);
            final int px = W + 8, py = TITLE + PAD + 2, pw = PREVIEW_W - 16, ph = h - TITLE - 2 * PAD - 4;
            if (section().name()
                .equals("gtnhplanner.ui.settings.minimap")) SettingsPreview.minimap(px, py, pw, ph);
            else SettingsPreview.world(px, py, pw, ph);
        }
    }

    private static void cross(final float cx, final float cy, final int colour) {
        for (int d = -3; d <= 3; d++) {
            Hyb.rect(cx + d - 0.5f, cy + d - 0.5f, 1, 1, colour);
            Hyb.rect(cx + d - 0.5f, cy - d - 0.5f, 1, 1, colour);
        }
    }

    private void drawControl(final Row row, final int y, final boolean rowHot, final int mx, final int my) {
        final int[] c = controlRect(row, y);
        final int at = row.index();
        switch (row.kind()) {
            case SWITCH -> {
                final boolean on = at == 1;
                pill(c[0], c[1], c[2], c[3], on ? SWITCH_ON : rowHot ? 0xFF44464D : TRACK);
                final int k = c[3] - 4;
                pill(on ? c[0] + c[2] - 2 - k : c[0] + 2, c[1] + 2, k, k, on ? Hyb.INK : 0xFF9A9CA4);
            }
            case CHOICE, BUTTON -> {
                Hyb.rect(c[0], c[1], c[2], c[3], CardPaint.EDGE);
                final int n = row.names().length;
                for (int i = 0; i < n; i++) {
                    final int[] r = row.kind() == Kind.BUTTON ? new int[] { c[0] + 1, c[1] + 1, c[2] - 2, c[3] - 2 }
                        : choiceRect(row, y, i);
                    final boolean picked = row.kind() == Kind.CHOICE && i == at, hot = in(r, mx, my);
                    Hyb.rect(r[0], r[1], r[2], r[3], picked ? CONTROL_PICKED : hot ? CONTROL_HOVER : CONTROL);
                    Hyb.textCentered(
                        StatCollector.translateToLocal(row.names()[i]),
                        r[0] + r[2] / 2f,
                        r[1] + (r[3] - 8) / 2f + 1,
                        picked || hot || row.kind() == Kind.BUTTON ? Hyb.INK : Hyb.MUTED);
                }
            }
            case SLIDER -> {
                final float f = row.names().length <= 1 ? 0 : at / (float) (row.names().length - 1);
                final int ty = c[1] + c[3] / 2 - 1, kx = Math.round(c[0] + f * (c[2] - 6));
                Hyb.rect(c[0], ty, c[2], 3, TRACK);
                Hyb.rect(c[0], ty, kx - c[0] + 3, 3, TRACK_FILLED);
                final boolean hot = dragging == row || in(c, mx, my);
                Hyb.rect(kx, c[1], 6, c[3], CardPaint.EDGE);
                Hyb.rect(kx + 1, c[1] + 1, 4, c[3] - 2, hot ? 0xFFFFFFFF : Hyb.INK);
                Hyb.textRight(StatCollector.translateToLocal(row.value()), RIGHT, y + (ROW - 8) / 2f + 1, Hyb.INK);
            }
            case CORNER -> {
                // A little screen with a key in each corner; the minimap's lit.
                Hyb.rect(c[0], c[1], c[2], c[3], CardPaint.EDGE);
                Hyb.rect(c[0] + 1, c[1] + 1, c[2] - 2, c[3] - 2, CONTROL);
                for (int i = 0; i < row.names().length; i++) {
                    final int[] r = choiceRect(row, y, i);
                    final boolean hot = in(r, mx, my) || i != at && in(c, mx, my) && nearest(row, y, mx, my) == i;
                    Hyb.rect(r[0], r[1], r[2], r[3], i == at ? Hyb.GOLD : hot ? 0xFF6A6D76 : TRACK);
                }
                Hyb.textRight(StatCollector.translateToLocal(row.value()), c[0] - 6, y + (ROW - 8) / 2f + 1, Hyb.MUTED);
            }
        }
    }

    /** A box with its corners off, a pixel's rounding. */
    private static void pill(final int x, final int y, final int w, final int h, final int colour) {
        Hyb.rect(x + 1, y, w - 2, h, colour);
        Hyb.rect(x, y + 1, 1, h - 2, colour);
        Hyb.rect(x + w - 1, y + 1, 1, h - 2, colour);
    }

    /** The corner of the little screen nearest the mouse. */
    private static int nearest(final Row row, final int y, final int mx, final int my) {
        final int[] c = controlRect(row, y);
        final boolean right = mx >= c[0] + c[2] / 2, bottom = my >= c[1] + c[3] / 2;
        return (bottom ? 2 : 0) + (right ? 0 : 1);
    }

    // endregion

    // region Input

    @Override
    public Result onMousePressed(final int mouseButton) {
        if (mouseButton != 0 && mouseButton != 1) return Result.IGNORE;
        final int mx = mouseX(), my = mouseY();
        if (in(closeRect(), mx, my)) {
            if (getPanel() != null) getPanel().closeIfOpen();
            Sfx.CLOSE.play();
            return Result.SUCCESS;
        }
        for (int i = 0; i < sections.size(); i++) if (in(sideRect(i), mx, my)) {
            if (i != shown) {
                shown = i;
                relayout();
                Hyb.click();
            }
            return Result.SUCCESS;
        }
        final List<Row> rows = section().rows();
        for (int i = 0; i < rows.size(); i++) {
            final Row row = rows.get(i);
            final int y = rowY(i);
            if (my < y || my >= y + rowH(row) || mx <= SIDE) continue;
            final int[] c = controlRect(row, y);
            switch (row.kind()) {
                // The whole row flips a switch.
                case SWITCH -> set(row, 1 - row.index());
                case CHOICE -> {
                    for (int k = 0; k < row.names().length; k++) if (in(choiceRect(row, y, k), mx, my)) set(row, k);
                }
                case CORNER -> {
                    if (in(c, mx, my)) set(row, nearest(row, y, mx, my));
                }
                case SLIDER -> {
                    if (mx >= c[0] - 4 && mx < c[0] + c[2] + 4) {
                        dragging = row;
                        slide(c);
                    }
                }
                case BUTTON -> {
                    if (in(c, mx, my)) {
                        Hyb.click();
                        // As the website's: the box goes, then what the key opens comes up.
                        getPanel().closeIfOpen();
                        row.to()
                            .accept(0);
                    }
                }
            }
            return Result.SUCCESS;
        }
        return Result.SUCCESS;
    }

    @Override
    public void onMouseDrag(final int mouseButton, final long timeSinceClick) {
        if (dragging == null) return;
        final List<Row> rows = section().rows();
        final int i = rows.indexOf(dragging);
        if (i >= 0) slide(controlRect(dragging, rowY(i)));
    }

    @Override
    public boolean onMouseRelease(final int mouseButton) {
        dragging = null;
        return true;
    }

    /** The dragged slider to the value under the mouse. */
    private void slide(final int[] track) {
        final int n = dragging.names().length;
        final float f = (mouseX() - track[0] - 3) / (float) Math.max(1, track[2] - 6);
        set(dragging, Math.round(Math.max(0, Math.min(1, f)) * (n - 1)));
    }

    @Override
    public boolean onMouseScroll(final UpOrDown direction, final int amount) {
        final int mx = mouseX(), my = mouseY(), step = direction == UpOrDown.UP ? 1 : -1;
        if (mx < SIDE && my > TITLE) {
            // Over the sections, the wheel goes through them.
            final int next = Math.max(0, Math.min(sections.size() - 1, shown - step));
            if (next != shown) {
                shown = next;
                relayout();
                Sfx.TICK.play(step > 0 ? 1.12f : 0.9f);
            }
            return true;
        }
        // With "Scroll changes values" off a row takes no wheel.
        if (!PlannerSettings.scrollChangesValues()) return true;
        final List<Row> rows = section().rows();
        for (int i = 0; i < rows.size(); i++) {
            final Row row = rows.get(i);
            final int y = rowY(i);
            if (my < y || my >= y + rowH(row) || mx <= SIDE) continue;
            final int n = row.names().length;
            switch (row.kind()) {
                case SWITCH -> set(row, step > 0 ? 1 : 0);
                case CORNER -> set(row, ((row.index() + step) % n + n) % n);
                case CHOICE, SLIDER -> set(row, Math.max(0, Math.min(n - 1, row.index() + step)));
                case BUTTON -> {}
            }
            return true;
        }
        return true;
    }

    /** Sets a row to its {@code i}th value, with the sound of what changed (nothing when nothing did). */
    private static void set(final Row row, final int i) {
        if (i == row.index()) return;
        final boolean up = i > row.index();
        row.to()
            .accept(i);
        switch (row.kind()) {
            case SWITCH -> (i == 1 ? Sfx.TOGGLE_ON : Sfx.TOGGLE_OFF).play();
            case SLIDER -> Sfx.TICK.play(0.85f + 0.4f * i / Math.max(1, row.names().length - 1));
            case CHOICE, CORNER -> {
                // The Sounds row clicks at its new loudness.
                if (row.label()
                    .equals("gtnhplanner.ui.settings.sounds")) Hyb.click();
                else Sfx.TICK.play(up ? 1.12f : 0.9f);
            }
            case BUTTON -> {}
        }
    }

    // endregion
}
