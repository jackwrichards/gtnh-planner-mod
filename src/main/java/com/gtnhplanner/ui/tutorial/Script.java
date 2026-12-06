package com.gtnhplanner.ui.tutorial;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.nei.PlanMenu;
import com.gtnhplanner.ui.BoardScreen;
import com.gtnhplanner.ui.Planner;
import com.gtnhplanner.ui.PlannerSettings;
import com.gtnhplanner.ui.card.CardModel;
import com.gtnhplanner.ui.card.RecipeCard;
import com.gtnhplanner.ui.drawer.DrawerCard;
import com.gtnhplanner.ui.drawer.DrawerModel;
import com.gtnhplanner.ui.note.NoteCard;
import com.gtnhplanner.ui.tutorial.Targets.Target;
import com.gtnhplanner.ui.tutorial.Tour.Beat;
import com.gtnhplanner.ui.tutorial.Tour.Scene;
import com.gtnhplanner.ui.world.Minimap;
import com.gtnhplanner.ui.world.PlannerKeys;

import codechicken.nei.recipe.GuiCraftingRecipe;

/**
 * What the tour shows, in order, from a recipe found in NEI to the minimap. Each beat does the clicking first, at a
 * brisk pace, then one note says what it showed. Notes are plain and short: what the thing is, and how to use it.
 * docs/design/tutorial.md has the design.
 */
final class Script {

    private Script() {}

    /** The screen the first beat starts on: the planner (the player is usually there already). */
    static final Scene START = Scene.BOARD;

    static List<Beat> beats() {
        final List<Beat> out = new ArrayList<>();
        recipe(out);
        moving(out);
        numbers(out);
        machine(out);
        drawers(out);
        overview(out);
        sharing(out);
        forced(out);
        power(out);
        plans(out);
        note(out);
        world(out);
        tasks(out);
        end(out);
        return out;
    }

    private static Beat beat(final List<Beat> out) {
        final Beat b = new Beat();
        out.add(b);
        return b;
    }

    // region What the beats point at

    private static boolean boardOpen() {
        return Targets.board() != null;
    }

    private static boolean popupOpen() {
        return Targets.popup()
            .rect() != null;
    }

    /** A sticky note is being written on (keys typed now go to it, and Esc only ends the writing). */
    private static boolean writingNote() {
        final BoardScreen b = Targets.board();
        return b != null && b.canvas()
            .notes()
            .values()
            .stream()
            .anyMatch(NoteCard::editing);
    }

    /** A card making {@code what} (a recipe's, not a generator's). */
    private static Predicate<Node> making(final String what) {
        return n -> n.powerSource == null && n.outputs.stream()
            .anyMatch(
                p -> p.getDisplayName()
                    .toLowerCase(Locale.ROOT)
                    .contains(what));
    }

    private static final Predicate<Node> BENDER = making("iron plate");
    private static final Predicate<Node> ACID = making("sulfuric acid");
    private static final Predicate<Node> ELECTROLYZER = making("oxygen");
    private static final Predicate<Node> TOWER = making("benzene");
    private static final Predicate<Node> MIXER = making("diluted sulfuric acid");
    private static final Predicate<Node> TURBINE = n -> "gas-turbine".equals(n.powerSource);

    /** The cards {@code which} accepts, top left first. */
    private static List<Node> all(final Predicate<Node> which) {
        final List<Node> out = new ArrayList<>();
        final BoardScreen b = Targets.board();
        if (b == null) return out;
        for (final Node n : b.session()
            .graph()
            .getNodes()) if (which.test(n)) out.add(n);
        out.sort(Comparator.comparingInt((Node n) -> n.x + n.y));
        return out;
    }

    /**
     * A recipe and its clone, told apart by the ids noted as the clone was made; a beat started where the last left it
     * (no ids noted) takes the top left one for the first.
     */
    private static final class Pair {

        private final Predicate<Node> kind;
        private UUID first, second;
        /** The first, and its clone. */
        final Predicate<Node> one, two;

        Pair(final Predicate<Node> kind) {
            this.kind = kind;
            one = n -> kind.test(n) && n.id.equals(id(true));
            two = n -> kind.test(n) && n.id.equals(id(false));
        }

        /** Notes the one there is, before it is cloned. */
        void noteFirst() {
            final List<Node> now = all(kind);
            first = now.isEmpty() ? null : now.get(0).id;
            second = null;
        }

        /** Notes the clone: the one that is not the first. */
        void noteSecond() {
            for (final Node n : all(kind)) if (!n.id.equals(first)) second = n.id;
        }

        private UUID id(final boolean one) {
            final List<Node> now = all(kind);
            final UUID noted = one ? first : second;
            for (final Node n : now) if (n.id.equals(noted)) return noted;
            if (now.size() < (one ? 1 : 2)) return null;
            return one ? now.get(0).id : now.get(now.size() - 1).id;
        }

        int count() {
            return all(kind).size();
        }
    }

    private static final Pair BENDERS = new Pair(BENDER);

    /** The recipes share one machine. */
    private static boolean merged(final Predicate<Node> which) {
        final BoardScreen b = Targets.board();
        if (b == null) return false;
        for (final Node n : all(which)) if (b.session()
            .sharedOf(n.id) != null) return true;
        return false;
    }

    /** One of NEI's keys as the player has it bound ("gui.recipe": R, "gui.usage": U). */
    private static String neiKey(final String binding, final String fallback) {
        try {
            final String k = codechicken.nei.NEIClientConfig.getKeyName(binding);
            return k == null || k.isEmpty() ? fallback : k;
        } catch (final RuntimeException | LinkageError e) {
            return fallback;
        }
    }

    private static boolean hasCard(final Predicate<Node> which) {
        return Targets.card(which) != null;
    }

    private static CardModel model(final Predicate<Node> which) {
        final RecipeCard c = Targets.card(which);
        return c == null ? null : c.model();
    }

    private static boolean hasDrawer(final String label) {
        return drawer(label) != null;
    }

    private static DrawerModel drawer(final String label) {
        final BoardScreen b = Targets.board();
        if (b == null) return null;
        for (final DrawerModel d : b.session()
            .drawerModels()
            .values())
            if (d.label.toLowerCase(Locale.ROOT)
                .contains(label.toLowerCase(Locale.ROOT))) return d;
        return null;
    }

    /** How many ports a drawer feeds or takes from. */
    private static int links(final String label) {
        final DrawerModel d = drawer(label);
        return d == null ? 0
            : d.drawer.getLinks()
                .size();
    }

    private static boolean solved() {
        final BoardScreen b = Targets.board();
        return b != null && !b.session()
            .solving();
    }

    private static Target neiNamed(final String name) {
        return Targets.neiItem(named(name), named(name + " cell"), exampleResource(name));
    }

    private static Predicate<ItemStack> named(final String name) {
        return s -> TourRecipes.name(s)
            .equals(name);
    }

    private static Predicate<ItemStack> exampleResource(final String name) {
        return switch (name) {
            case "iron plate" -> stack -> hasOreName(stack, "plateIron");
            case "iron ingot" -> stack -> hasOreName(stack, "ingotIron");
            case "sulfuric acid" -> stack -> "fluid:sulfuricacid".equals(com.gtnhplanner.ui.Resources.keyOf(stack));
            case "benzene" -> stack -> "fluid:benzene".equals(com.gtnhplanner.ui.Resources.keyOf(stack));
            default -> stack -> false;
        };
    }

    private static boolean hasOreName(final ItemStack stack, final String name) {
        for (final int id : net.minecraftforge.oredict.OreDictionary.getOreIDs(stack)) {
            if (name.equals(net.minecraftforge.oredict.OreDictionary.getOreName(id))) return true;
        }
        return false;
    }

    private static ItemStack neiStack(final String name) {
        final List<ItemStack> items = codechicken.nei.ItemList.items;
        if (items == null) return null;
        final int index = Targets.neiIndex(items, named(name), named(name + " cell"), exampleResource(name));
        return index < 0 ? null : items.get(index);
    }

    private static String searchName(final String name) {
        final String localized = TourRecipes.name(neiStack(name));
        return localized.isEmpty() ? name : localized;
    }

    private static void recipesFor(final String name) {
        final ItemStack entry = neiStack(name);
        if (entry == null) return;
        final ItemStack s = entry.copy();
        if (Planner.isPlanner(Minecraft.getMinecraft().currentScreen)) Planner.lookUp(s, false);
        else GuiCraftingRecipe.openRecipeGui("item", s);
    }

    private static Target planButton(final Supplier<TourRecipes.Found> recipe) {
        return () -> {
            final TourRecipes.Found f = recipe.get();
            return f == null ? null
                : Targets.planButton(f.handler(), f.recipe())
                    .rect();
        };
    }

    private static TourRecipes.Found plateRecipe() {
        return TourRecipes.onPage("bend", List.of("iron ingot"), "iron plate");
    }

    private static TourRecipes.Found acidRecipe() {
        return TourRecipes.onPage("large chemical", List.of("sulfur", "oxygen", "water"), "sulfuric acid");
    }

    private static TourRecipes.Found oxygenRecipe() {
        // The plain electrolyzer (not the industrial one), water itself in and oxygen gas out: not blue vitriol water,
        // nor oxygen in cells.
        return TourRecipes.onPage("electroly!industrial", List.of("=water"), "=oxygen");
    }

    private static TourRecipes.Found mixerRecipe() {
        return TourRecipes.onPage("mixer", List.of("=sugar", "=sulfuric acid"), "=diluted sulfuric acid");
    }

    private static TourRecipes.Found benzeneRecipe() {
        final TourRecipes.Found f = TourRecipes.onPage("distill", List.of("wood tar"), "benzene");
        return f != null ? f : TourRecipes.onPage("", List.of(), "benzene");
    }

    /** The plan open now: the plan menu's row for it. */
    private static final Target THIS_PLAN = () -> {
        final com.gtnhplanner.data.flowchart.Graph g = com.gtnhplanner.data.flowchart.Plan.getActiveGraph();
        return g == null ? null
            : Targets.planMenuRow(g.getName())
                .rect();
    };

    private static Target rail(final String id) {
        return Targets.boardPart("rail:" + id);
    }

    private static Target card(final Predicate<Node> which, final RecipeCard.Part part) {
        return Targets.card(which, part);
    }

    private static Target drawerPart(final String label, final DrawerCard.Part part) {
        return Targets.drawer(label, part);
    }

    /** A card's body near its bottom right corner: clear of its ports and keys, so a press there takes the card. */
    private static Target grip(final Predicate<Node> which) {
        return Targets.point(card(which, RecipeCard.Part.BODY), 0.96f, 0.95f);
    }

    /** Sets a number box: opens it, types, and presses Enter. */
    private static Beat setNumber(final Beat b, final Target box, final String value) {
        return b.opens(box)
            .type(Steps::focusedField, value)
            .pause(150)
            .commit();
    }

    /** As {@link #setNumber}, the number worked out as it is typed. */
    private static Beat setNumber(final Beat b, final Target box, final Supplier<String> value) {
        return b.opens(box)
            .typeOf(Steps::focusedField, value)
            .pause(150)
            .commit();
    }

    /** A port's rule set back to Any: its key, then Any in the key's menu. */
    private static Beat any(final Beat b, final Predicate<Node> which, final boolean output, final String name) {
        return b.opens(Targets.portControl(which, output, name, false))
            .click(Targets.popupRow(StatCollector.translateToLocal("gtnhplanner.ui.card.rule_any")));
    }

    /**
     * A card's set count made Exactly (docs/design/up-to.md): its rule word under the machine, then Exactly in the
     * word's menu. An Up to count makes no forced flow, and the steps after this show forced flows.
     */
    private static Beat exactly(final Beat b, final Predicate<Node> which) {
        // Only on a count that was set: with none there is no rule word to click.
        return b.when(
            () -> model(which) != null && model(which).pinned,
            Steps.seq(
                Steps.clickOpens(card(which, RecipeCard.Part.RULE), 0),
                Steps.click(Targets.popupRow(StatCollector.translateToLocal("gtnhplanner.ui.card.rule_exact"))),
                Steps.until(() -> model(which) != null && model(which).node.isMachineCountExact(), 3000)));
    }

    /**
     * Looks a thing up in NEI from the board (searched, hovered, R), turns to a recipe of it and adds that to the plan
     * open now with its plan button, through the plan menu and, when it asks, the machine menu.
     */
    private static Beat addFromNei(final Beat b, final String name, final String tab,
        final Supplier<TourRecipes.Found> recipe, final Predicate<Node> lands) {
        final Target tabKey = Targets.recipeTab(
            h -> h.getRecipeName()
                .toLowerCase(Locale.ROOT)
                .contains(tab));
        final Target button = planButton(recipe);
        return b.click(Targets.neiSearch())
            .typeOf(Steps::neiSearch, () -> searchName(name))
            .pause(200)
            .hover(neiNamed(name), 200)
            .key(neiKey("gui.recipe", "R"), () -> recipesFor(name))
            .until(() -> Targets.recipePage() != null, 4000)
            .pause(200)
            .when(() -> tabKey.rect() != null, Steps.click(tabKey))
            .run(() -> TourRecipes.open(recipe.get()))
            .until(() -> button.rect() != null, 3000)
            .click(button)
            .until(PlanMenu.INSTANCE::isOpen, 2000)
            .hover(THIS_PLAN, 200)
            .click(THIS_PLAN)
            .until(() -> PlanMenu.INSTANCE.isOpen() || hasCard(lands), 2500)
            .when(PlanMenu.INSTANCE::isOpen, Steps.click(Targets.planMenuRow("")))
            .until(() -> hasCard(lands), 5000);
    }

    // endregion

    // region From NEI to a card

    private static void recipe(final List<Beat> out) {
        final Target button = planButton(Script::plateRecipe);
        final Target benderTab = Targets.recipeTab(
            h -> h.getRecipeName()
                .toLowerCase(Locale.ROOT)
                .contains("bend"));
        beat(out).pause(250)
            .click(Targets.neiSearch())
            .typeOf(Steps::neiSearch, () -> searchName("iron plate"))
            .pause(200)
            .hover(neiNamed("iron plate"), 200)
            .key(neiKey("gui.recipe", "R"), () -> recipesFor("iron plate"))
            .until(() -> Targets.recipePage() != null, 4000)
            .pause(200)
            .when(() -> benderTab.rect() != null, Steps.click(benderTab))
            .run(() -> TourRecipes.open(plateRecipe()))
            .until(() -> button.rect() != null, 3000)
            .note(button, StatCollector.translateToLocal("gtnhplanner.ui.tour.add_recipe"));

        final Target bending = Targets.planMenuRow("Bending");
        beat(out).click(button)
            .until(PlanMenu.INSTANCE::isOpen, 2000)
            .hover(Targets.planMenuRow(StatCollector.translateToLocal("gtnhplanner.ui.tabs.new_plan")), 200)
            .click(Targets.planMenuRow(StatCollector.translateToLocal("gtnhplanner.ui.tabs.new_plan")))
            .until(() -> bending.rect() != null || boardOpen(), 2000)
            .when(() -> bending.rect() != null, Steps.seq(Steps.hover(bending, 200), Steps.click(bending)))
            .until(() -> hasCard(BENDER), 5000)
            .rest()
            .noteBare(
                card(BENDER, RecipeCard.Part.BODY),
                StatCollector.translateToLocal("gtnhplanner.ui.tour.first_recipe"));
    }

    // endregion

    // region Getting around

    /**
     * Getting around: a note at the top pointing at nothing (a small mouse, then a key cap, on each line), and the
     * board's camera handed to the player to try it; the plan framed before each, and again as the next beat starts.
     */
    private static void moving(final List<Beat> out) {
        beat(out).add(Steps.fit())
            .pause(400)
            .rest()
            .noteAt(
                "{M} *Middle mouse* to pan.\n{W} *Scroll* to zoom.\n{L} *Left click* to pan, or drag things around.\nTry it, then press next.",
                0.5f,
                0.2f)
            .add(Steps.freeLook());

        beat(out).add(Steps.fit())
            .pause(400)
            .rest()
            .noteAt(
                "{K} *W A S D* or the *arrow keys* to pan.\n{K} *Page Up* and *Page Down*, or *+* and *-*, to zoom.\nTry it, then press next.",
                0.5f,
                0.2f)
            .add(Steps.freeLook());
    }

    // endregion

    // region Numbers to solve for

    private static void numbers(final List<Beat> out) {
        final Target plates = Targets.portControl(BENDER, true, "Iron Plate", true);
        // Framed again, however the player left the board.
        setNumber(
            beat(out).add(Steps.fit())
                .pause(400),
            plates,
            "10").until(() -> model(BENDER) != null && model(BENDER).machines > 0, 4000)
                .until(Script::solved, 3000)
                .rest()
                .note(
                    card(BENDER, RecipeCard.Part.BODY),
                    StatCollector.translateToLocal("gtnhplanner.ui.tour.pin_number"));

        final Target count = card(BENDER, RecipeCard.Part.MACHINES);
        setNumber(any(beat(out), BENDER, true, "Iron Plate"), count, "2")
            .until(() -> model(BENDER) != null && model(BENDER).pinned, 3000)
            .until(Script::solved, 3000)
            .rest()
            .note(count, StatCollector.translateToLocal("gtnhplanner.ui.tour.pin_count"));

        final Target ingots = Targets.portControl(BENDER, false, "Iron Ingot", true);
        setNumber(
            setNumber(beat(out), count, "").until(() -> model(BENDER) != null && !model(BENDER).pinned, 3000),
            ingots,
            "5").until(() -> model(BENDER) != null && model(BENDER).machines > 0, 4000)
                .until(Script::solved, 3000)
                .rest()
                .note(
                    Targets.around(Targets.port(BENDER, false, "Iron Ingot"), ingots),
                    StatCollector.translateToLocal("gtnhplanner.ui.tour.pin_input"));
    }

    // endregion

    // region The machine

    private static void machine(final List<Beat> out) {
        final Target tier = card(BENDER, RecipeCard.Part.TIER);
        beat(out).click(tier)
            .pause(200)
            .click(tier)
            .until(Script::solved, 3000)
            .rest()
            .note(tier, StatCollector.translateToLocal("gtnhplanner.ui.tour.set_tier"));

        beat(out).pause(150)
            .note(
                Targets.around(card(BENDER, RecipeCard.Part.POWER), card(BENDER, RecipeCard.Part.CIRCUIT)),
                StatCollector.translateToLocal("gtnhplanner.ui.tour.power_intro"));

        beat(out).opens(card(BENDER, RecipeCard.Part.SETTINGS))
            .note(Targets.popup(), StatCollector.translateToLocal("gtnhplanner.ui.tour.card_settings"));
    }

    // endregion

    // region Drawers

    private static void drawers(final List<Beat> out) {
        // The ingot rate goes first, so the clone does not copy it.
        any(beat(out).escIf(Script::popupOpen), BENDER, false, "Iron Ingot").run(BENDERS::noteFirst)
            .opens(card(BENDER, RecipeCard.Part.ACTIONS))
            .hover(Targets.popupRow(StatCollector.translateToLocal("gtnhplanner.ui.card.clone")), 200)
            .click(Targets.popupRow(StatCollector.translateToLocal("gtnhplanner.ui.card.clone")))
            .until(() -> BENDERS.count() == 2, 3000)
            .run(BENDERS::noteSecond)
            .pause(300)
            .click(Targets.topKey("fit"))
            .pause(300)
            .rest()
            .note(card(BENDERS.two, RecipeCard.Part.BODY), StatCollector.translateToLocal("gtnhplanner.ui.tour.clone"));

        final Target plates = Targets.port(BENDERS.one, true, "Iron Plate");
        beat(out).drag(plates, Targets.shift(plates, 150, 0))
            .until(() -> hasDrawer("Iron Plate"), 3000)
            .rest()
            .note(
                drawerPart("Iron Plate", DrawerCard.Part.BODY),
                StatCollector.translateToLocal("gtnhplanner.ui.tour.drawer_drag"));

        // Left of the machines, between them: where a source belongs, clear of the cards.
        final Target spot = Targets.shift(Targets.port(BENDERS.one, false, "Iron Ingot"), -150, 110);
        beat(out).click(Targets.neiSearch())
            .typeOf(Steps::neiSearch, () -> searchName("iron ingot"))
            .pause(200)
            .drag(neiNamed("iron ingot"), spot)
            .pause(150)
            .when(() -> codechicken.nei.ItemPanels.itemPanel.draggedStack != null, Steps.click(spot))
            .until(Script::popupOpen, 2500)
            .hover(Targets.popupRow(StatCollector.translateToLocal("gtnhplanner.ui.canvas.add_source")), 200)
            .click(Targets.popupRow(StatCollector.translateToLocal("gtnhplanner.ui.canvas.add_source")))
            .until(() -> hasDrawer("Iron Ingot"), 3000)
            .rest()
            .note(
                drawerPart("Iron Ingot", DrawerCard.Part.BODY),
                StatCollector.translateToLocal("gtnhplanner.ui.tour.drawer_nei"));

        // Both machines wired to both drawers (four wires), and the plates asked of them together.
        final Target ingotDrawer = drawerPart("Iron Ingot", DrawerCard.Part.BODY);
        setNumber(
            beat(out)
                .drag(Targets.port(BENDERS.two, true, "Iron Plate"), drawerPart("Iron Plate", DrawerCard.Part.BODY))
                .until(() -> links("Iron Plate") == 2, 3000)
                .drag(ingotDrawer, Targets.port(BENDERS.one, false, "Iron Ingot"))
                .until(() -> links("Iron Ingot") >= 1, 3000)
                .drag(ingotDrawer, Targets.port(BENDERS.two, false, "Iron Ingot"))
                .until(() -> links("Iron Ingot") == 2, 3000),
            drawerPart("Iron Plate", DrawerCard.Part.RATE),
            "20").until(Script::solved, 3000);
        setNumber(out.get(out.size() - 1), card(BENDERS.one, RecipeCard.Part.MACHINES), "7")
            .until(() -> model(BENDERS.one) != null && model(BENDERS.one).pinned, 3000)
            .until(Script::solved, 3000)
            .rest()
            .note(
                drawerPart("Iron Plate", DrawerCard.Part.RATE),
                StatCollector.translateToLocal("gtnhplanner.ui.tour.drawer_rate"));

        beat(out).click(Targets.topKey("arrange"))
            .until(
                () -> Targets.board() != null && !Targets.board()
                    .canvas()
                    .arranging(),
                20000)
            .pause(200)
            .click(Targets.topKey("fit"))
            .pause(300)
            .rest()
            .note(
                Targets.around(Targets.topKey("arrange"), Targets.topKey("fit")),
                StatCollector.translateToLocal("gtnhplanner.ui.tour.arrange_fit"));
    }

    // endregion

    // region The overview

    private static void overview(final List<Beat> out) {
        beat(out).note(rail("all"), StatCollector.translateToLocal("gtnhplanner.ui.tour.overview"));

        beat(out).note(
            Targets.around(
                rail("section:INPUTS"),
                rail("resource:Iron Ingot"),
                rail("section:OUTPUTS"),
                rail("resource:Iron Plate")),
            StatCollector.translateToLocal("gtnhplanner.ui.tour.flow_colours"));

        beat(out).note(rail("block:MACHINES"), StatCollector.translateToLocal("gtnhplanner.ui.tour.overview_machines"));
    }

    // endregion

    // region One machine for two recipes, undo, and how numbers show

    private static void sharing(final List<Beat> out) {
        // A card clicked without moving it is selected; Shift adds the next to it; two that one machine can run
        // offer to combine.
        final Target selection = Targets.boardPart("selection");
        beat(out).click(Targets.point(card(BENDERS.one, RecipeCard.Part.BODY), 0.9f, 0.85f))
            .pause(150)
            .shiftClick(Targets.point(card(BENDERS.two, RecipeCard.Part.BODY), 0.9f, 0.85f))
            .until(() -> selection.rect() != null, 2000)
            .hover(selection, 250)
            .click(selection)
            .until(() -> merged(BENDER), 3000)
            .rest()
            .note(card(BENDER, RecipeCard.Part.BODY), StatCollector.translateToLocal("gtnhplanner.ui.tour.merge"));

        beat(out).clickUntil(Targets.topKey("undo"), () -> !merged(BENDER), 3)
            .rest()
            .note(
                Targets.around(Targets.topKey("undo"), Targets.topKey("redo")),
                StatCollector.translateToLocal("gtnhplanner.ui.tour.undo_redo"));

        // Each key is turned all the way round, back to where it was.
        final Target rate = Targets.topKey("rate"), power = Targets.topKey("power");
        final Beat units = beat(out);
        for (int i = 0; i < 4; i++) units.click(rate)
            .pause(120);
        units.click(power)
            .pause(250)
            .click(power)
            .rest()
            .note(Targets.around(rate, power), StatCollector.translateToLocal("gtnhplanner.ui.tour.display_buttons"));
    }

    // endregion

    // region Forced inputs and outputs

    /**
     * What flows at a port of a card, a second, its Forced part with it (what the plan brings in or sends out there
     * anyway); 0 when there is no such card or port.
     */
    private static double flow(final Predicate<Node> which, final boolean output, final String name) {
        final CardModel m = model(which);
        if (m == null) return 0;
        for (final CardModel.PortView p : output ? m.outputs : m.inputs) if (p.name()
            .toLowerCase(Locale.ROOT)
            .contains(name.toLowerCase(Locale.ROOT))) return p.perSecond() + p.extra();
        return 0;
    }

    /** Twice as many electrolyzers as the reactor needs for the mixer: they make too much oxygen. */
    private static String tooManyElectrolyzers() {
        final CardModel e = model(ELECTROLYZER);
        final double each = e == null || e.machines <= 0 ? 0 : flow(ELECTROLYZER, true, "Oxygen") / e.machines;
        final double needed = flow(ACID, false, "Oxygen");
        return String.valueOf(each <= 0 ? 10 : Math.max(6, 2 * (long) Math.ceil(needed / each - 1e-6)));
    }

    private static void forced(final List<Beat> out) {
        final Target acid = Targets.portControl(ACID, true, "Sulfuric Acid", true);
        setNumber(addFromNei(beat(out), "sulfuric acid", "large chemical", Script::acidRecipe, ACID).rest(), acid, "20")
            .until(() -> model(ACID) != null && model(ACID).machines > 0, 4000)
            .until(Script::solved, 3000)
            .rest()
            .note(card(ACID, RecipeCard.Part.BODY), StatCollector.translateToLocal("gtnhplanner.ui.tour.many_recipes"));

        // A click on a port is NEI's page of what makes it; a recipe added from there lands wired into the port.
        final Target button = planButton(Script::oxygenRecipe);
        beat(out).click(Targets.port(ACID, false, "Oxygen"))
            .until(() -> Targets.recipePage() != null, 4000)
            .pause(200)
            .run(() -> TourRecipes.open(oxygenRecipe()))
            .until(() -> button.rect() != null, 3000)
            .click(button)
            .until(PlanMenu.INSTANCE::isOpen, 2000)
            .hover(THIS_PLAN, 200)
            .click(THIS_PLAN)
            .until(() -> PlanMenu.INSTANCE.isOpen() || hasCard(ELECTROLYZER), 2500)
            .when(PlanMenu.INSTANCE::isOpen, Steps.click(Targets.planMenuRow("")))
            .until(() -> hasCard(ELECTROLYZER), 5000)
            .until(Script::solved, 3000)
            .rest()
            .note(
                card(ELECTROLYZER, RecipeCard.Part.BODY),
                StatCollector.translateToLocal("gtnhplanner.ui.tour.find_producers"));

        // One electrolyzer pinned exactly: it cannot keep up with the acid set, so the rest of the oxygen has to come
        // in (an Up to count would slow the reactor instead).
        exactly(
            setNumber(beat(out), card(ELECTROLYZER, RecipeCard.Part.MACHINES), "1")
                .until(() -> model(ELECTROLYZER) != null && model(ELECTROLYZER).pinned, 3000),
            ELECTROLYZER).until(Script::solved, 3000)
                .until(
                    () -> Targets.forcedRow(ACID, false, "Oxygen")
                        .rect() != null,
                    4000)
                // The reactor whole on the board, its Forced row in sight.
                .until(() -> card(ACID, RecipeCard.Part.BODY).rect() != null, 2000)
                .rest()
                .note(
                    Targets.forcedRow(ACID, false, "Oxygen"),
                    StatCollector.translateToLocal("gtnhplanner.ui.tour.forced_input"));

        // Right-click an output: NEI's page of what uses it, and the recipe added from there lands wired in. The mixer
        // takes the acid, so the reactor runs free between a pinned electrolyzer and a pinned mixer.
        final Target mixButton = planButton(Script::mixerRecipe);
        beat(out).add(Steps.click(Targets.port(ACID, true, "Sulfuric Acid"), 1))
            .until(() -> Targets.recipePage() != null, 4000)
            .pause(200)
            .run(() -> TourRecipes.open(mixerRecipe()))
            .until(() -> mixButton.rect() != null, 3000)
            .click(mixButton)
            .until(PlanMenu.INSTANCE::isOpen, 2000)
            .hover(THIS_PLAN, 200)
            .click(THIS_PLAN)
            .until(() -> PlanMenu.INSTANCE.isOpen() || hasCard(MIXER), 2500)
            .when(PlanMenu.INSTANCE::isOpen, Steps.click(Targets.planMenuRow("")))
            .until(() -> hasCard(MIXER), 5000)
            .until(Script::solved, 3000)
            .rest()
            .note(
                card(MIXER, RecipeCard.Part.BODY),
                StatCollector.translateToLocal("gtnhplanner.ui.tour.find_consumers"));

        // The mixer pinned low and the electrolyzer high: the oxygen is more than the mixer's acid needs, so something
        // has to leave, as oxygen at the electrolyzer or as acid at the reactor. The slider shares it between them.
        final Beat split = beat(out);
        exactly(
            setNumber(split, card(MIXER, RecipeCard.Part.MACHINES), "1")
                .until(() -> model(MIXER) != null && model(MIXER).pinned, 3000),
            MIXER).until(Script::solved, 3000)
                // The cards show the new answer a frame or two after it comes: the reactor's oxygen is read from them.
                .pause(600);
        setNumber(split, card(ELECTROLYZER, RecipeCard.Part.MACHINES), Script::tooManyElectrolyzers)
            .until(() -> rail("spare:Oxygen").rect() != null, 4000)
            .until(Script::solved, 3000)
            .rest()
            .note(rail("spare:Oxygen"), StatCollector.translateToLocal("gtnhplanner.ui.tour.forced_output"));

        // The slider, slowly to each end and back to the middle: all of the excess leaving as oxygen, then all of it
        // as acid (the reactor running harder), then half and half.
        final Target oxygenBar = rail("sparebar:Oxygen:FILL:0"), acidBar = rail("sparebar:Oxygen:FILL:1");
        beat(out).click(Targets.point(oxygenBar, 0.97f, 0.5f))
            .until(Script::solved, 3000)
            .pause(1000)
            .click(Targets.point(acidBar, 0.97f, 0.5f))
            .until(Script::solved, 3000)
            .pause(1000)
            .click(Targets.point(oxygenBar, 0.5f, 0.5f))
            .until(Script::solved, 3000)
            .rest()
            .note(rail("spare:Oxygen"), StatCollector.translateToLocal("gtnhplanner.ui.tour.split_excess"));
    }

    // endregion

    // region Products, trash and power

    /** The tower's output the trash beats drag out, fixed when they start: its name. */
    private static String side;

    /** The tower's first output that is neither benzene nor wired yet; null for none. */
    private static String sideOutput() {
        final CardModel m = model(TOWER);
        if (m == null) return null;
        for (final CardModel.PortView p : m.outputs) if (!p.wired() && !p.name()
            .toLowerCase(Locale.ROOT)
            .contains("benzene")) return p.name();
        return null;
    }

    private static Target sidePart(final DrawerCard.Part part) {
        return () -> side == null ? null
            : Targets.drawer(side, part)
                .rect();
    }

    /** The trash drawer on the board, by its name: the side output, for a beat started where the last left it. */
    private static String trashed() {
        final BoardScreen b = Targets.board();
        if (b == null) return null;
        for (final DrawerModel d : b.session()
            .drawerModels()
            .values()) if (d.kind == com.gtnhplanner.data.flowchart.Drawer.Kind.TRASH) return d.label;
        return null;
    }

    private static boolean sideIs(final com.gtnhplanner.data.flowchart.Drawer.Kind kind) {
        final DrawerModel d = side == null ? null : drawer(side);
        return d != null && d.kind == kind;
    }

    private static void power(final List<Beat> out) {
        final Target port = () -> side == null ? null
            : Targets.port(TOWER, true, side)
                .rect();
        addFromNei(beat(out), "benzene", "distill", Script::benzeneRecipe, TOWER).run(() -> side = sideOutput())
            .drag(port, Targets.freeNear(port, true, 70, 0))
            .until(() -> side != null && hasDrawer(side), 3000)
            .pause(200)
            .opens(sidePart(DrawerCard.Part.RULE))
            .click(Targets.popupRow(StatCollector.translateToLocal(DrawerCard.TO_TRASH)))
            .until(() -> sideIs(com.gtnhplanner.data.flowchart.Drawer.Kind.TRASH), 2000)
            .until(Script::solved, 3000)
            .rest()
            .note(sidePart(DrawerCard.Part.RULE), StatCollector.translateToLocal("gtnhplanner.ui.tour.trash"));
        beat(out).run(() -> { if (side == null || !hasDrawer(side)) side = trashed(); })
            .when(
                () -> !sideIs(com.gtnhplanner.data.flowchart.Drawer.Kind.PRODUCT),
                Steps.seq(
                    Steps.clickOpens(sidePart(DrawerCard.Part.RULE), 0),
                    Steps.click(Targets.popupRow(StatCollector.translateToLocal(DrawerCard.TO_PRODUCT)))))
            .until(() -> sideIs(com.gtnhplanner.data.flowchart.Drawer.Kind.PRODUCT), 2000)
            .until(Script::solved, 3000)
            .rest()
            .note(sidePart(DrawerCard.Part.BODY), StatCollector.translateToLocal("gtnhplanner.ui.tour.product"));

        beat(out).click(Targets.topKey("nonrecipe"))
            .until(
                () -> Targets.boardPart("picker:sheet")
                    .rect() != null,
                2000)
            .note(Targets.boardPart("picker:sheet"), StatCollector.translateToLocal("gtnhplanner.ui.tour.nonrecipe"));

        // The turbine at HV burns the tower's benzene; everything else the tower takes and makes gets a drawer, and the
        // turbine's power one too, so the whole plan runs. The tower pinned to one says how many turbines that feeds.
        final Target turbineTier = card(TURBINE, RecipeCard.Part.TIER);
        final Beat b = beat(out).hover(Targets.boardPart("picker:Gas Turbine"), 200)
            .click(Targets.boardPart("picker:Gas Turbine"))
            .until(() -> hasCard(TURBINE), 3000)
            .click(turbineTier)
            .pause(200)
            .click(turbineTier)
            .drag(Targets.port(TOWER, true, "Benzene"), card(TURBINE, RecipeCard.Part.BODY))
            .pause(200);
        drawerFor(b, Targets.port(TURBINE, true, "EU"), true, "EU");
        for (final String made : new String[] { "Creosote", "Phenol", "Toluene", "Dimethylbenzene" })
            drawerFor(b, Targets.port(TOWER, true, made), true, made);
        drawerFor(b, Targets.port(TOWER, false, "Wood Tar"), false, "Wood Tar");
        setNumber(b, card(TOWER, RecipeCard.Part.MACHINES), "1")
            .until(() -> model(TOWER) != null && model(TOWER).pinned, 3000)
            .until(Script::solved, 3000)
            .until(() -> card(TURBINE, RecipeCard.Part.BODY).rect() != null, 2000)
            .rest()
            .note(
                card(TURBINE, RecipeCard.Part.BODY),
                StatCollector.translateToLocal("gtnhplanner.ui.tour.plan_power"));
    }

    /**
     * Drags a port out to a drawer of its own, on empty board beside it; a port with one already (the output the
     * trash and product beats used) keeps it, as a second would be refused.
     */
    private static void drawerFor(final Beat b, final Target port, final boolean output, final String label) {
        b.when(
            () -> !hasDrawer(label),
            Steps.seq(
                Steps.drag(port, Targets.freeNear(port, output, output ? 70 : -70, 0)),
                Steps.until(() -> hasDrawer(label), 2500)));
    }

    // endregion

    // region Plans and Community

    private static void plans(final List<Beat> out) {
        beat(out).opens(Targets.boardPart("tab:+"))
            .note(Targets.around(Targets.topKey("tabs"), Targets.popup()), StatCollector.translateToLocal("gtnhplanner.ui.tour.new_plan"));

        beat(out).escIf(Script::popupOpen)
            .rest()
            .note(
                Targets.topKey("share"),
                StatCollector.translateToLocal("gtnhplanner.ui.tour.live_sharing"));

        beat(out).click(Targets.topKey("plans"))
            .until(Script::libraryOpen, 2000)
            .pause(400)
            .rest()
            .note(Targets.topKey("plans"), StatCollector.translateToLocal("gtnhplanner.ui.tour.plans"));

        // The Community shelf, in the library Plans opens.
        beat(out).escIf(Script::popupOpen)
            .when(() -> !libraryOpen(), Steps.click(Targets.topKey("plans")))
            .until(
                () -> Targets.board() != null && Targets.board()
                    .libraryOpen(),
                2000)
            .click(Targets.boardPart("library:shelf:public"))
            .until(Script::publicLoaded, 8000)
            .click(Targets.boardPart("library:search"))
            .type(() -> text -> {
                final BoardScreen b = Targets.board();
                if (b != null && b.key("libraryView") instanceof final com.gtnhplanner.ui.library.LibraryView v)
                    v.searchField()
                        .setText(text);
            }, "oil")
            .pause(400)
            .rest()
            .note(
                Targets.boardPart("library:all"),
                StatCollector.translateToLocal("gtnhplanner.ui.tour.community"));
    }

    private static boolean libraryOpen() {
        return Targets.board() != null && Targets.board()
            .libraryOpen();
    }

    private static boolean publicLoaded() {
        final BoardScreen b = Targets.board();
        return b != null && b.key("libraryView") instanceof final com.gtnhplanner.ui.library.LibraryView v
            && v.publicLoaded();
    }

    // endregion

    // region Sticky notes

    private static void note(final List<Beat> out) {
        final Target empty = Targets.emptyBoard(200, 140);
        final Target note = Targets.note(null, NoteCard.Part.BODY);
        final Target grip = Targets.note(null, NoteCard.Part.RESIZE);
        final Target bigger = Targets.note(null, NoteCard.Part.BIGGER);
        // The whole plan in view first, so there is empty board to write on.
        beat(out).when(Script::libraryOpen, Steps.click(Targets.topKey("plans")))
            .until(() -> !libraryOpen(), 2000)
            .click(Targets.topKey("fit"))
            .pause(400)
            .wheel(empty, 3)
            .pause(150)
            .opensMenu(empty)
            .click(Targets.popupRow(StatCollector.translateToLocal("gtnhplanner.ui.canvas.add_note")))
            .until(() -> note.rect() != null, 2000)
            .until(Script::writingNote, 1500)
            .when(Script::writingNote, Steps.keys(StatCollector.translateToLocal("gtnhplanner.ui.tour.note_example")))
            .pause(200)
            .escIf(Script::writingNote)
            .pause(150)
            .drag(Targets.point(note, 0.4f, 0.3f), Targets.shift(Targets.point(note, 0.4f, 0.3f), 30, 20))
            .drag(Targets.point(grip, 0.7f, 0.7f), Targets.shift(Targets.point(grip, 0.7f, 0.7f), 40, 10))
            .opensMenu(Targets.point(note, 0.5f, 0.6f))
            .click(Targets.popupRow(StatCollector.translateToLocal("gtnhplanner.ui.note.choose_colour")))
            .until(
                () -> Targets.popupRow(StatCollector.translateToLocal("gtnhplanner.ui.note.colour_lime"))
                    .rect() != null,
                2000)
            .click(Targets.popupRow(StatCollector.translateToLocal("gtnhplanner.ui.note.colour_lime")))
            .click(bigger)
            .pause(150)
            .click(bigger)
            .pause(150)
            .click(bigger)
            .rest()
            .note(note, StatCollector.translateToLocal("gtnhplanner.ui.tour.notes"));
    }

    // endregion

    // region In the world: placing, pins and the minimap

    /** The board's zoom now; 1 when it is not open. */
    private static float zoom() {
        final BoardScreen b = Targets.board();
        return b == null ? 1
            : b.session()
                .graph()
                .getZoom();
    }

    private static void world(final List<Beat> out) {
        // Zoomed far out the cards show no keys: in close enough to press the reactor's pin key first. (Under the old
        // glance zoom, 0.42, this allowed for 0.15 more; the glance view now starts at 0.65, past those steps.)
        beat(out).escIf(Script::popupOpen)
            .when(() -> RecipeCard.glanceAt(zoom()), Steps.wheel(card(ACID, RecipeCard.Part.BODY), 4))
            .pause(300)
            .opens(card(ACID, RecipeCard.Part.PLACE))
            .note(Targets.popup(), StatCollector.translateToLocal("gtnhplanner.ui.tour.pins"));

        // The keys as the player has them bound.
        final boolean arrows = PlannerKeys.minimapOnArrows();
        final String move = arrows ? "The arrow keys move it"
            : PlannerKeys.minimapKey("up") + ", "
                + PlannerKeys.minimapKey("left")
                + ", "
                + PlannerKeys.minimapKey("down")
                + " and "
                + PlannerKeys.minimapKey("right")
                + " move it";
        final String in = PlannerKeys.minimapKey("in"), outKey = PlannerKeys.minimapKey("out");
        final Target pins = () -> Rect.of(com.gtnhplanner.ui.world.PinList.bounds());
        beat(out).when(
            () -> Targets.popupRow(StatCollector.translateToLocal("gtnhplanner.ui.card.pin_screen"))
                .rect() != null,
            Steps.click(Targets.popupRow(StatCollector.translateToLocal("gtnhplanner.ui.card.pin_screen"))))
            .pause(200)
            .escIf(Script::popupOpen)
            .opens(Targets.topKey("settings"))
            .click(Targets.settingsSection("gtnhplanner.ui.settings.minimap"))
            .clickUntil(
                Targets.popupRow("gtnhplanner.ui.settings.show_minimap"),
                () -> "gtnhplanner.ui.settings.on".equals(Targets.setting("gtnhplanner.ui.settings.show_minimap")),
                2)
            .clickUntil(
                Targets.settingChoice("gtnhplanner.ui.settings.size", "gtnhplanner.ui.settings.large"),
                () -> "gtnhplanner.ui.settings.large".equals(Targets.setting("gtnhplanner.ui.settings.size")),
                2)
            .clickUntil(
                Targets.settingChoice("gtnhplanner.ui.settings.shape", "gtnhplanner.ui.settings.square"),
                () -> "gtnhplanner.ui.settings.square".equals(Targets.setting("gtnhplanner.ui.settings.shape")),
                2)
            .clickUntil(
                Targets.settingChoice("gtnhplanner.ui.settings.position", "gtnhplanner.ui.settings.top_right"),
                () -> "gtnhplanner.ui.settings.top_right".equals(Targets.setting("gtnhplanner.ui.settings.position")),
                2)
            .click(Targets.settingsSection("gtnhplanner.ui.settings.pins"))
            .clickUntil(
                Targets.popupRow("gtnhplanner.ui.settings.show_pins"),
                () -> "gtnhplanner.ui.settings.on".equals(Targets.setting("gtnhplanner.ui.settings.show_pins")),
                2)
            .clickUntil(
                Targets.settingChoice("gtnhplanner.ui.settings.position", "gtnhplanner.ui.settings.bottom_right"),
                () -> "gtnhplanner.ui.settings.bottom_right"
                    .equals(Targets.setting("gtnhplanner.ui.settings.position")),
                2)
            .pause(200)
            .esc()
            .rest()
            .key(
                "Esc",
                () -> Minecraft.getMinecraft()
                    .displayGuiScreen(new TourScreen()))
            .until(() -> Minecraft.getMinecraft().currentScreen instanceof TourScreen, 2000)
            .note(
                Targets.minimap(),
                "While you play, the *minimap* shows your plan and the *pin list* your pinned machines. Set both up under the gear. "
                    + move
                    + ", "
                    + outKey
                    + " and "
                    + in
                    + " zoom, and "
                    + PlannerKeys.minimapKey("show")
                    + " hides it.")
            .holdKey(arrows ? "→" : PlannerKeys.minimapKey("right"), 450, () -> Minimap.INSTANCE.pan(1, 0))
            .pause(200)
            .holdKey(arrows ? "←" : PlannerKeys.minimapKey("left"), 450, () -> Minimap.INSTANCE.pan(-1, 0))
            .pause(200)
            .key(in, () -> PlannerSettings.setMinimapZoomIndex(PlannerSettings.minimapZoomIndex() + 1))
            .pause(400)
            .key(outKey, () -> PlannerSettings.setMinimapZoomIndex(PlannerSettings.minimapZoomIndex() - 1))
            .pause(200)
            .run(Minimap.INSTANCE::recentre);

    }

    // endregion

    // region Task boards

    private static void tasks(final List<Beat> out) {
        // Back on the board: the reactor goes on a task, on a new task board.
        final Target open = Targets.boardPart("notice:Open");
        beat(out).run(com.gtnhplanner.ui.Planner::open)
            .until(() -> Targets.board() != null, 3000)
            .escIf(Script::popupOpen)
            .opens(card(ACID, RecipeCard.Part.ACTIONS))
            .click(Targets.popupRow(StatCollector.translateToLocal("gtnhplanner.ui.canvas.add_to_task")))
            .until(
                () -> Targets.popupRow(StatCollector.translateToLocal("gtnhplanner.ui.tabs.new_task_board"))
                    .rect() != null,
                2000)
            .click(Targets.popupRow(StatCollector.translateToLocal("gtnhplanner.ui.tabs.new_task_board")))
            .until(() -> open.rect() != null, 3000)
            .rest()
            .note(Targets.boardPart("notices"), StatCollector.translateToLocal("gtnhplanner.ui.tour.task_add"));

        beat(out).click(open)
            .until(Script::popupOpen, 3000)
            .pause(300)
            .rest()
            .note(Targets.popup(), StatCollector.translateToLocal("gtnhplanner.ui.tour.tasks"));
    }

    // endregion

    // region The end

    private static void end(final List<Beat> out) {
        // At the Feedback key, the task's box put away.
        beat(out).escIf(Script::popupOpen)
            .rest()
            .note(Targets.topKey("feedback"), StatCollector.translateToLocal("gtnhplanner.ui.tour.finish"));
    }

    // endregion
}
