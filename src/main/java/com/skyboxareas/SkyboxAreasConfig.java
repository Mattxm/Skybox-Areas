package com.skyboxareas;

import java.awt.Color;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

@ConfigGroup(SkyboxAreasConfig.GROUP)
public interface SkyboxAreasConfig extends Config
{
	String GROUP = "skybox-areas";

	@ConfigItem(keyName = "showEditor", name = "Show Area Editor",
		description = "Show the zone editor and enable map editing.", position = 0)
	default boolean showEditor()
	{
		return false;
	}

	@ConfigItem(keyName = "useCustomColors", name = "Use Custom Profile",
		description = "Use your custom zones instead of the Default profile.", position = 1)
	default boolean useCustomProfile()
	{
		return false;
	}

	@ConfigItem(keyName = "skyOverworldOverride", name = "Overworld fallback color",
		description = "Sky color outside zones when outdoors.", position = 2)
	default Color skyOverworldOverride()
	{
		return new Color(0xADC9F8);
	}

	@ConfigItem(keyName = "skyCaveOverride", name = "Cave fallback color",
		description = "Sky color outside zones when underground.", position = 3)
	default Color skyCaveOverride()
	{
		return Color.BLACK;
	}

	@ConfigItem(keyName = "distanceBasedBlending", name = "Distance based blending",
		description = "Blend sky colors near zone boundaries.", position = 4)
	default boolean distanceBasedBlending()
	{
		return true;
	}

	@Range(min = 0, max = 16)
	@ConfigItem(keyName = "colorBlendTiles", name = "Color blend distance",
		description = "Tiles to blend on each side of a color boundary. 0 changes instantly.", position = 5)
	default int colorBlendTiles()
	{
		return 4;
	}

	@Range(min = 0, max = 10)
	@ConfigItem(keyName = "transitionSeconds", name = "Transition time",
		description = "Seconds to change sky colors when distance blending is off. 0 changes instantly.", position = 6)
	default int transitionSeconds()
	{
		return 2;
	}
}
