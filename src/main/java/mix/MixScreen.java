package mix;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class MixScreen extends Screen {
    private static final String BASE = "assets/minecraft/textures/";
    private static final String MIX = "mix-menue";

    // Eine Sache = mehrere Dateien; jede Datei: Zielpfad, dann alte Pfade als Ersatz
    private record Thing(String name, String[][] files) {}

    private static Thing one(String name, String path) {
        return new Thing(name, new String[][]{{path}});
    }

    private static final Thing[] THINGS = {
        new Thing("Elytra", new String[][]{
            {"entity/equipment/wings/elytra.png", "entity/elytra.png"},
            {"item/elytra.png"}}),
        one("Diamantschwert", "item/diamond_sword.png"),
        one("Netheritschwert", "item/netherite_sword.png"),
        one("Totem", "item/totem_of_undying.png"),
        one("Endkristall (Item)", "item/end_crystal.png"),
        one("Goldapfel", "item/golden_apple.png"),
        one("Enderperle", "item/ender_pearl.png"),
        one("XP-Flasche", "item/experience_bottle.png"),
        one("Stein", "block/stone.png"),
        one("Obsidian", "block/obsidian.png"),
        one("Spinnennetz", "block/cobweb.png")
    };

    private Thing selected;
    private int page;
    private String status = "";

    public MixScreen() {
        super(Text.literal("Mix Menü"));
    }

    private void button(String label, int x, int y, int w, Runnable action) {
        addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> action.run())
                .dimensions(x, y, w, 20).build());
    }

    @Override
    protected void init() {
        int left = width / 2 - 155;
        if (selected == null) {
            for (int i = 0; i < THINGS.length; i++) {
                Thing t = THINGS[i];
                button(t.name(), left + (i % 2) * 160, 40 + (i / 2) * 24, 150,
                        () -> { selected = t; page = 0; status = ""; clearAndInit(); });
            }
            return;
        }
        List<Path> packs = packsWith(selected);
        int perPage = Math.max(1, (height - 120) / 24);
        int pages = Math.max(1, (packs.size() + perPage - 1) / perPage);
        page = Math.min(page, pages - 1);
        button("Standard", left, 40, 310, () -> apply(null));
        for (int i = page * perPage; i < Math.min(packs.size(), (page + 1) * perPage); i++) {
            Path pack = packs.get(i);
            button(pack.getFileName().toString().replace(".zip", ""), left,
                    64 + (i - page * perPage) * 24, 310, () -> apply(pack));
        }
        button("Zurück", left, height - 30, 150, () -> { selected = null; status = ""; clearAndInit(); });
        if (pages > 1) button("Seite " + (page + 1) + "/" + pages, left + 160, height - 30, 150,
                () -> { page = (page + 1) % pages; clearAndInit(); });
    }

    private static ZipEntry find(ZipFile zip, String[] paths) {
        for (String p : paths) {
            ZipEntry e = zip.getEntry(BASE + p);
            if (e != null) return e;
        }
        return null;
    }

    private List<Path> packsWith(Thing thing) {
        List<Path> result = new ArrayList<>();
        try (DirectoryStream<Path> dir = Files.newDirectoryStream(client.getResourcePackDir(), "*.zip")) {
            for (Path p : dir) {
                try (ZipFile zip = new ZipFile(p.toFile())) {
                    for (String[] f : thing.files()) {
                        if (find(zip, f) != null) { result.add(p); break; }
                    }
                } catch (IOException broken) {
                    // kaputte Zip überspringen
                }
            }
        } catch (IOException e) {
            status = "Ordner resourcepacks nicht lesbar";
        }
        Collections.sort(result);
        return result;
    }

    private void apply(Path pack) {
        try {
            Path mix = client.getResourcePackDir().resolve(MIX);
            Files.createDirectories(mix);
            Files.writeString(mix.resolve("pack.mcmeta"),
                    "{\"pack\":{\"description\":\"Mix Menu\",\"min_format\":75,\"max_format\":75}}");
            for (String[] f : selected.files()) {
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
        manager.enable(id); // wieder ganz nach oben
        List<String> before = List.copyOf(client.options.resourcePacks);
        client.options.refreshResourcePacks(manager);
        if (before.equals(client.options.resourcePacks)) client.reloadResources();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        String head = selected == null ? "Mix Menü" : selected.name();
        context.drawCenteredTextWithShadow(textRenderer, head, width / 2, 16, 0xFFB48CFF);
        context.drawCenteredTextWithShadow(textRenderer, status, width / 2, 28, 0xFFFFFFFF);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
