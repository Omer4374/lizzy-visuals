package mix;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

public class MixMod implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Fx.register();
        KeyBinding key = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Lizzy's Visuals öffnen", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, KeyBinding.Category.MISC));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.wasPressed()) client.setScreen(new Menu());
        });
    }

    static class Menu extends Screen {
        private static final String BASE = "assets/minecraft/textures/";
        private static final String MIX = "mix-menue";
        private static final int PANEL = 0xF2101A1C, CARD = 0xFF1B2A2D, HOVER = 0xFF2B4247,
                ACCENT = 0xFF35D6B0, WHITE = 0xFFFFFFFF, GREY = 0xFF8FA6A8;
        private static final String[] TABS = {"Alle", "Items", "Blöcke", "Rüstung", "Sonstiges", "Eigene", "Effekte"};

        private record Thing(String name, int tab, Item icon, String[][] files) {}
        private record Preview(Identifier id, int w, int h) {}
        private record Hit(int x, int y, int w, int h, Runnable action) {}

        private static Thing t(String name, int tab, Item icon, String... paths) {
            String[][] files = new String[paths.length][];
            for (int i = 0; i < paths.length; i++) files[i] = new String[]{paths[i]};
            return new Thing(name, tab, icon, files);
        }

        private static final List<Thing> FIXED = List.of(
            new Thing("Elytra", 3, Items.ELYTRA, new String[][]{
                {"entity/equipment/wings/elytra.png", "entity/elytra.png"}, {"item/elytra.png"}}),
            t("Netherite-Rüstung", 3, Items.NETHERITE_CHESTPLATE,
                "entity/equipment/humanoid/netherite.png", "entity/equipment/humanoid_leggings/netherite.png",
                "item/netherite_helmet.png", "item/netherite_chestplate.png",
                "item/netherite_leggings.png", "item/netherite_boots.png"),
            t("Dia-Rüstung", 3, Items.DIAMOND_CHESTPLATE,
                "entity/equipment/humanoid/diamond.png", "entity/equipment/humanoid_leggings/diamond.png",
                "item/diamond_helmet.png", "item/diamond_chestplate.png",
                "item/diamond_leggings.png", "item/diamond_boots.png"),
            t("Schild", 3, Items.SHIELD, "entity/shield_base.png", "entity/shield_base_nopattern.png"),
            t("Diaschwert", 1, Items.DIAMOND_SWORD, "item/diamond_sword.png"),
            t("Netheritschwert", 1, Items.NETHERITE_SWORD, "item/netherite_sword.png"),
            t("Totem", 1, Items.TOTEM_OF_UNDYING, "item/totem_of_undying.png"),
            t("Endkristall", 1, Items.END_CRYSTAL, "entity/end_crystal/end_crystal.png", "item/end_crystal.png"),
            t("Goldapfel", 1, Items.GOLDEN_APPLE, "item/golden_apple.png", "item/enchanted_golden_apple.png"),
            t("Enderperle", 1, Items.ENDER_PEARL, "item/ender_pearl.png"),
            t("XP-Flasche", 1, Items.EXPERIENCE_BOTTLE, "item/experience_bottle.png"),
            t("Stein", 2, Items.STONE, "block/stone.png"),
            t("Obsidian", 2, Items.OBSIDIAN, "block/obsidian.png"),
            t("Seelenanker", 2, Items.RESPAWN_ANCHOR, "block/respawn_anchor_side0.png",
                "block/respawn_anchor_side1.png", "block/respawn_anchor_side2.png",
                "block/respawn_anchor_side3.png", "block/respawn_anchor_side4.png",
                "block/respawn_anchor_top.png", "block/respawn_anchor_top_off.png",
                "block/respawn_anchor_bottom.png"),
            t("Glowstone", 2, Items.GLOWSTONE, "block/glowstone.png"),
            t("Antiker Schrott", 2, Items.ANCIENT_DEBRIS, "block/ancient_debris_side.png", "block/ancient_debris_top.png"),
            t("Spinnennetz", 2, Items.COBWEB, "block/cobweb.png"),
            t("Feuer", 4, Items.FLINT_AND_STEEL, "block/fire_0.png", "block/fire_1.png"),
            t("Fadenkreuz", 4, Items.ENDER_EYE, "gui/sprites/hud/crosshair.png"),
            t("Inventar", 4, Items.CHEST, "gui/container/inventory.png")
        );

        private static int tab;
        private Thing open;
        private float scroll, target, fade;
        private final Map<Long, Float> hover = new HashMap<>();
        private float ease, age, tabX = -1;
        private int maxScroll, px, py, pw, ph, sequence;
        private long last;
        private boolean dirty;
        private String status = "ESC speichert und schließt";
        private final List<Path> packs = new ArrayList<>();
        private final Map<Path, Preview> previews = new HashMap<>();
        private final List<Hit> hits = new ArrayList<>();
        private final Properties chosen = new Properties();

        public Menu() {
            super(Text.literal("Lizzy's Visuals"));
        }

        private Path mixDir() {
            return client.getResourcePackDir().resolve(MIX);
        }

        @Override
        protected void init() {
            pw = Math.min(width - 12, 520);
            ph = height - 12;
            px = (width - pw) / 2;
            py = 6;
            Path saved = mixDir().resolve("auswahl.properties");
            if (Files.exists(saved)) {
                try (Reader r = Files.newBufferedReader(saved)) {
                    chosen.load(r);
                } catch (IOException e) {
                    status = "Auswahl nicht lesbar";
                }
            }
        }

        // feste Sachen + selbst hinzugefügte Items
        private List<Thing> things() {
            List<Thing> all = new ArrayList<>(FIXED);
            for (String n : chosen.getProperty("eigene", "").split(",")) {
                if (n.isEmpty()) continue;
                all.add(t(n.replace('_', ' '), 5, Registries.ITEM.get(Identifier.of("minecraft", n)),
                        "item/" + n + ".png", "block/" + n + ".png", "block/" + n + "_top.png",
                        "block/" + n + "_side.png", "block/" + n + "_front.png"));
            }
            return all;
        }

        private void addHeld() {
            ItemStack held = client.player.getMainHandStack();
            if (held.isEmpty()) {
                status = "Nimm zuerst ein Item in die Hand";
                return;
            }
            String name = Registries.ITEM.getId(held.getItem()).getPath();
            Set<String> own = new LinkedHashSet<>(Arrays.asList(chosen.getProperty("eigene", "").split(",")));
            own.add(name);
            own.remove("");
            chosen.setProperty("eigene", String.join(",", own));
            try {
                save();
                tab = 5;
                target = 0;
                status = "Hinzugefügt: " + name;
            } catch (IOException e) {
                status = "Fehler: " + e.getMessage();
            }
        }

        private void save() throws IOException {
            Files.createDirectories(mixDir());
            try (Writer w = Files.newBufferedWriter(mixDir().resolve("auswahl.properties"))) {
                chosen.store(w, null);
            }
        }

        private static ZipEntry find(ZipFile zip, String[] paths) {
            for (String p : paths) {
                ZipEntry e = zip.getEntry(BASE + p);
                if (e != null) return e;
            }
            return null;
        }

        private void clearPreviews() {
            for (Preview p : previews.values()) client.getTextureManager().destroyTexture(p.id());
            previews.clear();
            packs.clear();
        }

        private void show(Thing thing) {
            clearPreviews();
            open = thing;
            scroll = target = 0;
            fade = 0; age = 0;
            if (thing == null) return;
            try (DirectoryStream<Path> dir = Files.newDirectoryStream(client.getResourcePackDir(), "*.zip")) {
                for (Path path : dir) {
                    try (ZipFile zip = new ZipFile(path.toFile())) {
                        ZipEntry entry = null;
                        // Item-Bild ist als Vorschau am schönsten
                        for (String[] f : thing.files()) {
                            ZipEntry e = find(zip, f);
                            if (e != null && (entry == null || f[0].startsWith("item/"))) entry = e;
                        }
                        if (entry == null) continue;
                        try (InputStream in = zip.getInputStream(entry)) {
                            NativeImage image = NativeImage.read(in);
                            Identifier id = Identifier.of("mixmenu", "preview/" + (sequence++));
                            client.getTextureManager().registerTexture(id,
                                    new NativeImageBackedTexture(() -> "lizzy preview", image));
                            previews.put(path, new Preview(id, image.getWidth(), image.getHeight()));
                            packs.add(path);
                        }
                    } catch (IOException broken) {
                        // kaputtes Pack überspringen
                    }
                }
            } catch (IOException e) {
                status = "Ordner resourcepacks nicht lesbar";
            }
            Collections.sort(packs);
        }

        private void apply(Path pack) {
            try {
                Path mix = mixDir();
                Files.createDirectories(mix);
                Files.writeString(mix.resolve("pack.mcmeta"),
                        "{\"pack\":{\"description\":\"Lizzy's Visuals\",\"min_format\":75,\"max_format\":75}}");
                for (String[] f : open.files()) {
                    Path out = mix.resolve(BASE + f[0]);
                    Path meta = mix.resolve(BASE + f[0] + ".mcmeta");
                    Files.deleteIfExists(out);
                    Files.deleteIfExists(meta);
                    if (pack == null) continue;
                    try (ZipFile zip = new ZipFile(pack.toFile())) {
                        ZipEntry entry = find(zip, f);
                        if (entry == null) continue;
                        Files.createDirectories(out.getParent());
                        try (InputStream in = zip.getInputStream(entry)) {
                            Files.copy(in, out);
                        }
                        ZipEntry anim = zip.getEntry(entry.getName() + ".mcmeta");
                        if (anim != null) try (InputStream in = zip.getInputStream(anim)) {
                            Files.copy(in, meta);
                        }
                    }
                }
                chosen.setProperty(open.name(), pack == null ? "" : pack.getFileName().toString());
                save();
                dirty = true;
                status = "Gemerkt. Wird beim Schließen geladen.";
            } catch (IOException e) {
                status = "Fehler: " + e.getMessage();
            }
        }

        private static void round(DrawContext c, int x, int y, int w, int h, int color) {
            c.fill(x + 2, y, x + w - 2, y + 1, color);
            c.fill(x + 1, y + 1, x + w - 1, y + 2, color);
            c.fill(x, y + 2, x + w, y + h - 2, color);
            c.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color);
            c.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
        }

        private static int blend(int a, int b, float f) {
            int result = 0;
            for (int shift = 0; shift < 32; shift += 8) {
                int from = (a >>> shift) & 255, to = (b >>> shift) & 255;
                result |= Math.round(from + (to - from) * f) << shift;
            }
            return result;
        }

        // Kachel zeichnen und klickbar machen
        private void box(DrawContext c, int mx, int my, int x, int y, int w, int h, boolean active, Runnable action) {
            boolean over = mx >= x && mx < x + w && my >= y && my < y + h
                    && (h == 14 || (my >= py + 40 && my < py + ph - 14));
            long key = ((long) x << 32) ^ ((long) w << 16) ^ h ^ ((long) Math.round((y + scroll) / 4f) << 40);
            float glow = hover.getOrDefault(key, 0f);
            glow += ((over ? 1 : 0) - glow) * ease;
            hover.put(key, glow);
            if (active) round(c, x - 1, y - 1, w + 2, h + 2, ACCENT);
            round(c, x, y, w, h, blend(CARD, HOVER, glow));
            int line = Math.round((w - 8) * glow / 2);
            if (line > 0) c.fill(x + w / 2 - line, y + h - 1, x + w / 2 + line, y + h, ACCENT);
            hits.add(new Hit(x, y, w, h, action));
        }

        // Kacheln kommen nacheinander weich herein
        private int enter(int i) {
            float t = Math.max(0, Math.min(1, (age - Math.min(i, 20) * 0.018f) / 0.28f));
            float rest = 1 - t;
            return Math.round(rest * rest * rest * 24);
        }

        @Override
        public void render(DrawContext c, int mx, int my, float delta) {
            super.render(c, mx, my, delta);
            long now = System.nanoTime();
            float dt = last == 0 ? 0 : Math.min(0.05f, (now - last) / 1_000_000_000f);
            last = now;
            scroll += (target - scroll) * (1 - (float) Math.exp(-18 * dt));
            fade += (1 - fade) * (1 - (float) Math.exp(-14 * dt));
            hits.clear();
            ease = 1 - (float) Math.exp(-16 * dt);
            age += dt;
            c.fill(0, 0, width, height, Math.round(110 * fade) << 24);

            round(c, px, py, pw, ph, PANEL);
            c.fillGradient(px + 2, py + 1, px + pw - 2, py + 38, 0x5535D6B0, 0x0035D6B0);
            c.fill(px + 2, py, px + pw - 2, py + 1, ACCENT);
            c.drawTextWithShadow(textRenderer, "Lizzy's Visuals", px + 8, py + 8, ACCENT);
            box(c, mx, my, px + pw - 66, py + 5, 60, 14, false,
                    () -> Util.getOperatingSystem().open(client.getResourcePackDir().toFile()));
            c.drawCenteredTextWithShadow(textRenderer, "Import", px + pw - 36, py + 8, WHITE);
            box(c, mx, my, px + pw - 136, py + 5, 64, 14, false, this::addHeld);
            c.drawCenteredTextWithShadow(textRenderer, "+ Hand", px + pw - 104, py + 8, WHITE);

            if (open == null) {
                int tw = (pw - 12) / TABS.length;
                for (int i = 0; i < TABS.length; i++) {
                    int n = i;
                    box(c, mx, my, px + 6 + i * tw, py + 23, tw - 3, 14, false,
                            () -> { tab = n; scroll = target = 0; fade = 0; age = 0; });
                    c.drawCenteredTextWithShadow(textRenderer, TABS[i], px + 6 + i * tw + tw / 2, py + 26,
                            tab == i ? ACCENT : GREY);
                }
                // Unterstrich gleitet zum gewählten Tab
                float goal = tab * tw;
                tabX = tabX < 0 ? goal : tabX + (goal - tabX) * ease;
                c.fill(px + 10 + Math.round(tabX), py + 37, px + 5 + Math.round(tabX) + tw - 4, py + 39, ACCENT);
            } else {
                box(c, mx, my, px + 6, py + 23, 50, 14, false, () -> show(null));
                c.drawCenteredTextWithShadow(textRenderer, "Zurück", px + 31, py + 26, WHITE);
                c.drawTextWithShadow(textRenderer, open.name(), px + 64, py + 26, WHITE);
            }

            int top = py + 40, bottom = py + ph - 14;
            int slide = Math.round((1 - fade) * 10);
            c.enableScissor(px, top, px + pw, bottom);
            int contentHeight;
            if (open == null && tab == 6) {
                int cols = Math.max(2, (pw - 8) / 125), w = (pw - 8) / cols - 4;
                for (int i = 0; i <= Fx.KILLS.length; i++) {
                    int n = i - 1; // 0 = Mace, danach die Kill-Effekte
                    int x = px + 6 + (i % cols) * (w + 4), y = top + 2 + enter(i) + (i / cols) * 34 - Math.round(scroll);
                    boolean on = n < 0 ? Fx.maceWave : Fx.kill == n;
                    box(c, mx, my, x, y, w, 30, on, () -> {
                        if (n < 0) {
                            Fx.maceWave = !Fx.maceWave;
                        } else {
                            Fx.kill = n;
                            var look = client.player.getRotationVector();
                            Fx.play(client.player.getX() + look.x * 4, client.player.getY(),
                                    client.player.getZ() + look.z * 4);
                        }
                        Fx.save();
                    });
                    c.drawItem(new ItemStack(n < 0 ? Items.MACE : Items.FIREWORK_ROCKET), x + 6, y + 7);
                    c.drawTextWithShadow(textRenderer, n < 0 ? "Mace-Welle" : Fx.KILLS[n], x + 27, y + 6, WHITE);
                    c.drawTextWithShadow(textRenderer, n < 0 ? (on ? "An" : "Aus") : "Kill-Effekt", x + 27, y + 17, on ? ACCENT : GREY);
                }
                contentHeight = (Fx.KILLS.length + cols) / cols * 34 + 4;
            } else if (open == null) {
                List<Thing> list = things().stream().filter(x -> tab == 0 || x.tab() == tab).toList();
                int cols = Math.max(2, (pw - 8) / 125), w = (pw - 8) / cols - 4;
                for (int i = 0; i < list.size(); i++) {
                    Thing thing = list.get(i);
                    int x = px + 6 + (i % cols) * (w + 4), y = top + 2 + enter(i) + (i / cols) * 34 - Math.round(scroll);
                    box(c, mx, my, x, y, w, 30, false, () -> show(thing));
                    round(c, x + 3, y + 4, 22, 22, 0xFF0B1416);
                    c.drawItem(new ItemStack(thing.icon()), x + 6, y + 7);
                    c.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(thing.name(), w - 30), x + 27, y + 6, WHITE);
                    boolean own = !chosen.getProperty(thing.name(), "").isEmpty();
                    c.drawTextWithShadow(textRenderer, own ? "geändert" : "Standard", x + 27, y + 17, own ? ACCENT : GREY);
                }
                contentHeight = (list.size() + cols - 1) / cols * 34 + 4;
            } else {
                int cols = Math.max(2, (pw - 8) / 72), w = (pw - 8) / cols - 4;
                for (int i = 0; i <= packs.size(); i++) {
                    Path pack = i == 0 ? null : packs.get(i - 1);
                    String file = pack == null ? "" : pack.getFileName().toString();
                    int x = px + 6 + (i % cols) * (w + 4), y = top + 2 + enter(i) + (i / cols) * 70 - Math.round(scroll);
                    box(c, mx, my, x, y, w, 66, file.equals(chosen.getProperty(open.name(), "")), () -> apply(pack));
                    if (pack == null) {
                        c.drawItem(new ItemStack(open.icon()), x + w / 2 - 8, y + 18);
                    } else {
                        Preview p = previews.get(pack);
                        int sh = p.h() > p.w() && p.h() % p.w() == 0 ? p.w() : p.h();
                        int h = Math.max(1, 40 * sh / p.w());
                        c.drawTexture(RenderPipelines.GUI_TEXTURED, p.id(), x + w / 2 - 20, y + 6 + (40 - h) / 2,
                                0, 0, 40, h, p.w(), sh, p.w(), p.h());
                    }
                    String label = pack == null ? "Standard" : file.replace(".zip", "").replaceAll("§.", "");
                    c.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(label, w - 4), x + w / 2, y + 54, WHITE);
                }
                contentHeight = (packs.size() + cols) / cols * 70 + 4;
            }
            c.disableScissor();

            maxScroll = Math.max(0, contentHeight - (bottom - top));
            target = Math.min(target, maxScroll);
            if (maxScroll > 0) {
                int view = bottom - top, bar = Math.max(12, view * view / contentHeight);
                int y = top + Math.round((view - bar) * Math.min(1, scroll / maxScroll));
                c.fill(px + pw - 3, y, px + pw - 1, y + bar, ACCENT);
            }
            c.drawCenteredTextWithShadow(textRenderer, status, px + pw / 2, py + ph - 11, GREY);
        }

        @Override
        public boolean mouseClicked(Click click, boolean doubled) {
            double mx = click.x(), my = click.y();
            for (Hit h : hits) {
                boolean header = h.y() < py + 40 && h.h() == 14;
                if (!header && (my < py + 40 || my >= py + ph - 14)) continue;
                if (mx >= h.x() && mx < h.x() + h.w() && my >= h.y() && my < h.y() + h.h()) {
                    h.action().run();
                    return true;
                }
            }
            return super.mouseClicked(click, doubled);
        }

        @Override
        public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
            target = (float) Math.max(0, Math.min(maxScroll, target - vertical * 34));
            return true;
        }

        @Override
        public void removed() {
            clearPreviews();
            open = null;
            if (!dirty) return;
            dirty = false;
            var manager = client.getResourcePackManager();
            String id = "file/" + MIX;
            manager.scanPacks();
            manager.disable(id);
            manager.enable(id);
            List<String> before = List.copyOf(client.options.resourcePacks);
            client.options.refreshResourcePacks(manager);
            if (before.equals(client.options.resourcePacks)) client.reloadResources();
        }

        @Override
        public boolean shouldPause() {
            return false;
        }
    }

    static final class Fx {
        public static final String[] KILLS = {"Aus", "Blitz", "Schockwelle", "Feuerwerk", "Wirbel", "Sternenfall", "Lichtsäule"};
        public static int kill = 1;
        public static boolean maceWave = true;
        private static final Map<LivingEntity, Integer> hit = new HashMap<>();

        private static Path file() {
            return FabricLoader.getInstance().getConfigDir().resolve("lizzy-effekte.properties");
        }

        public static void register() {
            Properties p = new Properties();
            if (Files.exists(file())) {
                try (Reader r = Files.newBufferedReader(file())) {
                    p.load(r);
                    kill = Math.floorMod(Integer.parseInt(p.getProperty("kill", "1")), KILLS.length);
                    maceWave = Boolean.parseBoolean(p.getProperty("mace", "true"));
                } catch (IOException | NumberFormatException e) {
                    // Standardwerte behalten
                }
            }
            AttackEntityCallback.EVENT.register((player, world, hand, entity, result) -> {
                if (world.isClient() && !player.isSpectator() && entity instanceof LivingEntity target) {
                    hit.put(target, 0);
                    if (maceWave && player.getMainHandStack().isOf(Items.MACE)) {
                        ring(target.getX(), target.getY() + 0.1, target.getZ(), ParticleTypes.CLOUD, 48, 0.5);
                        ring(target.getX(), target.getY() + 0.3, target.getZ(), ParticleTypes.END_ROD, 32, 0.3);
                    }
                }
                return ActionResult.PASS;
            });
            ClientTickEvents.END_CLIENT_TICK.register(client -> {
                if (client.world == null) {
                    hit.clear();
                    return;
                }
                Iterator<Map.Entry<LivingEntity, Integer>> it = hit.entrySet().iterator();
                while (it.hasNext()) {
                    var e = it.next();
                    LivingEntity target = e.getKey();
                    if (target.isDead()) {
                        play(target.getX(), target.getY(), target.getZ());
                        it.remove();
                    } else if (e.getValue() > 100) { // 5 Sekunden nach dem letzten Treffer
                        it.remove();
                    } else {
                        e.setValue(e.getValue() + 1);
                    }
                }
            });
        }

        public static void save() {
            Properties p = new Properties();
            p.setProperty("kill", String.valueOf(kill));
            p.setProperty("mace", String.valueOf(maceWave));
            try (Writer w = Files.newBufferedWriter(file())) {
                p.store(w, null);
            } catch (IOException e) {
                // gilt dann nur bis zum Neustart
            }
        }

        private static void particle(ParticleEffect type, double x, double y, double z, double vx, double vy, double vz) {
            var world = MinecraftClient.getInstance().world;
            if (world != null) world.addParticleClient(type, x, y, z, vx, vy, vz);
        }

        private static void ring(double x, double y, double z, ParticleEffect type, int count, double speed) {
            for (int i = 0; i < count; i++) {
                double a = Math.PI * 2 * i / count, cos = Math.cos(a), sin = Math.sin(a);
                particle(type, x + cos * 0.4, y, z + sin * 0.4, cos * speed, 0, sin * speed);
            }
        }

        public static void play(double x, double y, double z) {
            Random r = new Random();
            switch (kill) {
                case 1 -> {
                    double dx = 0, dz = 0;
                    for (int i = 0; i < 90; i++) {
                        if (i % 8 == 0) { dx = r.nextDouble() - 0.5; dz = r.nextDouble() - 0.5; }
                        particle(ParticleTypes.END_ROD, x + dx, y + i * 0.09, z + dz, 0, 0, 0);
                    }
                    ring(x, y + 0.2, z, ParticleTypes.ELECTRIC_SPARK, 30, 0.8);
                }
                case 2 -> {
                    ring(x, y + 0.1, z, ParticleTypes.CLOUD, 60, 0.6);
                    ring(x, y + 1, z, ParticleTypes.END_ROD, 40, 0.4);
                }
                case 3 -> {
                    for (int i = 0; i < 80; i++) {
                        particle(ParticleTypes.FIREWORK, x, y + 1.5, z,
                                (r.nextDouble() - 0.5) * 0.6, (r.nextDouble() - 0.5) * 0.6, (r.nextDouble() - 0.5) * 0.6);
                    }
                }
                case 4 -> {
                    for (int i = 0; i < 80; i++) {
                        double a = i * 0.35, radius = 1.2 - i * 0.012;
                        particle(ParticleTypes.SOUL_FIRE_FLAME, x + Math.cos(a) * radius, y + i * 0.035,
                                z + Math.sin(a) * radius, 0, 0.02, 0);
                    }
                }
                case 5 -> {
                    for (int i = 0; i < 60; i++) {
                        particle(ParticleTypes.END_ROD, x + (r.nextDouble() - 0.5) * 3, y + 2.5 + r.nextDouble(),
                                z + (r.nextDouble() - 0.5) * 3, 0, -0.15, 0);
                    }
                }
                case 6 -> {
                    for (int i = 0; i < 120; i++) {
                        particle(ParticleTypes.END_ROD, x + (r.nextDouble() - 0.5) * 0.3, y + i * 0.06,
                                z + (r.nextDouble() - 0.5) * 0.3, 0, 0.03, 0);
                    }
                }
                default -> { }
            }
        }
    }
}
