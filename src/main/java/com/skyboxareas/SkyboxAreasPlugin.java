package com.skyboxareas;

import com.google.inject.Provides;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.Scene;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.MenuOpened;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.ProfileChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

@PluginDescriptor(
	name = "Skybox Areas",
	internalName = "skybox-areas",
	description = "Customize sky colors and boundaries for individual areas",
	tags = {"sky", "skybox", "colors", "regions"},
	conflicts = {"Skybox"}
)
public class SkyboxAreasPlugin extends Plugin
{
	@Inject private Client client;
	@Inject private ClientThread clientThread;
	@Inject private SkyboxAreasConfig config;
	@Inject private SkyColorEditor editor;
	@Inject private SkyRegionMapOverlay mapEditor;
	@Inject private OverlayManager overlayManager;

	private int previousSky;
	private Integer appliedSky;
	private volatile boolean running;

	@Provides
	SkyboxAreasConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(SkyboxAreasConfig.class);
	}

	@Override
	protected void startUp()
	{
		running = true;
		editor.climateProfileChanged();
		editor.setEnabledInSidebar(config.showEditor());
		overlayManager.add(mapEditor);
		mapEditor.start();
	}

	@Override
	protected void shutDown()
	{
		running = false;
		mapEditor.stop();
		overlayManager.remove(mapEditor);
		editor.setEnabledInSidebar(false);
		clientThread.invoke(() -> {
			if (!running)
			{
				releaseSky();
				editor.sceneLoading();
			}
		});
	}

	@Subscribe
	public void onBeforeRender(BeforeRender event)
	{
		if (!running || client.getGameState() != GameState.LOGGED_IN) return;

		Player player = client.getLocalPlayer();
		WorldView world = client.getTopLevelWorldView();
		if (player == null || world == null) return;

		Scene scene = world.getScene();
		LocalPoint playerLocal = player.getLocalLocation();
		LocalPoint mainLocal = RegionManager.toMainWorld(world, playerLocal);
		if (scene == null || mainLocal == null) return;

		editor.updateCurrent(scene, mainLocal, world.getPlane(), playerLocal.getWorldView());
		int sky = editor.color(editor.defaultSky(), scene, mainLocal, world.getPlane(), playerLocal.getWorldView());
		int current = client.getSkyboxColor();
		if (appliedSky == null || current != appliedSky)
		{
			previousSky = current;
		}
		if (current != sky)
		{
			client.setSkyboxColor(sky);
		}
		appliedSky = sky;
	}

	@Subscribe
	public void onMenuOpened(MenuOpened event)
	{
		if (running) mapEditor.addMapMenuOptions();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGGED_IN)
		{
			editor.showMissingCustomProfileNotice();
		}
		else
		{
			editor.sceneLoading();
		}
		if (event.getGameState() == GameState.LOGIN_SCREEN)
		{
			releaseSky();
		}
	}

	@Subscribe
	public void onProfileChanged(ProfileChanged event)
	{
		editor.climateProfileChanged();
		editor.setEnabledInSidebar(config.showEditor());
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!SkyboxAreasConfig.GROUP.equals(event.getGroup())) return;
		switch (event.getKey())
		{
			case "useCustomColors":
				editor.customProfileChanged();
				break;
			case "showEditor":
				editor.setEnabledInSidebar(config.showEditor());
				break;
			case "skyOverworldOverride":
			case "skyCaveOverride":
				editor.refreshDefaults();
				break;
			default:
				break;
		}
	}

	private void releaseSky()
	{
		if (appliedSky != null && client.getSkyboxColor() == appliedSky)
		{
			client.setSkyboxColor(previousSky);
		}
		appliedSky = null;
	}
}
