package dev.devce.rocketnautics.data;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class ResourceValidationTest {

    private static int countMatches(String text, Pattern pattern) {
        Matcher m = pattern.matcher(text);
        int count = 0;
        while (m.find()) {
            count++;
        }
        return count;
    }

    /**
     * Strict pure-Java flat JSON string-map parser (detects syntax errors and duplicate keys
     * without requiring Gson on the standalone unit-test classpath).
     */
    private static Map<String, String> parseFlatJsonObjectStrict(String raw, String fileName) {
        Map<String, String> map = new LinkedHashMap<>();
        int len = raw.length();
        int i = skipWs(raw, 0);
        assertTrue(i < len && raw.charAt(i) == '{', fileName + " must start with '{'");
        i = skipWs(raw, i + 1);
        if (i < len && raw.charAt(i) == '}') {
            assertEquals(len, skipWs(raw, i + 1), fileName + " has trailing content");
            return map;
        }
        while (true) {
            int[] keyEnd = new int[1];
            String key = parseJsonString(raw, i, keyEnd, fileName);
            i = skipWs(raw, keyEnd[0]);
            assertTrue(i < len && raw.charAt(i) == ':', fileName + " expected ':' after key " + key);
            i = skipWs(raw, i + 1);
            int[] valEnd = new int[1];
            String val = parseJsonString(raw, i, valEnd, fileName);
            assertFalse(map.containsKey(key), fileName + " contains duplicate key: " + key);
            map.put(key, val);
            i = skipWs(raw, valEnd[0]);
            assertTrue(i < len, fileName + " unexpected EOF");
            char c = raw.charAt(i);
            if (c == ',') {
                i = skipWs(raw, i + 1);
            } else if (c == '}') {
                assertEquals(len, skipWs(raw, i + 1), fileName + " has trailing content after '}'");
                break;
            } else {
                fail(fileName + " expected ',' or '}' at index " + i + ", found '" + c + "'");
            }
        }
        return map;
    }

    private static int skipWs(String s, int i) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        return i;
    }

    private static String parseJsonString(String s, int start, int[] endOut, String fileName) {
        assertTrue(start < s.length() && s.charAt(start) == '"',
                fileName + " expected '\"' at index " + start);
        StringBuilder sb = new StringBuilder();
        int i = start + 1;
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == '"') {
                endOut[0] = i;
                return sb.toString();
            }
            if (c == '\\') {
                assertTrue(i < s.length(), fileName + " unterminated escape");
                char esc = s.charAt(i++);
                switch (esc) {
                    case '"', '\\', '/' -> sb.append(esc);
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'u' -> {
                        assertTrue(i + 4 <= s.length(), fileName + " short unicode escape");
                        sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        i += 4;
                    }
                    default -> fail(fileName + " invalid escape \\" + esc);
                }
            } else {
                assertTrue(c >= 0x20, fileName + " unescaped control char in string");
                sb.append(c);
            }
        }
        fail(fileName + " unterminated string starting at " + start);
        return "";
    }

    @Test
    void langFilesAreValidUtf8WithoutMojibake() throws Exception {
        Path langDir = Path.of("src/main/resources/assets/rocketnautics/lang");
        Pattern entryPattern = Pattern.compile("\"[^\"]+\"\\s*:\\s*\"");
        for (String name : List.of("en_us.json", "fr_fr.json", "ru_ru.json", "zh_cn.json")) {
            Path p = langDir.resolve(name);
            assertTrue(Files.exists(p), "Missing lang file: " + name);
            String raw = Files.readString(p, StandardCharsets.UTF_8);
            assertFalse(raw.contains("â€”"), "Mojibake em-dash in " + name);
            assertFalse(raw.contains("Ã©"), "Mojibake French UTF-8 in " + name);
            assertFalse(raw.contains("Ð¡"), "Mojibake Cyrillic UTF-8 in " + name);
            assertTrue(countMatches(raw, entryPattern) > 150, name + " unexpectedly small");
        }

        String en = Files.readString(langDir.resolve("en_us.json"), StandardCharsets.UTF_8);
        assertTrue(en.contains("\"subtitles.rocketnautics.rocket_thrust\""));
        assertTrue(en.contains("\"subtitles.rocketnautics.tank_explosion\""));
        assertTrue(en.contains("\"rocketnautics.tooltip.hold_shift\""));
        assertTrue(en.contains("\"rocketnautics.ponder.booster_thruster.header\""));
        assertTrue(en.contains("\"rocketnautics.ponder.thruster_mount.header\""));
        assertTrue(en.contains("\"rocketnautics.ponder.gyrodyne.header\""));
        assertTrue(en.contains("Press _[X]_ to toggle"));
        assertTrue(en.contains("Press _[V]_ to toggle"));
    }

    @Test
    void mergedBlockTagsAreNotShadowed() throws Exception {
        assertFalse(Files.exists(Path.of("src/main/resources/data/minecraft/tags/block/mineable/pickaxe.json")));
        assertFalse(Files.exists(Path.of("src/main/resources/data/minecraft/tags/block/needs_iron_tool.json")));

        Pattern idPattern = Pattern.compile("\"rocketnautics:[^\"]+\"");
        String pickaxe = Files.readString(Path.of("src/generated/resources/data/minecraft/tags/block/mineable/pickaxe.json"), StandardCharsets.UTF_8);
        int pickCount = countMatches(pickaxe, idPattern);
        assertTrue(pickCount >= 31, "Expected >=31 pickaxe entries, found " + pickCount);

        String iron = Files.readString(Path.of("src/generated/resources/data/minecraft/tags/block/needs_iron_tool.json"), StandardCharsets.UTF_8);
        int ironCount = countMatches(iron, idPattern);
        assertTrue(ironCount >= 7, "Expected >=7 needs_iron_tool entries, found " + ironCount);
    }

    @Test
    void requiredLootTablesRecipesAndAssetsExist() {
        for (String block : List.of("drain_valve", "mfd", "sputnik_link")) {
            assertTrue(Files.exists(Path.of("src/main/resources/data/rocketnautics/loot_table/blocks/" + block + ".json")));
            assertTrue(Files.exists(Path.of("src/main/resources/data/rocketnautics/recipe/" + block + ".json")));
        }
        assertTrue(Files.exists(Path.of("src/main/resources/data/rocketnautics/recipe/mfd_cartridge.json")));
        assertTrue(Files.exists(Path.of("src/main/resources/data/rocketnautics/recipe/fluid_hose.json")));
        assertTrue(Files.exists(Path.of("src/main/resources/assets/rocketnautics/textures/gui/sprites/banner.png")));
        assertTrue(Files.exists(Path.of("src/main/resources/assets/rocketnautics/models/item/credits_book.json")));
        assertTrue(Files.exists(Path.of("src/main/resources/assets/rocketnautics/models/item/fluid_hose.json")));
    }

    @Test
    void adAstraFuelAndOxidizerTagsAreOptional() throws Exception {
        String fuelTag = Files.readString(Path.of("src/generated/resources/data/rocketnautics/tags/fluid/rocket_fuel.json"), StandardCharsets.UTF_8);
        for (String id : List.of("ad_astra:fuel", "ad_astra:cryo_fuel", "#ad_astra:fuel", "#ad_astra:efficient_fuel", "#ad_astra:hydrogen", "#c:fuel", "#c:fuel_oil", "#c:biodiesel", "#c:petrol")) {
            assertTrue(fuelTag.contains("\"id\": \"" + id + "\""), "Missing fuel tag entry: " + id);
        }
        assertFalse(fuelTag.contains("\"required\": true"));

        String oxTag = Files.readString(Path.of("src/generated/resources/data/rocketnautics/tags/fluid/oxidizer.json"), StandardCharsets.UTF_8);
        for (String id : List.of("ad_astra:oxygen", "#ad_astra:oxygen", "#c:oxygen")) {
            assertTrue(oxTag.contains("\"id\": \"" + id + "\""), "Missing oxidizer tag entry: " + id);
        }
        assertFalse(oxTag.contains("\"required\": true"));

        String freezeTag = Files.readString(Path.of("src/main/resources/data/ad_astra/tags/item/freeze_resistant_armor.json"), StandardCharsets.UTF_8);
        assertTrue(freezeTag.contains("rocketnautics:space_helmet"));
        assertTrue(freezeTag.contains("rocketnautics:jetpack"));
        assertFalse(freezeTag.contains("\"required\": true"));

        String heatTag = Files.readString(Path.of("src/main/resources/data/ad_astra/tags/item/heat_resistant_armor.json"), StandardCharsets.UTF_8);
        assertTrue(heatTag.contains("rocketnautics:space_helmet"));
        assertTrue(heatTag.contains("rocketnautics:jetpack"));
        assertFalse(heatTag.contains("\"required\": true"));

        String floodFill = Files.readString(Path.of("src/main/resources/data/ad_astra/tags/block/blocks_flood_fill.json"), StandardCharsets.UTF_8);
        assertTrue(floodFill.contains("rocketnautics:drain_valve"));
        assertTrue(floodFill.contains("rocketnautics:hose_anchor"));
        assertTrue(floodFill.contains("rocketnautics:sputnik_link"));
        assertTrue(floodFill.contains("rocketnautics:rcs_tank"));
    }

    @Test
    void rcsTankAssetsRecipeTagAndLangExist() throws Exception {
        assertTrue(Files.exists(Path.of("src/main/resources/assets/rocketnautics/blockstates/rcs_tank.json")));
        assertTrue(Files.exists(Path.of("src/main/resources/assets/rocketnautics/models/block/rcs_tank.json")));
        assertTrue(Files.exists(Path.of("src/main/resources/assets/rocketnautics/models/item/rcs_tank.json")));
        assertTrue(Files.exists(Path.of("src/main/resources/assets/rocketnautics/textures/block/rcs_tank.png")));
        assertTrue(Files.exists(Path.of("src/main/resources/assets/rocketnautics/textures/block/rcs_tank_top.png")));
        assertTrue(Files.exists(Path.of("src/main/resources/data/rocketnautics/loot_table/blocks/rcs_tank.json")));
        assertTrue(Files.exists(Path.of("src/main/resources/data/rocketnautics/recipe/crafting/rcs_tank.json")));

        String rcsTag = Files.readString(Path.of("src/generated/resources/data/rocketnautics/tags/fluid/rcs_propellant.json"), StandardCharsets.UTF_8);
        assertTrue(rcsTag.contains("minecraft:water"));
        assertTrue(rcsTag.contains("ad_astra:oxygen"));
        assertFalse(rcsTag.contains("\"required\": true"));

        String pickaxe = Files.readString(Path.of("src/generated/resources/data/minecraft/tags/block/mineable/pickaxe.json"), StandardCharsets.UTF_8);
        assertTrue(pickaxe.contains("rocketnautics:rcs_tank"));

        String en = Files.readString(Path.of("src/main/resources/assets/rocketnautics/lang/en_us.json"), StandardCharsets.UTF_8);
        assertTrue(en.contains("\"block.rocketnautics.rcs_tank\""));
        assertTrue(en.contains("\"jei.rocketnautics.info.rcs_tank.line1\""));
    }

    @Test
    void advancedRocketryExpansionAssetsAndSoundsExist() throws Exception {
        for (String sound : List.of(
                "airhissloop.ogg", "buttonblipa.ogg", "gravityohhh.ogg", "electricshocksmall.ogg",
                "laserdrill.ogg", "railgunbang.ogg", "basiclasergun.ogg")) {
            assertTrue(Files.exists(Path.of("src/main/resources/assets/rocketnautics/sounds/" + sound)), "Missing sound: " + sound);
        }
        assertTrue(Files.exists(Path.of("CREDITS.md")));

        for (String block : List.of(
                "gas_charge_pad", "forcefield_projector", "landing_pad", "fueling_umbilical",
                "monitoring_station", "docking_port", "pressurized_tank", "nuclear_thruster",
                "holo_planet_selector", "microwave_transmitter", "microwave_receiver",
                "orbital_laser_drill", "cargo_railgun", "gravity_controller", "atmosphere_detector")) {
            assertTrue(Files.exists(Path.of("src/main/resources/assets/rocketnautics/blockstates/" + block + ".json")), "Missing blockstate: " + block);
            assertTrue(Files.exists(Path.of("src/main/resources/assets/rocketnautics/models/block/" + block + ".json")), "Missing block model: " + block);
            assertTrue(Files.exists(Path.of("src/main/resources/assets/rocketnautics/models/item/" + block + ".json")), "Missing item model: " + block);
            assertTrue(Files.exists(Path.of("src/main/resources/data/rocketnautics/loot_table/blocks/" + block + ".json")), "Missing loot table: " + block);
            assertTrue(Files.exists(Path.of("src/main/resources/data/rocketnautics/recipe/crafting/" + block + ".json")), "Missing recipe: " + block);
        }

        for (String item : List.of("seal_detector", "atmosphere_analyzer", "mining_laser")) {
            assertTrue(Files.exists(Path.of("src/main/resources/assets/rocketnautics/models/item/" + item + ".json")), "Missing item model: " + item);
            assertTrue(Files.exists(Path.of("src/main/resources/data/rocketnautics/recipe/crafting/" + item + ".json")), "Missing recipe: " + item);
        }
    }

    @Test
    void deadFilesAndLegacyForgeTagsAreRemoved() {
        assertFalse(Files.exists(Path.of("src/main/java/dev/devce/rocketnautics/registry/RocketFluids.java")));
        assertFalse(Files.exists(Path.of("src/main/java/dev/devce/rocketnautics/content/items/RocketBlockItem.java")));
        assertFalse(Files.exists(Path.of("src/main/java/dev/devce/rocketnautics/content/blocks/thrusters/RocketThrusterActorBehaviour.java")));
        assertFalse(Files.exists(Path.of("src/main/java/dev/devce/rocketnautics/network/SputnikNodeSyncPayload.java")));
        assertFalse(Files.exists(Path.of("src/main/java/dev/devce/rocketnautics/network/BufferPayload.java")));
        assertFalse(Files.exists(Path.of("src/main/java/dev/devce/rocketnautics/content/blocks/RocketThrusterRenderer.java")));
        assertFalse(Files.exists(Path.of("src/main/java/dev/devce/rocketnautics/content/blocks/CreativeThrusterRenderer.java")));
        assertFalse(Files.exists(Path.of("src/main/java/dev/devce/rocketnautics/content/blocks/BoosterThrusterRenderer.java")));
        assertFalse(Files.exists(Path.of("src/main/java/dev/devce/rocketnautics/content/sputnik/comms/RadioNetworkManager.java")));
        assertFalse(Files.exists(Path.of("src/main/java/dev/devce/rocketnautics/content/sputnik/comms/VirtualRadioNode.java")));
        assertFalse(Files.exists(Path.of("src/main/java/dev/devce/rocketnautics/data/RocketBlockTagsProvider.java")));
        assertFalse(Files.exists(Path.of("src/main/java/dev/devce/rocketnautics/data/recipe/RocketMillingRecipeGen.java")));
        assertFalse(Files.exists(Path.of("src/main/resources/data/forge")));
        assertFalse(Files.exists(Path.of("Drive_Active.ogg")));
        assertFalse(Files.exists(Path.of("you_cannot_do_that.ogg")));
    }

    @Test
    void langFilesHaveStrictJsonAndFullKeyParityWithoutDeadKeys() throws Exception {
        Path langDir = Path.of("src/main/resources/assets/rocketnautics/lang");
        Map<String, String> en = parseFlatJsonObjectStrict(
                Files.readString(langDir.resolve("en_us.json"), StandardCharsets.UTF_8), "en_us.json");
        assertTrue(en.size() >= 350, "Unexpectedly few en_us keys: " + en.size());
        assertEquals("RCS Thruster: Spacecraft Attitude Control",
                en.get("rocketnautics.ponder.rcs_thruster.header"));

        for (String dead : List.of(
                "block.rocketnautics.camera",
                "gui.rocketnautics.cycle_type",
                "gui.rocketnautics.engine_inputs",
                "gui.rocketnautics.inputs_count",
                "rocketnautics.tooltip.creative_thruster.extra")) {
            assertFalse(en.containsKey(dead), "Dead lang key still present: " + dead);
        }

        Set<String> expectedKeys = en.keySet();
        List<String> mustBeTranslated = List.of(
                "block.rocketnautics.orbital_laser_drill",
                "block.rocketnautics.cargo_railgun",
                "block.rocketnautics.gravity_controller",
                "block.rocketnautics.microwave_transmitter",
                "block.rocketnautics.microwave_receiver",
                "block.rocketnautics.docking_port",
                "block.rocketnautics.pressurized_tank",
                "block.rocketnautics.nuclear_thruster",
                "block.rocketnautics.atmosphere_detector",
                "block.rocketnautics.forcefield_projector",
                "item.rocketnautics.mining_laser",
                "item.rocketnautics.seal_detector",
                "item.rocketnautics.atmosphere_analyzer",
                "subtitles.rocketnautics.mining_laser"
        );
        for (String locale : List.of("fr_fr.json", "ru_ru.json", "zh_cn.json")) {
            Map<String, String> parsed = parseFlatJsonObjectStrict(
                    Files.readString(langDir.resolve(locale), StandardCharsets.UTF_8), locale);
            assertEquals(expectedKeys, parsed.keySet(),
                    "Key parity mismatch between en_us.json and " + locale);
            for (String key : mustBeTranslated) {
                assertNotEquals(en.get(key), parsed.get(key),
                        "Key " + key + " is still untranslated English in " + locale);
            }
        }
    }

    @Test
    void modelsHaveNoMissingTexturePlaceholders() throws Exception {
        Path modelsDir = Path.of("src/main/resources/assets/rocketnautics/models");
        List<Path> modelFiles = new ArrayList<>();
        try (Stream<Path> s = Files.walk(modelsDir)) {
            s.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".json")).forEach(modelFiles::add);
        }
        assertFalse(modelFiles.isEmpty());
        for (Path p : modelFiles) {
            String raw = Files.readString(p, StandardCharsets.UTF_8);
            assertFalse(raw.contains("\"#missing\""), "Model references #missing texture: " + p);
        }
        String monitoringModel = Files.readString(
                modelsDir.resolve("block/monitoring_station.json"), StandardCharsets.UTF_8);
        assertTrue(monitoringModel.contains("\"minecraft:block/cube\""),
                "monitoring_station.json should use minecraft:block/cube so all 6 faces render");
    }

    @Test
    void sableLightAndThrusterTagsIncludeExpansionBlocks() throws Exception {
        String lightTag = Files.readString(
                Path.of("src/generated/resources/data/sable/tags/block/light.json"), StandardCharsets.UTF_8);
        for (String id : List.of(
                "rocketnautics:rcs_tank",
                "rocketnautics:docking_port",
                "rocketnautics:forcefield_projector",
                "rocketnautics:pressurized_tank")) {
            assertTrue(lightTag.contains("\"" + id + "\""), "sable light tag missing " + id);
        }

        String thrustersTag = Files.readString(
                Path.of("src/generated/resources/data/rocketnautics/tags/block/thrusters.json"), StandardCharsets.UTF_8);
        assertTrue(thrustersTag.contains("\"rocketnautics:nuclear_thruster\""),
                "thrusters tag missing rocketnautics:nuclear_thruster");

        String hydrogenTag = Files.readString(
                Path.of("src/generated/resources/data/rocketnautics/tags/fluid/hydrogen_fuel.json"), StandardCharsets.UTF_8);
        assertFalse(hydrogenTag.contains("\"minecraft:water\""),
                "hydrogen_fuel tag must not accept plain minecraft:water");
    }

    @Test
    void legalDocsAndBannerMatchRequirements() throws Exception {
        String notice = Files.readString(Path.of("NOTICE"), StandardCharsets.UTF_8);
        String credits = Files.readString(Path.of("CREDITS.md"), StandardCharsets.UTF_8);
        assertTrue(notice.contains("THE SOFTWARE IS PROVIDED \"AS IS\""),
                "NOTICE missing MIT warranty/liability disclaimer");
        assertTrue(notice.contains("Kevin MacLeod") && notice.contains("CC BY 4.0"),
                "NOTICE missing Kevin MacLeod CC BY 4.0 attribution");
        assertTrue(notice.contains("Omar Cornut") && notice.contains("PUC-Rio"),
                "NOTICE missing upstream Dear ImGui / Lua 5.2 attributions");
        assertTrue(notice.contains("laserdrill.ogg") && notice.contains("railgunbang.ogg") && notice.contains("basiclasergun.ogg"),
                "NOTICE missing newer Advanced Rocketry sound attributions");
        assertTrue(credits.contains("THE SOFTWARE IS PROVIDED \"AS IS\"") && credits.contains("Kevin MacLeod"),
                "CREDITS.md missing required license disclaimer or audio attribution");

        byte[] banner = Files.readAllBytes(
                Path.of("src/main/resources/assets/rocketnautics/textures/gui/sprites/banner.png"));
        assertTrue(banner.length >= 24, "banner.png too small to be a valid PNG");
        assertEquals((byte) 0x89, banner[0]);
        assertEquals((byte) 'P', banner[1]);
        assertEquals((byte) 'N', banner[2]);
        assertEquals((byte) 'G', banner[3]);
        int width = ByteBuffer.wrap(banner, 16, 4).getInt();
        int height = ByteBuffer.wrap(banner, 20, 4).getInt();
        assertEquals(162, width, "banner.png width should be 162");
        assertEquals(18, height, "banner.png height should be 18");
    }

    @Test
    void recipesHaveUnlockAdvancementsAndNoShadowedGeneratedResources() throws Exception {
        Path recipeRoot = Path.of("src/main/resources/data/rocketnautics/recipe");
        Path advRoot = Path.of("src/main/resources/data/rocketnautics/advancement/recipes/misc");
        List<Path> recipes = new ArrayList<>();
        try (Stream<Path> s = Files.walk(recipeRoot)) {
            s.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".json")).forEach(recipes::add);
        }
        assertTrue(recipes.size() >= 23, "Expected >=23 hand-written recipes, found " + recipes.size());
        for (Path recipe : recipes) {
            String rel = recipeRoot.relativize(recipe).toString().replace('\\', '/').replace('/', '_');
            Path adv = advRoot.resolve(rel);
            assertTrue(Files.exists(adv), "Missing recipe unlock advancement for " + recipe + " at " + adv);
        }

        // M-115: Verify every advancement file uses nested list-of-lists requirements ([[...]]), never flat strings
        List<Path> advFiles = new ArrayList<>();
        try (Stream<Path> s = Files.walk(advRoot)) {
            s.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".json")).forEach(advFiles::add);
        }
        assertTrue(advFiles.size() >= 23, "Expected >=23 advancement files");
        for (Path adv : advFiles) {
            String content = Files.readString(adv, StandardCharsets.UTF_8);
            int reqIdx = content.indexOf("\"requirements\"");
            assertTrue(reqIdx >= 0, "Advancement missing requirements field: " + adv);
            int firstBracket = content.indexOf('[', reqIdx);
            assertTrue(firstBracket > reqIdx, "Malformed requirements array in " + adv);
            int nextNonWs = firstBracket + 1;
            while (nextNonWs < content.length() && Character.isWhitespace(content.charAt(nextNonWs))) {
                nextNonWs++;
            }
            assertTrue(nextNonWs < content.length() && content.charAt(nextNonWs) == '[',
                    "Advancement requirements must be nested list-of-lists [[...]] in " + adv);
        }

        Path mainRes = Path.of("src/main/resources");
        Path genRes = Path.of("src/generated/resources");
        List<String> shadowed = new ArrayList<>();
        try (Stream<Path> s = Files.walk(genRes)) {
            s.filter(Files::isRegularFile).forEach(genFile -> {
                Path rel = genRes.relativize(genFile);
                if (Files.exists(mainRes.resolve(rel))) {
                    shadowed.add(rel.toString().replace('\\', '/'));
                }
            });
        }
        assertTrue(shadowed.isEmpty(), "Shadowed files in src/generated/resources: " + shadowed);
    }
}
