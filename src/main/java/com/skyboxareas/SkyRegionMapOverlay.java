package com.skyboxareas;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Polygon;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.awt.geom.Line2D;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.input.MouseManager;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.MenuAction;
import net.runelite.api.Point;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.worldmap.WorldMap;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/** Displays sky regions and lets players move boundary vertices on the world map. */
final class SkyRegionMapOverlay extends Overlay
{
	private static final int PIN_HIT_RADIUS = 9;
	private static final int EDGE_HIT_RADIUS = 12;
	private static final int MAX_LAYER_PIXELS = 2_000_000;
	private static final long LAYER_SETTLE_NANOS = 60_000_000L;
	private static final BasicStroke OUTLINE_STROKE = new BasicStroke(1.5f);
	private static final BasicStroke DRAFT_STROKE = new BasicStroke(2f, BasicStroke.CAP_BUTT,
		BasicStroke.JOIN_ROUND, 10f, new float[]{6f, 4f}, 0f);
	private static final Color SECTION_OUTLINE = new Color(0xcce8f2ff, true);
	private static final Color TOOLTIP_BACKGROUND = new Color(0xd9000000, true);
	private final Client client;
	private final SkyboxAreasConfig config;
	private final SkyColorEditor editor;
	private final MouseManager mouseManager;
	private volatile MapProjection projection;
	private volatile SkyColorEditor.Entry dragged;
	private int vertex;
	private boolean captured;
	private boolean middleEdit;
	private Polygon original;
	private volatile Polygon dragPreview;
	private volatile MapNotice mapNotice;
	private MapLayer mapLayer;

	private final MouseAdapter editorMouse = new MouseAdapter()
	{
		@Override public MouseEvent mousePressed(MouseEvent event)
		{
			MapProjection map = projection;
			middleEdit = false;
			if (!canEditBoundaries() || map == null
				|| System.nanoTime() - map.capturedAt > 250_000_000L
				|| !map.viewport.contains(event.getPoint())) return event;
			if (event.getButton() == MouseEvent.BUTTON2)
			{
				if (event.isAltDown()) middleEdit = removeBoundaryPoint(map, event.getPoint());
				else if (event.isControlDown())
				{
					middleEdit = true;
					BoundaryChange change = findSubdivision(map, event.getPoint());
					if (change == null)
					{
						mapNotice = new MapNotice("No room for a pin here. Zoom in or try a longer edge.");
					}
					else
					{
						mapNotice = null;
						editor.replaceShape(change.entry, change.shape);
					}
				}
				if (middleEdit) event.consume();
				return event;
			}
			if (event.getButton() != MouseEvent.BUTTON1 || !event.isControlDown()) return event;
			BoundaryPoint nearest = nearestPoint(map, event.getPoint());
			if (nearest != null)
			{
				dragged = nearest.entry;
				original = nearest.shape;
				vertex = nearest.index;
				captured = true;
				event.consume();
			}
			return event;
		}

		@Override public MouseEvent mouseDragged(MouseEvent event)
		{
			if (middleEdit)
			{
				event.consume();
				return event;
			}
			if (!captured) return event;
			event.consume();
			MapProjection map = projection;
			if (dragged == null || map == null || !map.viewport.contains(event.getPoint())) return event;
			java.awt.Point world = map.worldPoint(event.getX(), event.getY());
			Polygon shape = new Polygon(original.xpoints, original.ypoints, original.npoints);
			shape.xpoints[vertex] = world.x;
			shape.ypoints[vertex] = world.y;
			dragPreview = shape;
			return event;
		}

		@Override public MouseEvent mouseReleased(MouseEvent event)
		{
			if (middleEdit && event.getButton() == MouseEvent.BUTTON2)
			{
				event.consume();
				return event;
			}
			if (!captured || event.getButton() != MouseEvent.BUTTON1) return event;
			event.consume();
			Polygon shape = dragPreview;
			if (dragged != null && shape != null && canEditBoundaries()
				&& SkyColorEditor.validShape(shape))
			{
				editor.replaceShape(dragged, shape);
			}
			resetDrag();
			return event;
		}

		@Override public MouseEvent mouseClicked(MouseEvent event)
		{
			MapProjection map = projection;
			if (middleEdit && event.getButton() == MouseEvent.BUTTON2)
			{
				middleEdit = false;
				event.consume();
				return event;
			}
			if (map != null && canEditBoundaries() && event.isControlDown()
				&& event.getButton() == MouseEvent.BUTTON1 && map.viewport.contains(event.getPoint())
				&& System.nanoTime() - map.capturedAt <= 250_000_000L) event.consume();
			return event;
		}
	};

	private BoundaryPoint nearestPoint(MapProjection map, java.awt.Point mouse)
	{
		double best = PIN_HIT_RADIUS * PIN_HIT_RADIUS;
		BoundaryPoint nearest = null;
		for (SkyColorEditor.Entry entry : editor.climateEntries())
		{
			if (!map.shows(entry)) continue;
			Polygon shape = entry.shape;
			for (int i = 0; i < shape.npoints; i++)
			{
				double distance = mouse.distanceSq(map.x(shape.xpoints[i]), map.y(shape.ypoints[i]));
				if (distance >= best) continue;
				best = distance;
				nearest = new BoundaryPoint(entry, shape, i);
			}
		}
		return nearest;
	}

	private boolean removeBoundaryPoint(MapProjection map, java.awt.Point mouse)
	{
		BoundaryPoint point = nearestPoint(map, mouse);
		if (point == null) return false;
		Polygon updated = withoutPoint(point);
		if (updated != null) editor.confirmPointDeletion(point.entry, updated);
		return true;
	}

	private static Polygon withoutPoint(BoundaryPoint point)
	{
		if (point.shape.npoints <= 3) return null;
		Polygon updated = new Polygon();
		for (int i = 0; i < point.shape.npoints; i++)
		{
			if (i != point.index) updated.addPoint(point.shape.xpoints[i], point.shape.ypoints[i]);
		}
		return SkyColorEditor.validShape(updated) ? updated : null;
	}

	private BoundaryChange findSubdivision(MapProjection map, java.awt.Point mouse)
	{
		double bestDistance = EDGE_HIT_RADIUS * EDGE_HIT_RADIUS;
		BoundaryChange change = null;
		for (SkyColorEditor.Entry entry : editor.climateEntries())
		{
			if (!map.shows(entry) || entry.shape.npoints >= SkyColorEditor.MAX_VERTICES) continue;
			Polygon shape = entry.shape;
			for (int i = 0; i < shape.npoints; i++)
			{
				int next = (i + 1) % shape.npoints;
				double ax = map.x(shape.xpoints[i]), ay = map.y(shape.ypoints[i]);
				double bx = map.x(shape.xpoints[next]), by = map.y(shape.ypoints[next]);
				double distance = Line2D.ptSegDistSq(ax, ay, bx, by, mouse.x, mouse.y);
				if (distance >= bestDistance) continue;

				double dx = bx - ax, dy = by - ay;
				double position = ((mouse.x - ax) * dx + (mouse.y - ay) * dy) / (dx * dx + dy * dy);
				if (!(position > 0 && position < 1)) continue;
				Polygon split = subdivideEdge(shape, i, next, position);
				if (split == null) continue;
				bestDistance = distance;
				change = new BoundaryChange(entry, split);
			}
		}
		return change;
	}

	private static Polygon subdivideEdge(Polygon shape, int edge, int next, double position)
	{
		int ax = shape.xpoints[edge], ay = shape.ypoints[edge];
		int dx = shape.xpoints[next] - ax, dy = shape.ypoints[next] - ay;
		// A unit edge has no interior tile at this resolution.
		double lengthSquared = (double) dx * dx + (double) dy * dy;
		if (lengthSquared <= 1) return null;

		double targetX = ax + dx * position, targetY = ay + dy * position;
		int steps = Math.abs(dx), remainder = Math.abs(dy);
		while (remainder != 0)
		{
			int previous = remainder;
			remainder = steps % remainder;
			steps = previous;
		}

		Polygon exact = null;
		if (steps > 1)
		{
			int step = Math.max(1, Math.min(steps - 1, (int) Math.round(position * steps)));
			int x = ax + dx / steps * step, y = ay + dy / steps * step;
			exact = insertPoint(shape, edge, x, y);
			if (exact != null && java.awt.Point.distanceSq(x, y, targetX, targetY) <= 1) return exact;
		}

		// Try adjacent tile coordinates so even a diagonal with no exact interior point can split.
		Polygon nearest = exact;
		double best = exact == null ? Double.POSITIVE_INFINITY
			: java.awt.Point.distanceSq(exact.xpoints[edge + 1], exact.ypoints[edge + 1], targetX, targetY);
		for (int x = (int) Math.floor(targetX); x <= Math.ceil(targetX); x++)
		{
			for (int y = (int) Math.floor(targetY); y <= Math.ceil(targetY); y++)
			{
				if (x < 0 || x > 16383 || y < 0 || y > 16383) continue;
				double along = (double) (x - ax) * dx + (double) (y - ay) * dy;
				if (along <= 0 || along >= lengthSquared) continue;
				double distance = java.awt.Point.distanceSq(x, y, targetX, targetY);
				if (distance >= best) continue;
				Polygon candidate = insertPoint(shape, edge, x, y);
				if (candidate == null) continue;
				nearest = candidate;
				best = distance;
			}
		}
		return nearest;
	}

	private static Polygon insertPoint(Polygon shape, int edge, int x, int y)
	{
		Polygon result = new Polygon();
		for (int i = 0; i < shape.npoints; i++)
		{
			result.addPoint(shape.xpoints[i], shape.ypoints[i]);
			if (i == edge) result.addPoint(x, y);
		}
		return SkyColorEditor.validShape(result) ? result : null;
	}

	private static final class BoundaryPoint
	{
		final SkyColorEditor.Entry entry;
		final Polygon shape;
		final int index;

		BoundaryPoint(SkyColorEditor.Entry entry, Polygon shape, int index)
		{
			this.entry = entry;
			this.shape = shape;
			this.index = index;
		}
	}

	private static final class BoundaryChange
	{
		final SkyColorEditor.Entry entry;
		final Polygon shape;

		BoundaryChange(SkyColorEditor.Entry entry, Polygon shape)
		{
			this.entry = entry;
			this.shape = shape;
		}
	}

	private static final class MapNotice
	{
		final String text;
		final long expires = System.nanoTime() + 2_500_000_000L;

		MapNotice(String text)
		{
			this.text = text;
		}
	}

	private void resetDrag()
	{
		captured = false;
		dragPreview = null;
		dragged = null;
		original = null;
	}

	private boolean canEditBoundaries()
	{
		return editor.editableProfile() && config.showEditor();
	}

	void start() { mouseManager.registerMouseListener(editorMouse); }

	void stop()
	{
		mouseManager.unregisterMouseListener(editorMouse);
		projection = null;
		mapLayer = null;
		mapNotice = null;
		middleEdit = false;
		resetDrag();
	}

	@Inject
	SkyRegionMapOverlay(Client client, SkyboxAreasConfig config, SkyColorEditor editor, MouseManager mouseManager)
	{
		this.client = client;
		this.config = config;
		this.editor = editor;
		this.mouseManager = mouseManager;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.MANUAL);
		setPriority(0.75f);
		drawAfterInterface(InterfaceID.WORLDMAP);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!canEditBoundaries())
		{
			clearMapCache();
			return null;
		}
		Widget widget = client.getWidget(InterfaceID.Worldmap.MAP_CONTAINER);
		WorldMap map = client.getWorldMap();
		Point center = map == null ? null : map.getWorldMapPosition();
		float zoom = map == null ? 0 : map.getWorldMapZoom();
		if (widget == null || widget.isHidden() || center == null || zoom <= 0)
		{
			clearMapCache();
			return null;
		}
		Rectangle viewport = widget.getBounds();
		if (viewport.width <= 0 || viewport.height <= 0)
		{
			clearMapCache();
			return null;
		}
		int widthTiles = (int) Math.ceil(viewport.width / (double) zoom);
		int heightTiles = (int) Math.ceil(viewport.height / (double) zoom);
		int left = center.getX() - widthTiles / 2;
		int bottom = center.getY() - heightTiles / 2;
		Point mouse = client.getMouseCanvasPosition();
		boolean surfaceAtlas = isSurfaceAtlas(map);
		MapProjection projected = new MapProjection(viewport, zoom, left, bottom, surfaceAtlas, client.getPlane());
		projection = projected;
		drawClimate(graphics, projected, mouse);
		drawNotice(graphics, projected);
		SkyColorEditor.BoundaryDraft draft = editor.boundaryDraft();
		if (draft != null && draft.surfaceAtlas == surfaceAtlas && projected.isVisible(draft.shape))
		{
			drawDraft(graphics, projected, draft.shape);
		}
		return null;
	}

	private void clearMapCache()
	{
		projection = null;
		mapLayer = null;
	}

	private void drawNotice(Graphics2D graphics, MapProjection map)
	{
		MapNotice notice = mapNotice;
		if (notice == null || System.nanoTime() >= notice.expires) return;
		Graphics2D g = (Graphics2D) graphics.create();
		try
		{
			g.clip(map.viewport);
			int x = map.viewport.x + 8, y = map.viewport.y + map.viewport.height - 27;
			int width = g.getFontMetrics().stringWidth(notice.text);
			g.setColor(new Color(0xe020242a, true));
			g.fillRoundRect(x, y, width + 16, 21, 7, 7);
			g.setColor(Color.WHITE);
			g.drawString(notice.text, x + 8, y + 15);
		}
		finally
		{
			g.dispose();
		}
	}

	static boolean isSurfaceAtlas(WorldMap map)
	{
		return map.getWorldMapData() != null && map.getWorldMapData().surfaceContainsPosition(3222, 3218);
	}

	private static void drawDraft(Graphics2D graphics, MapProjection map, Polygon shape)
	{
		Graphics2D g = (Graphics2D) graphics.create();
		try
		{
			g.clip(map.viewport);
			Path2D path = mapPath(map, shape);
			g.setColor(ZoneBoundaryPreview.FILL);
			g.fill(path);
			g.setStroke(DRAFT_STROKE);
			g.setColor(ZoneBoundaryPreview.OUTLINE);
			g.draw(path);
		}
		finally
		{
			g.dispose();
		}
	}

	private static Path2D mapPath(MapProjection map, Polygon shape)
	{
		Path2D path = new Path2D.Double();
		path.moveTo(map.x(shape.xpoints[0]), map.y(shape.ypoints[0]));
		for (int i = 1; i < shape.npoints; i++) path.lineTo(map.x(shape.xpoints[i]), map.y(shape.ypoints[i]));
		path.closePath();
		return path;
	}

	void addMapMenuOptions()
	{
		MapProjection map = projection;
		Point mouse = client.getMouseCanvasPosition();
		Widget widget = client.getWidget(InterfaceID.Worldmap.MAP_CONTAINER);
		if (!canEditBoundaries() || map == null || mouse == null || widget == null || widget.isHidden()
			|| System.nanoTime() - map.capturedAt > 250_000_000L
			|| !map.viewport.contains(mouse.getX(), mouse.getY())) return;

		WorldPoint point = pointUnderCursor(map, mouse);
		java.awt.Point cursor = new java.awt.Point(mouse.getX(), mouse.getY());
		BoundaryChange subdivision = findSubdivision(map, cursor);
		BoundaryPoint pin = nearestPoint(map, cursor);
		List<SkyColorEditor.Entry> entries = editor.climateEntries();
		for (int i = entries.size() - 1; i >= 0; i--)
		{
			SkyColorEditor.Entry entry = entries.get(i);
			if (!map.shows(entry) || !entry.contains(point)) continue;
			client.getMenu().createMenuEntry(-1)
				.setOption("Set priority")
				.setTarget(menuName(entry) + " (" + entry.priority + ")")
				.setType(MenuAction.RUNELITE)
				.onClick(clicked -> editor.editPriority(entry));
		}
		if (subdivision != null)
		{
			client.getMenu().createMenuEntry(-1)
				.setOption("Subdivide edge")
				.setTarget(menuName(subdivision.entry))
				.setType(MenuAction.RUNELITE)
				.onClick(clicked -> editor.replaceShape(subdivision.entry, subdivision.shape));
		}
		Polygon removed = pin == null ? null : withoutPoint(pin);
		if (removed != null)
		{
			client.getMenu().createMenuEntry(-1)
				.setOption("Delete point")
				.setTarget(menuName(pin.entry))
				.setType(MenuAction.RUNELITE)
				.onClick(clicked -> editor.confirmPointDeletion(pin.entry, removed));
		}
	}

	private String menuName(SkyColorEditor.Entry entry)
	{
		return editor.mapLabel(entry).replace('<', '‹').replace('>', '›');
	}

	private WorldPoint pointUnderCursor(MapProjection map, Point mouse)
	{
		if (mouse == null || !map.viewport.contains(mouse.getX(), mouse.getY())) return null;
		java.awt.Point point = map.worldPoint(mouse.getX(), mouse.getY());
		return new WorldPoint(point.x, point.y, map.plane);
	}

	private void drawClimate(Graphics2D graphics, MapProjection map, Point mouse)
	{
		List<SkyColorEditor.Entry> entries = editor.climateEntries();
		Object colors = editor.mapColorVersion();
		SkyColorEditor.Entry moving = dragged;
		MapLayer layer = mapLayer;
		if (layer == null || !layer.matches(map, entries, colors, moving))
		{
			layer = new MapLayer(map, entries, colors, moving);
			mapLayer = layer;
		}
		WorldPoint world = pointUnderCursor(map, mouse);
		if (world == null)
		{
			layer.hover = null;
		}
		else if (layer.hover == null || !world.equals(layer.hover.point))
		{
			layer.hover = buildHover(map, entries, world);
		}

		Graphics2D g = (Graphics2D) graphics.create();
		try
		{
			g.clip(map.viewport);
			g.setStroke(OUTLINE_STROKE);
			layer.draw(g);
			SkyColorEditor.Entry winner = layer.hover == null ? null : layer.hover.winner;
			for (ProjectedSection section : layer.visible)
			{
				if (section.entry == winner) section.drawOutline(g, Color.CYAN);
				else if (editor.isCurrent(section.entry)) section.drawOutline(g, Color.YELLOW);
			}
			if (moving != null && map.shows(moving))
			{
				Polygon shape = dragPreview;
				if (shape == null) shape = moving.shape;
				if (map.isVisible(shape))
				{
					ProjectedSection section = new ProjectedSection(map, moving, shape);
					Color outline = moving == winner ? Color.CYAN : editor.isCurrent(moving) ? Color.YELLOW : SECTION_OUTLINE;
					section.draw(g, outline);
				}
			}
			if (layer.hover != null && !layer.hover.lines.isEmpty())
			{
				drawClimatePriority(g, map, layer.hover.lines);
			}
		}
		finally
		{
			g.dispose();
		}
	}

	private Hover buildHover(MapProjection map, List<SkyColorEditor.Entry> entries, WorldPoint world)
	{
		SkyColorEditor.Entry winner = editor.mapClimateAt(world, map.surfaceAtlas);
		if (winner == null) return new Hover(world, null, List.of());

		List<String> lines = new ArrayList<>();
		String priority = winner.shape == null ? "Fallback" : "Priority " + winner.priority;
		lines.add(priority + "  " + editor.mapLabel(winner) + String.format("  #%06X", winner.effectiveColor()));
		if (winner.shape != null) lines.add(winner.mapLayer());
		for (SkyColorEditor.Entry other : entries)
		{
			if (other != winner && map.shows(other) && other.contains(world))
			{
				lines.add("Priority " + other.priority + "  " + editor.mapLabel(other));
			}
		}
		return new Hover(world, winner, lines);
	}

	private static void drawClimatePriority(Graphics2D g, MapProjection map, List<String> lines)
	{
		int x = map.viewport.x + 8, y = map.viewport.y + 8;
		var metrics = g.getFontMetrics();
		int width = 0;
		for (String line : lines) width = Math.max(width, metrics.stringWidth(line));
		g.setColor(TOOLTIP_BACKGROUND);
		g.fillRect(x, y, width + 12, metrics.getHeight() * lines.size() + 6);
		for (int i = 0; i < lines.size(); i++)
		{
			g.setColor(i == 0 ? Color.CYAN : Color.LIGHT_GRAY);
			g.drawString(lines.get(i), x + 6, y + 3 + metrics.getAscent() + i * metrics.getHeight());
		}
	}

	private static final class MapLayer
	{
		final MapProjection view;
		final List<SkyColorEditor.Entry> entries;
		final Object colors;
		final SkyColorEditor.Entry moving;
		final List<ProjectedSection> visible = new ArrayList<>();
		final boolean canCacheImage;
		BufferedImage image;
		Hover hover;

		MapLayer(MapProjection view, List<SkyColorEditor.Entry> entries, Object colors, SkyColorEditor.Entry moving)
		{
			this.view = view;
			this.entries = entries;
			this.colors = colors;
			this.moving = moving;
			for (int i = entries.size() - 1; i >= 0; i--)
			{
				SkyColorEditor.Entry entry = entries.get(i);
				if (entry != moving && view.shows(entry) && view.isVisible(entry.shape))
				{
					visible.add(new ProjectedSection(view, entry, entry.shape));
				}
			}
			long pixels = (long) view.viewport.width * view.viewport.height;
			canCacheImage = !visible.isEmpty() && pixels <= MAX_LAYER_PIXELS;
		}

		private void cacheImage()
		{
			image = new BufferedImage(view.viewport.width, view.viewport.height, BufferedImage.TYPE_INT_ARGB_PRE);
			Graphics2D layer = image.createGraphics();
			try
			{
				layer.translate(-view.viewport.x, -view.viewport.y);
				layer.setStroke(OUTLINE_STROKE);
				drawVectors(layer);
			}
			finally
			{
				layer.dispose();
			}
		}

		boolean matches(MapProjection next, List<SkyColorEditor.Entry> zones, Object nextColors,
			SkyColorEditor.Entry nextMoving)
		{
			return zones == entries && nextColors == colors && nextMoving == moving && view.sameView(next);
		}

		void draw(Graphics2D g)
		{
			if (image == null && canCacheImage && System.nanoTime() - view.capturedAt >= LAYER_SETTLE_NANOS)
			{
				cacheImage();
			}
			if (image == null) drawVectors(g);
			else g.drawImage(image, view.viewport.x, view.viewport.y, null);
		}

		private void drawVectors(Graphics2D g)
		{
			for (ProjectedSection section : visible) section.draw(g, SECTION_OUTLINE);
		}
	}

	private static final class ProjectedSection
	{
		final SkyColorEditor.Entry entry;
		final Path2D outline;
		final Path2D pins = new Path2D.Double(Path2D.WIND_NON_ZERO);
		final Color fill;

		ProjectedSection(MapProjection map, SkyColorEditor.Entry entry, Polygon shape)
		{
			this.entry = entry;
			outline = mapPath(map, shape);
			fill = new Color(0x45000000 | entry.effectiveColor(), true);
			Ellipse2D pin = new Ellipse2D.Double();
			for (int i = 0; i < shape.npoints; i++)
			{
				pin.setFrame((int) map.x(shape.xpoints[i]) - 2, (int) map.y(shape.ypoints[i]) - 2, 5, 5);
				pins.append(pin, false);
			}
		}

		void draw(Graphics2D g, Color color)
		{
			g.setColor(fill);
			g.fill(outline);
			drawOutline(g, color);
		}

		void drawOutline(Graphics2D g, Color color)
		{
			g.setColor(color);
			g.draw(outline);
			g.fill(pins);
		}
	}

	private static final class Hover
	{
		final WorldPoint point;
		final SkyColorEditor.Entry winner;
		final List<String> lines;

		Hover(WorldPoint point, SkyColorEditor.Entry winner, List<String> lines)
		{
			this.point = point;
			this.winner = winner;
			this.lines = lines;
		}
	}

	private static final class MapProjection
	{
		final Rectangle viewport;
		final float zoom;
		final int left, bottom, plane;
		final boolean surfaceAtlas;
		final long capturedAt = System.nanoTime();

		MapProjection(Rectangle viewport, float zoom, int left, int bottom, boolean surfaceAtlas, int plane)
		{
			this.viewport = viewport;
			this.zoom = zoom;
			this.left = left;
			this.bottom = bottom;
			this.surfaceAtlas = surfaceAtlas;
			this.plane = plane;
		}

		boolean sameView(MapProjection other)
		{
			return zoom == other.zoom && left == other.left && bottom == other.bottom
				&& surfaceAtlas == other.surfaceAtlas && viewport.equals(other.viewport);
		}

		boolean isVisible(Polygon shape)
		{
			Rectangle bounds = shape.getBounds();
			return x(bounds.x) < viewport.getMaxX() && x(bounds.x + bounds.width) > viewport.x
				&& y(bounds.y + bounds.height) < viewport.getMaxY() && y(bounds.y) > viewport.y;
		}

		boolean shows(SkyColorEditor.Entry entry)
		{
			return surfaceAtlas ? !entry.underground && !entry.offMapSurface
				: entry.underground || entry.offMapSurface;
		}

		double x(int world) { return viewport.x + (world - left) * zoom; }
		double y(int world) { return viewport.y + viewport.height - (world - bottom) * zoom; }

		java.awt.Point worldPoint(int x, int y)
		{
			return new java.awt.Point(left + Math.round((x - viewport.x) / zoom),
				bottom + Math.round((viewport.y + viewport.height - y) / zoom));
		}
	}

}
