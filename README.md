# Skybox Areas

Give different areas their own sky colors. By default, **Distance based blending** blends colors over four tiles on each side of a zone boundary. Adjust this with **Color blend distance**. To blend over time, turn off distance based blending and adjust **Transition time**.

## Get started

1. Enable **Skybox Areas**, turn on **Show Area Editor** in its settings, and open its sidebar.
2. Turn on **Use Custom Profile** to edit your zones. The plugin creates a **Custom** profile for you.
3. Select **Overworld** or **Cave**, then search for a zone.
4. Click a zone to preview its color. Double-click it to change the color. Press **Esc** to stop previewing.

The **Default** profile is read-only and receives new bundled zones. Custom profiles keep their own zones. Use the profile dropdown to switch between them.

## Create a zone

1. In a custom profile, click **New Zone**.
2. Choose **Current Location**, or open and pan the world map and choose **Map Location**.
3. Name the zone and save the 16 x 16 tile starting boundary.
4. Double-click the new zone to choose its color.

To share a color across separate places, right-click a zone and choose **Add subzone**. Each subzone has its own boundary. Use the arrow on the right to show its subzones.

## Edit a boundary

Turn on **Show Area Editor** and open the world map. Then use the zone's pins.

| Action | Control |
| --- | --- |
| Move a pin | **Ctrl + left-drag** |
| Add a pin | **Ctrl + middle-click** an edge, or right-click the edge and choose **Subdivide edge** |
| Delete a pin | **Alt + middle-click** it, or right-click it and choose **Delete point** |

You can also right-click a zone in the sidebar and edit its coordinates. Boundaries need at least three points and cannot cross themselves. Zones apply on every floor.

## Manage zones and profiles

Right-click a zone to rename or delete it, reset its color, or change its priority. When zones overlap, the higher priority wins.

Open **Profile options** using the button beside the profile dropdown to create, duplicate, rename, or delete profiles. A new profile can start **From Default** or **Blank**. You can also import or export zones using a file or the clipboard.

Use **Save Defaults** to save a restoration point for the current profile. **Reset Zones** returns to that point, or to the profile's starting zones if you haven't saved one. **Restore Deleted Zones** brings back deleted starting zones.

## Notes

Some areas use their own skybox models, so their appearance may not change. Disable RuneLite's built-in **Skybox** plugin when using Skybox Areas.

For development, run ./gradlew.bat run on Windows and follow the [Jagex Account login instructions](https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts).

Some bundled zone coordinates are adapted from [117HD's area data](https://github.com/117HD/RLHD/blob/828a758e2f3bf16fcb73b8e4d7e62f8451004288/src/main/resources/rs117/hd/scene/areas.json). The BSD 2-Clause notice is in `src/main/resources/com/skyboxareas/area-catalog-LICENSE.txt`.
