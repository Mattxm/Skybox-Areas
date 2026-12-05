package com.skyboxareas;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public class SkyboxAreasLauncher
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(SkyboxAreasPlugin.class);
		RuneLite.main(args);
	}
}