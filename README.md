<p align="center">
  <img src="logo.png" alt="Cosmonautics: Parts & Astra Transit" width="800">
</p>

# Cosmonautics: Parts & Astra Transit

**Cosmonautics: Parts & Astra Transit** combines aerospace propulsion, power, avionics, docking/airlock systems, and flight equipment for **Create Aeronautics**, **Create: Simulated**, and **Sable** with optional whole-ship **Ad Astra** planetary transit. All parts work cleanly standalone in normal dimensions, and when **Ad Astra** is installed, your assembled rockets can ascend into space, open the 3D star-map selector (or right-click a Hologram Table), and fly to Earth Orbit, Moon, Mars, Venus, Mercury, and Glacio using tiered Transit Drives (cross-dimension ship warping is powered by bundled **Dimensional Sable**).

---

## Included Parts & Mechanics

* **Propulsion & Thrusters:** Rocket Thruster, Vector Thruster (gimbaled), Solid-Fuel Booster Thruster, Hydrogen Thruster, Creative Thruster, RCS Thrusters (standard, brass, copper, and railway-encased), Pressurized RCS Tank & Atmospheric Recycler, Ion Engine, and Modular Thruster Mounts with interchangeable Nozzles (`Copper` / `Titanium`) and Engine Cycle Pipes (`Closed`, `Open`, `Full-flow`, `Expander`).
* **Attitude Control, Docking & Staging:** Gyrodyne (CMG with `SAS`, `Hold`, `Prograde`, `Retrograde`, `Horizon`, `Sun`, and directional modes), Free-Form Spacecraft Docking Ports, and Redstone-triggered Stage Separators (standard, Charge, Shaft).
* **Avionics & Automation:** Sputnik Probe (visual node-graph logic editor with PID/Timer/Latch/Edge & ship telemetry nodes, Wireless Sputnik Links, clipboard JSON import/export, and optional ComputerCraft peripheral integration), Ground-Control Monitoring Station, Hologram Table, and Multi-Function Flight Display (`MFD` + sandboxed Lua `MFD Cartridges` + `FUEL/ENG`, `PWR`, `LDG`, `TRANSIT`, `LIFE` pages).
* **Orbital Industry, Gravity & Life Support:** Orbital Laser Drill (planet-aware orbital ore extraction with modded ore support), Orbital Cargo Railgun (inter-dimensional orbital cargo launching/receiving), Area Gravity Controller (configurable localized gravity wells with 0.0g–2.0g presets), and Atmosphere Detector (redstone/comparator breathability & vacuum sensor).
* **Power, Fluid & Launchpad Systems:** Half-slab Solar Panels (combinable arrays), Copper Wires, modular multiblock Energy Tanks, Orbital Microwave Power Transmitter & Receiver, Reinforced Pressurized Ship Tanks, Drain Valves & tank pressure/fuel-mass mechanics, Fueling Umbilical, Landing Pads, Forcefield Airlock Projectors, Gas & Suit Charge Pads, Hose Anchors, and Fluid Hose.
* **Flight Equipment, Tools & Materials:** Jetpack (uses pressurized air / liquid fuel), Copper Leg Thrusters, Copper Anchor Boots, Space Helmet, Handheld Mining Laser (FE-powered multi-mode mining tool), Seal Detector, Atmosphere Analyzer, Airplane & Pilot Seats, and Overworld Titanium Ore / Titanium Alloy progression.
* **Built-in Documentation:** Create Ponder scenes for thruster assembly, RCS & RCS Tank operation, and Gyrodynes.
* **Optional Ad Astra Planetary Transit (when Ad Astra is installed):** Whole-ship altitude transit with 5-second arrival stabilization, Landing Pad auto-alignment, interactive 3D star-map planet selector, Overworld ascent sky/stars & Moon horizon fix, Tier 1–4 Transit Drives, sealed cabin life support, Ad Astra `dimension_physics` profiles, and cockpit MFD / Sputnik / CC: Tweaked telemetry.
* **Optional Mekanism Sable Sub-level Compatibility (when Mekanism is installed):** Mounted Fluid Tank and Energy Cube contents render in world space, and Mechanical Pipes, Universal Cables, Pressurized Tubes, Thermodynamic Conductors, and Logistical Transporters render their contents/overlays and receive mounted tile updates routed to the exact originating mounted tile. If **Create Aeronautics: Mekanism Compatibility** (`create_mekanism_compat`) is also installed, these built-in mixins automatically disable themselves so the two compatibility layers do not collide.

---

## Dependencies (Minecraft 1.21.1 / NeoForge)

* **Java 21**
* **NeoForge** `21.1.228+` (built against `21.1.252`)
* **Create** `6.0.10+` (`1.21.1`)
* **Create Aeronautics** `1.0.0+`
* **Create: Simulated** `1.0.0+`
* **Sable** `2.0.6+`
* *Optional:* **Ad Astra** `1.16.26+` (enables planetary transit & sealed ship life support; Dimensional Sable is bundled), **Mekanism** `10.7.19+` (enables mounted Sub-level tank/cube/transmitter rendering & update compatibility), **CC: Tweaked**, **JEI**, **Jade**

---

## Building from Source

1. Clone the repository.
2. Run `./gradlew test build` to compile, run unit tests, and produce `build/libs/cosmonautics-parts-astra-transit-<version>.jar`.
3. Use `./gradlew runClient` to launch a test client.

---

## License

Copyright (C) 2026 **Element1M**

This project is licensed under the **GNU General Public License v3.0**. Detailed terms and third-party attributions can be found in [LICENSE](LICENSE), [NOTICE](NOTICE), and [CREDITS.md](CREDITS.md).
