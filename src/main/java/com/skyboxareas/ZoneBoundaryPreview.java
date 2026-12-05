package com.skyboxareas;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import javax.swing.JPanel;
import net.runelite.api.coords.WorldPoint;

final class ZoneBoundaryPreview extends JPanel
{
	static final Color OUTLINE = new Color(121, 218, 255);
	static final Color FILL = new Color(121, 218, 255, 50);
	private static final Color BACKGROUND = new Color(28, 30, 34);
	private static final Color GRID = new Color(53, 62, 73);
	private final WorldPoint anchor;
	private Polygon boundary;

	ZoneBoundaryPreview(WorldPoint anchor)
	{
		this.anchor = anchor;
		setBackground(BACKGROUND);
		setPreferredSize(new Dimension(240, 116));
		setToolTipText("Boundary preview. The cross marks the chosen center.");
	}

	void setBoundary(Polygon boundary)
	{
		this.boundary = boundary;
		repaint();
	}

	@Override
	protected void paintComponent(Graphics graphics)
	{
		super.paintComponent(graphics);
		if (boundary == null)
		{
			graphics.setColor(Color.LIGHT_GRAY);
			graphics.drawString("Enter a valid boundary to preview it.", 12, 28);
			return;
		}
		Graphics2D g = (Graphics2D) graphics.create();
		try
		{
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			Rectangle bounds = boundary.getBounds();
			double scale = Math.min((getWidth() - 32.0) / Math.max(16, bounds.width),
				(getHeight() - 32.0) / Math.max(16, bounds.height));
			if (scale <= 0) return;
			double x = getWidth() / 2.0 - bounds.getCenterX() * scale;
			double y = getHeight() / 2.0 + bounds.getCenterY() * scale;
			g.setColor(GRID);
			int grid = Math.max(1, (int) Math.ceil(8 / scale));
			for (int tile = bounds.x; tile <= bounds.x + bounds.width; tile += grid)
			{
				int pixel = (int) Math.round(x + tile * scale);
				g.drawLine(pixel, 6, pixel, getHeight() - 7);
			}
			for (int tile = bounds.y; tile <= bounds.y + bounds.height; tile += grid)
			{
				int pixel = (int) Math.round(y - tile * scale);
				g.drawLine(6, pixel, getWidth() - 7, pixel);
			}
			Path2D outline = new Path2D.Double();
			outline.moveTo(x + boundary.xpoints[0] * scale, y - boundary.ypoints[0] * scale);
			for (int i = 1; i < boundary.npoints; i++)
			{
				outline.lineTo(x + boundary.xpoints[i] * scale, y - boundary.ypoints[i] * scale);
			}
			outline.closePath();
			g.setColor(FILL);
			g.fill(outline);
			g.setStroke(new BasicStroke(2f));
			g.setColor(OUTLINE);
			g.draw(outline);
			if (anchor != null)
			{
				int centerX = (int) Math.round(x + anchor.getX() * scale);
				int centerY = (int) Math.round(y - anchor.getY() * scale);
				if (centerX >= 5 && centerX < getWidth() - 5 && centerY >= 5 && centerY < getHeight() - 5)
				{
					g.drawLine(centerX - 4, centerY, centerX + 4, centerY);
					g.drawLine(centerX, centerY - 4, centerX, centerY + 4);
				}
			}
		}
		finally
		{
			g.dispose();
		}
	}
}
