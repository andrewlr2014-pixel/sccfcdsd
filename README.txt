THE GRINNER - Forge 47, Minecraft Java 1.20.1

BUILD: upload src and build.gradle to your GitHub repo and take "grinner-mod" from the Actions run.
On a PC instead: Java 17 + Gradle 8.8, run: gradle build
NEEDS in mods: GeckoLib 4.8.4 (Forge 1.20.1). Advanced Wall Climber API is no longer used.

PLAY: Survival, not Peaceful. Items are in the Tools creative tab (EMF Reader, Spirit Box).
Spirit Box: hold it, right-click to switch on, then type a question in chat.
Range: config/grinner-common.toml (spiritBoxRange).
Test: /summon grinner:grinner ~20 ~ ~

PHASES: Observer, Stalker, Predator, Chaser (on the monster); Disappeared (he is removed and a
return timer is saved on the player).

STATUS: not compiled against Minecraft and not tested in game.
Simplified features:
- Hiding spots = places you crouch still. Base = your bed or last placed block.
- Trap awareness only avoids places where the environment hurt him.
- Light investigation = torches near you. Redstone interference = lamps flicker.
- Window climbing is not separate from normal climbing. Ceiling crawling and vaulting are basic.
- Radio voices are computer generated; questions are typed, not spoken.
- The frequency number is on screen (HUD); the 3D box shows an animated screen.
- Clipping is reduced, not guaranteed, especially long arms in tight spaces.
There is no fake death: when killed he stays dead.
