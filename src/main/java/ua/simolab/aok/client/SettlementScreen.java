package ua.simolab.aok.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.core.economy.Money;
import ua.simolab.aok.network.Net;
import ua.simolab.aok.world.BuildingType;
import ua.simolab.aok.world.Goods;

/** Меню поселення: різьблена рамка, знамено культури та чотири вкладки. Показує лише дані, що надіслав сервер. */
public final class SettlementScreen extends Screen {
    private static final int W = 400;
    private static final int H = 225;
    private static final ResourceLocation FRAME = AgeOfKingdoms.id("textures/gui/settlement_frame.png");
    private static final FontDescription UI = new FontDescription.Resource(AgeOfKingdoms.id("ui"));
    private static final FontDescription BOLD = new FontDescription.Resource(AgeOfKingdoms.id("ui_bold"));
    private static final FontDescription TITLE = new FontDescription.Resource(AgeOfKingdoms.id("title"));
    private static final int TEXT = 0xFFF0E2C4;
    private static final int BRIGHT = 0xFFFFF0D2;
    private static final int DIM = 0xFFC2AA86;
    private static final int GOLD = 0xFFEEBF5E;
    private static final int GREEN = 0xFFA9CF74;
    private static final int RED = 0xFFE58A6C;
    private static final String[] TABS = {"overview", "people", "economy", "build", "army", "chiefs", "diplo"};

    private CompoundTag data;
    private int tab;
    private int page;
    private static final int GOODS = 7, ROWS = 6;
    private int left;
    private int top;
    private int refresh;

    public SettlementScreen(CompoundTag data) {
        super(Component.literal(data.getStringOr("name", "")));
        this.data = data;
    }

    public void update(CompoundTag fresh) {
        data = fresh;
        rebuildWidgets();
    }

    /** Панель королівства — окрема від вкладок (кнопка ліворуч або клавіша K). */
    public void realm() { show(TABS.length); }

    private String tabName() { return tab < TABS.length ? TABS[tab] : "realm"; }

    public void show(int which) {
        tab = which;
        page = 0;
        rebuildWidgets();
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (++refresh % 40 == 0) ask("refresh", "", 0);
    }

    /** Команда з кнопкою-відповіддю в чаті; меню закривається, щоб чат було видно. */
    private void chat(String command) {
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.connection.sendCommand(command);
            onClose();
        }
    }

    private void ask(String what, String arg, int amount) { Net.ask(data.getStringOr("id", ""), what, arg, amount); }

    private static Component gui(String key, Object... args) { return Component.translatable("gui." + AgeOfKingdoms.ID + "." + key, args); }

    private boolean manage() { return data.getBooleanOr("manage", false); }

    private int color() {
        return switch (data.getStringOr("culture", "nord")) {
            case "english" -> 0xFF2A6040;
            case "roman" -> 0xFF96221E;
            case "japanese" -> 0xFF34323E;
            default -> 0xFF26487A;
        };
    }

    // ---- кнопки

    private final class Board extends AbstractWidget {
        private final boolean active;
        private final FontDescription face;
        private final Runnable action;

        Board(int x, int y, int w, int h, Component text, boolean selected, FontDescription face, Runnable action) {
            super(left + x, top + y, w, h, text);
            this.active = selected;
            this.face = face;
            this.action = action;
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float dt) {
            int x = getX(), y = getY(), r = x + width, b = y + height;
            g.fill(x, y, r, b, 0xFF1E120C);
            g.fill(x + 1, y + 1, r - 1, b - 1, active ? 0xFFDCAA42 : isHovered() ? 0xFFA67A4C : 0xFF7E5A3A);
            g.fill(x + (active ? 2 : 1), y + 2, r - (active ? 2 : 1), b - (active ? 2 : 1), active ? color() : isHovered() ? 0xFF6E4C30 : 0xFF583C26);
            Component t = font(getMessage(), face);
            int w = font.width(t);
            SettlementScreen.this.text(g, t, x + (width - w) / 2, y + (height - 9) / 2, active ? BRIGHT : 0xFFE4D0AC);
        }

        @Override public void onClick(MouseButtonEvent e, boolean twice) { action.run(); }

        @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }

    private void board(int x, int y, int w, int h, Component text, boolean on, Runnable r) { addRenderableWidget(new Board(x, y, w, h, text, on, UI, r)); }

    private static boolean shift() { return Minecraft.getInstance().hasShiftDown(); }

    @Override protected void init() {
        left = (width - W) / 2;
        top = Math.max(0, (height - H) / 2);
        int x = 97;
        // Вкладки ділять ширину рамки (97..378) порівну за довжиною назв: жодна не вилазить за край.
        int text = 0;
        for (String name : TABS) text += font.width(font(gui("tab." + name), UI));
        int gap = 2, pad = Math.max(2, Math.min(10, (281 - text - gap * (TABS.length - 1)) / TABS.length));
        for (int i = 0; i < TABS.length; i++) {
            Component t = gui("tab." + TABS[i]);
            int w = font.width(font(t, UI)) + pad, n = i;
            if (i == TABS.length - 1) w = Math.max(w, 378 - x);
            addRenderableWidget(new Board(x, 69, Math.min(w, 378 - x), 15, t, tab == i, UI, () -> show(n)));
            x += w + gap;
        }
        board(8, 192, 76, 16, gui("realm_btn"), tab == TABS.length, () -> realm());
        switch (tabName()) {
            case "people" -> {
                ListTag l = data.getListOrEmpty("citizens");
                int pages = Math.max(1, (l.size() + 7) / 8);
                page = Math.min(page, pages - 1);
                for (int i = 0; i < 8 && page * 8 + i < l.size(); i++) {
                    CompoundTag c = l.getCompoundOrEmpty(page * 8 + i);
                    Component job = Component.translatable("profession." + AgeOfKingdoms.ID + "." + c.getStringOr("job", "none"));
                    board(196, 88 + i * 13, 78, 12, job, false, () -> { if (manage()) ask("job", c.getStringOr("id", ""), 0); });
                }
                if (pages > 1) {
                    board(290, 192, 16, 13, Component.literal("<"), false, () -> { page = Math.max(0, page - 1); rebuildWidgets(); });
                    board(360, 192, 16, 13, Component.literal(">"), false, () -> { page = Math.min(pages - 1, page + 1); rebuildWidgets(); });
                }
            }
            case "economy" -> {
                int pages = (Goods.ORDER.size() + GOODS - 1) / GOODS;
                page = Math.min(page, pages - 1);
                for (int i = 0; i < GOODS && page * GOODS + i < Goods.ORDER.size(); i++) {
                    String good = Goods.ORDER.get(page * GOODS + i);
                    board(242, 105 + i * 13, 13, 12, Component.literal("+"), false, () -> ask("put", good, shift() ? 2304 : 16));
                    board(257, 105 + i * 13, 13, 12, Component.literal("−"), false, () -> ask("take", good, shift() ? 64 : 16));
                }
                if (pages > 1) {
                    board(98, 196, 16, 12, Component.literal("<"), false, () -> { page = Math.max(0, page - 1); rebuildWidgets(); });
                    board(222, 196, 16, 12, Component.literal(">"), false, () -> { page = Math.min(pages - 1, page + 1); rebuildWidgets(); });
                }
                if (manage()) {
                    // Королівські смарагди: що можна за них отримати.
                    int wage = data.getIntOr("wage", 10), tax = data.getIntOr("tax", 10);
                    board(332, 104, 12, 12, Component.literal("−"), false, () -> ask("wage", "", wage - 1));
                    board(364, 104, 12, 12, Component.literal("+"), false, () -> ask("wage", "", wage + 1));
                    board(332, 120, 12, 12, Component.literal("−"), false, () -> ask("tax", "", Math.max(0, tax - 5)));
                    board(364, 120, 12, 12, Component.literal("+"), false, () -> ask("tax", "", tax + 5));
                }
                board(288, 176, manage() ? 43 : 88, 13, gui("put"), false, () -> ask("coins_in", "", shift() ? 2304 : 100));
                if (manage()) {
                    board(333, 176, 43, 13, gui("take"), false, () -> ask("coins_out", "", shift() ? 1000 : 100));
                    // Королівські смарагди: що можна за них отримати.
                    board(288, 191, 88, 13, gui("emeralds", data.getIntOr("gems", 0)), false, () -> chat("aok emeralds"));
                }
            }
            case "realm" -> {
                ListTag towns = data.getListOrEmpty("realm");
                for (int i = 0; i < Math.min(4, towns.size()); i++) {
                    CompoundTag e = towns.getCompoundOrEmpty(i);
                    String id = e.getStringOr("id", "");
                    if (!e.getBooleanOr("here", false)) board(330, 100 + i * 12, 46, 11, gui("realm_tp"), false, () -> chat("aok travel " + id));
                }
                ListTag sites = data.getListOrEmpty("sites");
                int pages = Math.max(1, (sites.size() + 3) / 4);
                page = Math.min(page, pages - 1);
                for (int i = 0; i < 4 && page * 4 + i < sites.size(); i++) {
                    CompoundTag e = sites.getCompoundOrEmpty(page * 4 + i);
                    int n = e.getIntOr("index", 0);
                    board(330, 160 + i * 12, 22, 11, gui("realm_way"), false, () -> chat("aok track " + n));
                    if (data.getBooleanOr("op", false)) {
                        String tp = "tp @s " + e.getIntOr("x", 0) + " " + (e.getIntOr("y", 64) + 2) + " " + e.getIntOr("z", 0);
                        board(354, 160 + i * 12, 22, 11, gui("realm_tp_short"), false, () -> chat(tp));
                    }
                }
                if (pages > 1) {
                    board(290, 150, 16, 9, Component.literal("<"), false, () -> { page = Math.max(0, page - 1); rebuildWidgets(); });
                    board(360, 150, 16, 9, Component.literal(">"), false, () -> { page = Math.min(pages - 1, page + 1); rebuildWidgets(); });
                }
                // Швидкі справи королівства — одним кліком, без команд.
                String[][] quick = {{"realm_gems", "aok emeralds"}, {"realm_buildings", "aok buildings"}, {"realm_squads", "aok squads"}, {"realm_siege", "aok siege"}};
                for (int i = 0; i < quick.length; i++) {
                    String cmd = quick[i][1];
                    board(98 + i * 70, 211, 68, 12, gui(quick[i][0]), false, () -> chat(cmd));
                }
            }
            case "chiefs" -> {
                if (!manage()) break;
                ListTag sq = data.getListOrEmpty("squads");
                for (int i = 0; i < sq.size(); i++) {
                    CompoundTag q = sq.getCompoundOrEmpty(i);
                    int n = q.getIntOr("index", i + 1), y = 90 + i * 56;
                    boolean home = q.getStringOr("state", "home").equals("home");
                    board(288, y, 88, 13, gui(q.getStringOr("commander", "").isEmpty() ? "chief_pick" : "chief_change"), false, () -> chat("aok squad " + n + " commander"));
                    if (home) {
                        board(288, y + 15, 43, 13, n("+10"), false, () -> chat("aok squad " + n + " add 10"));
                        board(333, y + 15, 43, 13, n("−10"), false, () -> chat("aok squad " + n + " add -10"));
                        board(288, y + 30, 43, 13, gui(q.getBooleanOr("led", false) ? "chief_unlead" : "chief_lead"), false, () -> chat("aok squad " + n + " lead"));
                        board(333, y + 30, 43, 13, gui("chief_targets"), false, () -> chat("aok squad " + n + " targets"));
                    }
                }
                board(98, 200, 120, 12, gui("chief_famous"), false, () -> chat("aok emeralds"));
            }
            case "diplo" -> {
                if (!manage()) break;
                ListTag l = data.getListOrEmpty("diplomacy");
                for (int i = 0; i < l.size(); i++) {
                    CompoundTag e = l.getCompoundOrEmpty(i);
                    if (!e.getBooleanOr("known", false)) continue;
                    String c = e.getStringOr("culture", "nord"), st = e.getStringOr("status", "PEACE");
                    int y = 101 + i * 26;
                    board(238, y, 33, 12, gui("diplo.gift"), false, () -> ask("diplo", "gift:" + c, 1));
                    board(273, y, 33, 12, gui(st.equals("WAR") ? "diplo.peace" : "diplo.war"), false, () -> ask("diplo", (st.equals("WAR") ? "peace:" : "war:") + c, 1));
                    board(308, y, 33, 12, gui("diplo.ally"), false, () -> ask("diplo", "ally:" + c, 1));
                    board(343, y, 33, 12, gui("diplo.tribute"), false, () -> ask("diplo", "tribute:" + c, 1));
                }
            }
            case "army" -> {
                if (!manage()) break;
                board(288, 90, 43, 13, gui("recruit"), false, () -> ask("recruit", "", 1));
                board(333, 90, 43, 13, gui("dismiss"), false, () -> ask("dismiss", "", 1));
                // Окремі загони з полководцями: керування в чаті кнопками.
                board(288, 105, 43, 13, gui("squads"), false, () -> chat("aok squads"));
                // Облогові знаряддя: будувати й дивитися розрахунки.
                board(333, 105, 43, 13, gui("siege"), false, () -> chat("aok siege"));
                board(288, 124, 88, 13, gui("army.follow"), false, () -> ask("army", "follow", 1));
                board(288, 139, 88, 13, gui("army.home"), false, () -> ask("army", "home", 1));
                // Рог лишився предметом; у меню — лише корабель.
                board(288, 158, 88, 13, gui("ship"), false, () -> ask("ship", "", 1));
                if (data.getIntOr("exp_left", -1) < 0) {
                    String[] dirs = {"n", "e", "s", "w"};
                    // Похід: перший рядок — куди (клік міняє сторону світу), другий — скільки людей і «Іти».
                    board(288, 174, 88, 13, gui("exp_to", gui("dir_long." + dirs[Math.floorMod(data.getIntOr("exp_dir", 0), 4)])), false, () -> ask("exp_dir", "", 1));
                    board(288, 189, 43, 13, gui("exp_people", data.getIntOr("exp_size", 30)), false, () -> ask("exp_size", "", 1));
                    board(333, 189, 43, 13, gui("exp_go"), false, () -> ask("exp_go", "", 1));
                }
                ListTag l = data.getListOrEmpty("targets");
                for (int i = 0; i < Math.min(4, l.size()); i++) {
                    CompoundTag e = l.getCompoundOrEmpty(i);
                    boolean own = e.getBooleanOr("own", false);
                    String tid = e.getStringOr("id", "");
                    // Куди вже пішла дружина — там кнопка «Відкликати».
                    if (e.getBooleanOr("active", false)) board(222, 152 + i * 13, 50, 12, gui("recall"), false, () -> ask("army", "home", 1));
                    else board(222, 152 + i * 13, 50, 12, gui(own ? "defend" : "raid"), false, () -> ask("army", (own ? "defend:" : "raid:") + tid, 1));
                }
            }
            case "build" -> {
                BuildingType[] all = BuildingType.values();
                int pages = (all.length + ROWS - 1) / ROWS;
                page = Math.min(page, pages - 1);
                int stage = data.getIntOr("stage", 1);
                for (int i = 0; i < ROWS && page * ROWS + i < all.length; i++) {
                    BuildingType t = all[page * ROWS + i];
                    int by = 88 + i * 17;
                    if (!manage()) continue;
                    if (t != BuildingType.TOWN_HALL && t.stage <= stage) board(306, by, 52, 13, gui(t == BuildingType.WALL ? "raise" : "order"), false, () -> ask("order", t.id, 1));
                    int lv = data.getCompoundOrEmpty("levels").getIntOr(t.id, 0);
                    if (t.upgradable() && lv > 0 && lv < BuildingType.MAX_LEVEL) board(361, by, 15, 13, Component.literal("↑"), false, () -> ask("upgrade", t.id, 1));
                }
                // Кожна будівля окремо: поліпшити, перенести, знести (список у чаті з кнопками).
                if (manage()) board(98, 200, 80, 12, gui("mybuildings"), false, () -> chat("aok buildings"));
                if (pages > 1) {
                    board(290, 200, 16, 12, Component.literal("<"), false, () -> { page = Math.max(0, page - 1); rebuildWidgets(); });
                    board(360, 200, 16, 12, Component.literal(">"), false, () -> { page = Math.min(pages - 1, page + 1); rebuildWidgets(); });
                }
            }
            default -> {}
        }
    }

    // ---- малювання

    private static MutableComponent font(Component c, FontDescription f) { return c.copy().withStyle(s -> s.withFont(f)); }

    private void text(GuiGraphics g, Component c, int x, int y, int color) { g.drawString(font, c, x, y, color, true); }

    private void at(GuiGraphics g, Component c, FontDescription f, int x, int y, int color) { text(g, font(c, f), left + x, top + y, color); }

    private void right(GuiGraphics g, Component c, FontDescription f, int x, int y, int color) {
        Component t = font(c, f);
        text(g, t, left + x - font.width(t), top + y, color);
    }

    private static Component n(Object o) { return Component.literal(String.valueOf(o)); }

    /** Сума монетами справа наліво. */
    private void money(GuiGraphics g, long sum, int x, int y, int color) {
        long a = Math.abs(sum);
        long[] parts = {a % Money.SILVER, a % Money.GOLD / Money.SILVER, a / Money.GOLD};
        int[] tone = {0xFFC9764A, 0xFFC3CAD0, 0xFFE6B23F};
        boolean any = false;
        for (int i = 0; i < 3; i++) {
            if (parts[i] == 0 && !(i == 0 && a == 0)) continue;
            any = true;
            g.fill(left + x - 5, top + y + 2, left + x, top + y + 7, 0xFF20140C);
            g.fill(left + x - 5, top + y + 1, left + x - 1, top + y + 6, tone[i]);
            Component t = font(n(parts[i]), BOLD);
            x -= 7 + font.width(t);
            text(g, t, left + x, top + y, color);
            x -= 4;
        }
        if (any && sum < 0) at(g, n("−"), BOLD, x - 5, y, color);
    }

    private void line(GuiGraphics g, int x0, int x1, int y) {
        g.fill(left + x0, top + y, left + x1, top + y + 1, 0xFF26190F);
        g.fill(left + x0, top + y + 1, left + x1, top + y + 2, 0xFF503928);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float dt) {
        g.fill(0, 0, width, height, 0x70100A06);
        g.blit(RenderPipelines.GUI_TEXTURED, FRAME, left, top, 0, 0, W, H, W, H);
        String culture = data.getStringOr("culture", "nord");
        g.blit(RenderPipelines.GUI_TEXTURED, AgeOfKingdoms.id("textures/gui/" + culture + "_flag.png"), left + 15, top + 41, 0, 0, 64, 64, 48, 48, 48, 48);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float dt) {
        super.render(g, mx, my, dt);
        Component people = font(Component.translatable("culture." + AgeOfKingdoms.ID + "." + data.getStringOr("culture", "nord")), BOLD);
        text(g, people, left + 44 - font.width(people) / 2, top + 122, BRIGHT);
        at(g, Component.literal(data.getStringOr("name", "")), TITLE, 98, 43, BRIGHT);
        at(g, gui("day", Component.translatable("stage." + AgeOfKingdoms.ID + "." + (data.getBooleanOr("capital", false) ? 4 : data.getIntOr("stage", 1))), data.getIntOr("day", 1)), UI, 98, 56, DIM);
        right(g, gui("treasury"), UI, 376, 43, DIM);
        money(g, data.getLongOr("treasury", 0), 376, 55, BRIGHT);
        switch (tabName()) {
            case "people" -> people(g);
            case "economy" -> economy(g);
            case "build" -> build(g);
            case "army" -> army(g);
            case "diplo" -> diplo(g);
            case "chiefs" -> chiefs(g);
            case "realm" -> realmPanel(g);
            default -> overview(g);
        }
    }

    private void happiness(GuiGraphics g, int x, int y) {
        double h = data.getDoubleOr("happiness", 0);
        at(g, gui("happiness"), BOLD, x, y, GOLD);
        right(g, n(Math.round(h)), BOLD, x + 88, y, BRIGHT);
        int on = (int) Math.round(h / 100 * 12);
        for (int i = 0; i < 12; i++) {
            int px = left + x + i * 7 + 2, py = top + y + 12;
            g.fill(px, py, px + 6, py + 5, i < on ? h < 40 ? 0xFFB65A42 : 0xFF7EA04A : 0xFF22180F);
            if (i < on) g.fill(px, py, px + 6, py + 1, h < 40 ? 0xFFD07A60 : 0xFF98BA64);
        }
    }

    private void overview(GuiGraphics g) {
        int pop = data.getIntOr("civilians", data.getListOrEmpty("citizens").size());
        at(g, gui("population"), BOLD, 98, 92, GOLD);
        right(g, n(pop + " / " + data.getIntOr("beds", 0)), BOLD, 186, 92, BRIGHT);
        happiness(g, 98, 108);
        int y = 134;
        String now = data.getStringOr("now", "");
        if (!now.isEmpty()) {
            at(g, gui("building", BuildingType.byId(now).title(), data.getIntOr("now_percent", 0)), UI, 98, y, TEXT);
            g.fill(left + 98, top + y + 12, left + 270, top + y + 16, 0xFF22180F);
            g.fill(left + 98, top + y + 12, left + 98 + 172 * data.getIntOr("now_percent", 0) / 100, top + y + 16, 0xFFDCAA42);
        }
        // Зроблено всім поселенням за сьогодні.
        CompoundTag today = data.getCompoundOrEmpty("today");
        if (!today.isEmpty()) {
            at(g, clip(gui("today"), BOLD, 84), BOLD, 196, 92, GOLD);
            List<String> keys = new ArrayList<>(today.keySet());
            keys.sort((a, b) -> today.getIntOr(b, 0) - today.getIntOr(a, 0));
            for (int k = 0; k < Math.min(5, keys.size()); k++) {
                int x = 196 + k % 3 * 25, ry = 104 + k / 3 * 12;
                g.pose().pushMatrix();
                g.pose().translate(left + x, top + ry - 2);
                g.pose().scale(0.6f, 0.6f);
                g.renderItem(new ItemStack(Goods.item(keys.get(k))), 0, 0);
                g.pose().popMatrix();
                at(g, n(String.valueOf(today.getIntOr(keys.get(k), 0))), UI, x + 10, ry, GREEN);
            }
        }
        int stage = data.getIntOr("stage", 1);
        Component next = font(gui(stage == 1 ? "stage_next" : stage == 2 ? "stage_next3" : data.getBooleanOr("capital", false) ? "stage_max" : "stage_next4"), UI);
        g.drawWordWrap(font, next, left + 98, top + 160, 172, DIM);
        // Казна за вчора: звідки прийшли гроші й куди пішли.
        CompoundTag ledger = data.getCompoundOrEmpty("ledger");
        long in = 0, out = 0;
        String bigIn = "", bigOut = "";
        long bi = 0, bo = 0;
        for (String k : ledger.keySet()) {
            if (k.equals("tax")) continue;
            long v = ledger.getLongOr(k, 0);
            if (v > 0) { in += v; if (v > bi) { bi = v; bigIn = k; } }
            else { out -= v; if (-v > bo) { bo = -v; bigOut = k; } }
        }
        at(g, gui("yesterday"), BOLD, 98, 190, GOLD);
        money(g, in, 200, 190, GREEN);
        money(g, -out, 270, 190, RED);
        if (!bigIn.isEmpty() || !bigOut.isEmpty())
            at(g, gui("ledger_main", bigIn.isEmpty() ? n("—") : gui("ledger." + bigIn), bigOut.isEmpty() ? n("—") : gui("ledger." + bigOut)), UI, 98, 201, DIM);
        at(g, gui("notes"), BOLD, 286, 92, GOLD);
        ListTag notes = data.getListOrEmpty("notes");
        int ny = top + 106;
        for (int i = 0; i < notes.size() && i < 6; i++) {
            CompoundTag e = notes.getCompoundOrEmpty(i);
            String key = e.getStringOr("key", "ok");
            Component t = font(Component.translatable("note." + AgeOfKingdoms.ID + "." + key, e.getIntOr("arg", 0)), UI);
            g.drawWordWrap(font, t, left + 286, ny, 92, key.equals("ok") ? GREEN : TEXT);
            ny += font.split(t, 92).size() * 9 + 5;
        }
    }

    private void people(GuiGraphics g) {
        ListTag l = data.getListOrEmpty("citizens");
        for (int i = 0; i < 8 && page * 8 + i < l.size(); i++) {
            CompoundTag c = l.getCompoundOrEmpty(page * 8 + i);
            int y = 90 + i * 13;
            boolean hungry = c.getBooleanOr("hungry", false);
            at(g, clip(Component.literal(c.getStringOr("name", "")), UI, 76), UI, 98, y, hungry ? RED : TEXT);
            money(g, c.getLongOr("wallet", 0), 190, y, DIM);
            // Зроблене за сьогодні: дві головні речі значками з кількістю.
            CompoundTag made = c.getCompoundOrEmpty("made");
            List<String> keys = new ArrayList<>(made.keySet());
            keys.sort((a, b) -> made.getIntOr(b, 0) - made.getIntOr(a, 0));
            for (int k = 0; k < Math.min(2, keys.size()); k++) {
                int x = 280 + k * 30;
                g.pose().pushMatrix();
                g.pose().translate(left + x, top + y - 2);
                g.pose().scale(0.6f, 0.6f);
                g.renderItem(new ItemStack(Goods.item(keys.get(k))), 0, 0);
                g.pose().popMatrix();
                at(g, n(String.valueOf(made.getIntOr(keys.get(k), 0))), UI, x + 11, y, GREEN);
            }
        }
        // Справа від професій — що кожен зробив сьогодні.
        int pages = Math.max(1, (l.size() + 7) / 8);
        if (pages > 1) {
            Component p = font(n((page + 1) + " / " + pages), BOLD);
            text(g, p, left + 333 - font.width(p) / 2, top + 194, BRIGHT);
        }
        // Щастя видно в «Огляді»: тут праворуч — зроблене за день.
    }

    private void economy(GuiGraphics g) {
        at(g, gui("goods"), BOLD, 98, 88, GOLD);
        right(g, gui("stock"), UI, 196, 96, DIM);
        right(g, gui("price"), UI, 236, 96, DIM);
        ListTag goods = data.getListOrEmpty("goods");
        for (int i = 0; i < GOODS && page * GOODS + i < goods.size(); i++) {
            CompoundTag e = goods.getCompoundOrEmpty(page * GOODS + i);
            String id = e.getStringOr("id", "bread");
            int y = 105 + i * 13, price = e.getIntOr("price", 0), base = e.getIntOr("base", 0);
            g.pose().pushMatrix();
            g.pose().translate(left + 98, top + y);
            g.pose().scale(0.75f, 0.75f);
            g.renderItem(new ItemStack(Goods.item(id)), 0, 0);
            g.pose().popMatrix();
            at(g, Component.translatable("good." + AgeOfKingdoms.ID + "." + id), UI, 113, y + 2, TEXT);
            right(g, n(e.getIntOr("stock", 0)), BOLD, 196, y + 2, BRIGHT);
            money(g, price, 236, y + 2, price > base ? RED : price < base ? GREEN : BRIGHT);
            if (i < GOODS - 1) line(g, 98, 238, y + 11);
        }
        g.fill(left + 276, top + 90, left + 278, top + 204, 0xFF8A6C40);
        at(g, gui("flow"), BOLD, 286, 88, GOLD);
        at(g, gui("wage"), UI, 286, 106, TEXT);
        middle(g, n(data.getIntOr("wage", 0)), 354, 106);
        at(g, gui("tax"), UI, 286, 122, TEXT);
        middle(g, n(data.getIntOr("tax", 0) + "%"), 354, 122);
        at(g, gui("trade"), UI, 286, 138, TEXT);
        money(g, data.getLongOr("trade", 0), 376, 150, data.getLongOr("trade", 0) < 0 ? RED : GREEN);
        at(g, gui("coins"), BOLD, 286, 164, GOLD);
    }

    private void middle(GuiGraphics g, Component c, int x, int y) {
        Component t = font(c, BOLD);
        text(g, t, left + x - font.width(t) / 2, top + y, BRIGHT);
    }

    private void build(GuiGraphics g) {
        CompoundTag built = data.getCompoundOrEmpty("built");
        int logs = 0, cobble = 0;
        ListTag goods = data.getListOrEmpty("goods");
        for (int i = 0; i < goods.size(); i++) {
            CompoundTag e = goods.getCompoundOrEmpty(i);
            if (e.getStringOr("id", "").equals("log")) logs = e.getIntOr("stock", 0);
            if (e.getStringOr("id", "").equals("cobblestone")) cobble = e.getIntOr("stock", 0);
        }
        BuildingType[] all = BuildingType.values();
        CompoundTag costs = data.getCompoundOrEmpty("costs"), levels = data.getCompoundOrEmpty("levels");
        int stage = data.getIntOr("stage", 1);
        // Один рядок на будівлю: назва, ціна (колоди, кругляк, монети), скільки є й рівень, кнопки.
        for (int i = 0; i < ROWS && page * ROWS + i < all.length; i++) {
            BuildingType t = all[page * ROWS + i];
            int y = 90 + i * 17;
            boolean locked = t.stage > stage;
            int have = built.getIntOr(t.id, 0), lv = levels.getIntOr(t.id, 0);
            int[] c = costs.getIntArray(t.id).orElse(new int[] {t.logs, t.cobble, 0});
            if (locked) at(g, gui("needs_village"), UI, 192, y + 1, DIM);
            else if (t != BuildingType.TOWN_HALL) {
                boolean ok = logs >= c[0] && cobble >= c[1];
                int nx = c[0] > 0 ? price(g, 192, y, "log", c[0], ok ? DIM : RED) + 3 : 192;
                if (c[1] > 0) nx = price(g, nx, y, "cobblestone", c[1], ok ? DIM : RED) + 3;
                money(g, c.length > 2 ? c[2] : 0, Math.max(nx + 28, 284), y + 1, DIM);
            }
            String tag = t == BuildingType.WALL ? (data.getIntOr("wall_r", 0) > 0 ? "⌂" + data.getIntOr("wall_r", 0) * 2 : "")
                    : t == BuildingType.TOWN_HALL ? "★" + lv : have > 0 ? "×" + have + (lv > 1 ? " ★" + lv : "") : "";
            // Назва й «×N ★L» поруч, у своїй колонці до цін: нічого не налазить одне на одне.
            int tw = tag.isEmpty() ? 0 : font.width(font(n(tag), UI)) + 3;
            Component name = clip(t.title(), BOLD, 90 - tw);
            at(g, name, BOLD, 98, y, locked ? DIM : BRIGHT);
            if (!tag.isEmpty()) at(g, n(tag), UI, 98 + font.width(font(name, BOLD)) + 3, y + 1, GREEN);
            if (i < ROWS - 1) line(g, 98, 376, y + 13);
        }
        int pages = (all.length + ROWS - 1) / ROWS;
        if (pages > 1) middle(g, n((page + 1) + " / " + pages), 333, 202);
    }

    /** Обрізає текст до ширини з трикрапкою, щоб нічого не вилазило за колонку. */
    private Component clip(Component c, FontDescription f, int width) {
        Component styled = font(c, f);
        if (font.width(styled) <= width) return c;
        String s = font.substrByWidth(styled, width - font.width(font(n("…"), f))).getString();
        return n(s + "…");
    }

    /** Панель королівства: мої міста (з телепортом) і всі держави на карті (стежка, телепорт для оператора). */
    private void realmPanel(GuiGraphics g) {
        at(g, gui("realm_towns"), BOLD, 98, 88, GOLD);
        ListTag towns = data.getListOrEmpty("realm");
        for (int i = 0; i < Math.min(4, towns.size()); i++) {
            CompoundTag e = towns.getCompoundOrEmpty(i);
            int y = 101 + i * 12;
            at(g, clip(n(e.getStringOr("name", "")), UI, 92), UI, 98, y, e.getBooleanOr("here", false) ? GREEN : BRIGHT);
            at(g, clip(gui("realm_town_info", dir(e), e.getIntOr("pop", 0), e.getStringOr("ruler", "")), UI, 136), UI, 192, y, DIM);
        }
        if (towns.size() > 4) at(g, gui("realm_more", towns.size() - 4), UI, 98, 149, DIM);
        at(g, gui("realm_states"), BOLD, 98, 150, GOLD);
        ListTag sites = data.getListOrEmpty("sites");
        for (int i = 0; i < 4 && page * 4 + i < sites.size(); i++) {
            CompoundTag e = sites.getCompoundOrEmpty(page * 4 + i);
            int y = 161 + i * 12;
            String name = e.getStringOr("name", "");
            Component title = Component.literal((e.getIntOr("tier", 1) == 2 ? "★ " : e.getIntOr("tier", 1) == 1 ? "■ " : "· "))
                    .append(Component.translatable("culture." + AgeOfKingdoms.ID + "." + e.getStringOr("culture", "nord")))
                    .append(Component.literal(name.isEmpty() ? "" : " — " + name));
            at(g, clip(title, UI, 130), UI, 98, y, e.getBooleanOr("mine", false) ? GREEN : TEXT);
            at(g, clip(dir(e), UI, 96), UI, 230, y, DIM);
        }
        if (sites.isEmpty()) at(g, gui("realm_no_states"), UI, 98, 161, DIM);
    }

    /** «↗ 1450 м» — куди йти від гравця. */
    private Component dir(CompoundTag e) {
        String[] arrows = {"↓", "↙", "←", "↖", "↑", "↗", "→", "↘"};
        return n(arrows[Math.floorMod(e.getIntOr("side", 0), 8)] + " " + e.getIntOr("dist", 0) + " м");
    }

    /** Полководці загонів: ім'я, уміння, сила загону, стан; кандидати й накази — кнопками праворуч. */
    private void chiefs(GuiGraphics g) {
        ListTag sq = data.getListOrEmpty("squads");
        for (int i = 0; i < sq.size(); i++) {
            CompoundTag q = sq.getCompoundOrEmpty(i);
            int y = 90 + i * 56;
            String name = q.getStringOr("commander", "");
            at(g, clip(gui("chief_squad", q.getIntOr("index", i + 1)), BOLD, 180), BOLD, 98, y, GOLD);
            at(g, clip(name.isEmpty() ? gui("chief_none") : n("★ " + name), UI, 180), UI, 98, y + 12, name.isEmpty() ? DIM : BRIGHT);
            String perk = q.getStringOr("perk", "");
            if (!perk.isEmpty()) {
                String[] all = perk.split("\\+");
                for (int k = 0; k < all.length; k++)
                    at(g, clip(Component.translatable("msg." + AgeOfKingdoms.ID + ".cperk." + all[k]), UI, 180), UI, 98, y + 22 + k * 10, GREEN);
            }
            at(g, clip(gui("chief_men", q.getIntOr("men", 0), q.getIntOr("rank", 0), Component.translatable("msg." + AgeOfKingdoms.ID + ".squad_state." + q.getStringOr("state", "home"))), UI, 180), UI, 98, y + 42, TEXT);
        }
        at(g, gui("chief_free", data.getIntOr("free_warriors", 0)), UI, 230, 202, DIM);
    }

    private void diplo(GuiGraphics g) {
        at(g, gui("diplo.title"), BOLD, 98, 88, GOLD);
        right(g, gui("diplo.strength", data.getIntOr("strength", 0)), UI, 376, 89, DIM);
        ListTag l = data.getListOrEmpty("diplomacy");
        for (int i = 0; i < l.size(); i++) {
            CompoundTag e = l.getCompoundOrEmpty(i);
            int y = 102 + i * 26;
            String c = e.getStringOr("culture", "nord");
            if (!e.getBooleanOr("known", false)) {
                at(g, Component.translatable("culture." + AgeOfKingdoms.ID + "." + c), BOLD, 98, y, DIM);
                at(g, gui("diplo.unknown"), UI, 98, y + 11, DIM);
                continue;
            }
            String st = e.getStringOr("status", "PEACE");
            int att = e.getIntOr("attitude", 0);
            // Назва обрізається до лівої колонки, праворуч кнопки; під ними настрій і військо.
            at(g, clip(n(e.getStringOr("name", "?")), BOLD, 136), BOLD, 98, y, BRIGHT);
            int col = st.equals("WAR") ? RED : st.equals("ALLY") ? GREEN : st.equals("TRIBUTE") ? GOLD : TEXT;
            at(g, gui("diplo.status." + st.toLowerCase(java.util.Locale.ROOT)), UI, 98, y + 12, col);
            at(g, gui("diplo.mood", att), UI, 238, y + 12, att < -20 ? RED : att > 20 ? GREEN : DIM);
            right(g, gui("diplo.army", e.getIntOr("theirs", 0)), UI, 376, y + 12, DIM);
            if (i < l.size() - 1) line(g, 98, 376, y + 23);
        }
    }

    private void army(GuiGraphics g) {
        at(g, gui("army"), BOLD, 98, 90, GOLD);
        right(g, n(data.getIntOr("warriors", 0) + " / " + data.getIntOr("max_warriors", 0)), BOLD, 270, 90, BRIGHT);
        at(g, gui("army.rank"), UI, 98, 104, TEXT);
        right(g, n(data.getIntOr("army_rank", 0)), BOLD, 270, 104, BRIGHT);
        at(g, gui("army.armed"), UI, 98, 116, TEXT);
        right(g, n(data.getIntOr("army_armed", 0)), BOLD, 270, 116, BRIGHT);
        String mode = data.getStringOr("army_mode", "HOME").toLowerCase(java.util.Locale.ROOT);
        String target = data.getStringOr("army_target", "");
        at(g, gui("army.order"), UI, 98, 128, TEXT);
        right(g, clip(target.isEmpty() || mode.equals("home") || mode.equals("follow") ? gui("mode." + mode) : gui("mode." + mode).copy().append(": " + target), BOLD, 120), BOLD, 270, 128, GOLD);
        if (data.getIntOr("max_warriors", 0) == 0) at(g, gui("army.need_barracks"), UI, 98, 206, DIM);
        at(g, gui("army.targets"), BOLD, 98, 141, GOLD);
        ListTag l = data.getListOrEmpty("targets");
        for (int i = 0; i < Math.min(4, l.size()); i++) {
            CompoundTag e = l.getCompoundOrEmpty(i);
            at(g, clip(n(e.getStringOr("name", "?") + "  " + e.getIntOr("dist", 0) + "м"), UI, 120), UI, 98, 154 + i * 13, e.getBooleanOr("own", false) ? GREEN : TEXT);
        }
        if (l.isEmpty()) at(g, gui("army.no_targets"), UI, 98, 154, DIM);
        // Підписи над кнопками: куди йдуть, скільки людей і сам похід.
        if (data.getIntOr("exp_left", -1) >= 0) at(g, gui("exp"), BOLD, 288, 176, GOLD);
        int expLeft = data.getIntOr("exp_left", -1);
        if (expLeft >= 0) at(g, clip(gui("exp_away", data.getIntOr("exp_away", 0), expLeft), UI, 88), UI, 288, 191, TEXT);
    }

    private void cost(GuiGraphics g, int x, int y, int logs, int cobble, int color) {
        x = price(g, x, y, "log", logs, color);
        if (cobble > 0) price(g, x + 5, y, "cobblestone", cobble, color);
    }

    private int price(GuiGraphics g, int x, int y, String good, int count, int color) {
        g.pose().pushMatrix();
        g.pose().translate(left + x, top + y);
        g.pose().scale(0.65f, 0.65f);
        g.renderItem(new ItemStack(Goods.item(good)), 0, 0);
        g.pose().popMatrix();
        Component t = n(count);
        at(g, t, UI, x + 13, y + 1, color);
        return x + 13 + font.width(font(t, UI));
    }
}
