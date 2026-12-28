package mix;

import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class MixScreen extends Screen {
    private static final String BASE = "assets/minecraft/textures/";
    private static final String MIX = "mix-menue";
    private static final int PANEL = 0xF0101A1C, SIDE = 0xFF0B1214, CARD = 0xFF1B2A2D,
            HOVER = 0xFF26393D, ACCENT = 0xFF35D6B0, WHITE = 0xFFFFFFFF, GREY = 0xFF8FA6A8;
    private static final int CW = 64, CH = 66;

    private record Thing(String name, Item icon, String[][] files) {}
    private record Preview(Identifier id, int w, int h) {}

    private static Thing one(String name, Item icon, String path) {
        return new Thing(name, icon, new String[][]{{path}});
    }

    private static final Thing[] THINGS = {
        new Thing("Elytra", Items.ELYTRA, new String[][]{
            {"entity/equipment/wings/elytra.png", "entity/elytra.png"},
            {"item/elytra.png"}}),
        one("Diaschwert", Items.DIAMOND_SWORD, "item/diamond_sword.png"),
        one("Netheritschwert", Items.NETHERITE_SWORD, "item/netherite_sword.png"),
        one("Totem", Items.TOTEM_OF_UNDYING, "item/totem_of_undying.png"),
        one("Endkristall", Items.END_CRYSTAL, "item/end_crystal.png"),
        one("Goldapfel", Items.GOLDEN_APPLE, "item/golden_apple.png"),
        one("Enderperle", Items.ENDER_PEARL, "item/ender_pearl.png"),
        one("XP-Flasche", Items.EXPERIENCE_BOTTLE, "item/experience_bottle.png"),
        one("Stein", Items.STONE, "block/stone.png"),
        one("Obsidian", Items.OBSIDIAN, "block/obsidian.png"),
        one("Spinnennetz", Items.COBWEB, "block/cobweb.png")
    };

    private static int current;
    private int scroll;
    private String status = "Klick auf ein Bild, um es zu nehmen";
    private final List<Path> packs = new ArrayList<>();
    private final Map<Path, Preview> previews = new HashMap<>();
    private final Properties chosen = new Properties();
    private int px, py, pw, ph, sequence;

    public MixScreen() {
        super(Text.literal("Lizzy Visuals"));
    }

    private Path mixDir() {
        return client.getResourcePackDir().resolve(MIX);
    }

    @Override
    protected void init() {
        pw = Math.min(width - 12, 420);
        ph = Math.min(height - 12, 250);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        Path saved = mixDir().resolve("auswahl.properties");
        if (Files.exists(saved)) {
            try (Reader r = Files.newBufferedReader(saved)) {
                chosen.load(r);
            } catch (IOException e) {
                status = "Auswahl nicht lesbar";
            }
        }
        load();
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
    }

    // Packs suchen, die die gewählte Sache enthalten, und Vorschaubilder laden
    private void load() {
        clearPreviews();
        packs.clear();
        scroll = 0;
        String[][] files = THINGS[current].files();
        try (DirectoryStream<Path> dir = Files.newDirectoryStream(client.getResourcePackDir(), "*.zip")) {
            for (Path path : dir) {
                try (ZipFile zip = new ZipFile(path.toFile())) {
                    ZipEntry entry = null;
                    for (int i = files.length - 1; i >= 0 && entry == null; i--) entry = find(zip, files[i]);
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

    private int columns() {
        return Math.max(1, (pw - 118) / (CW + 6));
    }

    private int rows() {
        return Math.max(1, (ph - 44) / (CH + 6));
    }

    private boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        super.render(c, mx, my, delta);
        c.fill(px, py, px + pw, py + ph, PANEL);
        c.fill(px, py, px + 108, py + ph, SIDE);
        c.fill(px, py, px + pw, py + 2, ACCENT);
        c.drawTextWithShadow(textRenderer, "Lizzy Visuals", px + 8, py + 9, ACCENT);
        c.drawTextWithShadow(textRenderer, THINGS[current].name(), px + 116, py + 9, WHITE);

        int step = Math.min(20, (ph - 28) / THINGS.length);
        for (int i = 0; i < THINGS.length; i++) {
            int y = py + 24 + i * step;
            boolean over = inside(mx, my, px + 4, y, 100, step);
            if (i == current || over) c.fill(px + 4, y, px + 104, y + step, i == current ? CARD : HOVER);
            if (i == current) c.fill(px + 4, y, px + 6, y + step, ACCENT);
            c.drawItem(new ItemStack(THINGS[i].icon()), px + 9, y + (step - 16) / 2);
            c.drawTextWithShadow(textRenderer, THINGS[i].name(), px + 28, y + (step - 8) / 2,
                    i == current ? WHITE : GREY);
        }

        int cols = columns();
        for (int slot = 0; slot < cols * rows(); slot++) {
            int index = scroll * cols + slot; // 0 = Standard, danach die Packs
            if (index > packs.size()) break;
            int x = px + 116 + (slot % cols) * (CW + 6);
            int y = py + 24 + (slot / cols) * (CH + 6);
            Path pack = index == 0 ? null : packs.get(index - 1);
            String file = pack == null ? "" : pack.getFileName().toString();
            String name = pack == null ? "Standard" : file.replace(".zip", "").replaceAll("§.", "");
            if (file.equals(chosen.getProperty(THINGS[current].name(), ""))) {
                c.fill(x - 1, y - 1, x + CW + 1, y + CH + 1, ACCENT);
            }
            c.fill(x, y, x + CW, y + CH, inside(mx, my, x, y, CW, CH) ? HOVER : CARD);
            if (pack == null) {
                c.drawItem(new ItemStack(THINGS[current].icon()), x + 24, y + 18);
            } else {
                Preview p = previews.get(pack);
                int srcH = Math.min(p.h(), p.w()); // bei Animationen nur das erste Bild
                int h = 40 * srcH / p.w();
                c.drawTexture(RenderPipelines.GUI_TEXTURED, p.id(), x + 12, y + 6 + (40 - h) / 2,
                        0, 0, 40, h, p.w(), srcH, p.w(), p.h());
            }
            c.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(name, CW - 4),
                    x + CW / 2, y + CH - 12, WHITE);
        }
        c.drawTextWithShadow(textRenderer, status, px + 116, py + ph - 13, GREY);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mx = click.x(), my = click.y();
        int step = Math.min(20, (ph - 28) / THINGS.length);
        for (int i = 0; i < THINGS.length; i++) {
            if (inside(mx, my, px + 4, py + 24 + i * step, 100, step)) {
                current = i;
                load();
                return true;
            }
        }
        int cols = columns();
        for (int slot = 0; slot < cols * rows(); slot++) {
            int index = scroll * cols + slot;
            if (index > packs.size()) break;
            if (inside(mx, my, px + 116 + (slot % cols) * (CW + 6), py + 24 + (slot / cols) * (CH + 6), CW, CH)) {
                apply(index == 0 ? null : packs.get(index - 1));
                return true;
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        int total = (packs.size() + columns()) / columns();
        scroll = Math.max(0, Math.min(scroll - (int) Math.signum(vertical), total - rows()));
        return true;
    }

    private void apply(Path pack) {
        try {
            Path mix = mixDir();
            Files.createDirectories(mix);
            Files.writeString(mix.resolve("pack.mcmeta"),
                    "{\"pack\":{\"description\":\"Lizzy Visuals\",\"min_format\":75,\"max_format\":75}}");
            Thing thing = THINGS[current];
            for (String[] f : thing.files()) {
                Path target = mix.resolve(BASE + f[0]);
                Path meta = mix.resolve(BASE + f[0] + ".mcmeta");
                Files.deleteIfExists(target);
                Files.deleteIfExists(meta);
                if (pack == null) continue;
                try (ZipFile zip = new ZipFile(pack.toFile())) {
                    ZipEntry entry = find(zip, f);
                    if (entry == null) continue;
                    Files.createDirectories(target.getParent());
                    try (InputStream in = zip.getInputStream(entry)) {
                        Files.copy(in, target);
                    }
                    ZipEntry anim = zip.getEntry(entry.getName() + ".mcmeta");
                    if (anim != null) try (InputStream in = zip.getInputStream(anim)) {
                        Files.copy(in, meta);
                    }
                }
            }
            chosen.setProperty(thing.name(), pack == null ? "" : pack.getFileName().toString());
            try (Writer w = Files.newBufferedWriter(mix.resolve("auswahl.properties"))) {
                chosen.store(w, null);
            }
            reload();
            status = "Übernommen";
        } catch (IOException e) {
            status = "Fehler: " + e.getMessage();
        }
    }

    private void reload() {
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
    public void removed() {
        clearPreviews();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
