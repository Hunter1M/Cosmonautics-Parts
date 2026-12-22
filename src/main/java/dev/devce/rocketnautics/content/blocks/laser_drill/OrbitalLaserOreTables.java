package dev.devce.rocketnautics.content.blocks.laser_drill;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * Planet-specific weighted ore & stone tables for the Orbital Laser Drill.
 * <p>
 * Each {@link WeightedDrop} holds an ordered priority list of candidate item/block IDs
 * so modded ores from Mekanism, Mekanism: Ad Astra Ores, Electrodynamics, NuclearCraft,
 * TFMG, Immersive Engineering, IC2, Create, Create Propulsion, Create: New Age, Railcraft,
 * Forestry, ProjectRed, Thaumaturge, Ad Astra, and Aether are automatically supported
 * without duplicating the same mineral or failing when optional mods are absent.
 * <p>
 * Pure Java (no Minecraft class dependencies) so it can be unit-tested standalone.
 */
public final class OrbitalLaserOreTables {

    public record WeightedDrop(List<String> candidateIds, int weight, int count) {
        public WeightedDrop(String itemId, int weight) {
            this(List.of(itemId), weight, 1);
        }

        public WeightedDrop(String itemId, int weight, int count) {
            this(List.of(itemId), weight, count);
        }

        public WeightedDrop(List<String> candidateIds, int weight) {
            this(candidateIds, weight, 1);
        }

        public String primaryId() {
            return candidateIds.isEmpty() ? "" : candidateIds.get(0);
        }
    }

    public record PlanetTable(String planetId, String displayName, List<String> stoneCandidateIds, List<WeightedDrop> ores) {
    }

    private static final Map<String, PlanetTable> TABLES;

    static {
        Map<String, PlanetTable> m = new LinkedHashMap<>();

        // --- EARTH ORBIT / OVERWORLD ---
        m.put("earth", new PlanetTable(
                "earth",
                "Earth",
                List.of("minecraft:cobblestone"),
                List.of(
                        new WeightedDrop("minecraft:iron_ore", 22),
                        new WeightedDrop("minecraft:copper_ore", 20),
                        new WeightedDrop("minecraft:coal_ore", 18),
                        new WeightedDrop(List.of("create:zinc_ore", "nuclearcraft:zinc_ore", "railcraft:zinc_ore"), 14),
                        new WeightedDrop(List.of("mekanism:tin_ore", "ic2:tin_ore", "forestry:tin_ore", "railcraft:tin_ore", "projectred_exploration:tin_ore", "nuclearcraft:tin_ore", "electrodynamics:oretin"), 12),
                        new WeightedDrop(List.of("mekanism:lead_ore", "tfmg:lead_ore", "immersiveengineering:ore_lead", "ic2:lead_ore", "railcraft:lead_ore", "nuclearcraft:lead_ore", "electrodynamics:orelead"), 10),
                        new WeightedDrop(List.of("immersiveengineering:ore_aluminum", "electrodynamics:orealuminum", "tfmg:bauxite"), 10),
                        new WeightedDrop(List.of("tfmg:nickel_ore", "immersiveengineering:ore_nickel", "railcraft:nickel_ore"), 9),
                        new WeightedDrop(List.of("immersiveengineering:ore_silver", "mekanism:silver_ore", "mekmm:silver_ore", "projectred_exploration:silver_ore", "railcraft:silver_ore", "nuclearcraft:silver_ore", "electrodynamics:oresilver"), 8),
                        new WeightedDrop(List.of("rocketnautics:titanium_ore", "electrodynamics:oretitanium"), 8),
                        new WeightedDrop("minecraft:redstone_ore", 10),
                        new WeightedDrop("minecraft:lapis_ore", 8),
                        new WeightedDrop("minecraft:gold_ore", 8),
                        new WeightedDrop("forestry:apatite_ore", 7),
                        new WeightedDrop(List.of("railcraft:sulfur_ore", "electrodynamics:oresulfur", "tfmg:sulfur"), 7),
                        new WeightedDrop(List.of("railcraft:saltpeter_ore", "electrodynamics:oreniter"), 6),
                        new WeightedDrop("electrodynamics:oresalt", 6),
                        new WeightedDrop("tfmg:lignite", 6),
                        new WeightedDrop("projectred_exploration:electrotine_ore", 5),
                        new WeightedDrop("projectred_exploration:ruby_ore", 4),
                        new WeightedDrop("projectred_exploration:sapphire_ore", 4),
                        new WeightedDrop("projectred_exploration:peridot_ore", 4),
                        new WeightedDrop("thaumaturge:ore_amber", 4),
                        new WeightedDrop("thaumaturge:ore_quartz", 5),
                        new WeightedDrop("minecraft:diamond_ore", 3),
                        new WeightedDrop("minecraft:emerald_ore", 2)
                )
        ));

        // --- MOON ORBIT (Desh, Osmium, Tin, Titanium, Lithium, Magnesium, Silver, Cheese) ---
        m.put("moon", new PlanetTable(
                "moon",
                "Moon",
                List.of("ad_astra:moon_cobblestone", "minecraft:cobblestone"),
                List.of(
                        new WeightedDrop(List.of("ad_astra:moon_desh_ore", "ad_astra:raw_desh"), 26),
                        new WeightedDrop(List.of("ad_astra:moon_iron_ore", "minecraft:iron_ore"), 18),
                        new WeightedDrop(List.of("mekanismaaa:moon_osmium_ore", "mekanism:osmium_ore"), 16),
                        new WeightedDrop(List.of("mekanismaaa:moon_tin_ore", "mekanism:tin_ore", "ic2:tin_ore", "electrodynamics:oretin"), 14),
                        new WeightedDrop(List.of("rocketnautics:deepslate_titanium_ore", "rocketnautics:titanium_ore", "electrodynamics:oretitanium"), 14),
                        new WeightedDrop(List.of("tfmg:lithium_ore", "nuclearcraft:lithium_ore", "electrodynamics:orelithium"), 12),
                        new WeightedDrop("nuclearcraft:magnesium_ore", 10),
                        new WeightedDrop(List.of("immersiveengineering:ore_silver", "mekanism:silver_ore", "mekmm:silver_ore", "projectred_exploration:silver_ore", "electrodynamics:oresilver"), 10),
                        new WeightedDrop(List.of("immersiveengineering:ore_aluminum", "electrodynamics:orealuminum"), 10),
                        new WeightedDrop(List.of("ad_astra:moon_ice_shard_ore", "ad_astra:ice_shard"), 10),
                        new WeightedDrop("ad_astra:moon_cheese_ore", 8),
                        new WeightedDrop("projectred_exploration:electrotine_ore", 7),
                        new WeightedDrop("minecraft:nether_quartz_ore", 8),
                        new WeightedDrop("minecraft:deepslate_gold_ore", 6),
                        new WeightedDrop("minecraft:deepslate_diamond_ore", 3)
                )
        ));

        // --- MARS ORBIT (Ostrum, Uranium, Thorium, Fluorite, Boron, Cobalt, Chromium, Diamond) ---
        m.put("mars", new PlanetTable(
                "mars",
                "Mars",
                List.of("ad_astra:mars_cobblestone", "minecraft:cobblestone"),
                List.of(
                        new WeightedDrop(List.of("ad_astra:mars_ostrum_ore", "ad_astra:raw_ostrum"), 26),
                        new WeightedDrop(List.of("ad_astra:mars_iron_ore", "minecraft:iron_ore"), 16),
                        new WeightedDrop(List.of("mekanismaaa:mars_uranium_ore", "mekanism:uranium_ore", "nuclearcraft:uranium_ore", "electrodynamics:oreuranium", "immersiveengineering:ore_uranium", "ic2:uranium_ore"), 16),
                        new WeightedDrop(List.of("mekanismaaa:mars_fluorite_ore", "mekanism:fluorite_ore", "electrodynamics:orefluorite"), 14),
                        new WeightedDrop(List.of("mekanismaaa:mars_tin_ore", "mekanism:tin_ore", "ic2:tin_ore"), 12),
                        new WeightedDrop(List.of("create_new_age:thorium_ore", "nuclearcraft:thorium_ore", "electrodynamics:orethorium"), 12),
                        new WeightedDrop(List.of("rocketnautics:deepslate_titanium_ore", "rocketnautics:titanium_ore", "electrodynamics:oretitanium"), 12),
                        new WeightedDrop("nuclearcraft:boron_ore", 11),
                        new WeightedDrop(List.of("nuclearcraft:cobalt_ore", "explodingnetherores:overworld_cobalt_ore"), 10),
                        new WeightedDrop("electrodynamics:orechromium", 10),
                        new WeightedDrop(List.of("ad_astra:mars_ice_shard_ore", "ad_astra:ice_shard"), 8),
                        new WeightedDrop("minecraft:deepslate_redstone_ore", 10),
                        new WeightedDrop("projectred_exploration:ruby_ore", 6),
                        new WeightedDrop(List.of("ad_astra:mars_diamond_ore", "minecraft:deepslate_diamond_ore"), 6)
                )
        ));

        // --- VENUS ORBIT (Calorite, Uranium, Lead, Sulfur, Platinum, Molybdenum, Vanadium, Cinnabar, Firestone, Debris) ---
        m.put("venus", new PlanetTable(
                "venus",
                "Venus",
                List.of("ad_astra:venus_cobblestone", "minecraft:cobblestone"),
                List.of(
                        new WeightedDrop(List.of("ad_astra:venus_calorite_ore", "ad_astra:raw_calorite"), 26),
                        new WeightedDrop(List.of("ad_astra:venus_gold_ore", "minecraft:gold_ore"), 18),
                        new WeightedDrop(List.of("mekanismaaa:venus_uranium_ore", "mekanism:uranium_ore", "nuclearcraft:uranium_ore", "electrodynamics:oreuranium", "immersiveengineering:ore_uranium"), 16),
                        new WeightedDrop(List.of("mekanismaaa:venus_lead_ore", "mekanism:lead_ore", "tfmg:deepslate_lead_ore", "immersiveengineering:ore_lead", "electrodynamics:orelead"), 14),
                        new WeightedDrop(List.of("mekanismaaa:venus_fluorite_ore", "mekanism:fluorite_ore", "electrodynamics:orefluorite"), 12),
                        new WeightedDrop(List.of("railcraft:deepslate_sulfur_ore", "railcraft:sulfur_ore", "electrodynamics:oresulfur", "tfmg:sulfur"), 14),
                        new WeightedDrop(List.of("createpropulsion:platinum_ore", "nuclearcraft:platinum_deepslate_ore"), 10),
                        new WeightedDrop("electrodynamics:oremolybdenum", 10),
                        new WeightedDrop("electrodynamics:orevanadium", 10),
                        new WeightedDrop(List.of("thaumaturge:ore_cinnabar", "explodingnetherores:nether_cinnabar_ore"), 9),
                        new WeightedDrop(List.of("electrodynamics:oreniter", "railcraft:saltpeter_ore"), 8),
                        new WeightedDrop("railcraft:firestone_ore", 5),
                        new WeightedDrop(List.of("ad_astra:venus_coal_ore", "minecraft:coal_ore"), 10),
                        new WeightedDrop(List.of("ad_astra:venus_diamond_ore", "minecraft:deepslate_diamond_ore"), 7),
                        new WeightedDrop("minecraft:ancient_debris", 3)
                )
        ));

        // --- MERCURY ORBIT (Dense Metallic Core: Osmium, Platinum, Titanium, Uranium, Lead, Nickel, Cobalt, Monazite, Tungsten) ---
        m.put("mercury", new PlanetTable(
                "mercury",
                "Mercury",
                List.of("ad_astra:mercury_cobblestone", "minecraft:cobblestone"),
                List.of(
                        new WeightedDrop(List.of("ad_astra:mercury_iron_ore", "minecraft:deepslate_iron_ore"), 20),
                        new WeightedDrop(List.of("mekanismaaa:mercury_osmium_ore", "mekanism:deepslate_osmium_ore", "mekanism:osmium_ore"), 18),
                        new WeightedDrop(List.of("mekanismaaa:mercury_uranium_ore", "mekanism:deepslate_uranium_ore", "nuclearcraft:uranium_deepslate_ore", "electrodynamics:deepslateoreuranium"), 16),
                        new WeightedDrop(List.of("mekanismaaa:mercury_lead_ore", "mekanism:deepslate_lead_ore", "tfmg:deepslate_lead_ore", "immersiveengineering:deepslate_ore_lead"), 15),
                        new WeightedDrop(List.of("createpropulsion:deepslate_platinum_ore", "createpropulsion:platinum_ore", "nuclearcraft:platinum_deepslate_ore"), 14),
                        new WeightedDrop(List.of("rocketnautics:deepslate_titanium_ore", "rocketnautics:titanium_ore", "electrodynamics:deepslateoretitanium"), 16),
                        new WeightedDrop(List.of("tfmg:deepslate_nickel_ore", "immersiveengineering:deepslate_ore_nickel", "railcraft:deepslate_nickel_ore"), 14),
                        new WeightedDrop(List.of("nuclearcraft:cobalt_deepslate_ore", "nuclearcraft:cobalt_ore", "explodingnetherores:deepslate_cobalt_ore"), 12),
                        new WeightedDrop("electrodynamics:oremonazite", 10),
                        new WeightedDrop("electrodynamics:orevanadium", 10),
                        new WeightedDrop("electrodynamics:orechromium", 10),
                        new WeightedDrop(List.of("explodingnetherores:end_tungsten_ore", "explodingnetherores:nether_tungsten_ore"), 9),
                        new WeightedDrop("minecraft:deepslate_gold_ore", 14),
                        new WeightedDrop("minecraft:deepslate_copper_ore", 12),
                        new WeightedDrop("minecraft:deepslate_diamond_ore", 5)
                )
        ));

        // --- GLACIO ORBIT (Cryo Deep-Space: Ice Shard, Desh, Osmium, Fluorite, Sylvite, Lithium, Boron, Magnesium, Thorium, Sapphire/Peridot) ---
        m.put("glacio", new PlanetTable(
                "glacio",
                "Glacio",
                List.of("ad_astra:glacio_cobblestone", "minecraft:cobblestone"),
                List.of(
                        new WeightedDrop(List.of("ad_astra:glacio_ice_shard_ore", "ad_astra:ice_shard"), 22),
                        new WeightedDrop(List.of("ad_astra:deepslate_desh_ore", "ad_astra:moon_desh_ore"), 16),
                        new WeightedDrop(List.of("mekanismaaa:glacio_osmium_ore", "mekanism:osmium_ore"), 16),
                        new WeightedDrop(List.of("mekanismaaa:glacio_fluorite_ore", "mekanism:fluorite_ore", "electrodynamics:orefluorite"), 15),
                        new WeightedDrop(List.of("mekanismaaa:glacio_uranium_ore", "mekanism:uranium_ore", "nuclearcraft:uranium_ore"), 14),
                        new WeightedDrop(List.of("mekanismaaa:glacio_tin_ore", "mekanism:tin_ore"), 12),
                        new WeightedDrop(List.of("mekanismaaa:glacio_lead_ore", "mekanism:lead_ore"), 12),
                        new WeightedDrop("electrodynamics:oresylvite", 12),
                        new WeightedDrop(List.of("tfmg:deepslate_lithium_ore", "nuclearcraft:lithium_ore", "electrodynamics:deepslateorelithium"), 12),
                        new WeightedDrop(List.of("nuclearcraft:boron_deepslate_ore", "nuclearcraft:boron_ore"), 11),
                        new WeightedDrop(List.of("nuclearcraft:magnesium_deepslate_ore", "nuclearcraft:magnesium_ore"), 11),
                        new WeightedDrop(List.of("create_new_age:thorium_ore", "nuclearcraft:thorium_deepslate_ore", "electrodynamics:deepslateorethorium"), 11),
                        new WeightedDrop(List.of("rocketnautics:deepslate_titanium_ore", "rocketnautics:titanium_ore"), 12),
                        new WeightedDrop(List.of("ad_astra:glacio_iron_ore", "minecraft:iron_ore"), 14),
                        new WeightedDrop(List.of("ad_astra:glacio_copper_ore", "minecraft:copper_ore"), 12),
                        new WeightedDrop(List.of("ad_astra:glacio_lapis_ore", "minecraft:lapis_ore"), 10),
                        new WeightedDrop(List.of("ad_astra:glacio_coal_ore", "minecraft:coal_ore"), 10),
                        new WeightedDrop("projectred_exploration:sapphire_ore", 7),
                        new WeightedDrop("projectred_exploration:peridot_ore", 7),
                        new WeightedDrop("minecraft:deepslate_diamond_ore", 5)
                )
        ));

        // --- THE AETHER (Optional bonus if drilled from high altitude in Aether) ---
        m.put("aether", new PlanetTable(
                "aether",
                "The Aether",
                List.of("aether:holystone", "minecraft:cobblestone"),
                List.of(
                        new WeightedDrop("aether:ambrosium_ore", 35),
                        new WeightedDrop("aether:zanite_ore", 25),
                        new WeightedDrop("aether:gravitite_ore", 12)
                )
        ));

        TABLES = Collections.unmodifiableMap(m);
    }

    private OrbitalLaserOreTables() {
    }

    /**
     * Resolves a dimension resource location string (e.g. {@code ad_astra:mars_orbit},
     * {@code ad_astra:moon}, {@code minecraft:overworld}, {@code aether:the_aether}) to its planet ID.
     */
    public static String resolvePlanetId(String dimensionId) {
        if (dimensionId == null || dimensionId.isBlank()) return "earth";
        String lower = dimensionId.toLowerCase(Locale.ROOT);
        int colon = lower.indexOf(':');
        String path = colon >= 0 ? lower.substring(colon + 1) : lower;
        if (path.endsWith("_orbit")) {
            path = path.substring(0, path.length() - "_orbit".length());
        }
        if (TABLES.containsKey(path)) {
            return path;
        }
        if (path.contains("moon")) return "moon";
        if (path.contains("mars")) return "mars";
        if (path.contains("venus")) return "venus";
        if (path.contains("mercury")) return "mercury";
        if (path.contains("glacio")) return "glacio";
        if (lower.contains("aether")) return "aether";
        return "earth";
    }

    public static PlanetTable getTable(String planetId) {
        if (planetId == null) return TABLES.get("earth");
        return TABLES.getOrDefault(planetId.toLowerCase(Locale.ROOT), TABLES.get("earth"));
    }

    public static PlanetTable getTableForDimension(String dimensionId) {
        return getTable(resolvePlanetId(dimensionId));
    }

    public static Map<String, PlanetTable> getAllTables() {
        return TABLES;
    }

    /**
     * Rolls one weighted drop from a filtered list of available entries.
     */
    public static WeightedDrop rollWeighted(List<WeightedDrop> entries, Random random) {
        if (entries == null || entries.isEmpty()) return null;
        int totalWeight = 0;
        for (WeightedDrop e : entries) {
            if (e != null && e.weight() > 0) totalWeight += e.weight();
        }
        if (totalWeight <= 0) return entries.get(0);
        int pick = random.nextInt(totalWeight);
        int acc = 0;
        for (WeightedDrop e : entries) {
            if (e == null || e.weight() <= 0) continue;
            acc += e.weight();
            if (pick < acc) return e;
        }
        return entries.get(entries.size() - 1);
    }
}
