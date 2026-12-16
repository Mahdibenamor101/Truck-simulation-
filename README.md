# Truck Simulation (Android)

A top-down semi-truck driving and delivery game for Android, written in Kotlin.
It needs no game engine and no third-party libraries. Everything, including the
engine sound, is generated in code.

| Driving | Freight market | Night | Map |
|---|---|---|---|
| ![](docs/screenshot-driving.png) | ![](docs/screenshot-jobs.png) | ![](docs/screenshot-night.png) | ![](docs/screenshot-map.png) |

## Features

- **Tractor and trailer physics**: bicycle-model steering, an articulated trailer
  that tracks realistically (reversing is a real challenge), jackknife limit, mass
  that changes with cargo, a 10-speed automatic gearbox, a 90 km/h governor and
  engine braking.
- **Open world**: 8 cities connected by 12 curved highways on a 6 × 4.2 km map,
  with forests, farmland and buildings. Trees and buildings are solid.
- **AI traffic**: cars drive in the right-hand lane, follow each other and stop
  for your truck.
- **Jobs and economy**: take freight from a city depot (8 cargo types with
  different weight, pay and fragility), then deliver it before the deadline. Pay
  drops for cargo damage and late delivery.
- **Fuel, damage and repairs**: refuel at green stations and repair at depots.
  If you run dry or wreck the engine, call a tow truck.
- **GPS**: shortest-route navigation shown on the road, the minimap and the
  full-screen map.
- **Day/night cycle** with headlights and street lights.
- **Touch controls**: a rotating steering wheel (or tilt steering), analog
  gas/brake pedals, a D/R gear button, horn, lights and 3 camera modes.
- Procedural engine and horn sound. Progress autosaves.

## École de conduite : la marche arrière

Pause menu (**II**) → **École : apprendre la marche arrière**. The school is in French.

- **Théorie illustrée** (6 pages with diagrams): why the trailer goes the opposite
  way to the wheel, the "hand at the bottom of the wheel" trick, following the
  trailer to straighten it, going slowly, pulling forward when the angle is too
  big, and the 90° dock method.
- **4 leçons** in a closed yard with cones: straight back, offset to the right,
  offset to the left, and a 90° dock.
- **Moniteur en direct**: while you reverse, a coach tells you exactly what to do
  ("Tournez le volant à GAUCHE", "Suivez la remorque", "Trop d'angle ! Avancez…").
  A green marker on the steering wheel shows the recommended wheel position, an
  angle gauge shows the trailer with a green "ghost" at the recommended angle, and
  a dotted line shows the ideal path.
- Your best time for each lesson is saved. In normal play, an angle gauge also
  appears whenever you are in reverse.

| Lesson with live coach | Theory |
|---|---|
| ![](docs/screenshot-lesson.png) | ![](docs/screenshot-theory.png) |

## How to play

1. You start in **Northport**. Drive into the **yellow DEPOT** square and stop
   with both the truck and the trailer inside. Tap **JOBS** and pick a load.
2. Follow the **cyan GPS line** to the destination city.
3. Park in that city's flashing yellow depot and tap **DELIVER**.
4. Stop in the **green** area to **REFUEL**. Repair damage at any depot.

Controls: drag the steering wheel to steer, tap its center for the horn, hold the
pedals (pressing higher on a pedal gives more input), and tap **D/R** while
stopped to change direction. Tap the minimap for the full map. The **II** button
pauses the game; from there you can switch to tilt steering, toggle sound, call a
tow or start a new game.

Keyboard (emulator / Chromebook): `WASD` or the arrow keys to drive, `Space` to
brake, `R` for reverse, `M` for the map, `L` for lights, `C` for the camera, `H`
for the horn and `P`/`Esc` to pause.

## Building

Requirements: Android Studio (Ladybug or newer) or the Android SDK with
platform 35, and JDK 17+.

```bash
./gradlew assembleDebug          # APK in app/build/outputs/apk/debug/
./gradlew installDebug           # install on a connected device
./gradlew testDebugUnitTest      # run the simulation tests (Robolectric)
```

Or open the folder in Android Studio and press **Run**.

## Code overview

| File | Purpose |
|---|---|
| `MainActivity.kt` | Full-screen landscape activity |
| `GameView.kt` | SurfaceView, game loop (fixed 120 Hz physics), touch, keys and tilt input |
| `Game.kt` | Game state, collisions, jobs, economy, GPS, save/load |
| `Truck.kt` | Tractor and trailer vehicle physics |
| `World.kt` | Procedural map: cities, roads, buildings, trees and spatial grids |
| `Traffic.kt` | AI cars |
| `Renderer.kt` | World rendering (camera, roads, vehicles, day/night) |
| `Hud.kt` | Controls, gauges, minimap, map, job board and pause menu |
| `EngineSound.kt` | Synthesized engine and horn audio |
| `Training.kt` | Reversing lessons, theory pages and the live coach |
