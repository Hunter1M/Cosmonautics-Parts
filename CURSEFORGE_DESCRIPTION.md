# Cosmonautics: Parts & Astra Transit

**Cosmonautics: Parts & Astra Transit** combines aerospace propulsion, power, avionics, docking/airlock systems, and flight equipment for **Minecraft 1.21.1 (NeoForge)**, **Create**, **Create Aeronautics**, **Create: Simulated**, and **Sable** with optional whole-ship **Ad Astra** planetary transit.

Use every thruster, engine, gyroscope, docking clamp, airlock, instrument, power system, and piece of flight gear standalone in normal worlds — or install **Ad Astra** to unlock full planetary spaceflight, star-map navigation, Landing Pad guidance, tiered Transit Drives, sealed ship life support, and realistic Ad Astra dimension physics (Dimensional Sable is bundled automatically).

---

## Key Features

### Propulsion & Engines
* **Rocket Thruster & Vector Thruster:** Liquid-fueled thrusters supporting Lava and tagged Create/Ad Astra fuels (Kerosene, Diesel, Gasoline, Cryo Fuel, etc.) with configurable min/max thrust and Redstone gimbal steering on the Vector Thruster.
* **Hydrogen Thruster:** High-thrust all-environment hydrogen engine delivering full thrust in atmosphere and a 1.25x vacuum boost.
* **Booster Thruster:** Solid-fuel booster fueled by Coal Blocks behind the engine — ignite with Redstone for massive single-burn thrust.
* **Creative Thruster:** Redstone-throttled thruster producing up to 10,000 N without fuel for testing and creative builds.
* **RCS Thrusters (+ Brass, Copper & Railway Encased Variants) & Pressurized RCS Tank:** Precision attitude-control thrusters supplied directly or through Create fluid pipes from an RCS Tank with a built-in FE-powered Atmospheric Recycler.
* **Ion Engine:** Efficient Forge Energy (FE) electrical thruster (up to 180 N at full throttle).
* **Modular Thruster Mount, Engine Cycle Pipes & Nozzles:** Assemble custom liquid engines with `Copper` or `Titanium` nozzles and wrench-selectable thermodynamic cycles (`Closed`, `Open`, `Full-flow`, `Expander`).

### Ship Control, Docking, Airlocks & Launchpad Ground Support
* **Gyrodyne:** Electric Control Moment Gyroscope (CMG) stabilizer with selectable modes (`SAS`, `Attitude Hold`, `Prograde`, `Retrograde`, `Normal`, `Anti-Normal`, `Radial In`, `Radial Out`, `Horizon Level`, `Sun Tracking`) and Redstone disable support.
* **Free-Form Spacecraft Docking Ports:** Build 1x1, 3x3 walk-through rings, or custom coplanar frames that automatically lock ship-to-ship or ship-to-station via Sable physics constraints.
* **Forcefield Airlock Projector:** Walk-through airtight barrier for spacecraft hangars and airlocks.
### Orbital Industry, Gravity & Launchpad Support
* **Orbital Laser Drill & Cargo Railgun:** Extract planet-specific vanilla and modded ores from orbit with the Orbital Laser Drill, and launch or receive orbital freight across linked channels with the Orbital Cargo Railgun.
* **Area Gravity Controller & Atmosphere Detector:** Project configurable localized gravity fields (`0.0g–2.0g`, up to 48-block radius) aboard zero-G ships and stations, and monitor sealed cabin breathability/vacuum with redstone Atmosphere Detectors.
* **Launchpad Systems:** Automated Fueling Umbilical (transfers fluids and FE to docked/landed ships and auto-detaches at liftoff), Landing Pads (orbital descent guidance), Ground-Control Monitoring Station, and hands-free Gas & Suit Charge Pads.
* **Stage Separators (Standard, Charge & Shaft):** Redstone-triggered explosive decoupling mechanisms for multi-stage contraptions.
* **Sputnik Probe, Sputnik Links & Hologram Table:** Visual node-graph flight computer (with PID, Timer, SR Latch, Rising Edge, and ship telemetry nodes), wireless `Sputnik Link` transceivers, Hologram Table planet selector, Create Display Link source, and optional **ComputerCraft** integration.
* **Multi-Function Flight Display (MFD) & Cartridges:** Cockpit displays with FDAI, Horizon, Altimeter/Speed, Terrain Map, Fuel/Engines, Power Grid, Landing Radar, Transit, Cabin Life Support, and sandboxed Lua cartridge programs.

### Power, Fluids & Equipment
* **Solar Panels, Copper Wire, Energy Tanks & Orbital Microwave Power:** Half-slab combinable solar arrays, 1,000 FE/t wiring, modular multiblock FE battery tanks (1x1, 2x2, 3x3), and orbital-to-surface Microwave Power Transmitters & Receivers.
* **Pressurized Ship Tanks, Fluid Pressure, Fuel Mass & Drain Valves:** Overpressure-rated titanium ship tanks plus dynamic fluid weight, high-altitude tank pressure mechanics, and Redstone Drain Valves.
* **Wearable Flight Gear & Handheld Tools:** Jetpack (6DOF flight + hover/roll; press `X`), Copper Leg Thrusters (6DOF thruster flight & dampeners; press `V`), Copper Anchor Boots, Space Helmet, Handheld Mining Laser (FE-powered precision/3x3/vein mining tool), Seal Detector (cabin leak flood-fill), Atmosphere Analyzer, and Airplane/Pilot Seats.
* **Titanium Progression & Ponder:** Overworld Titanium Ore, Titanium / Titanium Alloy processing, and interactive **Ponder** scenes.

### Optional Ad Astra Planetary Transit
* **Whole-Ship Spaceflight:** Fly assembled Create Aeronautics / Sable rockets past transit altitude to reach Earth Orbit, Moon, Mars, Venus, Mercury, and Glacio with 5-second arrival stabilization and Landing Pad alignment.
* **3D Star-Map Navigation & Ascent Atmosphere:** Aim and click planets in a surrounding star field, with an Overworld ascent meter, gradually darkening sky & stars, Moon horizon fix, and configurable upward speed limiting.
* **Tier 1–4 Transit Drives:** Attachable ship modules crafted with Cosmonautics Titanium and Ad Astra progression to gate planetary destinations.
* **Cockpit & Automation Integration:** Built-in MFD `TRANSIT` & `LIFE` programs, Sputnik / CC: Tweaked telemetry, and Sable `dimension_physics` profiles.

---

## Requirements (Minecraft 1.21.1 - NeoForge)

* **Java:** 21
* **NeoForge:** `21.1.228+`
* **Create:** `6.0.10+`
* **Create Aeronautics:** `1.0.0+`
* **Create: Simulated:** `1.0.0+`
* **Sable:** `2.0.6+`
* **Optional Integrations:** Ad Astra `1.16.26+` (Dimensional Sable bundled), CC: Tweaked, JEI, Jade

---

## License & Credits

* **Maintainer:** Element1M
* **License:** GNU General Public License v3.0 (`GNU GPL v3`)
* **Attributions:** Derived from *Create: Cosmonautics* (GPL v3), with select concepts for planetary transit from *Ad Astra: Lunar Transit* (MIT), bundled *Dimensional Sable* (MIT), select audio/models/concepts from *Advanced Rocketry* (MIT), and *"Brittle Rille"* by Kevin MacLeod (CC BY 4.0). See `NOTICE` and `CREDITS.md`.
