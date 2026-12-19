<p align="center">
  <img src="logo.png" alt="Cosmonautics: Parts & Astra Transit" width="800">
</p>

# Cosmonautics: Parts & Astra Transit

**Cosmonautics: Parts & Astra Transit** combines aerospace propulsion, power, avionics, and flight equipment for **Create Aeronautics** and **Sable** with optional whole-ship **Ad Astra** planetary transit. All parts work cleanly standalone in normal dimensions, and when **Ad Astra** and **AeroPortals** are installed, your assembled rockets can ascend into space, open the 3D star-map selector, and fly to Earth Orbit, Moon, Mars, Venus, Mercury, and Glacio using tiered Transit Modules.

---

## Included Parts & Mechanics

* **Propulsion & Thrusters:** Rocket Thruster, Vector Thruster (gimbaled), Solid-Fuel Booster Thruster, Creative Thruster, RCS Thrusters (standard, brass, copper, and railway-encased), Ion Engine, and Modular Thruster Mounts with interchangeable Nozzles (`Copper` / `Titanium`) and Engine Cycle Pipes (`Closed`, `Open`, `Full-flow`, `Expander`).
* **Attitude Control & Staging:** Gyrodyne (CMG with `SAS`, `Hold`, `Prograde`, `Retrograde`, `Horizon`, `Sun`, and directional modes) and Redstone-triggered Stage Separators (standard, Charge, Shaft).
* **Avionics & Automation:** Sputnik Probe (chunk loading, node-graph logic editor, Wireless Sputnik Links, and optional ComputerCraft peripheral integration) and Multi-Function Flight Display (`MFD` + Lua `MFD Cartridges`).
* **Power & Fluid Systems:** Solar Panels (combinable arrays), Copper Wires, modular multiblock Energy Tanks, Drain Valves & tank pressure/fuel-mass mechanics, and Hose Anchors.
* **Flight Equipment & Materials:** Jetpack (uses pressurized air / liquid fuel), Copper Leg Thrusters, Copper Anchor Boots, Space Helmet, and Overworld Titanium Ore / Titanium Alloy progression.
* **Built-in Documentation:** Create Ponder scenes for thruster assembly, RCS placement, and Gyrodyne operation.
* **Optional Ad Astra Planetary Transit (when Ad Astra + AeroPortals are installed):** Whole-ship altitude transit with 5-second arrival stabilization, interactive 3D star-map planet selector, Overworld ascent sky/stars & Moon horizon fix, Tier 1–4 Transit Modules (crafted with Titanium + Ad Astra progression), Ad Astra `dimension_physics` profiles, cockpit MFD `TRANSIT` display, and Sputnik / CC: Tweaked `getTransitInfo()` telemetry.

---

## Dependencies (Minecraft 1.21.1 / NeoForge)

* **Java 21**
* **NeoForge** `21.1.1+` (built against `21.1.252`)
* **Create** `6.0.11+` (`1.21.1`)
* **Create Aeronautics** `1.0.0+`
* **Sable** `2.0.6+`
* *Optional:* **Ad Astra** `1.16.26+` + **AeroPortals** `1.4.1+` (enables planetary transit), **CC: Tweaked**, **JEI**, **Jade**

---

## Building from Source

1. Clone the repository.
2. Run `./gradlew test build` to compile, run unit tests, and produce `build/libs/cosmonautics-parts-astra-transit-<version>.jar`.
3. Use `./gradlew runClient` to launch a test client.

---

## License

Copyright (C) 2026 **Element1M**

This project is licensed under the **GNU General Public License v3.0**. Detailed terms can be found in [LICENSE](LICENSE) and [NOTICE](NOTICE).
Derived from **Create: Cosmonautics** (originally by webyep-art, M_W_K, and the CosmonauticsTeam contributors), with planetary transit components derived from **Ad Astra: Lunar Transit** (MIT License, Copyright (c) 2026 Amta).
