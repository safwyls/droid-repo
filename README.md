# Droid Repo (POC)

![Drive, Droids and Beacons screens](docs/screens.png)

An Android controller for Galaxy's Edge Droid Depot droids, built on community reverse engineering. Kotlin + Jetpack Compose, minSdk 31, no network access, no accounts.

## What it does

- **Drive**: two touch sticks (arcade: drive + dome, or tank: one wheel per stick), a big Stop key, a top-speed limit, calibrated start power, adjustable deadzone, response curve and ramps, plus gamepad support.
- **Sound**: volume (0–31), random track from any of the 12 audio groups, or a specific track.
- **Build sheet**: pick the droid's line, part shapes, colors and accessories, and the app draws it to match.
- **Lights**: tap the drawn droid to switch its dome and accessory lights, turn its dome or play a sound, or use the keys below it. Lights can also go back to the droid's own animation.
- **Routines**: a small scripting language (drive, spin, dome, sound, LEDs, scripts, waits, loops) with presets, plus the droid's built-in park-reaction scripts.
- **Beacons**: the phone broadcasts park location beacons or other-droid beacons, so the droid reacts the way it does in the park.
- **Console**: send raw hex frames and see notifications (dome limit events, firmware info). This is how to probe unknown commands.

## Install

Grab the APK from the latest [release](../../releases) or the build artifacts on the Actions tab.

## Building and signing

`./gradlew assembleRelease` works with JDK 17+ and the Android SDK. Locally it signs with your debug key. CI signs with the release key when these repository secrets are set:

| Secret | Value |
|---|---|
| `KEYSTORE_BASE64` | the release keystore, base64-encoded |
| `KEYSTORE_PASSWORD` | keystore password |
| `KEY_ALIAS` | `droidrepo` |
| `KEY_PASSWORD` | key password |

To publish a release, either push a `v*` tag or run the Build workflow by hand (Actions → Build → Run workflow) with a release tag such as `v0.6.0`. Both build, sign and attach the APK to a GitHub release. A manual run creates the tag on the commit it built.

## Using it

Turn the droid on and its remote **off**. A droid connected to anything else stops advertising.

## Protocol summary

Service `09b600a0-3e42-41fc-b474-e9c0c8f0c801`, command characteristic `…b1` (write), notify `…b0`.

Frame: `[0x20 | (len-1)] [0x42 multipurpose / 0x00 otherwise] [cmd] [0x40 | payload len] payload`

| What | Bytes |
|---|---|
| Login (send twice on connect) | `22 20 01` |
| Motor | `29 00 05 46 [dir<<4 \| motor] [speed] [ramp ms BE16] [delay BE16]`, dir 0 fwd / 8 back, motor 0 L / 1 R / 2 head |
| Dome rotate (R) | `2b 42 0f 48 44 02 [00 left / ff right] [speed] [ramp BE16] 00 00` |
| Dome center | `27 42 0f 44 44 01 [speed] [offset]` |
| Audio op | `27 42 0f 44 44 00 [op] [arg]`: 0x1F select group, 0x18 play track, 0x10 random from group, 0x0E volume (0–31), 0x48/0x49 LED on/off, 0x4A/0x4B LED manual/auto |
| Next track | `26 42 0f 43 44 00 1c` |
| Script | `25 00 0c 42 [id] 02`. **13 is a full-throttle motor test and is blocked.** |
| Heartbeat | `23 00 0e 40` (sent after 8 s idle) |

Motor quirk (from pyDroidDepot, seen on a real R2): a zero only stops a motor running in the direction it was sent with. The app sends a zero in the old direction before reversing or stopping.

Beacon manufacturer data (company 0x0183): location `0A 04 [loc 1-7] [minutes*12] [0x80+|dBm|] 01`, droid `03 04 44 [01|0x80 paired] [0x80+aff*2] [personality]`.

## How sure each part is

Unit tests check every frame byte-for-byte against the reference implementations, plus the roster, build sheet and tap zones (58 tests). Nothing has been run against a droid yet. These parts are the least certain:

- **Byte 2 of motor frames.** pyDroidDepot sends `0x00` and the older WebBluetooth write-up sends `0x42`. Both are reported to work. If motors don't respond, try the other one in the console: `2942054600a0012c0000` spins the left wheel forward, and `29420546000000000000` stops it.
- **Dome.** It uses the multipurpose "rotate R head" command. If that does nothing on your unit, turn on *Setup → Drive dome as motor 2*.
- **Beacon reactions while connected.** Logging in turns off the droid's own advertising. Whether it still reacts to beacons while connected is unknown, so test beacons with the app disconnected.
- **Wheel direction.** If arcade turning is mirrored, turn on *Setup → Swap left and right wheels*.

## Droids

The Droids tab lists every droid you've claimed. Each one keeps its own name, start power, wheel and dome wiring switches, and volume. Selecting a droid loads its calibration. Stick feel (deadzone, response, top speed, ramps) applies to every droid. The app drives one droid at a time.

To add one, tap **Claim a droid**:

1. **Find:** a scanner shows droids in range. Closer droids sit nearer the centre, and droids you've already claimed show in green.
2. **Identify:** the app links to the droid. Make it chirp or flash its lights to check it's the one you meant.
3. **Bolt:** press and hold the restraining bolt until it seats, with a haptic tick as it winds in. The droid then plays its activation reaction.
4. **Build:** fill in the build sheet (below), or skip it and do it later from the droid's card.
5. **Tag:** name it, or take a suggested designation in its series' style that avoids well-known canon names.

Updating from 0.3 turns your old single-droid calibration into a saved droid called "My droid".

![Claim flow](docs/claim.png)

## Build sheet

The droid can't report its colors or parts over Bluetooth. Its advert only carries the personality chip, affiliation and whether it's paired to a remote. So you enter the build by hand and the app draws a front view from it. The drawing shows in the claim flow, on the claim tag, on each droid's card, and on the Lights tab, where it's also a control panel.

The parts library follows Disney's Droid Depot page:

| Line | Parts |
|---|---|
| R-series | dome, body, center leg or wheel, R side legs |
| C-series (Chopper style) | flat-top dome, body, center wheel, C side legs |
| A-LT series | dome, body, extendable A-LT side legs, no center leg |
| BB-series | head and body sphere (the connection plate and motivator sit inside) |

R, C and A-LT parts fit each other, so any dome, body and leg set can go on any of those lines. The build sheet shows the catalog as drawn parts to tap:

| Slot | Parts |
|---|---|
| Domes | R2 (4), R3 clear-top (3), R4 (2), R5 (3), R0 (2), R6 (3), C (4), A-LT (2) |
| Bodies | R (3), C (2), A-LT (2) |
| Leg sets | R (3, with center leg), C (2, with center wheel), A-LT (2, treads, no center) |
| Extras | jet and blaster attachments (light up from the accessory port, mask 8/16), body detail pieces, accessory panels, A-LT accent strips, C dome arms, body extender, tow cable and crate, drum kit |

The catalog and its colors follow Bobby Sussman's *Droid Parts, series R, C & A-LT* chart (v1.0, [Galaxy's Edge Explorers](https://galaxysedgeexplorers.com)). The drawings are the app's own, not traces of the chart. Droid Depot keeps changing its range, so every slot also has **Paint your own**: pick the shape, then main and trim colors from 14 swatches.

![Drawn droids, the build step and the Lights tab](docs/build.png)

When a droid has no build sheet yet, the Lights tab draws a guess from its personality chip. The default chips name their line (R-Series, BB-Series, C1-Series, A-LT Unit). Color chips fit both R and BB units, so for those the guess is an R-unit.

Control is the same for every line, because the line can't be read from the droid either. The light map comes from R-units, so on a BB the head light may not answer.

## Stick tuning

In Setup:

- **Deadzone (0–30%):** stick travel ignored around centre. The dashed ring on each dial shows it.
- **Response:** linear, or curved for finer control just above start power.
- **Start power:** the minimum that actually turns each motor, set by calibration and saved per droid.
- **Top speed (Drive tab) and dome top speed:** measured from start power, so 0% is the slowest the motor turns and 100% is full. Routines are held to it too.
- **Drive ramp and dome ramp:** the motor ramp sent with each command, set separately.

## Motor start power

The droid's motors stall (they hum without turning) below a minimum speed value. The sticks map any movement past the deadzone onto start power → top speed, so there's no dead stretch at the bottom of the stick. To measure start power, open Setup and hold a calibrate button: the speed rises slowly, and letting go when the motor turns saves the value. Routine speeds below start power are raised to it.

## LEDs

Accessory LEDs (mask 8/16) are in the accessory port and need the jet or blaster attachments plugged in. Both light up and have their own sound groups (11 blaster, 12 thruster). Which side is 8 and which is 16 is unverified. The LED masks come from pyDroidDepot alone. The Lights tab has probe buttons for the unmapped bits 32/64/128.

## Gamepad

Left stick drives (arcade). Right stick X turns the dome. In tank mode the sticks are wheels and the triggers turn the dome. A/B/X/Y play sounds, L1 stops everything, R1 centers the dome, D-pad up/down changes volume, Start runs the routine, Select stops it.

## Next steps

1. Capture the official app's traffic (Bluetooth HCI snoop log, on any older phone that can still install it) to confirm the motor and dome frames and to decode `FLASH_PAIRING_LED` and the script-writing commands (cmd 0x06 / 0x0D).
2. Upload custom scripts to the droid (script slots above 13), so routines can run without the phone.
3. Pull per-personality track counts into the Sound tab.

## Look

Black Spire Outpost workshop. Controls are chunky keycaps in the spirit of Andor's prop brief: bone keys for sounds, dark keys for everything else, ochre for the main action and oxide for Stop. Each key sits on a visible side wall and travels when pressed. Latching keys stay pressed in. The open tab is a latched bone key. Drive mode, on/off settings and beacon tags also get a chrome-ring lamp, the bezel-and-lens light from the original trilogy sets, mounted beside the key so your thumb never covers it. Panels are rounded sheet metal with slotted screws, on a dusk-stone palette. Type is Big Shoulders Stencil for headings and Archivo Narrow for text, both under the SIL Open Font License, with licenses in `licenses/`.

## Credits

The parts catalog follows Bobby Sussman's Droid Parts chart (Galaxy's Edge Explorers). Protocol knowledge comes from [pyDroidDepot](https://github.com/Graimalkin/pyDroidDepot) (MIT), [Droid-Toolbox](https://github.com/ruthsarian/Droid-Toolbox) (MIT) and [baptistelaget's WebBluetooth write-up](https://medium.com/@baptistelaget/controlling-disneys-droids-from-droid-depots-with-webbluetooth-febbabe50587). Not affiliated with Disney or Lucasfilm.
